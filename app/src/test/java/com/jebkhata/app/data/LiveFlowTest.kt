package com.jebkhata.app.data

import android.app.Application
import android.content.Context
import android.content.ContextWrapper
import android.content.SharedPreferences
import android.database.DatabaseErrorHandler
import android.database.sqlite.SQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.jebkhata.app.domain.Ledger
import com.jebkhata.app.domain.Person
import com.jebkhata.app.domain.UdhaarEntry
import com.jebkhata.app.domain.UdhaarKind
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.io.File
import java.time.LocalDate

/** Two people with two phones, each with the real database, sharing one fake internet. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [35], application = Application::class)
class LiveFlowTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val server = FakeServer()
    private val today = LocalDate.now()

    /** A phone of its own: separate database and settings files. */
    private class PhoneContext(base: Context, val phone: String) : ContextWrapper(base) {
        override fun getApplicationContext(): Context = this
        override fun getDatabasePath(name: String): File = super.getDatabasePath("$phone-$name")
        override fun openOrCreateDatabase(name: String, mode: Int, factory: SQLiteDatabase.CursorFactory?): SQLiteDatabase =
            super.openOrCreateDatabase("$phone-$name", mode, factory)
        override fun openOrCreateDatabase(name: String, mode: Int, factory: SQLiteDatabase.CursorFactory?, h: DatabaseErrorHandler?): SQLiteDatabase =
            super.openOrCreateDatabase("$phone-$name", mode, factory, h)
        override fun getSharedPreferences(name: String, mode: Int): SharedPreferences = super.getSharedPreferences("$phone-$name", mode)
    }

    private inner class Phone(val name: String) {
        val cloud = FakeCloud(server)
        val repo = Repository(PhoneContext(app, name), cloud, Dispatchers.Unconfined, Dispatchers.Unconfined)
        val notified = mutableListOf<String>()

        suspend fun setUp() = apply {
            cloud.createAccount("$name@test.com", "secret1")
            repo.linkAfterSignIn()
            repo.finishSetup(name, null)
            repo.onAlerts = { list -> notified += list.map { it.text } }
        }

        val person get() = repo.data.value.people.single()
        val entries get() = repo.data.value.udhaar
        val net get() = Ledger.net(entries)
        val alerts get() = repo.alerts.value.map { it.text }.reversed()
        fun add(kind: UdhaarKind, amount: Long, reason: String = "") =
            repo.saveUdhaar(UdhaarEntry(0, person.id, kind, amount, reason, null, today, 0))
    }

    private suspend fun code(phone: Phone): String =
        (phone.repo.invite(phone.person.id) as Repository.InviteResult.Ready).code

    private suspend fun join(phone: Phone, code: String): Repository.JoinResult =
        when (val found = phone.repo.findInvite(code)) {
            is Repository.JoinResult.Found -> phone.repo.acceptInvite(found.invite)
            else -> found
        }

    /** Ali has lent Bilal 1,000 before connecting. */
    private suspend fun connected(): Pair<Phone, Phone> {
        val ali = Phone("Ali").setUp()
        val bilal = Phone("Bilal").setUp()
        ali.repo.savePerson(Person(0, "Bilal", "0300 1234567"))
        ali.add(UdhaarKind.GAVE, 1000, "rent")
        assertTrue(join(bilal, code(ali)) is Repository.JoinResult.Joined)
        return ali to bilal
    }

    @Test
    fun connectingSharesTheHistory() = runBlocking {
        val (ali, bilal) = connected()
        assertTrue(ali.person.khataLive && bilal.person.khataLive)
        assertEquals("Ali", bilal.person.name)
        assertEquals(1000L, ali.net)
        assertEquals(-1000L, bilal.net)
        assertEquals("rent", bilal.entries.single().reason)
        assertFalse(bilal.entries.single().mine)
        assertEquals(listOf("Bilal joined. Your udhaar is now live"), ali.alerts)
        assertEquals(listOf("Ali gave you Rs 1,000 · rent"), bilal.alerts)
    }

    @Test
    fun whateverOneAddsTheOtherSeesAndIsTold() = runBlocking {
        val (ali, bilal) = connected()
        bilal.add(UdhaarKind.GAVE, 400, "part back")
        assertEquals(600L, ali.net)
        assertEquals(-600L, bilal.net)
        assertEquals("Bilal gave you Rs 400 · part back", ali.alerts.last())
        assertEquals("phone notification too", ali.alerts.last(), ali.notified.last())

        ali.add(UdhaarKind.GAVE, 50)
        assertEquals("Ali gave you Rs 50", bilal.alerts.last())
        assertEquals(650L, ali.net)
        assertEquals(-650L, bilal.net)
        assertEquals("nobody is told about their own entries", 2, ali.alerts.size)

        // Both online copies hold the same as the phones.
        assertEquals(3, ali.cloud.online.values.single().first.udhaar.size)
        assertEquals(3, bilal.cloud.online.values.single().first.udhaar.size)
    }

    @Test
    fun editDeleteAndNotCorrect() = runBlocking {
        val (ali, bilal) = connected()
        val mine = ali.entries.single()
        val theirs = bilal.entries.single()

        bilal.repo.setDisputed(theirs.id, true)
        assertTrue(ali.entries.single().disputed)
        assertEquals("Bilal says your Rs 1,000 entry is not correct", ali.alerts.last())

        // Ali fixes the amount, the way the edit screen saves it. The mark goes away.
        ali.repo.saveUdhaar(UdhaarEntry(mine.id, mine.personId, mine.kind, 900, mine.reason, null, today, mine.createdAt))
        assertEquals(-900L, bilal.net)
        assertFalse(bilal.entries.single().disputed)
        assertEquals("Ali changed an entry to Rs 900 · rent", bilal.alerts.last())

        // Bilal can't change or delete Ali's entry.
        bilal.repo.saveUdhaar(bilal.entries.single().copy(amount = 1))
        bilal.repo.deleteUdhaar(theirs.id)
        assertEquals(-900L, bilal.net)
        assertEquals(900L, ali.net)

        ali.repo.deleteUdhaar(mine.id)
        assertTrue(ali.entries.isEmpty() && bilal.entries.isEmpty())
        assertEquals("Ali removed an entry of Rs 900", bilal.alerts.last())
    }

    @Test
    fun stoppingKeepsBothCopiesAndThenNothingIsShared() = runBlocking {
        val (ali, bilal) = connected()
        bilal.repo.stopLive(bilal.person.id)
        listOf(ali, bilal).forEach { p ->
            assertNull(p.person.khataId)
            assertFalse(p.person.khataLive)
            assertTrue(p.entries.single().run { mine && sharedId == null })
        }
        assertEquals("Bilal is no longer connected. You keep your copy of the udhaar", ali.alerts.last())
        ali.add(UdhaarKind.GAVE, 5)
        assertEquals(1, bilal.entries.size)
        // They can connect again.
        assertTrue(ali.repo.invite(ali.person.id) is Repository.InviteResult.Ready)
    }

    @Test
    fun deletingThePersonOrTheAccountLetsTheOtherKeepTheirCopy() = runBlocking {
        val (ali, bilal) = connected()
        assertNull(ali.repo.deleteMyAccount())
        assertTrue(ali.repo.data.value.people.isEmpty())
        assertEquals(-1000L, bilal.net)
        assertNull(bilal.person.khataId)
        bilal.repo.deletePerson(bilal.person.id)
        assertTrue(bilal.repo.data.value.udhaar.isEmpty())
    }

    @Test
    fun linkRules() = runBlocking {
        val ali = Phone("Ali").setUp()
        val bilal = Phone("Bilal").setUp()
        val eve = Phone("Eve").setUp()
        ali.repo.savePerson(Person(0, "Bilal", ""))
        val code = code(ali)
        assertTrue("own link", ali.repo.findInvite(code) is Repository.JoinResult.Failed)
        assertTrue("wrong code", bilal.repo.findInvite("ABCDEFGHJK") is Repository.JoinResult.Failed)

        server.invites[code] = server.invites.getValue(code).copy(expiresAt = 1)
        assertTrue("expired", bilal.repo.findInvite(code) is Repository.JoinResult.Failed)

        // Sending again makes a fresh code for the same khata.
        val again = code(ali)
        assertEquals(1, server.khatas.value.size)
        assertTrue(join(bilal, again) is Repository.JoinResult.Joined)
        assertTrue("already connected", bilal.repo.findInvite(again) is Repository.JoinResult.Failed)
        assertTrue("used", join(eve, again) is Repository.JoinResult.Failed)
        assertTrue(eve.repo.data.value.people.isEmpty())
    }

    @Test
    fun cancellingAnInviteRemovesItCompletely() = runBlocking {
        val ali = Phone("Ali").setUp()
        val bilal = Phone("Bilal").setUp()
        ali.repo.savePerson(Person(0, "Bilal", ""))
        ali.add(UdhaarKind.GAVE, 10)
        val code = code(ali)
        ali.repo.stopLive(ali.person.id)
        assertTrue(server.khatas.value.isEmpty())
        assertNull(ali.person.khataId)
        assertEquals(10L, ali.net)
        assertTrue(join(bilal, code) is Repository.JoinResult.Failed)
    }

    @Test
    fun withoutInternetNothingIsHalfConnected() = runBlocking {
        val ali = Phone("Ali").setUp()
        ali.repo.savePerson(Person(0, "Bilal", ""))
        ali.cloud.offline = true
        assertTrue(ali.repo.invite(ali.person.id) is Repository.InviteResult.Failed)
        assertNull(ali.person.khataId)
    }

    @Test
    fun writeOffAndOtherFriendsStayPrivate() = runBlocking {
        val (ali, bilal) = connected()
        ali.repo.savePerson(Person(0, "Sara", ""))
        val sara = ali.repo.data.value.people.first { it.name == "Sara" }
        ali.repo.saveUdhaar(UdhaarEntry(0, sara.id, UdhaarKind.GAVE, 77, "secret", null, today, 0))
        ali.repo.writeOff(ali.repo.data.value.people.first { it.name == "Bilal" }, today)
        assertEquals(listOf(1000L), server.khatas.value.values.single().entries.values.map { it.amount })
        assertEquals(-1000L, bilal.net)
    }

    @Test
    fun signingOutStopsListeningAndSigningBackInCatchesUp() = runBlocking {
        val (ali, bilal) = connected()
        bilal.repo.signOut()
        assertTrue(bilal.repo.alerts.value.isEmpty())
        ali.add(UdhaarKind.GAVE, 25)
        assertTrue(bilal.repo.data.value.udhaar.isEmpty())
        bilal.cloud.signIn("Bilal@test.com", "secret1")
        bilal.repo.linkAfterSignIn()
        assertEquals(-1025L, bilal.net)
        assertEquals("Ali gave you Rs 25", bilal.alerts.last())
    }

    @Test
    fun editingTheNameOnAnOldScreenKeepsTheConnection() = runBlocking {
        val ali = Phone("Ali").setUp()
        val bilal = Phone("Bilal").setUp()
        ali.repo.savePerson(Person(0, "Bilal", ""))
        val oldCopy = ali.person
        join(bilal, code(ali))
        ali.repo.savePerson(oldCopy.copy(name = "Bilal Bhai"))
        assertEquals("Bilal Bhai", ali.person.name)
        assertTrue(ali.person.khataLive)
    }

    @Test
    fun restoringAnOldBackupStopsSharingInsteadOfMixing() = runBlocking {
        val ali = Phone("Ali").setUp()
        val bilal = Phone("Bilal").setUp()
        ali.repo.savePerson(Person(0, "Bilal", ""))
        ali.add(UdhaarKind.GAVE, 10)
        val before = ali.repo.exportJson()
        join(bilal, code(ali))
        val during = ali.repo.exportJson()

        ali.repo.importJson(during) { assertNull(it) }
        assertTrue("a backup made while connected keeps the connection", ali.person.khataLive)
        assertEquals(10L, ali.net)

        ali.repo.importJson(before) { assertNull(it) }
        assertNull(ali.person.khataId)
        assertNull(bilal.person.khataId)
        assertEquals(-10L, bilal.net)

        ali.repo.importJson(during) { assertNull(it) }
        assertNull("that connection is over", ali.person.khataId)
        assertTrue(ali.entries.single().mine && ali.entries.single().sharedId == null)
    }

    @Test
    fun updatingTheAppKeepsOldData() {
        // A database exactly as beta.4 made it.
        val phone = PhoneContext(app, "old")
        phone.getDatabasePath("jebkhata.db").parentFile!!.mkdirs()
        phone.openOrCreateDatabase("jebkhata.db", 0, null).use { db ->
            db.execSQL("CREATE TABLE category (id INTEGER PRIMARY KEY AUTOINCREMENT, name TEXT NOT NULL, type TEXT NOT NULL, icon TEXT NOT NULL, color TEXT NOT NULL, budget INTEGER, is_system INTEGER NOT NULL DEFAULT 0, sort_order INTEGER NOT NULL DEFAULT 0)")
            db.execSQL("CREATE TABLE account (id INTEGER PRIMARY KEY AUTOINCREMENT, name TEXT NOT NULL)")
            db.execSQL("CREATE TABLE person (id INTEGER PRIMARY KEY AUTOINCREMENT, name TEXT NOT NULL, phone TEXT NOT NULL DEFAULT '', due_date INTEGER, created_at INTEGER NOT NULL)")
            db.execSQL("CREATE TABLE udhaar (id INTEGER PRIMARY KEY AUTOINCREMENT, person_id INTEGER NOT NULL REFERENCES person(id) ON DELETE CASCADE, kind TEXT NOT NULL, amount INTEGER NOT NULL, reason TEXT NOT NULL DEFAULT '', account_id INTEGER, date INTEGER NOT NULL, created_at INTEGER NOT NULL)")
            db.execSQL("CREATE TABLE txn (id INTEGER PRIMARY KEY AUTOINCREMENT, type TEXT NOT NULL, amount INTEGER NOT NULL, category_id INTEGER NOT NULL REFERENCES category(id), account_id INTEGER, note TEXT NOT NULL DEFAULT '', date INTEGER NOT NULL, created_at INTEGER NOT NULL, linked_udhaar_id INTEGER REFERENCES udhaar(id) ON DELETE CASCADE)")
            db.execSQL("INSERT INTO person (name, created_at) VALUES ('Ahmed', 5)")
            db.execSQL("INSERT INTO udhaar (person_id, kind, amount, date, created_at) VALUES (1, 'GAVE', 2000, 20000, 6)")
            db.version = 1
        }
        val db = Db(phone)
        val data = db.loadAll()
        assertEquals(Person(1, "Ahmed", "", null, 5), data.people.single())
        assertTrue(data.udhaar.single().run { amount == 2000L && mine && sharedId == null && !disputed })
        assertTrue(db.loadAlerts().isEmpty())
        db.close()
    }

    @Test
    fun newRowsNeverReuseAnIdAndStayInOrder() {
        val db = Db(PhoneContext(app, "ids"))
        val ids = (1..500).map { db.savePerson(Person(0, "P$it", "")) }
        assertEquals(ids.sorted().distinct(), ids)
        db.close()
    }

    @Test
    fun twoPhonesOnOneAccountDontCountASharedEntryTwice() {
        val e = UdhaarEntry(10, 1, UdhaarKind.GOT, 100, "", null, today, 1, "s1", mine = false)
        val data = com.jebkhata.app.domain.AppData(people = listOf(Person(1, "Ali", "")), udhaar = listOf(e, e.copy(id = 11), e.copy(id = 12, sharedId = null)))
        val docs = CloudCodec.docs(data).entries.groupBy({ it.key.first }, { it.key.second to it.value }).mapValues { it.value.toMap() }
        assertEquals(listOf(10L, 12L), CloudCodec.fromDocs(docs).udhaar.map { it.id })
    }
}
