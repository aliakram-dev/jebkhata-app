package com.jebkhata.app.data

import android.content.Context
import java.security.MessageDigest
import java.security.SecureRandom

/** Small settings: the user's name, whether setup is done, and the app lock PIN (stored only as a hash). */
class Prefs(context: Context) {
    private val sp = context.getSharedPreferences("jebkhata", Context.MODE_PRIVATE)

    var userName: String
        get() = sp.getString("user_name", "").orEmpty()
        set(value) = sp.edit().putString("user_name", value.trim()).apply()

    var setupDone: Boolean
        get() = sp.getBoolean("setup_done", false)
        set(value) = sp.edit().putBoolean("setup_done", value).apply()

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
