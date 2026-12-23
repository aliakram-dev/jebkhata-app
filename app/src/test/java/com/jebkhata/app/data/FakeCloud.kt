package com.jebkhata.app.data

import com.jebkhata.app.domain.AppData
import com.jebkhata.app.domain.Invite
import com.jebkhata.app.domain.Khata
import com.jebkhata.app.domain.Live
import com.jebkhata.app.domain.SharedEntry
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.flow.update

/**
 * A stand-in for Firebase in tests: accounts and their online data live in memory.
 * [online] shows exactly what each account would hold online, so tests can check for leaks.
 */
class FakeCloud(val server: FakeServer = FakeServer()) : Cloud {
    /** email -> (uid, password) */
    val accounts = mutableMapOf<String, Pair<String, String>>()
    /** uid -> (data, user name) as saved online */
    val online = mutableMapOf<String, Pair<AppData, String>>()

    override val user = MutableStateFlow<CloudUser?>(null)
    override val waiting = MutableStateFlow(false)
    override val lastSaved = MutableStateFlow<Long?>(null)
    override val problem = MutableStateFlow<String?>(null)

    /** When true, some changes "haven't reached the internet", so flush fails. */
    var unsaved = false
    /** When true, downloads fail like they do without internet. */
    var offline = false
    var pushes = 0

    fun uidOf(email: String) = "uid-$email"
    private fun uid() = user.value?.uid ?: error("Not signed in")

    override suspend fun signIn(email: String, password: String) {
        val acc = accounts[email] ?: throw IllegalArgumentException("No account")
        if (acc.second != password) throw IllegalArgumentException("Wrong password")
        user.value = CloudUser(acc.first, email, "")
    }

    override suspend fun createAccount(email: String, password: String) {
        if (email in accounts) throw IllegalArgumentException("Exists")
        accounts[email] = uidOf(email) to password
        user.value = CloudUser(uidOf(email), email, "")
    }

    override suspend fun sendPasswordReset(email: String) {}

    /** In tests the "ID token" is just the email. Google signs in, or creates the account if new. */
    override suspend fun signInWithGoogle(idToken: String) {
        accounts.getOrPut(idToken) { uidOf(idToken) to "" }
        user.value = CloudUser(uidOf(idToken), idToken, "Google Name")
    }

    override suspend fun download(): Pair<AppData, String>? {
        if (offline) throw IllegalStateException("No internet")
        return online[uid()]
    }

    override suspend fun uploadAll(data: AppData, userName: String) {
        online[uid()] = data to userName
    }

    override fun push(old: AppData, new: AppData) {
        pushes++
        val uid = user.value?.uid ?: return
        online[uid] = new to (online[uid]?.second ?: "")
    }

    override fun pushName(userName: String) {
        val uid = user.value?.uid ?: return
        online[uid] = (online[uid]?.first ?: AppData()) to userName
    }

    override suspend fun flush(timeoutMs: Long): Boolean = !unsaved

    override suspend fun signOut() {
        user.value = null
    }

    override suspend fun deleteAccount(leaveKhatas: () -> Unit): DeleteResult {
        val u = user.value ?: return DeleteResult.Deleted
        leaveKhatas()
        online.remove(u.uid)
        accounts.remove(u.email)
        user.value = null
        return DeleteResult.Deleted
    }

    // ---------- Live udhaar ----------

    private fun needInternet() { if (offline) throw LiveProblem("No internet") }

    override suspend fun createKhata(myName: String, entries: List<SharedEntry>): String {
        needInternet()
        val id = "khata-${server.khatas.value.size + 1}"
        val khata = Khata(id, listOf(uid()), mapOf(uid() to myName), uid(), closed = false)
        server.khatas.update { it + (id to FakeKhata(khata, entries.associateBy { e -> e.id })) }
        return id
    }

    override suspend fun createInvite(khataId: String, myName: String): Invite {
        needInternet()
        val invite = Invite(Live.newCode(), khataId, uid(), myName, server.now() + Live.INVITE_DAYS * 86_400_000)
        server.invites[invite.code] = invite
        return invite
    }

    override suspend fun readInvite(code: String): Invite? {
        needInternet()
        return server.invites[code]
    }

    override suspend fun joinKhata(invite: Invite, myName: String) {
        needInternet()
        val k = server.khatas.value[invite.khataId]
        if (k == null || k.khata.closed || k.khata.members.size != 1) throw LiveProblem("Already used")
        change(invite.khataId) {
            it.copy(khata = it.khata.copy(members = it.khata.members + uid(), names = it.khata.names + (uid() to myName)))
        }
    }

    override fun khata(id: String): Flow<KhataView> =
        server.khatas.mapNotNull { it[id] }.distinctUntilChanged().mapNotNull { KhataView(it.khata, it.entries.values.toList(), complete = true) }

    /** Follows the main security rule: an entry belongs to whoever added it. */
    override fun pushEntry(khataId: String, entry: SharedEntry) = change(khataId) { k ->
        check(entry.by == uid() && (k.entries[entry.id]?.by ?: uid()) == uid()) { "Not my entry" }
        if (k.khata.closed) k else k.copy(entries = k.entries + (entry.id to entry))
    }

    override fun pushDisputed(khataId: String, entryId: String, disputed: Boolean) = change(khataId) { k ->
        k.copy(entries = k.entries + (entryId to k.entries.getValue(entryId).copy(disputed = disputed)))
    }

    override fun closeKhata(id: String) = change(id) { it.copy(khata = it.khata.copy(closed = true)) }

    override fun removeKhata(id: String, entryIds: List<String>) {
        check(server.khatas.value.getValue(id).entries.keys == entryIds.toSet()) { "Entries would be left behind" }
        server.khatas.update { it - id }
    }

    private fun change(id: String, block: (FakeKhata) -> FakeKhata) {
        server.khatas.update { all -> all[id]?.let { all + (id to block(it)) } ?: all }
    }
}

data class FakeKhata(val khata: Khata, val entries: Map<String, SharedEntry>)

/** The part of the internet that two people share. Give two [FakeCloud]s the same one. */
class FakeServer {
    val khatas = MutableStateFlow<Map<String, FakeKhata>>(emptyMap())
    val invites = mutableMapOf<String, Invite>()
    fun now() = System.currentTimeMillis()
}
