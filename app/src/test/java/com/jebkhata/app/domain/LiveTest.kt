package com.jebkhata.app.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class LiveTest {
    private val ali = Person(7, "Ali", "")
    private val day = LocalDate.of(2026, 12, 20)
    private fun shared(id: String, by: String, gave: Boolean, amount: Long, at: Long = 1) = SharedEntry(id, by, gave, amount, "", day, at)
    /** Applies a plan the way the database would. */
    private fun applied(local: List<UdhaarEntry>, plan: Live.Plan): List<UdhaarEntry> {
        val saved = plan.save.mapIndexed { i, e -> if (e.id == 0L) e.copy(id = 100L + i) else e }
        return local.filter { l -> l.id !in plan.delete && saved.none { it.id == l.id } } + saved
    }

    @Test
    fun codeIsReadFromLinksMessagesAndTyping() {
        val code = Live.newCode()
        assertEquals(10, code.length)
        listOf(
            code, code.lowercase(), " ${Live.showCode(code)} ", Live.link(code), Live.link(code) + "/", Live.link(code) + "?x=1",
            "jebkhata://join/$code", Live.inviteText("Ahmed", code),
        ).forEach { assertEquals(it, code, Live.readCode(it)) }
        listOf("", "hello", "ABC", "https://example.com/", "ABCDEFGHJ0", code + "A").forEach { assertNull(it, Live.readCode(it)) }
    }

    @Test
    fun whatTheyGaveIsWhatIGot() {
        val plan = Live.plan(ali, "me", emptyList(), listOf(shared("1", "ali", true, 2000), shared("2", "ali", false, 500, 2), shared("3", "me", true, 100, 3)))
        assertEquals(listOf(UdhaarKind.GOT, UdhaarKind.GAVE, UdhaarKind.GAVE), plan.save.map { it.kind })
        assertEquals(listOf(false, false, true), plan.save.map { it.mine })
        assertEquals(listOf("Ali gave you Rs 2,000", "Ali got Rs 500 from you"), plan.alerts)
    }

    @Test
    fun bothSidesAlwaysHaveOppositeBalances() {
        val all = listOf(shared("1", "ali", true, 2000), shared("2", "me", true, 300, 2), shared("3", "ali", false, 50, 3), shared("4", "me", false, 75, 4))
        val mine = Live.plan(ali, "me", emptyList(), all).save
        val theirs = Live.plan(ali, "ali", emptyList(), all).save
        assertEquals(-1725L, Ledger.net(mine))
        assertEquals(1725L, Ledger.net(theirs))
    }

    @Test
    fun theSameDataTwiceChangesAndSaysNothing() {
        val remote = listOf(shared("1", "ali", true, 2000), shared("2", "me", true, 100, 2).copy(disputed = true))
        val local = applied(emptyList(), Live.plan(ali, "me", emptyList(), remote))
        assertEquals(Live.Plan(emptyList(), emptyList(), emptyList()), Live.plan(ali, "me", local, remote))
    }

    @Test
    fun editDisputeAndDeleteAreTold() {
        val first = listOf(shared("1", "ali", true, 2000), shared("2", "me", true, 100, 2))
        val local = applied(emptyList(), Live.plan(ali, "me", emptyList(), first))
        val plan = Live.plan(ali, "me", local, listOf(first[0].copy(amount = 1500), first[1].copy(disputed = true)))
        assertEquals(listOf("Ali changed an entry to Rs 1,500", "Ali says your Rs 100 entry is not correct"), plan.alerts)

        val gone = Live.plan(ali, "me", local, first.map { it.copy(deleted = true) })
        assertEquals(local.map { it.id }.toSet(), gone.delete.toSet())
        assertEquals(listOf("Ali removed an entry of Rs 2,000"), gone.alerts)
    }

    @Test
    fun myAccountChoiceSurvivesAndUnsentEntriesStay() {
        val mine = UdhaarEntry(1, 7, UdhaarKind.GAVE, 100, "", 3, day, 1, "a")
        val unsent = UdhaarEntry(2, 7, UdhaarKind.GAVE, 50, "", 3, day, 2, "b")
        val plan = Live.plan(ali, "me", listOf(mine, unsent), listOf(shared("a", "me", true, 120)))
        assertEquals(3L, plan.save.single().accountId)
        assertTrue(plan.delete.isEmpty())
    }

    @Test
    fun joiningSaysOneLineNotTwenty() {
        val plan = Live.plan(ali, "me", emptyList(), (1..20).map { shared("$it", "ali", true, 10, it.toLong()) })
        assertEquals(listOf("Ali shared 20 entries with you"), plan.alerts)
    }

    @Test
    fun whatsAppTextSaysWhoOwesWhom() {
        assertEquals(
            "Hi Ahmed, I added this to our udhaar: I gave you Rs 500 for lunch on Dec 20. You owe me Rs 1,500 in total now.\n- Ali",
            Live.entryText("Ahmed", UdhaarKind.GAVE, 500, "lunch", day, 1500, "Ali"),
        )
    }
}
