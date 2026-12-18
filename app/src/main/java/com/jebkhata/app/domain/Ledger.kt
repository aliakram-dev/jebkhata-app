package com.jebkhata.app.domain

import java.time.LocalDate
import java.time.YearMonth

/*
 * The balance rules of the app, in one place.
 *
 *   net(person)  = gave - got - written off   (positive: they owe you, negative: you owe them)
 *   withFriends  = sum of net(person) where net > 0
 *   youOwe       = sum of -net(person) where net < 0
 *   spendable    = all income - all expenses - sum of net(person)
 *
 * Lending lowers spendable but is not an expense. Getting money back raises it but is not income.
 * A write off adds a "Lost udhaar" expense and a WRITE_OFF entry of the same amount,
 * so spendable stays the same (the cash already left) and spending goes up.
 * Balances are always worked out from entries, never stored, so they can't drift.
 */

/** Sort key so entries on the same day keep the order they were added in. */
private val entryOrder = compareBy<UdhaarEntry>({ it.date }, { it.createdAt }, { it.id })
private val txnOrder = compareBy<Txn>({ it.date }, { it.createdAt }, { it.id })

/** How a single udhaar entry changes things, worked out from the balance just before it. */
enum class Flow { LEND, GET_BACK, BORROW, PAY_BACK, WRITE_OFF }

data class EntryView(
    val entry: UdhaarEntry,
    /** Balance with this person right after this entry. */
    val balanceAfter: Long,
    /** Main meaning of the entry, used for labels. */
    val flow: Flow,
    /** Amount split by meaning. An entry can cross zero, e.g. paying back 500 and lending 200 at once. */
    val lent: Long = 0,
    val gotBack: Long = 0,
    val borrowed: Long = 0,
    val paidBack: Long = 0,
)

enum class PersonStatus { THEY_OWE, I_OWE, SETTLED, NO_ENTRIES }

data class PersonSummary(
    val person: Person,
    val net: Long,
    val totalGave: Long,
    val totalGot: Long,
    val writtenOff: Long,
    val status: PersonStatus,
    /** Date of the oldest entry that is still unpaid (since the balance last was zero). */
    val openSince: LocalDate?,
    val lastEntryDate: LocalDate?,
    val latestReason: String,
    val dueDate: LocalDate?,
    val overdue: Boolean,
)

data class SpendableSummary(
    /** Income minus expenses from before this month. */
    val carried: Long,
    val income: Long,
    val spent: Long,
    /** Money friends still owe you at the end of the month. */
    val withFriends: Long,
    /** Money you still owe friends at the end of the month. */
    val youOwe: Long,
) {
    val spendable: Long get() = carried + income - spent - withFriends + youOwe
}

object Ledger {

    fun net(entries: List<UdhaarEntry>): Long = entries.sumOf {
        when (it.kind) {
            UdhaarKind.GAVE -> it.amount
            UdhaarKind.GOT -> -it.amount
            UdhaarKind.WRITE_OFF -> -it.amount
        }
    }

    /** Walks one person's entries in order and says what each one meant. */
    fun entryViews(entries: List<UdhaarEntry>): List<EntryView> {
        var bal = 0L
        return entries.sortedWith(entryOrder).map { e ->
            val before = bal
            when (e.kind) {
                UdhaarKind.GAVE -> {
                    // If I owed them, giving first pays that back. The rest is lending.
                    val paidBack = if (before < 0) minOf(e.amount, -before) else 0
                    val lent = e.amount - paidBack
                    bal = before + e.amount
                    EntryView(e, bal, if (paidBack > 0) Flow.PAY_BACK else Flow.LEND, lent = lent, paidBack = paidBack)
                }
                UdhaarKind.GOT -> {
                    // If they owed me, getting money first counts as repayment. The rest is borrowing.
                    val gotBack = if (before > 0) minOf(e.amount, before) else 0
                    val borrowed = e.amount - gotBack
                    bal = before - e.amount
                    EntryView(e, bal, if (gotBack > 0) Flow.GET_BACK else Flow.BORROW, gotBack = gotBack, borrowed = borrowed)
                }
                UdhaarKind.WRITE_OFF -> {
                    bal = before - e.amount
                    EntryView(e, bal, Flow.WRITE_OFF)
                }
            }
        }
    }

