package com.kps.kcanteen.print

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import java.io.File

/**
 * Renders a slip as a PNG or a PDF so it can go out on WhatsApp (FR-4.4).
 * Monospace at a fixed column width keeps it looking like the paper bill.
 */
object SlipImage {

    private const val PAD = 32f
    private const val TEXT_SIZE = 26f

    fun png(context: Context, slip: Slip, name: String): File {
        val bitmap = render(slip)
        val file = File(File(context.filesDir, "shared").apply { mkdirs() }, "$name.png")
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bitmap.recycle()
        return file
    }

    fun pdf(context: Context, slip: Slip, name: String): File {
        val bitmap = render(slip)
        val document = PdfDocument()
        val page = document.startPage(
            PdfDocument.PageInfo.Builder(bitmap.width, bitmap.height, 1).create()
        )
        page.canvas.drawBitmap(bitmap, 0f, 0f, null)
        document.finishPage(page)

        val file = File(File(context.filesDir, "shared").apply { mkdirs() }, "$name.pdf")
        file.outputStream().use { document.writeTo(it) }
        document.close()
        bitmap.recycle()
        return file
    }

    private fun render(slip: Slip): Bitmap {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            textSize = TEXT_SIZE
            typeface = Typeface.MONOSPACE
        }
        val bold = Paint(paint).apply {
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        }

        val charWidth = paint.measureText("0")
        val width = (charWidth * slip.cols + PAD * 2).toInt()
        val lineHeight = (paint.descent() - paint.ascent()) * 1.2f
        val text = slip.asText().split("\n")
        val height = (lineHeight * text.size + PAD * 2).toInt()

        val bitmap = Bitmap.createBitmap(
            width.coerceAtLeast(240), height.coerceAtLeast(120), Bitmap.Config.ARGB_8888
        )
        val canvas = Canvas(bitmap)
        canvas.drawColor(Color.WHITE)

        var y = PAD - paint.ascent()
        text.forEachIndexed { index, row ->
            val source = slip.lines.getOrNull(index)
            canvas.drawText(row, PAD, y, if (source?.bold == true) bold else paint)
            y += lineHeight
        }
        return bitmap
    }
}
