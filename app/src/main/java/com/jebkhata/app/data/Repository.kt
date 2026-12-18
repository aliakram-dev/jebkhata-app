package com.jebkhata.app.data

import android.content.Context
import com.jebkhata.app.BuildConfig
import com.jebkhata.app.domain.Account
import com.jebkhata.app.domain.AppData
import com.jebkhata.app.domain.Category
import com.jebkhata.app.domain.LOST_UDHAAR_CATEGORY
import com.jebkhata.app.domain.Ledger
import com.jebkhata.app.domain.Person
import com.jebkhata.app.domain.Txn
import com.jebkhata.app.domain.TxnType
import com.jebkhata.app.domain.UdhaarEntry
import com.jebkhata.app.domain.UdhaarKind
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.time.LocalDate

/**
 * The one place screens read and write data. Every write runs off the main thread,
 * then reloads everything into [data], and the screens redraw by themselves.
 *
 * With accounts on, the data on this phone always belongs to exactly one account ([owner]).
 * Changes are copied online only to that account, and signing out clears the phone.
 */
class Repository(
    context: Context,
    /** The account and online copy, or null when this build has no Firebase settings. */
    val cloud: Cloud? = if (BuildConfig.FIREBASE_ENABLED) CloudSync(Prefs(context.applicationContext)) else null,
    private val io: CoroutineDispatcher = Dispatchers.IO,
    private val main: CoroutineDispatcher = Dispatchers.Main,
) {
    private val appContext = context.applicationContext
    private val db = Db(context.applicationContext)
    val prefs = Prefs(context.applicationContext)

    private val scope = CoroutineScope(SupervisorJob() + io)
    private val lock = Mutex()
    /** One account step at a time (linking, sign-out, delete). */
    private val accountLock = Mutex()

    /**
     * Account steps always run to the end, even if the screen that started them closes
     * (signing out changes the screen at once). Stopping halfway could leave data on the phone.
     */
    private suspend fun <T> accountStep(block: suspend () -> T): T =
        withContext(io + NonCancellable) { accountLock.withLock { block() } }

    private val _setupDone = MutableStateFlow(prefs.setupDone)
    /** True once the user has a name (the profile step is done). */
    val setupDone: StateFlow<Boolean> = _setupDone.asStateFlow()

    private val _owner = MutableStateFlow(startingOwner())
    /** The account the phone's data belongs to, or null when it belongs to none yet. */
    val owner: StateFlow<String?> = _owner.asStateFlow()

    /**
     * The old beta signed out without clearing the phone. Data like that belonged to an account
     * (it was saved online at some point) but nobody owns it now: treat it as another account's,
     * so it is cleared instead of being copied into whoever signs in next.
     */
    private fun startingOwner(): String? =
        prefs.cloudUid ?: if (cloud != null && prefs.cloudLastSaved > 0L) LinkPlan.PREVIOUS_ACCOUNT else null

    /** True when someone is signed in and the phone's data is theirs. */
    fun isLinked(): Boolean {
        val uid = cloud?.user?.value?.uid ?: return false
        return uid == _owner.value
    }

    private val _data = MutableStateFlow(AppData())
    val data: StateFlow<AppData> = _data.asStateFlow()

    private val _loaded = MutableStateFlow(false)
    val loaded: StateFlow<Boolean> = _loaded.asStateFlow()

    /** A plain message when a save fails, shown once by the screens, then cleared. */
    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error.asStateFlow()
    fun clearError() { _error.value = null }

    init {
        write { }
    }

    /**
     * Runs a database change in the background, then refreshes the screens.
     * When the phone is linked to an account, the change is also copied online.
     */
    private fun write(after: (() -> Unit)? = null, block: Db.() -> Unit) {
        scope.launch {
            val ok = lock.withLock {
                val ok = try {
                    db.block()
                    true
                } catch (e: Exception) {
                    android.util.Log.e("JebKhata", "Save failed", e)
                    _error.value = "Couldn't save that. Please try again."
                    false
                }
                try {
                    val before = _data.value
                    val wasLoaded = _loaded.value
                    _data.value = db.loadAll()
                    if (ok && wasLoaded && isLinked()) cloud?.push(before, _data.value)
                } catch (e: Exception) {
                    android.util.Log.e("JebKhata", "Load failed", e)
                    _error.value = "Couldn't read your data."
                }
                _loaded.value = true
                ok
            }
            if (ok) after?.let { withContext(main) { it() } }
        }
    }

    private fun now() = System.currentTimeMillis()

    // ---------- Income and expenses ----------

    fun saveTxn(t: Txn) = write {
        saveTxn(if (t.id == 0L) t.copy(createdAt = now()) else t)
    }

    /** Deleting a Lost udhaar expense also removes its write off, so the balance stays right. */
    fun deleteTxn(t: Txn) = write {
        if (t.linkedUdhaarId != null) deleteUdhaar(t.linkedUdhaarId) else deleteTxn(t.id)
    }

    // ---------- People and udhaar ----------

    /** Adds or updates a person. [onSaved] gets the person's id on the main thread. */
    fun savePerson(p: Person, onSaved: ((Long) -> Unit)? = null) {
        var id = p.id
        write(after = { onSaved?.invoke(id) }) {
            id = savePerson(if (p.id == 0L) p.copy(createdAt = now()) else p)
        }
    }

    fun deletePerson(id: Long) = write { deletePerson(id) }

    fun setDueDate(person: Person, due: LocalDate?) = write { savePerson(person.copy(dueDate = due)) }

    fun saveUdhaar(e: UdhaarEntry) = write {
        saveUdhaar(if (e.id == 0L) e.copy(createdAt = now()) else e)
    }

    fun deleteUdhaar(id: Long) = write { deleteUdhaar(id) }

    /** Writes off what [person] still owes. Does nothing when they owe nothing. */
    fun writeOff(person: Person, date: LocalDate) {
        val current = _data.value
        val owed = Ledger.net(current.entriesOf(person.id))
        if (owed <= 0) return
        write {
            val lostId = current.categories.firstOrNull { it.isSystem && it.name == LOST_UDHAAR_CATEGORY }?.id
                ?: saveCategory(Category(0, LOST_UDHAAR_CATEGORY, TxnType.EXPENSE, "lost", "brown", isSystem = true, sortOrder = 99))
            writeOff(
                UdhaarEntry(0, person.id, UdhaarKind.WRITE_OFF, owed, "Written off", null, date, now()),
                lostId,
                note = "Udhaar ${person.name} won't return",
            )
        }
    }

    // ---------- Categories and accounts ----------

    fun saveCategory(c: Category, onSaved: ((Long) -> Unit)? = null) {
        var id = c.id
        write(after = { onSaved?.invoke(id) }) {
            val order = if (c.id == 0L) (_data.value.categories.maxOfOrNull { it.sortOrder } ?: 0) + 1 else c.sortOrder
            id = saveCategory(c.copy(sortOrder = order))
        }
    }

    fun setBudget(c: Category, budget: Long?) = write { saveCategory(c.copy(budget = budget?.takeIf { it > 0 })) }

    /** Only categories with no entries can be deleted, so no history is lost. */
    fun canDeleteCategory(id: Long): Boolean = _data.value.txns.none { it.categoryId == id }

    fun deleteCategory(id: Long) {
        if (!canDeleteCategory(id)) return
        write { deleteCategory(id) }
    }

    fun saveAccount(a: Account) = write { saveAccount(a) }
    fun deleteAccount(id: Long) = write { deleteAccount(id) }

    // ---------- Setup and backup ----------

    /** Saves the user's name, here and online. */
    fun setUserName(name: String) {
        prefs.userName = name
        if (isLinked()) cloud?.pushName(prefs.userName)
    }

    /** First launch: saves the name and, if given, the money the user starts with. */
    fun finishSetup(name: String, startingMoney: Long?) {
        setUserName(name)
        if (startingMoney != null && startingMoney > 0) {
            write {
                val all = loadAll()
                val cat = all.categories.firstOrNull { it.type == TxnType.INCOME && it.name == "Pocket money" }
                    ?: all.categories.first { it.type == TxnType.INCOME }
                saveTxn(
                    Txn(0, TxnType.INCOME, startingMoney, cat.id, all.accounts.firstOrNull()?.id,
                        "Starting balance", LocalDate.now(), now())
                )
            }
        }
        prefs.setupDone = true
        _setupDone.value = true
    }

    fun exportJson(): String = Backup.toJson(_data.value, prefs.userName)

    /** Replaces all data with a backup. Calls [onDone] with null on success or an error message. */
    fun importJson(text: String, onDone: (String?) -> Unit) {
        val parsed = try {
            Backup.fromJson(text)
        } catch (e: Backup.BadBackup) {
            onDone(e.message); return
        }
        write(after = { onDone(null) }) {
            replaceAll(parsed.first)
            if (parsed.second.isNotBlank()) prefs.userName = parsed.second
        }
    }

    // ---------- Account and online copy ----------

    sealed interface LinkResult {
        /** The phone's data now belongs to the signed-in account. [restored] is true when it came down from the account. */
        data class Linked(val restored: Boolean) : LinkResult
        /** Both this phone (data from before accounts) and the account have entries. The user must pick. */
        data object NeedsChoice : LinkResult
        data class Failed(val message: String) : LinkResult
    }

    /** True when the user has added anything of their own (the starting categories and accounts don't count). */
    private fun AppData.hasOwnEntries() = txns.isNotEmpty() || udhaar.isNotEmpty() || people.isNotEmpty()

    /** Online data fetched by [linkAfterSignIn], kept while the user picks which copy to keep. */
    private var fetched: Pair<AppData, String>? = null

    /** Runs right after signing in. Makes the phone's data belong to that account; see [LinkPlan]. */
    suspend fun linkAfterSignIn(): LinkResult = accountStep link@{
        val c = cloud ?: return@link LinkResult.Failed("Sign-in isn't set up in this version of the app.")
        val uid = c.user.value?.uid ?: return@link LinkResult.Failed("Please sign in again.")
        if (_owner.value == uid) return@link LinkResult.Linked(restored = false)
        try {
            val online = c.download()
            val local = _data.value
            when (LinkPlan.decide(_owner.value, uid, local.hasOwnEntries(), online != null)) {
                LinkStep.ALREADY_LINKED -> LinkResult.Linked(restored = false)
                LinkStep.DOWNLOAD -> {
                    useOnline(online!!)
                    setOwner(uid)
                    LinkResult.Linked(restored = true)
                }
                LinkStep.WIPE_AND_DOWNLOAD -> {
                    wipeLocal()
                    useOnline(online!!)
                    setOwner(uid)
                    LinkResult.Linked(restored = true)
                }
                LinkStep.WIPE_AND_START -> {
                    wipeLocal()
                    c.uploadAll(_data.value, "")
                    setOwner(uid)
                    LinkResult.Linked(restored = false)
                }
                LinkStep.UPLOAD_LOCAL -> {
                    c.uploadAll(local, prefs.userName)
                    setOwner(uid)
                    LinkResult.Linked(restored = false)
                }
                LinkStep.ASK -> {
                    fetched = online
                    LinkResult.NeedsChoice
                }
            }
        } catch (e: Exception) {
            android.util.Log.e("JebKhata", "Linking failed", e)
            LinkResult.Failed(CloudSync.friendlyMessage(e))
        }
    }

    /** The user's pick when both copies have entries: keep the online copy, or keep this phone's. */
    suspend fun resolveLink(keepOnline: Boolean): LinkResult = accountStep link@{
        val c = cloud ?: return@link LinkResult.Failed("Sign-in isn't set up in this version of the app.")
        val uid = c.user.value?.uid ?: return@link LinkResult.Failed("Please sign in again.")
        if (_owner.value == uid) return@link LinkResult.Linked(restored = false)
        try {
            if (keepOnline) {
                val online = fetched ?: c.download()
                if (online != null) useOnline(online)
            } else {
                c.uploadAll(_data.value, prefs.userName)
            }
            fetched = null
            setOwner(uid)
            LinkResult.Linked(restored = keepOnline)
        } catch (e: Exception) {
            android.util.Log.e("JebKhata", "Linking failed", e)
            LinkResult.Failed(CloudSync.friendlyMessage(e))
        }
    }

    private fun setOwner(uid: String) {
        prefs.cloudUid = uid
        _owner.value = uid
    }

    /** Replaces this phone's data with the online copy. Not copied back online, since it came from there. */
    private suspend fun useOnline(online: Pair<AppData, String>) {
        lock.withLock {
            db.replaceAll(online.first)
            prefs.userName = online.second
            // Someone who stopped before entering their name still gets the profile step.
            prefs.setupDone = online.second.isNotBlank()
            _setupDone.value = prefs.setupDone
            _data.value = db.loadAll()
        }
    }

    /** Clears the phone like a fresh install: entries, name, PIN and account. Nothing is sent online. */
    private suspend fun wipeLocal() {
        lock.withLock {
            db.resetAll()
            prefs.clearUserData()
            fetched = null
            _owner.value = null
            _setupDone.value = false
            _data.value = db.loadAll()
        }
    }

    /** Makes Google ask which account to use next time. Only with real Firebase (not in tests). */
    private suspend fun forgetGoogle() {
        if (cloud is CloudSync) GoogleSignIn.forget(appContext)
    }

    sealed interface SignOutResult {
        data object SignedOut : SignOutResult
        /** Some changes haven't reached the account yet. Signing out now would lose them. */
        data object NotSaved : SignOutResult
    }

    /**
     * Signs out and clears the phone, so the next person to sign in starts clean.
     * First waits for every change to reach the account; if that doesn't happen and [force] is false,
     * nothing is changed and [SignOutResult.NotSaved] comes back.
     * Only data that belongs to the signed-in account is cleared.
     */
    suspend fun signOut(force: Boolean = false): SignOutResult = accountStep out@{
        val c = cloud ?: return@out SignOutResult.SignedOut
        val wasLinked = isLinked()
        if (!force && wasLinked && !c.flush(10_000)) return@out SignOutResult.NotSaved
        // Signing out first stops any more copying online, then the phone is cleared.
        // Data that isn't this account's (from before accounts existed) is left alone.
        c.signOut()
        if (wasLinked) wipeLocal()
        forgetGoogle()
        SignOutResult.SignedOut
    }

    /** Deletes the online data, the account and this phone's data. Returns a message when it didn't work. */
    suspend fun deleteMyAccount(): String? = accountStep del@{
        val c = cloud ?: return@del null
        when (val r = c.deleteAccount()) {
            DeleteResult.Deleted -> {
                wipeLocal()
                forgetGoogle()
                null
            }
            DeleteResult.SignInAgainFirst ->
                "For your safety, please sign in again before deleting. Sign out, sign in, then tap Delete account."
            is DeleteResult.Failed -> {
                // If some online data went before the failure, put it back from this phone.
                if (isLinked()) runCatching { c.uploadAll(_data.value, prefs.userName) }
                r.message
            }
        }
    }
}