    fun personSummary(person: Person, entries: List<UdhaarEntry>, today: LocalDate): PersonSummary {
        val views = entryViews(entries)
        val net = views.lastOrNull()?.balanceAfter ?: 0L
        // Oldest unpaid: first entry after the last moment the balance was zero.
        var openSince: LocalDate? = null
        for (v in views) {
            if (openSince == null && v.balanceAfter != 0L) openSince = v.entry.date
            if (v.balanceAfter == 0L) openSince = null
        }
        val status = when {
            views.isEmpty() -> PersonStatus.NO_ENTRIES
            net > 0 -> PersonStatus.THEY_OWE
            net < 0 -> PersonStatus.I_OWE
            else -> PersonStatus.SETTLED
        }
        val due = if (net != 0L) person.dueDate else null
        val latestReason = views.asReversed()
            .firstOrNull { it.entry.reason.isNotBlank() && it.flow != Flow.WRITE_OFF }?.entry?.reason.orEmpty()
        return PersonSummary(
            person = person,
            net = net,
            totalGave = entries.filter { it.kind == UdhaarKind.GAVE }.sumOf { it.amount },
            totalGot = entries.filter { it.kind == UdhaarKind.GOT }.sumOf { it.amount },
            writtenOff = entries.filter { it.kind == UdhaarKind.WRITE_OFF }.sumOf { it.amount },
            status = status,
            openSince = if (net != 0L) openSince else null,
            lastEntryDate = views.lastOrNull()?.entry?.date,
            latestReason = latestReason,
            dueDate = due,
            overdue = due != null && due.isBefore(today),
        )
    }

    /**
     * People for the Udhaar tab. Open ones first: overdue, then oldest unpaid,
     * so forgotten udhaar stays on top. Then settled ones, most recent first.
     */
    fun peopleSummaries(data: AppData, today: LocalDate): List<PersonSummary> {
        val byPerson = data.udhaar.groupBy { it.personId }
        val all = data.people.map { personSummary(it, byPerson[it.id].orEmpty(), today) }
        val open = all.filter { it.net != 0L }.sortedWith(
            compareByDescending<PersonSummary> { it.overdue }
                .thenBy { it.dueDate ?: LocalDate.MAX }
                .thenBy { it.openSince ?: LocalDate.MAX }
                .thenBy { it.person.name.lowercase() }
        )
        val closed = all.filter { it.net == 0L }.sortedWith(
            compareByDescending<PersonSummary> { it.lastEntryDate ?: LocalDate.MIN }
                .thenBy { it.person.name.lowercase() }
        )
        return open + closed
    }

    fun withFriends(summaries: List<PersonSummary>) = summaries.filter { it.net > 0 }.sumOf { it.net }
    fun youOwe(summaries: List<PersonSummary>) = summaries.filter { it.net < 0 }.sumOf { -it.net }

    /** The Spendable card for a month. Udhaar is counted as it stands at the end of that month. */
    fun spendable(data: AppData, month: YearMonth): SpendableSummary {
        val start = month.atDay(1)
        val end = month.atEndOfMonth()
        var carried = 0L
        var income = 0L
        var spent = 0L
        for (t in data.txns) {
            if (t.date.isAfter(end)) continue
            val signed = if (t.type == TxnType.INCOME) t.amount else -t.amount
            if (t.date.isBefore(start)) {
                carried += signed
            } else if (t.type == TxnType.INCOME) {
                income += t.amount
            } else {
                spent += t.amount
            }
        }
        var withFriends = 0L
        var youOwe = 0L
        data.udhaar.filter { !it.date.isAfter(end) }.groupBy { it.personId }.values.forEach { list ->
            val n = net(list)
            if (n > 0) withFriends += n else youOwe += -n
        }
        return SpendableSummary(carried, income, spent, withFriends, youOwe)
    }

    /** Spendable right now, counting everything up to today. Used outside the month view. */
    fun spendableAll(data: AppData): Long {
        val income = data.txns.filter { it.type == TxnType.INCOME }.sumOf { it.amount }
        val expense = data.txns.filter { it.type == TxnType.EXPENSE }.sumOf { it.amount }
        return income - expense - net(data.udhaar)
    }

    // ---------- Home feed ----------

    sealed interface FeedItem {
        val date: LocalDate
        val sortKey: Long

        data class TxnItem(val txn: Txn) : FeedItem {
            override val date get() = txn.date
            override val sortKey get() = txn.createdAt
        }

