package com.jebkhata.app.data

import android.util.Log
import com.google.android.gms.tasks.Task
import com.google.android.gms.tasks.Tasks
import com.google.firebase.FirebaseNetworkException
import com.google.firebase.FirebaseTooManyRequestsException
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthInvalidCredentialsException
import com.google.firebase.auth.FirebaseAuthInvalidUserException
import com.google.firebase.auth.FirebaseAuthRecentLoginRequiredException
import com.google.firebase.auth.FirebaseAuthUserCollisionException
import com.google.firebase.auth.FirebaseAuthWeakPasswordException
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.SetOptions
import com.google.firebase.firestore.Source
import com.google.firebase.firestore.WriteBatch
import com.jebkhata.app.domain.AppData
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.atomic.AtomicInteger

/**
 * The user's account (Firebase Authentication) and the online copy of their data (Firestore).
 *
 * The phone's own database stays the main copy, so the app works fully offline.
 * Once this phone is "linked" to an account, every change is copied online in the background.
 * Firestore keeps changes made without internet and sends them when the phone is back online,
 * even after the app is closed.
 */
class CloudSync(private val prefs: Prefs) {
    private val auth = FirebaseAuth.getInstance()
    private val db = FirebaseFirestore.getInstance()

    data class User(val uid: String, val email: String, val name: String)

    private val _user = MutableStateFlow(auth.currentUser?.toUser())
    /** The signed-in account, or null. */
    val user: StateFlow<User?> = _user.asStateFlow()

    private val _linked = MutableStateFlow(isLinkedNow())
    /** True when this phone's data is tied to the signed-in account, so changes are copied online. */
    val linked: StateFlow<Boolean> = _linked.asStateFlow()

    private val pending = AtomicInteger(0)
    private val _waiting = MutableStateFlow(false)
    /** True while some changes have not reached the internet yet. */
    val waiting: StateFlow<Boolean> = _waiting.asStateFlow()

    private val _lastSaved = MutableStateFlow(prefs.cloudLastSaved.takeIf { it > 0 })
    /** When a change last reached the internet, in milliseconds. */
    val lastSaved: StateFlow<Long?> = _lastSaved.asStateFlow()

    private val _problem = MutableStateFlow<String?>(null)
    /** A plain message when saving online keeps failing for a reason other than no internet. */
    val problem: StateFlow<String?> = _problem.asStateFlow()

    init {
        auth.addAuthStateListener {
            _user.value = it.currentUser?.toUser()
            _linked.value = isLinkedNow()
        }
    }

    private fun isLinkedNow(): Boolean {
        val uid = auth.currentUser?.uid ?: return false
        return uid == prefs.cloudUid
    }

    private fun FirebaseUser.toUser() = User(uid, email.orEmpty(), displayName.orEmpty())

    private fun requireUid(): String = auth.currentUser?.uid ?: throw IllegalStateException("Not signed in")

    private fun root(uid: String): DocumentReference = db.collection("users").document(uid)

    // ---------- Signing in and out ----------

    suspend fun signIn(email: String, password: String) {
        auth.signInWithEmailAndPassword(email.trim(), password).await()
    }

    suspend fun createAccount(email: String, password: String) {
        auth.createUserWithEmailAndPassword(email.trim(), password).await()
    }

    suspend fun sendPasswordReset(email: String) {
        auth.sendPasswordResetEmail(email.trim()).await()
    }

    /** Signs in with the ID token that Sign in with Google returned. */
    suspend fun signInWithGoogle(idToken: String) {
        auth.signInWithCredential(GoogleAuthProvider.getCredential(idToken, null)).await()
    }

    /** Ties this phone's data to the signed-in account. From now on changes are copied online. */
    fun markLinked() {
        prefs.cloudUid = requireUid()
        _linked.value = true
        _problem.value = null
    }

    /** Signs out. The data stays on this phone, but changes are no longer copied online. */
    fun signOut() {
        prefs.cloudUid = null
        auth.signOut()
        _linked.value = false
        _problem.value = null
    }

    // ---------- Reading and writing the online copy ----------

    /** Downloads everything. Returns null when this account has no data online yet. Needs internet. */
    suspend fun download(): Pair<AppData, String>? {
        val uid = requireUid()
        val profile = root(uid).get(Source.SERVER).await()
        if (!profile.exists()) return null
        val collections = CloudCodec.COLLECTIONS.associateWith { name ->
            root(uid).collection(name).get(Source.SERVER).await().documents
                .mapNotNull { d -> d.id.toLongOrNull()?.let { id -> id to d.data.orEmpty() } }
                .toMap()
        }
        return CloudCodec.fromDocs(collections) to (profile.getString("userName") ?: "")
    }

    /** Makes the online copy exactly match [data]: writes every row and removes rows that aren't on this phone. */
    suspend fun uploadAll(data: AppData, userName: String) {
        val uid = requireUid()
        val wanted = CloudCodec.docs(data)
        val online = onlineKeys(uid)
        val tasks = commit(uid, CloudCodec.Changes(wanted, online - wanted.keys), profile(userName))
        // Usually done in seconds. If the internet drops halfway, Firestore keeps the rest and sends it later.
        withTimeoutOrNull(30_000) { Tasks.whenAll(tasks).await() }
    }

