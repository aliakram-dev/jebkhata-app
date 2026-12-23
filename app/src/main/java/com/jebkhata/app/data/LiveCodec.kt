package com.jebkhata.app.data

import com.jebkhata.app.domain.Khata
import com.jebkhata.app.domain.SharedEntry
import java.time.LocalDate

/**
 * How shared khatas look online:
 *   khatas/{id}               { members, names, createdBy, createdAt, closed, joinCode }
 *   khatas/{id}/entries/{id}  one document per entry
 *   invites/{code}            { khataId, from, fromName, expiresAt }
 *
 * These documents can be written by someone else's phone, so reading is careful:
 * anything that doesn't look right is skipped instead of being trusted.
 */
object LiveCodec {
    const val KHATAS = "khatas"
    const val ENTRIES = "entries"
    const val INVITES = "invites"
    const val MAX_AMOUNT = 1_000_000_000_000L
    const val MAX_REASON = 200
    const val MAX_NAME = 60

    fun name(text: String): String = text.trim().take(MAX_NAME)

    fun khata(id: String, d: Doc): Khata? {
        val members = (d["members"] as? List<*>)?.filterIsInstance<String>() ?: return null
        val names = (d["names"] as? Map<*, *>).orEmpty().entries
            .mapNotNull { (k, v) -> if (k is String && v is String) k to name(v) else null }.toMap()
        return Khata(id, members, names, d["createdBy"] as? String ?: return null, d["closed"] as? Boolean ?: false)
    }

    fun doc(e: SharedEntry): Doc = mapOf(
        "by" to e.by, "byGave" to e.byGave, "amount" to e.amount, "reason" to e.reason.take(MAX_REASON),
        "date" to e.date.toString(), "createdAt" to e.createdAt, "deleted" to e.deleted, "disputed" to e.disputed,
    )

    fun entry(id: String, d: Doc): SharedEntry? {
        val amount = (d["amount"] as? Number)?.toLong()?.takeIf { it in 1..MAX_AMOUNT } ?: return null
        val date = runCatching { LocalDate.parse(d["date"] as? String ?: "") }.getOrNull() ?: return null
        return SharedEntry(
            id = id, by = d["by"] as? String ?: return null, byGave = d["byGave"] as? Boolean ?: return null,
            amount = amount, reason = (d["reason"] as? String).orEmpty().take(MAX_REASON), date = date,
            createdAt = (d["createdAt"] as? Number)?.toLong() ?: 0,
            deleted = d["deleted"] as? Boolean ?: false, disputed = d["disputed"] as? Boolean ?: false,
        )
    }
}
