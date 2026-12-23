package com.jebkhata.app.domain

import java.time.LocalDate

// Plain data classes. No Android code here, so all money rules can be unit tested.
// Money is always whole rupees stored as Long. Never use Double for money.

enum class TxnType { EXPENSE, INCOME }

/** GAVE = "Diye" (money left you), GOT = "Liye" (money came to you), WRITE_OFF = forgiven. */
enum class UdhaarKind { GAVE, GOT, WRITE_OFF }

data class Category(
    val id: Long,
    val name: String,
    val type: TxnType,
    val icon: String,
    val color: String,
    /** Monthly budget in rupees, or null when no budget is set. Only used for expenses. */
    val budget: Long? = null,
    /** System categories (like "Lost udhaar") are made by the app and hidden from the picker. */
    val isSystem: Boolean = false,
    val sortOrder: Int = 0,
)

data class Account(val id: Long, val name: String)

data class Txn(
    val id: Long,
    val type: TxnType,
    val amount: Long,
    val categoryId: Long,
    val accountId: Long?,
    val note: String,
    val date: LocalDate,
    val createdAt: Long,
    /** Set only on the "Lost udhaar" expense that a write off creates. */
    val linkedUdhaarId: Long? = null,
)

data class Person(
    val id: Long,
    val name: String,
    val phone: String,
    val dueDate: LocalDate? = null,
    val createdAt: Long = 0,
    /** The live khata shared with this person, or null when their udhaar is only on this side. */
    val khataId: String? = null,
    /** True once they joined the khata, false while the invite is waiting. */
    val khataLive: Boolean = false,
)

data class UdhaarEntry(
    val id: Long,
    val personId: Long,
    val kind: UdhaarKind,
    val amount: Long,
    val reason: String,
    val accountId: Long?,
    val date: LocalDate,
    val createdAt: Long,
    /** Id of this entry in the live khata, or null when it isn't shared. */
    val sharedId: String? = null,
    /** False when the other person added it. Only the person who added an entry can change it. */
    val mine: Boolean = true,
    /** The person who didn't add it marked it "Not correct". */
    val disputed: Boolean = false,
)

/** Everything the app stores, loaded in one go. A personal ledger is small, so this is cheap. */
data class AppData(
    val categories: List<Category> = emptyList(),
    val accounts: List<Account> = emptyList(),
    val txns: List<Txn> = emptyList(),
    val people: List<Person> = emptyList(),
    val udhaar: List<UdhaarEntry> = emptyList(),
) {
    private val categoryById by lazy { categories.associateBy { it.id } }
    private val accountById by lazy { accounts.associateBy { it.id } }
    private val personById by lazy { people.associateBy { it.id } }

    fun category(id: Long): Category? = categoryById[id]
    fun account(id: Long?): Account? = id?.let { accountById[it] }
    fun person(id: Long): Person? = personById[id]
    fun entriesOf(personId: Long): List<UdhaarEntry> = udhaar.filter { it.personId == personId }
}

/** Name of the expense category that a write off is booked into. */
const val LOST_UDHAAR_CATEGORY = "Lost udhaar"
