package com.jebkhata.app.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class MoneyTest {
    @Test fun formatting() {
        assertEquals("7,000", Money.plain(7000))
        assertEquals("1,234,567", Money.plain(1_234_567))
        assertEquals("0", Money.plain(0))
        assertEquals("Rs 450", Money.rs(450))
        assertEquals("\u2212Rs 500", Money.rs(-500))
        assertEquals("+Rs 1,500", Money.signedRs(1500))
        assertEquals("\u2212250", Money.signed(-250))
    }

    @Test fun parsing() {
        assertEquals(450L, Money.parse("450"))
        assertEquals(400L, Money.parse("250+150"))
        assertEquals(350L, Money.parse("250 + 150 - 50"))
        assertEquals(1000L, Money.parse("1,000"))
        assertNull(Money.parse(""))
        assertNull(Money.parse("12a"))
        assertNull(Money.parse("250+"))
        assertNull(Money.parse("-50"))
        assertTrue(Money.isExpression("250+150"))
        assertFalse(Money.isExpression("250"))
    }

    @Test fun whatsAppNumbers() {
        assertEquals("923001234567", StatementBuilder.whatsAppNumber("0300 1234567"))
        assertEquals("923001234567", StatementBuilder.whatsAppNumber("+92 300 1234567"))
        assertEquals("923001234567", StatementBuilder.whatsAppNumber("3001234567"))
        assertEquals("96891234567", StatementBuilder.whatsAppNumber("+968 9123 4567"))
        assertNull(StatementBuilder.whatsAppNumber("123"))
    }

    @Test fun dateLabels() {
        val today = LocalDate.of(2026, 12, 17)
        assertEquals("TODAY · DEC 17", Dates.dayHeader(today, today))
        assertEquals("YESTERDAY · DEC 16", Dates.dayHeader(today.minusDays(1), today))
        assertEquals("TUE · DEC 15", Dates.dayHeader(today.minusDays(2), today))
        assertEquals("Today, Dec 17", Dates.pickerLabel(today, today))
        assertTrue(Dates.isThisWeek(LocalDate.of(2026, 12, 20), today))
        assertFalse(Dates.isThisWeek(LocalDate.of(2026, 12, 21), today))
    }
}