    /** Copies the difference between [old] and [new] online. Does nothing when not linked. */
    fun push(old: AppData, new: AppData) {
        if (!isLinkedNow()) return
        val changes = CloudCodec.diff(old, new)
        if (changes.isEmpty) return
        commit(requireUid(), changes, null)
    }

    /** Copies the user's name online. Does nothing when not linked. */
    fun pushName(userName: String) {
        if (!isLinkedNow()) return
        commit(requireUid(), CloudCodec.Changes(emptyMap(), emptySet()), profile(userName))
    }

    /**
     * Deletes all online data, then the account itself, and signs out. The data on this phone stays.
     * Returns a message when the account could not be deleted, or null when everything went.
     */
    suspend fun deleteAccount(): String? {
        val user = auth.currentUser ?: return null
        val uid = user.uid
        val tasks = commit(uid, CloudCodec.Changes(emptyMap(), onlineKeys(uid)), null, deleteProfile = true)
        // The online data must really be gone before the account is, or it could never be deleted.
        withTimeoutOrNull(60_000) { Tasks.whenAll(tasks).await(); true }
            ?: return "No internet. Your account was not deleted. Please try again when you're online."
        return try {
            user.delete().await()
            prefs.cloudUid = null
            _linked.value = false
            null
        } catch (e: FirebaseAuthRecentLoginRequiredException) {
            signOut()
            "Your online data is deleted. To delete the account too, sign in again and tap Delete account."
        }
    }

    private suspend fun onlineKeys(uid: String): Set<Pair<String, Long>> =
        CloudCodec.COLLECTIONS.flatMap { name ->
            root(uid).collection(name).get(Source.SERVER).await().documents
                .mapNotNull { d -> d.id.toLongOrNull()?.let { name to it } }
        }.toSet()

    private fun profile(userName: String): Doc =
        mapOf("userName" to userName, "format" to CloudCodec.FORMAT.toLong(), "updatedAt" to FieldValue.serverTimestamp())

    /** Writes [changes] in batches (Firestore allows 500 writes per batch) and tracks when they reach the internet. */
    private fun commit(uid: String, changes: CloudCodec.Changes, profile: Doc?, deleteProfile: Boolean = false): List<Task<Void>> {
        val root = root(uid)
        val ops = mutableListOf<(WriteBatch) -> Unit>()
        changes.sets.forEach { (key, doc) ->
            ops.add { b -> b.set(root.collection(key.first).document(key.second.toString()), doc) }
        }
        changes.deletes.forEach { key ->
            ops.add { b -> b.delete(root.collection(key.first).document(key.second.toString())) }
        }
        if (deleteProfile) {
            ops.add { b -> b.delete(root) }
        } else {
            val fields = profile ?: mapOf("updatedAt" to FieldValue.serverTimestamp())
            ops.add { b -> b.set(root, fields, SetOptions.merge()) }
        }
        return ops.chunked(450).map { chunk ->
            val batch = db.batch()
            chunk.forEach { it(batch) }
            batch.commit().also(::track)
        }
    }

    private fun track(task: Task<Void>) {
        pending.incrementAndGet()
        _waiting.value = true
        task.addOnCompleteListener { t ->
            if (t.isSuccessful) {
                val now = System.currentTimeMillis()
                prefs.cloudLastSaved = now
                _lastSaved.value = now
                _problem.value = null
            } else {
                Log.e("JebKhata", "Online save failed", t.exception)
                _problem.value = t.exception?.let(::friendlyMessage)
            }
            _waiting.value = pending.decrementAndGet() > 0
        }
    }

    companion object {
        /** Turns a Firebase error into a plain sentence for the screen. */
        fun friendlyMessage(e: Throwable): String = when (e) {
            is FirebaseAuthRecentLoginRequiredException -> "For safety, sign out and sign in again, then try once more."
            is FirebaseAuthWeakPasswordException -> "Use a password with at least 6 characters."
            is FirebaseAuthUserCollisionException -> "An account with this email already exists. Sign in instead."
            is FirebaseAuthInvalidUserException -> "No account found with this email. Tap \"Create an account\"."
            is FirebaseAuthInvalidCredentialsException ->
                if (e.errorCode == "ERROR_INVALID_EMAIL") "That email address doesn't look right." else "Wrong email or password."
            is FirebaseTooManyRequestsException -> "Too many tries. Please wait a few minutes and try again."
            is FirebaseNetworkException -> "No internet. Check your connection and try again."
            is FirebaseFirestoreException -> when (e.code) {
                FirebaseFirestoreException.Code.UNAVAILABLE -> "No internet. Check your connection and try again."
                FirebaseFirestoreException.Code.PERMISSION_DENIED -> "The online database refused this. Check the Firestore rules in Firebase."
                else -> "Couldn't reach your online data. Please try again."
            }
            is CloudCodec.BadCloudData -> e.message ?: "Your online data couldn't be read."
            else -> "Something went wrong. Please try again."
        }
    }
}
