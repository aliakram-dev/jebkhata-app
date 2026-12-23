package com.jebkhata.app.data

import com.jebkhata.app.domain.Account
import com.jebkhata.app.domain.AppData
import com.jebkhata.app.domain.Category
import com.jebkhata.app.domain.Person
import com.jebkhata.app.domain.Txn
import com.jebkhata.app.domain.TxnType
import com.jebkhata.app.domain.UdhaarEntry
import com.jebkhata.app.domain.UdhaarKind
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate

/** Backup file format: one JSON file with every table. Easy to read and to restore. */
object Backup {
    private const val FORMAT = 1

    fun toJson(data: AppData, userName: String): String {
        val root = JSONObject()
        root.put("app", "JebKhata")
        root.put("format", FORMAT)
        root.put("userName", userName)
        root.put("categories", JSONArray().apply {
            data.categories.forEach {
                put(JSONObject().put("id", it.id).put("name", it.name).put("type", it.type.name)
                    .put("icon", it.icon).put("color", it.color).put("budget", it.budget ?: JSONObject.NULL)
                    .put("isSystem", it.isSystem).put("sortOrder", it.sortOrder))
            }
        })
        root.put("accounts", JSONArray().apply {
            data.accounts.forEach { put(JSONObject().put("id", it.id).put("name", it.name)) }
        })
        root.put("people", JSONArray().apply {
            data.people.forEach {
                put(JSONObject().put("id", it.id).put("name", it.name).put("phone", it.phone)
                    .put("dueDate", it.dueDate?.toString() ?: JSONObject.NULL).put("createdAt", it.createdAt)
                    .put("khataId", it.khataId ?: JSONObject.NULL).put("khataLive", it.khataLive))
            }
        })
        root.put("udhaar", JSONArray().apply {
            data.udhaar.forEach {
                put(JSONObject().put("id", it.id).put("personId", it.personId).put("kind", it.kind.name)
                    .put("amount", it.amount).put("reason", it.reason).put("accountId", it.accountId ?: JSONObject.NULL)
                    .put("date", it.date.toString()).put("createdAt", it.createdAt)
                    .put("sharedId", it.sharedId ?: JSONObject.NULL).put("mine", it.mine).put("disputed", it.disputed))
            }
        })
        root.put("txns", JSONArray().apply {
            data.txns.forEach {
                put(JSONObject().put("id", it.id).put("type", it.type.name).put("amount", it.amount)
                    .put("categoryId", it.categoryId).put("accountId", it.accountId ?: JSONObject.NULL)
                    .put("note", it.note).put("date", it.date.toString()).put("createdAt", it.createdAt)
                    .put("linkedUdhaarId", it.linkedUdhaarId ?: JSONObject.NULL))
            }
        })
        return root.toString(2)
    }

    class BadBackup(message: String) : Exception(message)

    /** Reads a backup file. Throws [BadBackup] with a plain message when the file is wrong. */
    fun fromJson(text: String): Pair<AppData, String> {
        val root = try { JSONObject(text) } catch (e: Exception) { throw BadBackup("This file is not a JebKhata backup.") }
        if (root.optString("app") != "JebKhata") throw BadBackup("This file is not a JebKhata backup.")
        if (root.optInt("format") > FORMAT) throw BadBackup("This backup is from a newer version of the app. Update the app first.")
        try {
            val data = AppData(
                categories = root.getJSONArray("categories").objects().map {
                    Category(it.getLong("id"), it.getString("name"), TxnType.valueOf(it.getString("type")),
                        it.getString("icon"), it.getString("color"), it.optLongOrNull("budget"),
                        it.optBoolean("isSystem"), it.optInt("sortOrder"))
                },
                accounts = root.getJSONArray("accounts").objects().map { Account(it.getLong("id"), it.getString("name")) },
                people = root.getJSONArray("people").objects().map {
                    Person(it.getLong("id"), it.getString("name"), it.optString("phone"),
                        it.optStringOrNull("dueDate")?.let(LocalDate::parse), it.optLong("createdAt"),
                        it.optStringOrNull("khataId"), it.optBoolean("khataLive"))
                },
                udhaar = root.getJSONArray("udhaar").objects().map {
                    UdhaarEntry(it.getLong("id"), it.getLong("personId"), UdhaarKind.valueOf(it.getString("kind")),
                        it.getLong("amount"), it.optString("reason"), it.optLongOrNull("accountId"),
                        LocalDate.parse(it.getString("date")), it.optLong("createdAt"),
                        it.optStringOrNull("sharedId"), it.optBoolean("mine", true), it.optBoolean("disputed"))
                },
                txns = root.getJSONArray("txns").objects().map {
                    Txn(it.getLong("id"), TxnType.valueOf(it.getString("type")), it.getLong("amount"),
                        it.getLong("categoryId"), it.optLongOrNull("accountId"), it.optString("note"),
                        LocalDate.parse(it.getString("date")), it.optLong("createdAt"), it.optLongOrNull("linkedUdhaarId"))
                },
            )
            return data to root.optString("userName")
        } catch (e: Exception) {
            throw BadBackup("This backup file is damaged and can't be read.")
        }
    }

    private fun JSONArray.objects(): List<JSONObject> = (0 until length()).map { getJSONObject(it) }
    private fun JSONObject.optLongOrNull(key: String): Long? = if (isNull(key)) null else getLong(key)
    private fun JSONObject.optStringOrNull(key: String): String? = if (isNull(key)) null else getString(key)
}
