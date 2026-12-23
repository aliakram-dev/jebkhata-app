package com.jebkhata.app.data

import com.jebkhata.app.domain.Account
import com.jebkhata.app.domain.AppData
import com.jebkhata.app.domain.Category
import com.jebkhata.app.domain.Person
import com.jebkhata.app.domain.Txn
import com.jebkhata.app.domain.TxnType
import com.jebkhata.app.domain.UdhaarEntry
import com.jebkhata.app.domain.UdhaarKind
import java.time.LocalDate

/** One online document: field name -> value. */
typealias Doc = Map<String, Any?>

/**
 * How the data looks online, and what changed between two versions of it.
 * Plain Kotlin with no Firebase code, so it can be unit tested.
 *
 * Online layout (Firestore):
 *   users/{uid}                    { userName, format, updatedAt }
 *   users/{uid}/categories/{id}    one document per category
 *   users/{uid}/accounts/{id}      ... and the same for accounts, people, udhaar and txns.
 * Document ids are the same ids the phone's database uses.
 */
object CloudCodec {
    const val FORMAT = 1

    const val CATEGORIES = "categories"
    const val ACCOUNTS = "accounts"
    const val PEOPLE = "people"
    const val UDHAAR = "udhaar"
    const val TXNS = "txns"
    val COLLECTIONS = listOf(CATEGORIES, ACCOUNTS, PEOPLE, UDHAAR, TXNS)

    // ---------- To the cloud ----------

    fun doc(c: Category): Doc = mapOf(
        "name" to c.name, "type" to c.type.name, "icon" to c.icon, "color" to c.color,
        "budget" to c.budget, "isSystem" to c.isSystem, "sortOrder" to c.sortOrder.toLong(),
    )

    fun doc(a: Account): Doc = mapOf("name" to a.name)

    fun doc(p: Person): Doc = mapOf(
        "name" to p.name, "phone" to p.phone, "dueDate" to p.dueDate?.toString(), "createdAt" to p.createdAt,
        "khataId" to p.khataId, "khataLive" to p.khataLive,
    )

    fun doc(e: UdhaarEntry): Doc = mapOf(
        "personId" to e.personId, "kind" to e.kind.name, "amount" to e.amount, "reason" to e.reason,
        "accountId" to e.accountId, "date" to e.date.toString(), "createdAt" to e.createdAt,
        "sharedId" to e.sharedId, "mine" to e.mine, "disputed" to e.disputed,
    )

    fun doc(t: Txn): Doc = mapOf(
        "type" to t.type.name, "amount" to t.amount, "categoryId" to t.categoryId, "accountId" to t.accountId,
        "note" to t.note, "date" to t.date.toString(), "createdAt" to t.createdAt, "linkedUdhaarId" to t.linkedUdhaarId,
    )

    /** Every row as (collection, id) -> document. */
    fun docs(data: AppData): Map<Pair<String, Long>, Doc> = buildMap {
        data.categories.forEach { put(CATEGORIES to it.id, doc(it)) }
        data.accounts.forEach { put(ACCOUNTS to it.id, doc(it)) }
        data.people.forEach { put(PEOPLE to it.id, doc(it)) }
        data.udhaar.forEach { put(UDHAAR to it.id, doc(it)) }
        data.txns.forEach { put(TXNS to it.id, doc(it)) }
    }

    // ---------- From the cloud ----------

    class BadCloudData(message: String) : Exception(message)

    /** Builds the app's data from downloaded documents: collection name -> (id -> document). */
    fun fromDocs(collections: Map<String, Map<Long, Doc>>): AppData = try {
        fun of(name: String) = collections[name].orEmpty().entries.sortedBy { it.key }
        AppData(
            categories = of(CATEGORIES).map { (id, m) ->
                Category(
                    id, m.str("name"), TxnType.valueOf(m.str("type")), m.str("icon"), m.str("color"),
                    m.longOrNull("budget"), m["isSystem"] as? Boolean ?: false, (m.longOrNull("sortOrder") ?: 0).toInt(),
                )
            },
            accounts = of(ACCOUNTS).map { (id, m) -> Account(id, m.str("name")) },
            people = of(PEOPLE).map { (id, m) ->
                Person(
                    id, m.str("name"), m.str("phone"), m.strOrNull("dueDate")?.let(LocalDate::parse), m.longOrNull("createdAt") ?: 0,
                    m.strOrNull("khataId"), m["khataLive"] as? Boolean ?: false,
                )
            },
            udhaar = of(UDHAAR).map { (id, m) ->
                UdhaarEntry(
                    id, m.long("personId"), UdhaarKind.valueOf(m.str("kind")), m.long("amount"), m.str("reason"),
                    m.longOrNull("accountId"), LocalDate.parse(m.str("date")), m.longOrNull("createdAt") ?: 0,
                    m.strOrNull("sharedId"), m["mine"] as? Boolean ?: true, m["disputed"] as? Boolean ?: false,
                )
                // Two phones on one account each save a copy of an entry a friend shared. Keep one.
            }.distinctBy { it.sharedId?.let { s -> it.personId to s } ?: it.id },
            txns = of(TXNS).map { (id, m) ->
                Txn(
                    id, TxnType.valueOf(m.str("type")), m.long("amount"), m.long("categoryId"), m.longOrNull("accountId"),
                    m.str("note"), LocalDate.parse(m.str("date")), m.longOrNull("createdAt") ?: 0, m.longOrNull("linkedUdhaarId"),
                )
            },
        )
    } catch (e: Exception) {
        throw BadCloudData("Your online data couldn't be read.")
    }

    private fun Doc.str(key: String): String = this[key] as? String ?: ""
    private fun Doc.strOrNull(key: String): String? = this[key] as? String
    private fun Doc.longOrNull(key: String): Long? = (this[key] as? Number)?.toLong()
    private fun Doc.long(key: String): Long = longOrNull(key) ?: throw IllegalArgumentException("Missing $key")

    // ---------- Changes ----------

    data class Changes(
        /** Documents to write, keyed by (collection, id). */
        val sets: Map<Pair<String, Long>, Doc>,
        /** Documents to delete. */
        val deletes: Set<Pair<String, Long>>,
    ) {
        val isEmpty: Boolean get() = sets.isEmpty() && deletes.isEmpty()
    }

    /** What must change online so it matches [new], given it matched [old]. */
    fun diff(old: AppData, new: AppData): Changes {
        val before = docs(old)
        val after = docs(new)
        val sets = after.filter { (key, doc) -> before[key] != doc }
        val deletes = before.keys - after.keys
        return Changes(sets, deletes)
    }
}
