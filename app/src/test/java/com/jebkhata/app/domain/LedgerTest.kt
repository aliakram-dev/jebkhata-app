package com.jebkhata.app.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth

class LedgerTest {
    private val dec = YearMonth.of(2026, 12)
    private fun d(day: Int) = LocalDate.of(2026, 12, day)

    private val food = Category(1, "Food", TxnType.EXPENSE, "food", "orange", budget = 3000)
    private val rides = Category(2, "Rides", TxnType.EXPENSE, "rides", "blue", budget = 500)
    private val uni = Category(3, "Uni", TxnType.EXPENSE, "uni", "purple")
    private val lost = Category(4, LOST_UDHAAR_CATEGORY, TxnType.EXPENSE, "lost", "gray", isSystem = true)
    private val pocket = Category(10, "Pocket money", TxnType.INCOME, "wallet", "green")

    private val ahmed = Person(1, "Ahmed", "0300 1234567", dueDate = d(25))
    private val sara = Person(2, "Sara", "", dueDate = d(15))
    private val hamza = Person(3, "Hamza", "")

    private var nextId = 100L
    private fun txn(type: TxnType, amount: Long, cat: Category, day: Int, month: Int = 12) =
        Txn(nextId++, type, amount, cat.id, 1, "", LocalDate.of(2026, month, day), nextId)

    private fun u(p: Person, kind: UdhaarKind, amount: Long, day: Int, reason: String = "", month: Int = 12) =
        UdhaarEntry(nextId++, p.id, kind, amount, reason, 1, LocalDate.of(2026, month, day), nextId)

    /** The numbers from the final design: Rs 7,000 spendable. */
    private fun designData() = AppData(
        categories = listOf(food, rides, uni, lost, pocket),
        txns = listOf(
            txn(TxnType.INCOME, 10_000, pocket, 1),
            txn(TxnType.EXPENSE, 750, food, 15),
            txn(TxnType.EXPENSE, 450, rides, 14),
            txn(TxnType.EXPENSE, 300, uni, 16),
        ),
        people = listOf(ahmed, sara, hamza),
        udhaar = listOf(
            u(ahmed, UdhaarKind.GAVE, 1000, 2, "Bike fuel"),
            u(ahmed, UdhaarKind.GOT, 1000, 8),
            u(ahmed, UdhaarKind.GAVE, 2000, 16, "fee short"),
            u(sara, UdhaarKind.GOT, 500, 10, "books"),
            u(hamza, UdhaarKind.GAVE, 300, 1, month = 12),
            u(hamza, UdhaarKind.GOT, 300, 6),
        ),
    )

    @Test fun designSpendableIs7000() {
        val s = Ledger.spendable(designData(), dec)
        assertEquals(0, s.carried)
        assertEquals(10_000, s.income)
        assertEquals(1_500, s.spent)
        assertEquals(2_000, s.withFriends)
        assertEquals(500, s.youOwe)
        assertEquals(7_000, s.spendable)
        assertEquals(7_000, Ledger.spendableAll(designData()))
    }

    /** The worked example from the product structure doc, step by step. */
    @Test fun workedExampleFromDoc() {
        var data = AppData(categories = listOf(food, lost, pocket), people = listOf(ahmed))
        data = data.copy(txns = listOf(txn(TxnType.INCOME, 10_000, pocket, 1)))
        assertEquals(10_000, Ledger.spendable(data, dec).spendable)

        data = data.copy(udhaar = listOf(u(ahmed, UdhaarKind.GAVE, 2000, 2)))
        Ledger.spendable(data, dec).let { assertEquals(8_000, it.spendable); assertEquals(2_000, it.withFriends); assertEquals(0, it.spent) }

        data = data.copy(txns = data.txns + txn(TxnType.EXPENSE, 1500, food, 3))
        Ledger.spendable(data, dec).let { assertEquals(6_500, it.spendable); assertEquals(1_500, it.spent) }

        data = data.copy(udhaar = data.udhaar + u(ahmed, UdhaarKind.GOT, 1000, 4))
        Ledger.spendable(data, dec).let { assertEquals(7_500, it.spendable); assertEquals(1_000, it.withFriends) }

        // Write off: a WRITE_OFF entry plus a Lost udhaar expense of the same amount.
        val w = u(ahmed, UdhaarKind.WRITE_OFF, 1000, 5)
        data = data.copy(udhaar = data.udhaar + w, txns = data.txns + txn(TxnType.EXPENSE, 1000, lost, 5).copy(linkedUdhaarId = w.id))
        Ledger.spendable(data, dec).let {
            assertEquals(7_500, it.spendable)
            assertEquals(0, it.withFriends)
            assertEquals(2_500, it.spent)
        }
    }

