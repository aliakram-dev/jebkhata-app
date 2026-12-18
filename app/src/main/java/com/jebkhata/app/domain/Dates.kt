package com.jebkhata.app.domain

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.TextStyle
import java.util.Locale

object Dates {
    private val en = Locale.ENGLISH

    private fun mon(d: LocalDate) = d.month.getDisplayName(TextStyle.SHORT, en)

    /** "Dec 17" */
    fun short(d: LocalDate): String = "${mon(d)} ${d.dayOfMonth}"

    /** "Dec 17, 2026" */
    fun full(d: LocalDate): String = "${mon(d)} ${d.dayOfMonth}, ${d.year}"

    /** "Wed, Dec 16" */
    fun withDay(d: LocalDate): String = "${d.dayOfWeek.getDisplayName(TextStyle.SHORT, en)}, ${short(d)}"

    /** "December 2026" */
    fun month(m: YearMonth): String = "${m.month.getDisplayName(TextStyle.FULL, en)} ${m.year}"

    /** "Nov" */
    fun monthShort(m: YearMonth): String = m.month.getDisplayName(TextStyle.SHORT, en)

    /** Day group header on Home: "TODAY · DEC 17", "YESTERDAY · DEC 16", "WED · DEC 16". */
    fun dayHeader(d: LocalDate, today: LocalDate): String {
        val first = when (d) {
            today -> "Today"
            today.minusDays(1) -> "Yesterday"
            else -> d.dayOfWeek.getDisplayName(TextStyle.SHORT, en)
        }
        return "$first · ${short(d)}".uppercase(en)
    }

    /** "Today, Dec 17" for the Add entry date row. */
    fun pickerLabel(d: LocalDate, today: LocalDate): String = when (d) {
        today -> "Today, ${short(d)}"
        today.minusDays(1) -> "Yesterday, ${short(d)}"
        else -> if (d.year == today.year) withDay(d) else full(d)
    }

    /** True when the date falls between today and the end of this week (Sunday). */
    fun isThisWeek(d: LocalDate, today: LocalDate): Boolean {
        val end = today.with(DayOfWeek.SUNDAY).let { if (it.isBefore(today)) it.plusWeeks(1) else it }
        return !d.isAfter(end)
    }
}
