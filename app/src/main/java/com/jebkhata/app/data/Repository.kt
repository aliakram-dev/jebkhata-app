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
import kotlinx.coroutines.CoroutineScope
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
 */
class Repository(context: Context) {
    private val db = Db(context.applicationContext)
    val prefs = Prefs(context.applicationContext)

    /** The account and online copy, or null when this build has no Firebase settings. */
    val cloud: CloudSync? = if (BuildConfig.FIREBASE_ENABLED) CloudSync(prefs) else null

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val lock = Mutex()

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
                    if (ok && wasLoaded) cloud?.push(before, _data.value)
                } catch (e: Exception) {
                    android.util.Log.e("JebKhata", "Load failed", e)
                    _error.value = "Couldn't read your data."
                }
                _loaded.value = true
                ok
            }
            if (ok) after?.let { kotlinx.coroutines.withContext(Dispatchers.Main) { it() } }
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
        cloud?.pushName(prefs.userName)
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
        /** This phone is now linked. [restored] is true when data came down from the account. */
        data class Linked(val restored: Boolean) : LinkResult
        /** Both this phone and the account have entries. The user must pick which to keep. */
        data object NeedsChoice : LinkResult
        data class Failed(val message: String) : LinkResult
    }

    /** True when the user has added anything of their own (the starting categories and accounts don't count). */
    private fun AppData.hasOwnEntries() = txns.isNotEmpty() || udhaar.isNotEmpty() || people.isNotEmpty()

    /** Online data fetched by [linkAfterSignIn], kept while the user picks which copy to keep. */
    private var fetched: Pair<AppData, String>? = null

    /**
     * Call right after signing in. Links this phone to the account:
     * - nothing online yet: this phone's data is uploaded;
     * - nothing on this phone yet: the online data is downloaded (a new or reset phone);
     * - both have entries: returns [LinkResult.NeedsChoice].
     */
    suspend fun linkAfterSignIn(): LinkResult = withContext(Dispatchers.IO) {
        val c = cloud ?: return@withContext LinkResult.Failed("Sign-in isn't set up in this version of the app.")
        try {
            val online = c.download()
            fetched = online
            val local = _data.value
            when {
                online == null -> {
                    c.uploadAll(local, prefs.userName)
                    c.markLinked()
                    LinkResult.Linked(restored = false)
                }
                !local.hasOwnEntries() -> {
                    useOnline(online)
                    c.markLinked()
                    LinkResult.Linked(restored = true)
                }
                else -> LinkResult.NeedsChoice
            }
        } catch (e: Exception) {
            android.util.Log.e("JebKhata", "Linking failed", e)
            LinkResult.Failed(CloudSync.friendlyMessage(e))
        }
    }

    /** The user's pick when both copies have entries: keep the online copy, or keep this phone's. */
    suspend fun resolveLink(keepOnline: Boolean): LinkResult = withContext(Dispatchers.IO) {
        val c = cloud ?: return@withContext LinkResult.Failed("Sign-in isn't set up in this version of the app.")
        try {
            if (keepOnline) {
                val online = fetched ?: c.download()
                if (online != null) useOnline(online)
            } else {
                c.uploadAll(_data.value, prefs.userName)
            }
            fetched = null
            c.markLinked()
            LinkResult.Linked(restored = keepOnline)
        } catch (e: Exception) {
            android.util.Log.e("JebKhata", "Linking failed", e)
            LinkResult.Failed(CloudSync.friendlyMessage(e))
        }
    }

    /** Replaces this phone's data with the online copy. Not copied back online, since it came from there. */
    private suspend fun useOnline(online: Pair<AppData, String>) {
        lock.withLock {
            db.replaceAll(online.first)
            if (online.second.isNotBlank()) prefs.userName = online.second
            prefs.setupDone = true
            _data.value = db.loadAll()
        }
    }

    /** Signs out. The data stays on this phone. */
    fun signOut() {
        cloud?.signOut()
        fetched = null
    }
}
