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
import org.junit.Test
import java.time.LocalDate

class CloudCodecTest {
    private val data = AppData(
        categories = listOf(
            Category(1, "Food", TxnType.EXPENSE, "food", "orange", budget = 3000, sortOrder = 0),
            Category(2, "Pocket money", TxnType.INCOME, "wallet", "green", sortOrder = 1),
            Category(3, "Lost udhaar", TxnType.EXPENSE, "lost", "brown", isSystem = true, sortOrder = 2),
        ),
        accounts = listOf(Account(1, "Cash"), Account(2, "JazzCash")),
        txns = listOf(
            Txn(1, TxnType.INCOME, 10_000, 2, 1, "From abbu", LocalDate.of(2026, 12, 1), 11),
            Txn(2, TxnType.EXPENSE, 750, 1, null, "Biryani", LocalDate.of(2026, 12, 15), 12),
            Txn(3, TxnType.EXPENSE, 500, 3, null, "Udhaar Bilal won't return", LocalDate.of(2026, 12, 16), 13, linkedUdhaarId = 3),
        ),
        people = listOf(
            Person(1, "Ahmed", "0300 1234567", LocalDate.of(2026, 12, 25), 5),
            Person(2, "Bilal", "", null, 6),
        ),
        udhaar = listOf(
            UdhaarEntry(1, 1, UdhaarKind.GAVE, 2000, "fee short", 2, LocalDate.of(2026, 12, 2), 6),
            UdhaarEntry(2, 2, UdhaarKind.GAVE, 500, "", null, LocalDate.of(2026, 12, 3), 7),
            UdhaarEntry(3, 2, UdhaarKind.WRITE_OFF, 500, "Written off", null, LocalDate.of(2026, 12, 16), 13),
        ),
    )

    /** Groups documents the way they come back from Firestore: collection -> (id -> document). */
    private fun grouped(docs: Map<Pair<String, Long>, Doc>): Map<String, Map<Long, Doc>> =
        docs.entries.groupBy({ it.key.first }, { it.key.second to it.value }).mapValues { it.value.toMap() }

    @Test
    fun roundTripKeepsEverything() {
        assertEquals(data, CloudCodec.fromDocs(grouped(CloudCodec.docs(data))))
    }

    @Test
    fun readsWholeNumbersOfAnyType() {
        // Firestore may hand numbers back as Int or Long. Both must work.
        val docs = CloudCodec.docs(data).mapValues { (_, doc) ->
            doc.mapValues { (_, v) -> if (v is Long) v.toInt() else v }
        }
        assertEquals(data, CloudCodec.fromDocs(grouped(docs)))
    }

    @Test
    fun noChangesMeansNothingToSend() {
        assertTrue(CloudCodec.diff(data, data).isEmpty)
    }

    @Test
    fun firstUploadSendsEveryRow() {
        val changes = CloudCodec.diff(AppData(), data)
        assertEquals(3 + 2 + 3 + 2 + 3, changes.sets.size)
        assertTrue(changes.deletes.isEmpty())
    }

    @Test
    fun editSendsOnlyThatRow() {
        val edited = data.copy(txns = data.txns.map { if (it.id == 2L) it.copy(amount = 800) else it })
        val changes = CloudCodec.diff(data, edited)
        assertEquals(setOf(CloudCodec.TXNS to 2L), changes.sets.keys)
        assertEquals(800L, changes.sets.getValue(CloudCodec.TXNS to 2L)["amount"])
        assertTrue(changes.deletes.isEmpty())
    }

    @Test
    fun deletingAPersonDeletesTheirRowsOnline() {
        // On the phone, deleting Bilal also removes his entries and his Lost udhaar expense.
        val after = data.copy(
            people = data.people.filter { it.id != 2L },
            udhaar = data.udhaar.filter { it.personId != 2L },
            txns = data.txns.filter { it.linkedUdhaarId == null },
        )
        val changes = CloudCodec.diff(data, after)
        assertTrue(changes.sets.isEmpty())
        assertEquals(
            setOf(CloudCodec.PEOPLE to 2L, CloudCodec.UDHAAR to 2L, CloudCodec.UDHAAR to 3L, CloudCodec.TXNS to 3L),
            changes.deletes,
        )
    }

    @Test(expected = CloudCodec.BadCloudData::class)
    fun damagedDataGivesAPlainError() {
        CloudCodec.fromDocs(mapOf(CloudCodec.TXNS to mapOf(1L to mapOf("type" to "NOT_A_TYPE"))))
    }
}