    @Test fun carriedOverFromLastMonth() {
        val data = AppData(
            categories = listOf(food, pocket),
            txns = listOf(txn(TxnType.INCOME, 5000, pocket, 1, month = 11), txn(TxnType.EXPENSE, 1000, food, 20, month = 11), txn(TxnType.INCOME, 2000, pocket, 1)),
            people = listOf(ahmed),
            udhaar = listOf(u(ahmed, UdhaarKind.GAVE, 500, 25, month = 11)),
        )
        val dec = Ledger.spendable(data, dec)
        assertEquals(4000, dec.carried)
        assertEquals(500, dec.withFriends)
        assertEquals(5500, dec.spendable)
        val nov = Ledger.spendable(data, YearMonth.of(2026, 11))
        assertEquals(3500, nov.spendable)
    }

    @Test fun entryCrossingZeroIsSplit() {
        val views = Ledger.entryViews(listOf(u(sara, UdhaarKind.GOT, 500, 1), u(sara, UdhaarKind.GAVE, 700, 2)))
        assertEquals(Flow.BORROW, views[0].flow)
        assertEquals(500, views[0].borrowed)
        assertEquals(Flow.PAY_BACK, views[1].flow)
        assertEquals(500, views[1].paidBack)
        assertEquals(200, views[1].lent)
        assertEquals(200, views[1].balanceAfter)
    }

    @Test fun peopleOrderAndStatus() {
        val list = Ledger.peopleSummaries(designData(), d(17))
        assertEquals(listOf("Sara", "Ahmed", "Hamza"), list.map { it.person.name })
        val saraS = list[0]
        assertEquals(PersonStatus.I_OWE, saraS.status)
        assertTrue(saraS.overdue)
        assertEquals("books", saraS.latestReason)
        val ahmedS = list[1]
        assertEquals(2000, ahmedS.net)
        assertEquals(3000, ahmedS.totalGave)
        assertEquals(1000, ahmedS.totalGot)
        assertEquals(d(16), ahmedS.openSince)
        assertEquals("fee short", ahmedS.latestReason)
        assertEquals(PersonStatus.SETTLED, list[2].status)
        assertNull(list[2].dueDate)
        assertEquals(2000, Ledger.withFriends(list))
        assertEquals(500, Ledger.youOwe(list))
        assertEquals("Sara", Ledger.reminder(list)?.person?.name)
    }

    @Test fun feedDayTotalsSkipUdhaar() {
        val feed = Ledger.feed(designData(), dec)
        val dec16 = feed.first { it.date == d(16) }
        assertEquals(-300, dec16.total)
        assertEquals(2, dec16.items.size)
        assertEquals(d(16), feed.first().date)
    }

    @Test fun monthStatsMatchDesign() {
        val s = Ledger.monthStats(designData(), dec)
        assertEquals(1500, s.spent)
        assertEquals(3500, s.budgetTotal)
        assertEquals(2000, s.leftToSpend)
        assertEquals(listOf("Food", "Rides", "Uni"), s.byCategory.map { it.category.name })
        assertEquals(50L, s.byCategory.first { it.category == rides }.left)
        assertEquals(3300, s.lent) // Ahmed 3,000 + Hamza 300
        assertEquals(1300, s.gotBack)
        assertEquals(500, s.borrowed)
    }

    @Test fun statementWording() {
        val data = designData()
        val doc = StatementBuilder.build(ahmed, data.entriesOf(ahmed.id), "Ali", d(17))
        assertEquals("Ahmed will give Ali Rs 2,000 · due Dec 25", doc.headline)
        assertEquals(listOf("Dec 2 · Ali gave", "Dec 8 · Ahmed paid back", "Dec 16 · Ali gave"), doc.lines.map { it.title })
        assertEquals(listOf(1000L, 0L, 2000L), doc.lines.map { it.balanceAfter })
        val saraDoc = StatementBuilder.build(sara, data.entriesOf(sara.id), "Ali", d(17))
        assertEquals("Ali will give Sara Rs 500 · due Dec 15", saraDoc.headline)
        assertEquals("Dec 10 · Sara gave", saraDoc.lines.single().title)
    }
}
