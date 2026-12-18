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
 * The real [Cloud]: Firebase Authentication for accounts and Firestore for the online copy.
 *
 * Firestore keeps changes made without internet and sends them when the phone is back online,
 * even after the app is closed.
 */
class CloudSync(private val prefs: Prefs) : Cloud {
    private val auth = FirebaseAuth.getInstance()
    /** Replaced after sign-out, when the old account's cache is cleared. */
    private var db = FirebaseFirestore.getInstance()

    private val _user = MutableStateFlow(auth.currentUser?.toUser())
    override val user: StateFlow<CloudUser?> = _user.asStateFlow()

    private val pending = AtomicInteger(0)
    private val _waiting = MutableStateFlow(false)
    override val waiting: StateFlow<Boolean> = _waiting.asStateFlow()

    private val _lastSaved = MutableStateFlow(prefs.cloudLastSaved.takeIf { it > 0 })
    override val lastSaved: StateFlow<Long?> = _lastSaved.asStateFlow()

    private val _problem = MutableStateFlow<String?>(null)
    override val problem: StateFlow<String?> = _problem.asStateFlow()

    init {
        auth.addAuthStateListener { _user.value = it.currentUser?.toUser() }
    }

    private fun FirebaseUser.toUser() = CloudUser(uid, email.orEmpty(), displayName.orEmpty())

    private fun requireUid(): String = auth.currentUser?.uid ?: throw IllegalStateException("Not signed in")

    private fun root(uid: String): DocumentReference = db.collection("users").document(uid)

    // ---------- Signing in ----------

    override suspend fun signIn(email: String, password: String) {
        auth.signInWithEmailAndPassword(email.trim(), password).await()
    }

    override suspend fun createAccount(email: String, password: String) {
        auth.createUserWithEmailAndPassword(email.trim(), password).await()
    }

    override suspend fun sendPasswordReset(email: String) {
        auth.sendPasswordResetEmail(email.trim()).await()
    }

    override suspend fun signInWithGoogle(idToken: String) {
        auth.signInWithCredential(GoogleAuthProvider.getCredential(idToken, null)).await()
    }

    // ---------- The online copy ----------

    override suspend fun download(): Pair<AppData, String>? {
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

    override suspend fun uploadAll(data: AppData, userName: String) {
        val uid = requireUid()
        val wanted = CloudCodec.docs(data)
        val online = onlineKeys(uid)
        val tasks = commit(uid, CloudCodec.Changes(wanted, online - wanted.keys), profile(userName))
        // Usually done in seconds. If the internet drops halfway, Firestore keeps the rest and sends it later.
        withTimeoutOrNull(30_000) { Tasks.whenAll(tasks).await() }
    }

    override fun push(old: AppData, new: AppData) {
        val uid = auth.currentUser?.uid ?: return
        val changes = CloudCodec.diff(old, new)
        if (changes.isEmpty) return
        commit(uid, changes, null)
    }

    override fun pushName(userName: String) {
        val uid = auth.currentUser?.uid ?: return
        commit(uid, CloudCodec.Changes(emptyMap(), emptySet()), profile(userName))
    }

    override suspend fun flush(timeoutMs: Long): Boolean =
        withTimeoutOrNull(timeoutMs) { db.waitForPendingWrites().await(); true } ?: false

    override suspend fun signOut() {
        auth.signOut()
        // Right away, not when Firebase gets round to telling us, so the screens switch at once.
        _user.value = null
        // Forget everything cached from that account, so nothing of it stays on the phone.
        try {
            db.terminate().await()
            FirebaseFirestore.getInstance().clearPersistence().await()
        } catch (e: Exception) {
            Log.w("JebKhata", "Couldn't clear the online cache", e)
        }
        db = FirebaseFirestore.getInstance()
        pending.set(0)
        _waiting.value = false
        _lastSaved.value = null
        _problem.value = null
    }

    override suspend fun deleteAccount(): DeleteResult {
        val user = auth.currentUser ?: return DeleteResult.Deleted
        // Firebase refuses to delete an account that signed in a while ago. Check first, before
        // any data is touched, so we never end up with the data gone but the account still there.
        val signedInAt = user.metadata?.lastSignInTimestamp ?: 0L
        if (System.currentTimeMillis() - signedInAt > 4 * 60_000L) return DeleteResult.SignInAgainFirst

        val uid = user.uid
        return try {
            val tasks = commit(uid, CloudCodec.Changes(emptyMap(), onlineKeys(uid)), null, deleteProfile = true)
            withTimeoutOrNull(60_000) { Tasks.whenAll(tasks).await(); true }
                ?: return DeleteResult.Failed("No internet. Your account was not deleted. Please try again when you're online.")
            user.delete().await()
            signOut()
            DeleteResult.Deleted
        } catch (e: FirebaseAuthRecentLoginRequiredException) {
            DeleteResult.SignInAgainFirst
        } catch (e: Exception) {
            Log.e("JebKhata", "Delete failed", e)
            DeleteResult.Failed(friendlyMessage(e))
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
            is FirebaseAuthInvalidUserException -> "No account found with this email. Tap \"Sign up\" to create one."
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