        data class UdhaarItem(val view: EntryView, val person: Person) : FeedItem {
            override val date get() = view.entry.date
            override val sortKey get() = view.entry.createdAt
        }
    }

    data class FeedDay(val date: LocalDate, val total: Long, val items: List<FeedItem>)

    /**
     * Entries of one month grouped by day, newest first. A day's total counts only income and
     * spending, never udhaar. Write offs are hidden here because their "Lost udhaar" expense shows.
     */
    fun feed(data: AppData, month: YearMonth): List<FeedDay> {
        val items = mutableListOf<FeedItem>()
        data.txns.filter { YearMonth.from(it.date) == month }.forEach { items += FeedItem.TxnItem(it) }
        data.udhaar.groupBy { it.personId }.forEach { (pid, list) ->
            val person = data.person(pid) ?: return@forEach
            entryViews(list).filter { YearMonth.from(it.entry.date) == month && it.flow != Flow.WRITE_OFF }
                .forEach { items += FeedItem.UdhaarItem(it, person) }
        }
        return items.groupBy { it.date }.toSortedMap(compareByDescending { it }).map { (date, list) ->
            val total = list.filterIsInstance<FeedItem.TxnItem>().sumOf {
                if (it.txn.type == TxnType.INCOME) it.txn.amount else -it.txn.amount
            }
            FeedDay(date, total, list.sortedByDescending { it.sortKey })
        }
    }

    /** The one udhaar worth a nudge on Home: overdue first, then the nearest due date, then the biggest. */
    fun reminder(summaries: List<PersonSummary>): PersonSummary? =
        summaries.filter { it.net != 0L }.minWithOrNull(
            compareByDescending<PersonSummary> { it.overdue }
                .thenBy { it.dueDate ?: LocalDate.MAX }
                .thenByDescending { kotlin.math.abs(it.net) }
        )

    // ---------- Stats and budgets ----------

    data class CategorySpend(val category: Category, val spent: Long, val budget: Long?) {
        val left: Long? get() = budget?.let { it - spent }
        /** Share of the budget used, 0.0 to anything above 1.0 when over budget. */
        val used: Float? get() = budget?.takeIf { it > 0 }?.let { spent.toFloat() / it }
    }

    data class MonthStats(
        val spent: Long,
        val income: Long,
        val byCategory: List<CategorySpend>,
        val budgetTotal: Long,
        val lent: Long,
        val gotBack: Long,
        val borrowed: Long,
        val paidBack: Long,
    ) {
        val hasBudget: Boolean get() = budgetTotal > 0
        val leftToSpend: Long get() = budgetTotal - spent
    }

    fun monthStats(data: AppData, month: YearMonth): MonthStats {
        val monthTxns = data.txns.filter { YearMonth.from(it.date) == month }
        val expenses = monthTxns.filter { it.type == TxnType.EXPENSE }
        val spentByCat = expenses.groupBy { it.categoryId }.mapValues { (_, l) -> l.sumOf { it.amount } }
        val rows = data.categories
            .filter { it.type == TxnType.EXPENSE && ((spentByCat[it.id] ?: 0) > 0 || it.budget != null) }
            .map { CategorySpend(it, spentByCat[it.id] ?: 0, it.budget) }
            .sortedWith(compareByDescending<CategorySpend> { it.spent }.thenBy { it.category.sortOrder })
        var lent = 0L; var gotBack = 0L; var borrowed = 0L; var paidBack = 0L
        data.udhaar.groupBy { it.personId }.values.forEach { list ->
            entryViews(list).filter { YearMonth.from(it.entry.date) == month }.forEach {
                lent += it.lent; gotBack += it.gotBack; borrowed += it.borrowed; paidBack += it.paidBack
            }
        }
        return MonthStats(
            spent = expenses.sumOf { it.amount },
            income = monthTxns.filter { it.type == TxnType.INCOME }.sumOf { it.amount },
            byCategory = rows,
            budgetTotal = data.categories.filter { it.type == TxnType.EXPENSE }.sumOf { it.budget ?: 0 },
            lent = lent, gotBack = gotBack, borrowed = borrowed, paidBack = paidBack,
        )
    }

    /** Transactions of a month, newest first. */
    fun txnsOfMonth(data: AppData, month: YearMonth): List<Txn> =
        data.txns.filter { YearMonth.from(it.date) == month }.sortedWith(txnOrder).asReversed()
}
