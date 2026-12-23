package com.jebkhata.app.data

import com.jebkhata.app.domain.AppData
import com.jebkhata.app.domain.Invite
import com.jebkhata.app.domain.Khata
import com.jebkhata.app.domain.SharedEntry
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

/** The signed-in person. */
data class CloudUser(val uid: String, val email: String, val name: String)

/**
 * Accounts and the online copy of the data. [CloudSync] is the real one (Firebase).
 * Tests use a fake, so the rules in [Repository] can be checked without a phone or internet.
 *
 * This only talks to the internet. Which account the phone's data belongs to is decided
 * by [Repository], never here.
 */
interface Cloud {
    /** The signed-in account, or null. */
    val user: StateFlow<CloudUser?>
    /** True while some changes have not reached the internet yet. */
    val waiting: StateFlow<Boolean>
    /** When a change last reached the internet, in milliseconds. */
    val lastSaved: StateFlow<Long?>
    /** A plain message when saving online keeps failing for a reason other than no internet. */
    val problem: StateFlow<String?>

    suspend fun signIn(email: String, password: String)
    suspend fun createAccount(email: String, password: String)
    suspend fun sendPasswordReset(email: String)
    suspend fun signInWithGoogle(idToken: String)

    /** Everything saved in the signed-in account, or null when it has nothing yet. Needs internet. */
    suspend fun download(): Pair<AppData, String>?
    /** Makes the online copy exactly match [data]. */
    suspend fun uploadAll(data: AppData, userName: String)
    /** Copies the difference between [old] and [new] online, in the background. */
    fun push(old: AppData, new: AppData)
    fun pushName(userName: String)

    /** Waits until every change has reached the internet. False when that didn't happen within [timeoutMs]. */
    suspend fun flush(timeoutMs: Long): Boolean
    /** Signs out and forgets anything cached from the account. */
    suspend fun signOut()
    /** Deletes the online data, then the account. [leaveKhatas] runs just before the account goes. */
    suspend fun deleteAccount(leaveKhatas: () -> Unit): DeleteResult

    // ---------- Live udhaar ----------

    /** Starts a shared khata holding [entries], with only me in it. Needs internet. Returns its id. */
    suspend fun createKhata(myName: String, entries: List<SharedEntry>): String
    /** A new code that lets one person join the khata. Needs internet. */
    suspend fun createInvite(khataId: String, myName: String): Invite
    /** The invite behind a code, or null when there is none. Needs internet. */
    suspend fun readInvite(code: String): Invite?
    /** Joins the khata of [invite]. Needs internet. Throws [LiveProblem] when the code was already used. */
    suspend fun joinKhata(invite: Invite, myName: String)
    /** The khata now, and again after every change, for as long as someone listens. */
    fun khata(id: String): Flow<KhataView>
    /** These save in the background. Without internet they wait and are sent later. */
    fun pushEntry(khataId: String, entry: SharedEntry)
    fun pushDisputed(khataId: String, entryId: String, disputed: Boolean)
    /** Stops sharing for both people. */
    fun closeKhata(id: String)
    /** Removes a khata that nobody joined. */
    fun removeKhata(id: String, entryIds: List<String>)
}

/** [complete] is true when this is everything the server has, not just what this phone remembers. */
data class KhataView(val khata: Khata, val entries: List<SharedEntry>, val complete: Boolean)

/** Something went wrong with live udhaar. The message is ready to show. */
class LiveProblem(message: String) : Exception(message)

sealed interface DeleteResult {
    data object Deleted : DeleteResult
    /** Firebase only deletes an account soon after signing in. Nothing was deleted. */
    data object SignInAgainFirst : DeleteResult
    data class Failed(val message: String) : DeleteResult
}

/** What to do with the phone's data when someone signs in. */
enum class LinkStep {
    /** The phone's data already belongs to this account. Nothing to do. */
    ALREADY_LINKED,
    /** The phone has nothing of its own: bring the account's data down. */
    DOWNLOAD,
    /** The phone holds another account's data: clear it, then bring this account's data down. */
    WIPE_AND_DOWNLOAD,
    /** The phone holds another account's data and this account is new: clear it and start fresh. */
    WIPE_AND_START,
    /** This account is new and the phone's data belongs to no account yet: it becomes this account's. */
    UPLOAD_LOCAL,
    /** Both the phone (data from before accounts existed) and the account have entries: ask which to keep. */
    ASK,
}

object LinkPlan {
    /** Owner value for data that belonged to an account the old version signed out of without clearing. */
    const val PREVIOUS_ACCOUNT = "previous-account"

    /**
     * [owner] is the account the phone's data belongs to (null: none yet), [uid] the account signing in.
     * Another account's data is never kept or uploaded: that was the leak this rule prevents.
     */
    fun decide(owner: String?, uid: String, localHasEntries: Boolean, onlineExists: Boolean): LinkStep = when {
        owner == uid -> LinkStep.ALREADY_LINKED
        owner != null -> if (onlineExists) LinkStep.WIPE_AND_DOWNLOAD else LinkStep.WIPE_AND_START
        onlineExists && localHasEntries -> LinkStep.ASK
        onlineExists -> LinkStep.DOWNLOAD
        else -> LinkStep.UPLOAD_LOCAL
    }
}
