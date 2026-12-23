package com.jebkhata.app.data

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import com.jebkhata.app.domain.Account
import com.jebkhata.app.domain.Alert
import com.jebkhata.app.domain.AppData
import com.jebkhata.app.domain.Category
import com.jebkhata.app.domain.LOST_UDHAAR_CATEGORY
import com.jebkhata.app.domain.Person
import com.jebkhata.app.domain.Txn
import com.jebkhata.app.domain.TxnType
import com.jebkhata.app.domain.UdhaarEntry
import com.jebkhata.app.domain.UdhaarKind
import java.time.LocalDate
import kotlin.random.Random

/**
 * The phone's local database, using Android's built-in SQLite.
 * Five tables, plus the alert list, which stays on this phone. Dates are stored as "epoch day" numbers, money as whole rupees.
 */
class Db(context: Context) : SQLiteOpenHelper(context, "jebkhata.db", null, VERSION) {

    override fun onConfigure(db: SQLiteDatabase) {
        db.setForeignKeyConstraintsEnabled(true)
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """CREATE TABLE category (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                name TEXT NOT NULL,
                type TEXT NOT NULL,
                icon TEXT NOT NULL,
                color TEXT NOT NULL,
                budget INTEGER,
                is_system INTEGER NOT NULL DEFAULT 0,
                sort_order INTEGER NOT NULL DEFAULT 0)"""
        )
        db.execSQL("CREATE TABLE account (id INTEGER PRIMARY KEY AUTOINCREMENT, name TEXT NOT NULL)")
        db.execSQL(
            """CREATE TABLE person (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                name TEXT NOT NULL,
                phone TEXT NOT NULL DEFAULT '',
                due_date INTEGER,
                created_at INTEGER NOT NULL)"""
        )
        db.execSQL(
            """CREATE TABLE udhaar (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                person_id INTEGER NOT NULL REFERENCES person(id) ON DELETE CASCADE,
                kind TEXT NOT NULL,
                amount INTEGER NOT NULL,
                reason TEXT NOT NULL DEFAULT '',
                account_id INTEGER,
                date INTEGER NOT NULL,
                created_at INTEGER NOT NULL)"""
        )
        db.execSQL(
            """CREATE TABLE txn (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                type TEXT NOT NULL,
                amount INTEGER NOT NULL,
                category_id INTEGER NOT NULL REFERENCES category(id),
                account_id INTEGER,
                note TEXT NOT NULL DEFAULT '',
                date INTEGER NOT NULL,
                created_at INTEGER NOT NULL,
                linked_udhaar_id INTEGER REFERENCES udhaar(id) ON DELETE CASCADE)"""
        )
        db.execSQL("CREATE INDEX idx_txn_date ON txn(date)")
        db.execSQL("CREATE INDEX idx_udhaar_person ON udhaar(person_id)")
        // The tables above are version 1. New phones then take the same steps as an update does,
        // so both always end up with exactly the same tables.
        onUpgrade(db, 1, VERSION)
        seed(db)
    }

    /** Changes the tables of an older version, keeping everything in them. */
    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) {
            // Live udhaar.
            db.execSQL("ALTER TABLE person ADD COLUMN khata_id TEXT")
            db.execSQL("ALTER TABLE person ADD COLUMN khata_live INTEGER NOT NULL DEFAULT 0")
            db.execSQL("ALTER TABLE udhaar ADD COLUMN shared_id TEXT")
            db.execSQL("ALTER TABLE udhaar ADD COLUMN mine INTEGER NOT NULL DEFAULT 1")
            db.execSQL("ALTER TABLE udhaar ADD COLUMN disputed INTEGER NOT NULL DEFAULT 0")
            db.execSQL(
                """CREATE TABLE alert (
                    id INTEGER PRIMARY KEY AUTOINCREMENT,
                    person_id INTEGER,
                    text TEXT NOT NULL,
                    created_at INTEGER NOT NULL,
                    seen INTEGER NOT NULL DEFAULT 0)"""
            )
        }
    }

    /** Starting categories and accounts. Users can rename, add and remove them later. */
    private fun seed(db: SQLiteDatabase) {
        var order = 0
        fun cat(name: String, type: TxnType, icon: String, color: String, system: Boolean = false) {
            db.insert("category", null, ContentValues().apply {
                put("name", name); put("type", type.name); put("icon", icon); put("color", color)
                put("is_system", if (system) 1 else 0); put("sort_order", order++)
            })
        }
        cat("Food", TxnType.EXPENSE, "food", "orange")
        cat("Rides", TxnType.EXPENSE, "rides", "blue")
        cat("Uni", TxnType.EXPENSE, "uni", "purple")
        cat("Shopping", TxnType.EXPENSE, "shopping", "pink")
        cat("Bills", TxnType.EXPENSE, "bills", "slate")
        cat("Health", TxnType.EXPENSE, "health", "red")
        cat("Other", TxnType.EXPENSE, "other", "gray")
        cat(LOST_UDHAAR_CATEGORY, TxnType.EXPENSE, "lost", "brown", system = true)
        cat("Pocket money", TxnType.INCOME, "wallet", "green")
        cat("Salary", TxnType.INCOME, "work", "blue")
        cat("Freelance", TxnType.INCOME, "laptop", "purple")
        cat("Gift", TxnType.INCOME, "gift", "pink")
        cat("Other income", TxnType.INCOME, "other", "gray")
        listOf("Cash", "Bank", "JazzCash", "Easypaisa").forEach { name ->
            db.insert("account", null, ContentValues().apply { put("name", name) })
        }
    }

    // ---------- Reading ----------

    fun loadAll(): AppData {
        val db = readableDatabase
        return AppData(
            categories = db.query("category", null, null, null, null, null, "sort_order, id").use { c ->
                c.map {
                    Category(
                        id = long("id"), name = str("name"), type = TxnType.valueOf(str("type")),
                        icon = str("icon"), color = str("color"), budget = longOrNull("budget"),
                        isSystem = long("is_system") == 1L, sortOrder = long("sort_order").toInt(),
                    )
                }
            },
            accounts = db.query("account", null, null, null, null, null, "id").use { c ->
                c.map { Account(long("id"), str("name")) }
            },
            txns = db.query("txn", null, null, null, null, null, "date, created_at").use { c ->
                c.map {
                    Txn(
                        id = long("id"), type = TxnType.valueOf(str("type")), amount = long("amount"),
                        categoryId = long("category_id"), accountId = longOrNull("account_id"),
                        note = str("note"), date = LocalDate.ofEpochDay(long("date")),
                        createdAt = long("created_at"), linkedUdhaarId = longOrNull("linked_udhaar_id"),
                    )
                }
            },
            people = db.query("person", null, null, null, null, null, "name COLLATE NOCASE").use { c ->
                c.map {
                    Person(
                        id = long("id"), name = str("name"), phone = str("phone"),
                        dueDate = longOrNull("due_date")?.let { d -> LocalDate.ofEpochDay(d) },
                        createdAt = long("created_at"),
                        khataId = strOrNull("khata_id"), khataLive = long("khata_live") == 1L,
                    )
                }
            },
            udhaar = db.query("udhaar", null, null, null, null, null, "date, created_at").use { c ->
                c.map {
                    UdhaarEntry(
                        id = long("id"), personId = long("person_id"), kind = UdhaarKind.valueOf(str("kind")),
                        amount = long("amount"), reason = str("reason"), accountId = longOrNull("account_id"),
                        date = LocalDate.ofEpochDay(long("date")), createdAt = long("created_at"),
                        sharedId = strOrNull("shared_id"), mine = long("mine") == 1L, disputed = long("disputed") == 1L,
                    )
                }
            },
        )
    }

    /** Saves everything in [block], or nothing if it fails halfway. */
    fun together(block: Db.() -> Unit) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            block()
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    /** Newest first. */
    fun loadAlerts(): List<Alert> =
        readableDatabase.query("alert", null, null, null, null, null, "id DESC", MAX_ALERTS.toString()).use { c ->
            c.map { Alert(long("id"), longOrNull("person_id"), str("text"), long("created_at"), long("seen") == 1L) }
        }

    fun addAlert(personId: Long?, text: String, at: Long): Alert {
        val id = writableDatabase.insertOrThrow("alert", null, ContentValues().apply {
            putNullable("person_id", personId); put("text", text); put("created_at", at)
        })
        writableDatabase.delete("alert", "id <= ?", arrayOf((id - MAX_ALERTS).toString()))
        return Alert(id, personId, text, at, seen = false)
    }

    fun markAlertsSeen() {
        writableDatabase.update("alert", ContentValues().apply { put("seen", 1) }, "seen = 0", null)
    }

    // ---------- Writing ----------

    fun saveTxn(t: Txn): Long = upsert("txn", t.id, values(t))

    private fun values(t: Txn) = ContentValues().apply {
        put("type", t.type.name); put("amount", t.amount); put("category_id", t.categoryId)
        putNullable("account_id", t.accountId); put("note", t.note); put("date", t.date.toEpochDay())
        put("created_at", t.createdAt); putNullable("linked_udhaar_id", t.linkedUdhaarId)
    }

    fun deleteTxn(id: Long) {
        writableDatabase.delete("txn", "id = ?", arrayOf(id.toString()))
    }

    fun savePerson(p: Person): Long = upsert("person", p.id, values(p))

    private fun values(p: Person) = ContentValues().apply {
        put("name", p.name); put("phone", p.phone)
        putNullable("due_date", p.dueDate?.toEpochDay()); put("created_at", p.createdAt)
        put("khata_id", p.khataId); put("khata_live", if (p.khataLive) 1 else 0)
    }

    /** Deletes a person, all their entries and any Lost udhaar expense linked to them. */
    fun deletePerson(id: Long) {
        writableDatabase.delete("person", "id = ?", arrayOf(id.toString()))
    }

    fun saveUdhaar(e: UdhaarEntry): Long = upsert("udhaar", e.id, values(e))

    private fun values(e: UdhaarEntry) = ContentValues().apply {
        put("person_id", e.personId); put("kind", e.kind.name); put("amount", e.amount)
        put("reason", e.reason); putNullable("account_id", e.accountId)
        put("date", e.date.toEpochDay()); put("created_at", e.createdAt)
        put("shared_id", e.sharedId); put("mine", if (e.mine) 1 else 0); put("disputed", if (e.disputed) 1 else 0)
    }

    /** Deletes an entry. A write off's linked Lost udhaar expense goes with it (ON DELETE CASCADE). */
    fun deleteUdhaar(id: Long) {
        writableDatabase.delete("udhaar", "id = ?", arrayOf(id.toString()))
    }

    /**
     * Write off: one WRITE_OFF entry and one Lost udhaar expense of the same amount,
     * saved together so the balance can never be half-updated.
     */
    fun writeOff(entry: UdhaarEntry, lostCategoryId: Long, note: String) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            val entryId = saveUdhaar(entry.copy(id = 0))
            saveTxn(
                Txn(
                    id = 0, type = TxnType.EXPENSE, amount = entry.amount, categoryId = lostCategoryId,
                    accountId = null, note = note, date = entry.date, createdAt = entry.createdAt,
                    linkedUdhaarId = entryId,
                )
            )
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun saveCategory(c: Category): Long = upsert("category", c.id, values(c))

    private fun values(c: Category) = ContentValues().apply {
        put("name", c.name); put("type", c.type.name); put("icon", c.icon); put("color", c.color)
        putNullable("budget", c.budget); put("is_system", if (c.isSystem) 1 else 0); put("sort_order", c.sortOrder)
    }

    fun deleteCategory(id: Long) {
        writableDatabase.delete("category", "id = ?", arrayOf(id.toString()))
    }

    fun saveAccount(a: Account): Long = upsert("account", a.id, values(a))

    private fun values(a: Account) = ContentValues().apply { put("name", a.name) }

    fun deleteAccount(id: Long) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            val args = arrayOf(id.toString())
            db.update("txn", ContentValues().apply { putNull("account_id") }, "account_id = ?", args)
            db.update("udhaar", ContentValues().apply { putNull("account_id") }, "account_id = ?", args)
            db.delete("account", "id = ?", args)
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    /** Replaces everything with the data from a backup file, in one transaction. */
    fun replaceAll(data: AppData) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            listOf("txn", "udhaar", "person", "category", "account").forEach { db.delete(it, null, null) }
            fun ins(table: String, id: Long, v: ContentValues) {
                v.put("id", id)
                db.insertOrThrow(table, null, v)
            }
            data.categories.forEach { ins("category", it.id, values(it)) }
            data.accounts.forEach { ins("account", it.id, values(it)) }
            data.people.forEach { ins("person", it.id, values(it)) }
            data.udhaar.forEach { ins("udhaar", it.id, values(it)) }
            data.txns.forEach { ins("txn", it.id, values(it)) }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    /** Deletes everything and puts back the starting categories and accounts, like a fresh install. */
    fun resetAll() {
        val db = writableDatabase
        db.beginTransaction()
        try {
            listOf("txn", "udhaar", "person", "category", "account", "alert").forEach { db.delete(it, null, null) }
            seed(db)
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    // ---------- Helpers ----------

    private fun upsert(table: String, id: Long, v: ContentValues): Long {
        val db = writableDatabase
        return if (id == 0L) {
            v.put("id", newId())
            db.insertOrThrow(table, null, v)
        } else {
            db.update(table, v, "id = ?", arrayOf(id.toString()))
            id
        }
    }

    /**
     * The time plus a random part, not 1, 2, 3: the same id is used online, and two phones on one
     * account must never pick the same one and overwrite each other. Newer rows get higher ids.
     */
    @Synchronized
    private fun newId(): Long {
        lastId = maxOf(System.currentTimeMillis() * 4096 + Random.nextInt(4096), lastId + 1)
        return lastId
    }

    private var lastId = 0L

    private fun ContentValues.putNullable(key: String, value: Long?) {
        if (value == null) putNull(key) else put(key, value)
    }

    companion object {
        const val VERSION = 2
        private const val MAX_ALERTS = 100
    }
}

private class Row(val c: Cursor) {
    fun long(col: String): Long = c.getLong(c.getColumnIndexOrThrow(col))
    fun str(col: String): String = c.getString(c.getColumnIndexOrThrow(col)) ?: ""
    fun strOrNull(col: String): String? = c.getString(c.getColumnIndexOrThrow(col))
    fun longOrNull(col: String): Long? {
        val i = c.getColumnIndexOrThrow(col)
        return if (c.isNull(i)) null else c.getLong(i)
    }
}

private inline fun <T> Cursor.map(block: Row.() -> T): List<T> {
    val out = ArrayList<T>(count)
    val row = Row(this)
    while (moveToNext()) out += row.block()
    return out
}
