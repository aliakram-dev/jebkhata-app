package com.jebkhata.app.data

import com.jebkhata.app.domain.Account
import com.jebkhata.app.domain.AppData
import com.jebkhata.app.domain.Category
import com.jebkhata.app.domain.Person
import com.jebkhata.app.domain.Txn
import com.jebkhata.app.domain.TxnType
import com.jebkhata.app.domain.UdhaarEntry
import com.jebkhata.app.domain.UdhaarKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.time.LocalDate

class BackupTest {
    private val data = AppData(
        categories = listOf(
            Category(1, "Food", TxnType.EXPENSE, "food", "orange", budget = 3000),
            Category(2, "Pocket money", TxnType.INCOME, "wallet", "green"),
        ),
        accounts = listOf(Account(1, "Cash"), Account(2, "JazzCash")),
        txns = listOf(
            Txn(1, TxnType.INCOME, 10_000, 2, 1, "From abbu", LocalDate.of(2026, 12, 1), 11),
            Txn(2, TxnType.EXPENSE, 750, 1, null, "Biryani \"special\"", LocalDate.of(2026, 12, 15), 12),
        ),
        people = listOf(Person(1, "Ahmed", "0300 1234567", LocalDate.of(2026, 12, 25), 5)),
        udhaar = listOf(UdhaarEntry(1, 1, UdhaarKind.GAVE, 2000, "fee short", 2, LocalDate.of(2026, 12, 2), 6)),
    )

    @Test
    fun roundTripKeepsEverything() {
        val (back, name) = Backup.fromJson(Backup.toJson(data, "Ali"))
        assertEquals("Ali", name)
        assertEquals(data, back)
    }

    @Test
    fun rejectsOtherFiles() {
        for (bad in listOf("", "hello", "{}", "{\"app\":\"Other\",\"format\":1}")) {
            try {
                Backup.fromJson(bad)
                fail("Should reject: $bad")
            } catch (e: Backup.BadBackup) {
                assertTrue(e.message!!.isNotBlank())
            }
        }
    }
}
