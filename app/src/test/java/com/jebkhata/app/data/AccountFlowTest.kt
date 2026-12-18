package com.jebkhata.app.data

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.jebkhata.app.domain.Account
import com.jebkhata.app.domain.AppData
import com.jebkhata.app.domain.Category
import com.jebkhata.app.domain.Txn
import com.jebkhata.app.domain.TxnType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.time.LocalDate

/**
 * Accounts and the phone's data, with the real database on a simulated phone and a fake Firebase.
 * The first test is the exact bug that was reported: a new account saw the old account's income.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], application = Application::class)
class AccountFlowTest {
    private val context = ApplicationProvider.getApplicationContext<Application>()
    private val cloud = FakeCloud()

    private fun newRepo() = Repository(context, cloud, Dispatchers.Unconfined, Dispatchers.Unconfined)

    private fun Repository.addIncome(amount: Long) {
        val cat = data.value.categories.first { it.type == TxnType.INCOME }
        saveTxn(Txn(0, TxnType.INCOME, amount, cat.id, null, "Income", LocalDate.now(), 0))
    }

    private fun Repository.amounts() = data.value.txns.map { it.amount }.sorted()
    private fun onlineAmounts(email: String) = cloud.online[cloud.uidOf(email)]?.first?.txns?.map { it.amount }?.sorted()

    /** Data as another phone would have saved it online. */
    private fun savedOnline(email: String, amount: Long, name: String) {
        cloud.accounts[email] = cloud.uidOf(email) to "secret1"
        val data = AppData(
            categories = listOf(Category(1, "Pocket money", TxnType.INCOME, "wallet", "green")),
            accounts = listOf(Account(1, "Cash")),
            txns = listOf(Txn(1, TxnType.INCOME, amount, 1, 1, "Saved online", LocalDate.of(2026, 12, 1), 1)),
        )
        cloud.online[cloud.uidOf(email)] = data to name
    }

    private fun Repository.assertPhoneIsClean() {
        assertTrue("no entries", data.value.txns.isEmpty() && data.value.udhaar.isEmpty() && data.value.people.isEmpty())
        assertTrue("starting categories are back", data.value.categories.isNotEmpty())
        assertEquals("", prefs.userName)
        assertFalse(setupDone.value)
        assertFalse(prefs.hasPin)
        assertNull(owner.value)
    }

    @Test
    fun reportedBug_newAccountNeverSeesTheOldAccountsIncome() = runBlocking {
        val repo = newRepo()
        // Account A: sign up, set up, add Rs 200 income, set a PIN.
        cloud.createAccount("a@test.com", "secret1")
        assertEquals(Repository.LinkResult.Linked(restored = false), repo.linkAfterSignIn())
        repo.finishSetup("Ali", null)
        repo.addIncome(200)
        repo.prefs.setPin("1234")
        assertEquals(listOf(200L), onlineAmounts("a@test.com"))

        // Sign out: the phone is cleared.
        assertEquals(Repository.SignOutResult.SignedOut, repo.signOut())
        repo.assertPhoneIsClean()

        // Account B: sign up. Nothing of A's on the phone or in B's account.
        cloud.createAccount("b@test.com", "secret2")
        assertEquals(Repository.LinkResult.Linked(restored = false), repo.linkAfterSignIn())
        assertTrue(repo.amounts().isEmpty())
        assertEquals(emptyList<Long>(), onlineAmounts("b@test.com"))
        assertFalse("B gets the profile step", repo.setupDone.value)
        repo.finishSetup("Bilal", null)
        assertEquals("Bilal", cloud.online.getValue(cloud.uidOf("b@test.com")).second)

        // A's account still has exactly its own data.
        assertEquals(listOf(200L), onlineAmounts("a@test.com"))
        assertEquals("Ali", cloud.online.getValue(cloud.uidOf("a@test.com")).second)
    }

    @Test
    fun loggingBackInBringsEverythingBack() = runBlocking {
        val repo = newRepo()
        cloud.createAccount("a@test.com", "secret1")
        repo.linkAfterSignIn()
        repo.finishSetup("Ali", 1000)
        repo.addIncome(200)
        repo.signOut()

        cloud.signIn("a@test.com", "secret1")
        assertEquals(Repository.LinkResult.Linked(restored = true), repo.linkAfterSignIn())
        assertEquals(listOf(1000L, 200L), repo.amounts())
        assertEquals("Ali", repo.prefs.userName)
        assertTrue("no profile step again", repo.setupDone.value)
    }

    @Test
    fun anotherAccountsDataLeftOnThePhoneIsClearedNotUploaded() = runBlocking {
        val repo = newRepo()
        cloud.createAccount("a@test.com", "secret1")
        repo.linkAfterSignIn()
        repo.finishSetup("Ali", null)
        repo.addIncome(200)
        repo.prefs.setPin("1234")
        // The sign-in is lost without the app signing out (for example the account was removed elsewhere).
        cloud.signOut()

        cloud.createAccount("b@test.com", "secret2")
        assertEquals(Repository.LinkResult.Linked(restored = false), repo.linkAfterSignIn())
        assertTrue(repo.amounts().isEmpty())
        assertFalse(repo.prefs.hasPin)
        assertEquals("", repo.prefs.userName)
        assertEquals(emptyList<Long>(), onlineAmounts("b@test.com"))
        assertEquals(listOf(200L), onlineAmounts("a@test.com"))
    }

    @Test
    fun anotherAccountsDataIsReplacedByTheNewAccountsOwn() = runBlocking {
        savedOnline("b@test.com", 500, "Bilal")
        val repo = newRepo()
        cloud.createAccount("a@test.com", "secret1")
        repo.linkAfterSignIn()
        repo.finishSetup("Ali", null)
        repo.addIncome(200)
        cloud.signOut()

        cloud.signIn("b@test.com", "secret1")
        assertEquals(Repository.LinkResult.Linked(restored = true), repo.linkAfterSignIn())
        assertEquals(listOf(500L), repo.amounts())
        assertEquals("Bilal", repo.prefs.userName)
        assertEquals(listOf(500L), onlineAmounts("b@test.com"))
    }

    @Test
    fun dataLeftByTheOldBetasSignOutIsCleared() = runBlocking {
        // The old beta signed out without clearing: entries stayed, the account link was removed.
        val old = newRepo()
        old.finishSetup("Ali", 200)
        old.prefs.cloudLastSaved = 123L

        val repo = newRepo() // the updated app starts
        assertEquals(LinkPlan.PREVIOUS_ACCOUNT, repo.owner.value)
        cloud.createAccount("b@test.com", "secret2")
        repo.linkAfterSignIn()
        assertTrue(repo.amounts().isEmpty())
        assertEquals(emptyList<Long>(), onlineAmounts("b@test.com"))
    }

    @Test
    fun entriesFromBeforeAccountsBecomeTheFirstAccountsData() = runBlocking {
        val repo = newRepo()
        repo.finishSetup("Ali", 1000) // used the app before accounts existed
        cloud.createAccount("a@test.com", "secret1")
        assertEquals(Repository.LinkResult.Linked(restored = false), repo.linkAfterSignIn())
        assertEquals(listOf(1000L), repo.amounts())
        assertEquals(listOf(1000L), onlineAmounts("a@test.com"))
        assertTrue(repo.setupDone.value)
    }

    @Test
    fun entriesFromBeforeAccounts_whenTheAccountHasDataToo_theUserChooses() = runBlocking {
        savedOnline("a@test.com", 500, "Ali")
        val repo = newRepo()
        repo.finishSetup("Ali", 1000)
        cloud.signIn("a@test.com", "secret1")
        assertEquals(Repository.LinkResult.NeedsChoice, repo.linkAfterSignIn())

        // Until the user picks, nothing is copied online.
        repo.addIncome(50)
        assertEquals(listOf(500L), onlineAmounts("a@test.com"))
        assertEquals(0, cloud.pushes)

        assertEquals(Repository.LinkResult.Linked(restored = true), repo.resolveLink(keepOnline = true))
        assertEquals(listOf(500L), repo.amounts())
    }

    @Test
    fun keepingThisPhonesDataReplacesTheAccounts() = runBlocking {
        savedOnline("a@test.com", 500, "Ali")
        val repo = newRepo()
        repo.finishSetup("Ali", 1000)
        cloud.signIn("a@test.com", "secret1")
        repo.linkAfterSignIn()
        assertEquals(Repository.LinkResult.Linked(restored = false), repo.resolveLink(keepOnline = false))
        assertEquals(listOf(1000L), onlineAmounts("a@test.com"))
    }

    @Test
    fun signingOutBeforeChoosingKeepsTheOldEntries() = runBlocking {
        savedOnline("a@test.com", 500, "Ali")
        val repo = newRepo()
        repo.finishSetup("Ali", 1000)
        cloud.signIn("a@test.com", "secret1")
        repo.linkAfterSignIn()
        repo.signOut()
        assertEquals("entries from before accounts are not thrown away", listOf(1000L), repo.amounts())
        assertNull(cloud.user.value)
    }

    @Test
    fun signOutWaitsUntilEverythingIsSavedOnline() = runBlocking {
        val repo = newRepo()
        cloud.createAccount("a@test.com", "secret1")
        repo.linkAfterSignIn()
        repo.finishSetup("Ali", null)
        repo.addIncome(200)

        cloud.unsaved = true
        assertEquals(Repository.SignOutResult.NotSaved, repo.signOut())
        assertEquals("nothing changed", listOf(200L), repo.amounts())
        assertEquals(cloud.uidOf("a@test.com"), cloud.user.value?.uid)

        assertEquals(Repository.SignOutResult.SignedOut, repo.signOut(force = true))
        repo.assertPhoneIsClean()
    }

    @Test
    fun noInternetWhileLinkingChangesNothing() = runBlocking {
        val repo = newRepo()
        repo.finishSetup("Ali", 1000)
        cloud.accounts["a@test.com"] = cloud.uidOf("a@test.com") to "secret1"
        cloud.signIn("a@test.com", "secret1")
        cloud.offline = true
        assertTrue(repo.linkAfterSignIn() is Repository.LinkResult.Failed)
        assertNull(repo.owner.value)
        assertEquals(listOf(1000L), repo.amounts())
    }

    @Test
    fun deletingTheAccountClearsItOnlineAndOnThePhone() = runBlocking {
        val repo = newRepo()
        cloud.createAccount("a@test.com", "secret1")
        repo.linkAfterSignIn()
        repo.finishSetup("Ali", 200)
        assertNull(repo.deleteMyAccount())
        assertNull(cloud.online[cloud.uidOf("a@test.com")])
        assertNull(cloud.user.value)
        repo.assertPhoneIsClean()
    }

    @Test
    fun changesAreCopiedOnlineOnlyToTheOwner() = runBlocking {
        val repo = newRepo()
        cloud.createAccount("a@test.com", "secret1")
        repo.linkAfterSignIn()
        repo.finishSetup("Ali", null)
        repo.addIncome(10)
        repo.addIncome(20)
        assertEquals(listOf(10L, 20L), onlineAmounts("a@test.com"))
        assertEquals(1, cloud.online.size)
    }
}
