package com.jebkhata.app.share

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.core.content.FileProvider
import com.jebkhata.app.domain.StatementDoc
import java.io.File

/**
 * Sends statements and reminders. WhatsApp has no official way to drop a file straight into
 * one chosen chat, so we open WhatsApp with the file attached and the user picks the chat.
 * If WhatsApp is not installed, the normal Android share sheet opens instead.
 */
object Sharer {
    private val whatsAppPackages = listOf("com.whatsapp", "com.whatsapp.w4b")

    enum class Format { IMAGE, PDF }

    fun shareStatement(context: Context, doc: StatementDoc, options: StatementOptions, format: Format, personName: String) {
        val dir = File(context.cacheDir, "statements").apply { mkdirs() }
        // Old files are removed so the cache doesn't grow.
        dir.listFiles()?.forEach { it.delete() }
        val safeName = personName.filter { it.isLetterOrDigit() }.ifEmpty { "friend" }
        val file: File
        val mime: String
        try {
            if (format == Format.IMAGE) {
                file = File(dir, "udhaar-$safeName.png")
                StatementRenderer.writePng(doc, options, file)
                mime = "image/png"
            } else {
                file = File(dir, "udhaar-$safeName.pdf")
                StatementRenderer.writePdf(doc, options, file)
                mime = "application/pdf"
            }
        } catch (e: Exception) {
            Toast.makeText(context, "Couldn't make the statement file.", Toast.LENGTH_LONG).show()
            return
        }
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
        val send = Intent(Intent.ACTION_SEND).apply {
            type = mime
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_TEXT, doc.headline)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        openWhatsAppOrShare(context, send, "Share statement")
    }

    /** Opens a chat with the friend's number and a ready reminder. The user presses send in WhatsApp. */
    fun sendReminder(context: Context, waNumber: String?, text: String) {
        if (waNumber != null) {
            val chat = Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/$waNumber?text=${Uri.encode(text)}"))
            try {
                context.startActivity(chat)
                return
            } catch (_: ActivityNotFoundException) {
                // No app can open the link. Fall back to plain sharing below.
            }
        }
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, text)
        }
        openWhatsAppOrShare(context, send, "Send reminder")
    }

    private fun openWhatsAppOrShare(context: Context, send: Intent, title: String) {
        for (pkg in whatsAppPackages) {
            try {
                context.startActivity(Intent(send).setPackage(pkg))
                return
            } catch (_: ActivityNotFoundException) {
                // Try the next one.
            }
        }
        try {
            context.startActivity(Intent.createChooser(send, title))
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(context, "No app on this phone can share this.", Toast.LENGTH_LONG).show()
        }
    }
}
