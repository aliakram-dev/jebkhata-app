package com.jebkhata.app.ui

import android.app.Application
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.jebkhata.app.data.FakeCloud
import com.jebkhata.app.data.FakeServer
import com.jebkhata.app.data.Repository
import com.jebkhata.app.domain.SharedEntry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.time.LocalDate

/** Joining a friend and seeing their entries, on the real screens. The friend, Ali, is only online here. */
@RunWith(AndroidJUnit4::class)
// Tall, so the whole page is on screen at once.
@Config(sdk = [35], application = Application::class, qualifiers = "w411dp-h1600dp")
class LiveScreenTest {
    @get:Rule val compose = createComposeRule()

    private val server = FakeServer()
    private val ali = FakeCloud(server)
    private val cloud = FakeCloud(server)
    private val repo = Repository(ApplicationProvider.getApplicationContext(), cloud, Dispatchers.Unconfined, Dispatchers.Unconfined)
    private lateinit var khataId: String

    private fun aliInvites(): String = runBlocking {
        ali.createAccount("ali@test.com", "secret1")
        khataId = ali.createKhata("Ali", listOf(entry("1", 1000)))
        ali.createInvite(khataId, "Ali").code
    }

    private fun entry(id: String, amount: Long) =
        SharedEntry(id, ali.uidOf("ali@test.com"), byGave = true, amount = amount, reason = "", date = LocalDate.now(), createdAt = id.toLong())

    private fun signedIn() = runBlocking {
        cloud.createAccount("bilal@test.com", "secret1")
        repo.linkAfterSignIn()
        repo.finishSetup("Bilal", null)
    }

    private fun start() = compose.setContent { AppRoot(repo, locked = false, onUnlocked = {}) }

    @Test
    fun openingALinkJoinsAndTheirEntryCanBeMarkedNotCorrect() {
        val code = aliInvites()
        signedIn()
        repo.setPendingInvite(code)
        start()
        compose.waitForIdle()
        compose.onNodeWithText("Ali wants to share udhaar with you").assertIsDisplayed()
        assertNull("the link opens once", repo.pendingInvite.value)
        compose.onNodeWithText("Accept").performClick()
        compose.waitForIdle()

        // On Ali's page.
        compose.onNodeWithText("You will give Ali").assertIsDisplayed()
        compose.onNodeWithText("Live with Ali").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Added by Ali").performScrollTo().performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Ali gave you Rs 1,000").assertIsDisplayed()
        compose.onNodeWithText("Not correct").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("You marked this not correct").performScrollTo().assertIsDisplayed()
        assertTrue(server.khatas.value.getValue(khataId).entries.getValue("1").disputed)
    }

    @Test
    fun aLinkOpenedBeforeSigningUpWaits() {
        repo.setPendingInvite(aliInvites())
        start()
        compose.waitForIdle()
        compose.onNodeWithText("Create your account").performScrollTo().assertIsDisplayed()
        signedIn()
        compose.waitForIdle()
        compose.onNodeWithText("Ali wants to share udhaar with you").assertIsDisplayed()
    }

    @Test
    fun typingTheCodeAndGettingAnAlert() {
        val code = aliInvites()
        signedIn()
        start()
        compose.waitForIdle()
        compose.onNodeWithText("Udhaar").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Join").performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("inviteCode").performTextInput("nonsense")
        compose.onNodeWithText("Continue").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("That code doesn't look right. It has 10 letters and numbers.").assertIsDisplayed()

        runBlocking { repo.acceptInvite((repo.findInvite(code) as Repository.JoinResult.Found).invite) }
        ali.pushEntry(khataId, entry("2", 250))
        compose.onNodeWithContentDescription("Back").performClick()
        compose.waitForIdle()
        compose.onNodeWithContentDescription("Alerts, 2 new").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Ali gave you Rs 250").assertIsDisplayed()
        compose.onNodeWithContentDescription("Back").performClick()
        compose.waitForIdle()
        compose.onNodeWithContentDescription("Alerts").assertIsDisplayed()
        assertEquals(0, repo.alerts.value.count { !it.seen })
    }
}
