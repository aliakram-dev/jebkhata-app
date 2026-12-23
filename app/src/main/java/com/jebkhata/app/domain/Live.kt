package com.jebkhata.app.domain

import java.time.LocalDate

/*
 * Live udhaar: two people share one khata and both see the same entries.
 *
 * Each phone keeps its own normal copy of the entries, so every balance rule in Ledger works
 * unchanged. This file only decides how a shared entry looks from each person's side.
 * No Android or Firebase code here, so it can all be unit tested.
 */

/** A khata shared by two people. */
data class Khata(
    val id: String,
    val members: List<String>,
    /** Account id -> the name that person uses in the app. */
    val names: Map<String, String>,
    val createdBy: String,
    val closed: Boolean,
) {
    fun nameOfOther(me: String): String = members.firstOrNull { it != me }?.let { names[it] }.orEmpty()
}

/** One entry in a shared khata, written from the side of the person who added it ([by]). */
data class SharedEntry(
    val id: String,
    val by: String,
    /** True when [by] gave the money, false when [by] got it. */
    val byGave: Boolean,
    val amount: Long,
    val reason: String,
    val date: LocalDate,
    val createdAt: Long,
    /** Deleted entries stay as a marker, so the other phone learns about it even if it was offline. */
    val deleted: Boolean = false,
    /** The other person marked it "Not correct". */
    val disputed: Boolean = false,
)

data class Invite(val code: String, val khataId: String, val from: String, val fromName: String, val expiresAt: Long)

/** A line in the app's alert list: "Ahmed gave you Rs 2,000". */
data class Alert(val id: Long, val personId: Long?, val text: String, val createdAt: Long, val seen: Boolean)

object Live {
    const val INVITE_DAYS = 7L
    const val LINK_HOST = "jebkhata-e73b1.web.app"
    private const val CODE_LENGTH = 10
    /** No 0/O, 1/I/L or U, so a code is easy to read out and type. */
    private const val CODE_LETTERS = "ABCDEFGHJKMNPQRSTVWXYZ23456789"
    private const val MAX_SEPARATE_ALERTS = 3

    fun newCode(random: java.util.Random = java.security.SecureRandom()): String =
        (1..CODE_LENGTH).map { CODE_LETTERS[random.nextInt(CODE_LETTERS.length)] }.joinToString("")

    /** "ABCDEFGHJK" -> "ABCDE-FGHJK" */
    fun showCode(code: String): String = code.chunked(5).joinToString("-")

    /** Finds the code in what was typed, pasted or opened as a link. Null when there isn't one. */
    fun readCode(text: String): String? {
        // The whole WhatsApp message, or just the link.
        val inLink = Regex("/i/([A-Za-z0-9]{$CODE_LENGTH})(?![A-Za-z0-9])").find(text)?.groupValues?.get(1)
        val code = (inLink ?: text.trim().substringAfterLast('/')).uppercase().filter { it.isLetterOrDigit() }
        return code.takeIf { it.length == CODE_LENGTH && it.all { c -> c in CODE_LETTERS } }
    }

    fun link(code: String): String = "https://$LINK_HOST/i/$code"

    fun inviteText(name: String, code: String): String =
        "Hi $name, let's keep our udhaar together on JebKhata. Any entry one of us adds shows up for both.\n\n" +
            "Tap to join: ${link(code)}\n\n" +
            "Or open JebKhata > Udhaar > Join, and enter this code: ${showCode(code)}\n" +
            "It works once and expires in $INVITE_DAYS days."

    /** WhatsApp message after adding an entry. The user reads it and presses send themselves. */
    fun entryText(name: String, kind: UdhaarKind, amount: Long, reason: String, date: LocalDate, net: Long, userName: String): String {
        val what = if (kind == UdhaarKind.GAVE) "I gave you ${Money.rs(amount)}" else "I got ${Money.rs(amount)} from you"
        val why = if (reason.isBlank()) "" else " for ${reason.trim()}"
        val balance = when {
            net > 0 -> "You owe me ${Money.rs(net)} in total now."
            net < 0 -> "I owe you ${Money.rs(-net)} in total now."
            else -> "We're all settled now."
        }
        val sign = if (userName.isBlank()) "" else "\n- $userName"
        return "Hi $name, I added this to our udhaar: $what$why on ${Dates.short(date)}. $balance$sign"
    }

    /** My own entry, as it goes into the shared khata. */
    fun toShared(e: UdhaarEntry, me: String, deleted: Boolean = false): SharedEntry = SharedEntry(
        id = requireNotNull(e.sharedId), by = me, byGave = e.kind == UdhaarKind.GAVE, amount = e.amount,
        reason = e.reason, date = e.date, createdAt = e.createdAt, deleted = deleted, disputed = e.disputed,
    )

    data class Plan(val save: List<UdhaarEntry>, val delete: List<Long>, val alerts: List<String>)

    /**
     * What to change on this phone so it matches the shared khata, and what to tell the user.
     * Running it again with the same data changes nothing. Entries that are only on this phone are
     * left alone: they may still be on their way online.
     */
    fun plan(person: Person, me: String, local: List<UdhaarEntry>, remote: List<SharedEntry>): Plan {
        val name = person.name
        val known = local.filter { it.sharedId != null }.associateBy { it.sharedId }
        val save = mutableListOf<UdhaarEntry>()
        val delete = mutableListOf<Long>()
        val alerts = mutableListOf<String>()
        var added = 0
        for (r in remote.sortedBy { it.createdAt }) {
            val old = known[r.id]
            val mine = r.by == me
            if (r.deleted) {
                if (old != null) {
                    delete += old.id
                    if (!mine) alerts += "$name removed an entry of ${Money.rs(old.amount)}"
                }
                continue
            }
            // What they gave, I got.
            val kind = if (r.byGave == mine) UdhaarKind.GAVE else UdhaarKind.GOT
            val new = UdhaarEntry(
                id = old?.id ?: 0, personId = person.id, kind = kind, amount = r.amount, reason = r.reason,
                accountId = old?.accountId, date = r.date, createdAt = r.createdAt,
                sharedId = r.id, mine = mine, disputed = r.disputed,
            )
            if (new == old) continue
            save += new
            val why = if (r.reason.isBlank()) "" else " · ${r.reason}"
            when {
                !mine && old == null -> {
                    added++
                    alerts += if (r.byGave) "$name gave you ${Money.rs(r.amount)}$why" else "$name got ${Money.rs(r.amount)} from you$why"
                }
                !mine && old != null && new.copy(disputed = old.disputed) != old ->
                    alerts += "$name changed an entry to ${Money.rs(r.amount)}$why"
                mine && old != null && new.disputed && !old.disputed ->
                    alerts += "$name says your ${Money.rs(r.amount)} entry is not correct"
                mine && old != null && !new.disputed && old.disputed ->
                    alerts += "$name now agrees with your ${Money.rs(r.amount)} entry"
            }
        }
        // Joining brings the whole history at once: one line, not twenty.
        val shown = if (added > MAX_SEPARATE_ALERTS) listOf("$name shared $added entries with you") else alerts
        return Plan(save, delete, shown)
    }
}
