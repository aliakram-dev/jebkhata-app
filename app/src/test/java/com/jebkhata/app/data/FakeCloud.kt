package com.jebkhata.app.data

import com.jebkhata.app.domain.AppData
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * A stand-in for Firebase in tests: accounts and their online data live in memory.
 * [online] shows exactly what each account would hold online, so tests can check for leaks.
 */
class FakeCloud : Cloud {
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

    override suspend fun deleteAccount(): DeleteResult {
        val u = user.value ?: return DeleteResult.Deleted
        online.remove(u.uid)
        accounts.remove(u.email)
        user.value = null
        return DeleteResult.Deleted
    }
}
