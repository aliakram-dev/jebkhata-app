package com.jebkhata.app.share

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import com.jebkhata.app.domain.Money
import com.jebkhata.app.domain.StatementBuilder
import com.jebkhata.app.domain.StatementDoc
import java.io.File
import java.io.FileOutputStream

data class StatementOptions(val showReasons: Boolean = true, val showBalance: Boolean = true)

/**
 * Draws a statement onto an Android Canvas. The same drawing is used for the PNG image
 * and for each PDF page, so both look the same as the preview in the app.
 */
object StatementRenderer {
    private const val WIDTH = 1080
    private const val PAD = 72f
    private const val LINE_H = 150f
    private const val LINE_H_NO_REASON = 104f

    private val ink = 0xFF1C1B19.toInt()
    private val muted = 0xFF6B665B.toInt()
    private val brown = 0xFF9A4A12.toInt()
    private val green = 0xFF166B45.toInt()
    private val red = 0xFFA3261B.toInt()
    private val greenBg = 0xFFE5F1EA.toInt()
    private val redBg = 0xFFFBE5E2.toInt()
    private val grayBg = 0xFFEEEDE8.toInt()
    private val divider = 0xFFE4E1D8.toInt()

    private fun paint(size: Float, color: Int, bold: Boolean = false, align: Paint.Align = Paint.Align.LEFT) =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = size
            this.color = color
            typeface = Typeface.create(Typeface.SANS_SERIF, if (bold) Typeface.BOLD else Typeface.NORMAL)
            textAlign = align
        }

    private fun lineHeight(o: StatementOptions) = if (o.showReasons || o.showBalance) LINE_H else LINE_H_NO_REASON

    /** Height needed for [count] lines starting from the top of a page. */
    private fun headerHeight() = 430f
    private fun footerHeight() = 150f

    fun imageHeight(doc: StatementDoc, o: StatementOptions): Int =
        (headerHeight() + doc.lines.size.coerceAtLeast(1) * lineHeight(o) + footerHeight()).toInt()

    fun renderBitmap(doc: StatementDoc, o: StatementOptions): Bitmap {
        val bmp = Bitmap.createBitmap(WIDTH, imageHeight(doc, o), Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawColor(0xFFFFFFFF.toInt())
        var y = drawHeader(c, doc)
        if (doc.lines.isEmpty()) {
            c.drawText("No entries yet", PAD, y + 70f, paint(34f, muted))
            y += lineHeight(o)
        }
        doc.lines.forEach { y = drawLine(c, it, o, y) }
        drawFooter(c, doc, y)
        return bmp
    }

    fun writePng(doc: StatementDoc, o: StatementOptions, file: File) {
        val bmp = renderBitmap(doc, o)
        FileOutputStream(file).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bmp.recycle()
    }

    /** A4-shaped pages at the same width as the image. Long statements continue on more pages. */
    fun writePdf(doc: StatementDoc, o: StatementOptions, file: File) {
        val pageH = (WIDTH * 1.414f).toInt()
        val pdf = PdfDocument()
        var index = 0
        var pageNo = 1
        do {
            val page = pdf.startPage(PdfDocument.PageInfo.Builder(WIDTH, pageH, pageNo).create())
            val c = page.canvas
            var y = if (pageNo == 1) drawHeader(c, doc) else PAD + 20f
            if (doc.lines.isEmpty()) c.drawText("No entries yet", PAD, y + 70f, paint(34f, muted))
            while (index < doc.lines.size && y + lineHeight(o) + footerHeight() <= pageH) {
                y = drawLine(c, doc.lines[index], o, y)
                index++
            }
            if (index >= doc.lines.size) drawFooter(c, doc, y)
            else c.drawText("Continued on next page", WIDTH / 2f, pageH - PAD, paint(28f, muted, align = Paint.Align.CENTER))
            pdf.finishPage(page)
            pageNo++
        } while (index < doc.lines.size)
        FileOutputStream(file).use { pdf.writeTo(it) }
        pdf.close()
    }

    private fun drawHeader(c: Canvas, doc: StatementDoc): Float {
        var y = PAD + 50f
        c.drawText(doc.title, PAD, y, paint(54f, ink, bold = true))
        c.drawText(doc.dateLabel, WIDTH - PAD, y, paint(34f, muted, align = Paint.Align.RIGHT))
        y += 50f
        val box = RectF(PAD, y, WIDTH - PAD, y + 120f)
        val bg = when {
            doc.settled -> grayBg
            doc.friendOwes -> greenBg
            else -> redBg
        }
        val fg = when {
            doc.settled -> ink
            doc.friendOwes -> green
            else -> red
        }
        c.drawRoundRect(box, 28f, 28f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = bg })
        val headPaint = paint(36f, fg, bold = true)
        c.drawText(ellipsize(doc.headline, headPaint, box.width() - 64f), box.left + 32f, box.centerY() + 13f, headPaint)
        y = box.bottom + 60f
        c.drawLine(PAD, y, WIDTH - PAD, y, Paint().apply { color = divider; strokeWidth = 3f })
        return y + 10f
    }

    private fun drawLine(c: Canvas, line: com.jebkhata.app.domain.StatementLine, o: StatementOptions, top: Float): Float {
        val h = lineHeight(o)
        val titleY = top + 60f
        val titlePaint = paint(38f, ink, bold = true)
        c.drawText(ellipsize(line.title, titlePaint, WIDTH * 0.6f), PAD, titleY, titlePaint)
        c.drawText(Money.plain(line.amount), WIDTH - PAD, titleY, paint(38f, if (line.outgoing) brown else green, bold = true, align = Paint.Align.RIGHT))
        val subY = titleY + 48f
        if (o.showReasons && line.reason.isNotBlank()) {
            val rp = paint(32f, muted)
            c.drawText(ellipsize(line.reason, rp, WIDTH * 0.6f), PAD, subY, rp)
        }
        if (o.showBalance) {
            c.drawText(StatementBuilder.balanceLabel(line.balanceAfter), WIDTH - PAD, subY, paint(32f, muted, align = Paint.Align.RIGHT))
        }
        val bottom = top + h
        c.drawLine(PAD, bottom - 4f, WIDTH - PAD, bottom - 4f, Paint().apply { color = divider; strokeWidth = 2f })
        return bottom
    }

    private fun drawFooter(c: Canvas, doc: StatementDoc, top: Float) {
        val y = top + 30f
        c.drawLine(PAD, y, WIDTH - PAD, y, Paint().apply {
            color = divider; strokeWidth = 3f; pathEffect = DashPathEffect(floatArrayOf(12f, 10f), 0f)
        })
        c.drawText(doc.footer, WIDTH / 2f, y + 70f, paint(30f, muted, align = Paint.Align.CENTER))
    }

    private fun ellipsize(text: String, p: Paint, maxWidth: Float): String {
        if (p.measureText(text) <= maxWidth) return text
        var end = text.length
        while (end > 0 && p.measureText(text.substring(0, end) + "…") > maxWidth) end--
        return text.substring(0, end) + "…"
    }
}
