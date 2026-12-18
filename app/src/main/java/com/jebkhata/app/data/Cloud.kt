package com.jebkhata.app.data

import com.jebkhata.app.domain.AppData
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
    /** Deletes the online data, then the account. */
    suspend fun deleteAccount(): DeleteResult
}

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
