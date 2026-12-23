package com.jebkhata.app.data

import android.content.Context
import java.security.MessageDigest
import java.security.SecureRandom

/** Small settings: the user's name, whether setup is done, the linked account and the app lock PIN (stored only as a hash). */
class Prefs(context: Context) {
    private val sp = context.getSharedPreferences("jebkhata", Context.MODE_PRIVATE)

    var userName: String
        get() = sp.getString("user_name", "").orEmpty()
        set(value) = sp.edit().putString("user_name", value.trim()).apply()

    var setupDone: Boolean
        get() = sp.getBoolean("setup_done", false)
        set(value) = sp.edit().putBoolean("setup_done", value).apply()

    /** The account this phone's data belongs to, or null. Changes are copied online only to that account. */
    var cloudUid: String?
        get() = sp.getString("cloud_uid", null)
        set(value) = sp.edit().apply { if (value == null) remove("cloud_uid") else putString("cloud_uid", value) }.apply()

    /** When a change last reached the internet, in milliseconds, or 0. */
    var cloudLastSaved: Long
        get() = sp.getLong("cloud_last_saved", 0)
        set(value) = sp.edit().putLong("cloud_last_saved", value).apply()

    /** The code of an invite link that was opened before the app was ready for it (not signed in yet, or locked). */
    var pendingInvite: String?
        get() = sp.getString("pending_invite", null)
        set(value) = sp.edit().apply { if (value == null) remove("pending_invite") else putString("pending_invite", value) }.apply()

    /** Forgets everything about the person using the app: name, setup, PIN and account. Used on sign-out. */
    fun clearUserData() {
        sp.edit()
            .remove("user_name").remove("setup_done")
            .remove("pin_salt").remove("pin_hash")
            .remove("cloud_uid").remove("cloud_last_saved")
            .apply()
    }

    val hasPin: Boolean get() = sp.contains("pin_hash")

    fun setPin(pin: String) {
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }.toHex()
        sp.edit().putString("pin_salt", salt).putString("pin_hash", hash(salt, pin)).apply()
    }

    fun clearPin() {
        sp.edit().remove("pin_salt").remove("pin_hash").apply()
    }

    fun checkPin(pin: String): Boolean {
        val salt = sp.getString("pin_salt", null) ?: return true
        return sp.getString("pin_hash", null) == hash(salt, pin)
    }

    private fun hash(salt: String, pin: String): String =
        MessageDigest.getInstance("SHA-256").digest("$salt:$pin".toByteArray()).toHex()

    private fun ByteArray.toHex() = joinToString("") { "%02x".format(it) }
}
