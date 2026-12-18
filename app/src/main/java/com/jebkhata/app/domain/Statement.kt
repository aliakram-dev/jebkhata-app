package com.jebkhata.app.domain

import java.time.LocalDate

/** What a shared udhaar statement says. Built here, drawn by the image and PDF renderers. */
data class StatementLine(
    val date: LocalDate,
    /** "Dec 2 · Ali gave" */
    val title: String,
    val reason: String,
    val amount: Long,
    /** true when money went from the user to the friend (shown in brown). */
    val outgoing: Boolean,
    val balanceAfter: Long,
)

data class StatementDoc(
    val title: String,
    val dateLabel: String,
    /** "Ahmed will give Ali Rs 2,000 · due Dec 25" */
    val headline: String,
    /** true when the friend owes the user (green box), false when the user owes (red box). */
    val friendOwes: Boolean,
    val settled: Boolean,
    val lines: List<StatementLine>,
    val footer: String,
)

object StatementBuilder {

    fun build(
        person: Person,
        entries: List<UdhaarEntry>,
        userName: String,
        today: LocalDate,
    ): StatementDoc {
        val me = userName.ifBlank { "Me" }
        val friend = person.name
        val views = Ledger.entryViews(entries)
        val net = views.lastOrNull()?.balanceAfter ?: 0L
        val due = person.dueDate?.takeIf { net != 0L }?.let { " · due ${Dates.short(it)}" }.orEmpty()
        val headline = when {
            net > 0 -> "$friend will give $me ${Money.rs(net)}$due"
            net < 0 -> "$me will give $friend ${Money.rs(-net)}$due"
            else -> "All settled between $me and $friend"
        }
        val lines = views.map { v ->
            val who = when (v.flow) {
                Flow.LEND -> "$me gave"
                Flow.PAY_BACK -> "$me paid back"
                Flow.GET_BACK -> "$friend paid back"
                Flow.BORROW -> "$friend gave"
                Flow.WRITE_OFF -> "$me let go"
            }
            StatementLine(
                date = v.entry.date,
                title = "${Dates.short(v.entry.date)} · $who",
                reason = v.entry.reason,
                amount = v.entry.amount,
                outgoing = v.entry.kind == UdhaarKind.GAVE,
                balanceAfter = v.balanceAfter,
            )
        }
        return StatementDoc(
            title = "Udhaar statement",
            dateLabel = Dates.full(today),
            headline = headline,
            friendOwes = net >= 0,
            settled = net == 0L,
            lines = lines,
            footer = "Made with JebKhata · not a bank document",
        )
    }

    /** Balance as the statement shows it, from the friend's side: "Bal 2,000". */
    fun balanceLabel(balance: Long): String = "Bal ${Money.plain(kotlin.math.abs(balance))}"

    /** Friendly reminder text for WhatsApp. The user reads it and presses send themselves. */
    fun reminderText(person: Person, net: Long, userName: String): String {
        val due = person.dueDate?.let { " (due ${Dates.short(it)})" }.orEmpty()
        val sign = if (userName.isBlank()) "" else "\n- $userName"
        return if (net > 0) {
            "Hi ${person.name}, just a friendly reminder about the ${Money.rs(net)} udhaar$due. " +
                "Please send it when you can. Thanks!$sign"
        } else {
            "Hi ${person.name}, I haven't forgotten the ${Money.rs(-net)} I owe you$due. " +
                "I'll send it soon. Thanks!$sign"
        }
    }

    /**
     * Turns a Pakistani number like "0300 1234567" or "+92 300 1234567" into "923001234567"
     * for a WhatsApp chat link. Returns null when it doesn't look like a phone number.
     */
    fun whatsAppNumber(phone: String): String? {
        val digits = phone.filter { it.isDigit() }
        val n = when {
            digits.startsWith("0092") -> digits.drop(2)
            digits.startsWith("92") && digits.length >= 12 -> digits
            digits.startsWith("03") && digits.length == 11 -> "92" + digits.drop(1)
            digits.startsWith("3") && digits.length == 10 -> "92$digits"
            phone.trim().startsWith("+") -> digits
            else -> digits.takeIf { it.length >= 10 }
        }
        return n?.takeIf { it.length in 10..15 }
    }
}
