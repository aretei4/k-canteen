package com.kps.kcanteen.print

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import java.io.ByteArrayOutputStream

/**
 * Turns a Slip into ESC/POS bytes.
 *
 * Plain lines go out as text in the printer's own font, which is fast. Lines
 * holding Odia (or any non-Latin script) are drawn to a 1-bit bitmap and sent
 * as a raster strip, because no thermal printer has an Odia code page.
 */
object EscPos {

    private val ESC = 0x1B.toByte()
    private val GS = 0x1D.toByte()
    private val LF = 0x0A.toByte()

    val INIT = byteArrayOf(ESC, '@'.code.toByte())
    val ALIGN_LEFT = byteArrayOf(ESC, 'a'.code.toByte(), 0)
    val ALIGN_CENTER = byteArrayOf(ESC, 'a'.code.toByte(), 1)
    val ALIGN_RIGHT = byteArrayOf(ESC, 'a'.code.toByte(), 2)
    val BOLD_ON = byteArrayOf(ESC, 'E'.code.toByte(), 1)
    val BOLD_OFF = byteArrayOf(ESC, 'E'.code.toByte(), 0)
    val SIZE_NORMAL = byteArrayOf(GS, '!'.code.toByte(), 0x00)
    val SIZE_DOUBLE = byteArrayOf(GS, '!'.code.toByte(), 0x11)
    val CUT = byteArrayOf(GS, 'V'.code.toByte(), 0x42, 0x00)
    val FEED3 = byteArrayOf(ESC, 'd'.code.toByte(), 0x03)
    /** CP437 — the safest default across cheap Indian thermal printers. */
    val CODEPAGE = byteArrayOf(ESC, 't'.code.toByte(), 0x00)

    fun dotsFor(paperWidth: Int) = if (paperWidth >= 80) 576 else 384

    fun encode(slip: Slip, paperWidth: Int, cut: Boolean = true): ByteArray {
        val out = ByteArrayOutputStream()
        val dots = dotsFor(paperWidth)
        out.write(INIT)
        out.write(CODEPAGE)

        slip.lines.forEachIndexed { index, line ->
            if (line.raster) {
                out.write(rasterText(line, dots))
            } else {
                out.write(
                    when (line.align) {
                        Align.CENTER -> ALIGN_CENTER
                        Align.RIGHT -> ALIGN_RIGHT
                        Align.LEFT -> ALIGN_LEFT
                    }
                )
                if (line.big) out.write(SIZE_DOUBLE)
                if (line.bold) out.write(BOLD_ON)
                out.write(latin(line.text.trimEnd()))
                out.write(byteArrayOf(LF))
                if (line.bold) out.write(BOLD_OFF)
                if (line.big) out.write(SIZE_NORMAL)
            }
            if (slip.qr != null && index == slip.qrAfterLine) {
                out.write(ALIGN_CENTER)
                out.write(qr(slip.qr.data, dots))
                if (slip.qr.caption.isNotBlank()) {
                    out.write(latin(slip.qr.caption))
                    out.write(byteArrayOf(LF))
                }
                out.write(ALIGN_LEFT)
            }
        }

        out.write(ALIGN_LEFT)
        out.write(FEED3)
        if (cut) out.write(CUT)
        return out.toByteArray()
    }

    /** Latin-1 bytes; anything else would print as noise, so it becomes '?'. */
    private fun latin(s: String): ByteArray =
        ByteArray(s.length) { i ->
            val c = s[i].code
            if (c in 32..255) c.toByte() else '?'.code.toByte()
        }

    // ── raster ─────────────────────────────────────────────────────────────

    private fun rasterText(line: SlipLine, dots: Int): ByteArray {
        val textSize = if (line.big) 44f else 26f
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            this.textSize = textSize
            typeface = Typeface.create(
                Typeface.DEFAULT, if (line.bold) Typeface.BOLD else Typeface.NORMAL
            )
        }
        val height = ((paint.descent() - paint.ascent()) * 1.25f).toInt().coerceAtLeast(10)
        val bmp = Bitmap.createBitmap(dots, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        canvas.drawColor(Color.WHITE)
        val width = paint.measureText(line.text)
        val x = when (line.align) {
            Align.CENTER -> (dots - width) / 2f
            Align.RIGHT -> dots - width
            Align.LEFT -> 0f
        }.coerceAtLeast(0f)
        canvas.drawText(line.text, x, -paint.ascent(), paint)
        val bytes = raster(bmp)
        bmp.recycle()
        return bytes
    }

    /** GS v 0 — print raster bit image. */
    fun raster(bitmap: Bitmap): ByteArray {
        val w = bitmap.width
        val h = bitmap.height
        val bytesPerRow = (w + 7) / 8
        val data = ByteArray(bytesPerRow * h)
        val pixels = IntArray(w * h)
        bitmap.getPixels(pixels, 0, w, 0, 0, w, h)

        for (y in 0 until h) {
            for (x in 0 until w) {
                val p = pixels[y * w + x]
                val lum = (Color.red(p) * 299 + Color.green(p) * 587 + Color.blue(p) * 114) / 1000
                if (Color.alpha(p) > 128 && lum < 128) {
                    data[y * bytesPerRow + (x shr 3)] =
                        (data[y * bytesPerRow + (x shr 3)].toInt() or (0x80 shr (x and 7))).toByte()
                }
            }
        }

        val out = ByteArrayOutputStream()
        out.write(byteArrayOf(GS, 'v'.code.toByte(), '0'.code.toByte(), 0x00))
        out.write(byteArrayOf((bytesPerRow and 0xFF).toByte(), ((bytesPerRow shr 8) and 0xFF).toByte()))
        out.write(byteArrayOf((h and 0xFF).toByte(), ((h shr 8) and 0xFF).toByte()))
        out.write(data)
        return out.toByteArray()
    }

    // ── QR ─────────────────────────────────────────────────────────────────

    /** GS ( k — the printer draws the QR, so no image library is needed. */
    fun qr(data: String, dots: Int): ByteArray {
        val bytes = data.toByteArray(Charsets.UTF_8)
        val out = ByteArrayOutputStream()
        val moduleSize = if (dots >= 576) 8 else 6
        // model 2
        out.write(byteArrayOf(GS, '('.code.toByte(), 'k'.code.toByte(), 4, 0, 49, 65, 50, 0))
        // module size
        out.write(byteArrayOf(GS, '('.code.toByte(), 'k'.code.toByte(), 3, 0, 49, 67, moduleSize.toByte()))
        // error correction M
        out.write(byteArrayOf(GS, '('.code.toByte(), 'k'.code.toByte(), 3, 0, 49, 69, 49))
        // store data
        val len = bytes.size + 3
        out.write(
            byteArrayOf(
                GS, '('.code.toByte(), 'k'.code.toByte(),
                (len and 0xFF).toByte(), ((len shr 8) and 0xFF).toByte(),
                49, 80, 48
            )
        )
        out.write(bytes)
        // print
        out.write(byteArrayOf(GS, '('.code.toByte(), 'k'.code.toByte(), 3, 0, 49, 81, 48))
        out.write(byteArrayOf(LF))
        return out.toByteArray()
    }
}
