package com.kps.kcanteen.print

/**
 * A slip is a list of lines. The same list feeds the on-screen preview and
 * the printer, so what the cashier sees is what the paper says.
 */

enum class Align { LEFT, CENTER, RIGHT }

data class SlipLine(
    val text: String = "",
    val align: Align = Align.LEFT,
    val bold: Boolean = false,
    val big: Boolean = false,
    /** Printed as an image — the only way Odia reaches thermal paper. */
    val raster: Boolean = false
)

/** A QR block, printed by the printer itself rather than as text. */
data class SlipQr(val data: String, val caption: String = "")

data class Slip(
    val lines: List<SlipLine>,
    val qr: SlipQr? = null,
    val qrAfterLine: Int = -1,
    val cols: Int = 32
) {
    /** Monospace text for the preview and for the PDF / WhatsApp share. */
    fun asText(): String = buildString {
        lines.forEachIndexed { index, line ->
            append(render(line, cols))
            append('\n')
            if (qr != null && index == qrAfterLine) {
                append(center("[ UPI QR ]", cols)).append('\n')
                if (qr.caption.isNotBlank()) append(center(qr.caption, cols)).append('\n')
            }
        }
    }

    private fun render(line: SlipLine, width: Int): String {
        val w = if (line.big) width / 2 else width
        val text = if (line.text.length > w) line.text.take(w) else line.text
        return when (line.align) {
            Align.LEFT -> text
            Align.CENTER -> center(text, w)
            Align.RIGHT -> text.padStart(w)
        }
    }

    private fun center(s: String, width: Int): String {
        if (s.length >= width) return s
        val pad = (width - s.length) / 2
        return " ".repeat(pad) + s
    }
}

/** Builder helpers shared by every slip. */
class SlipWriter(val cols: Int) {

    private val lines = mutableListOf<SlipLine>()
    private var qr: SlipQr? = null
    private var qrAfter = -1

    fun blank(n: Int = 1) = apply { repeat(n) { lines += SlipLine("") } }

    fun rule(ch: Char = '-') = apply { lines += SlipLine(ch.toString().repeat(cols)) }

    fun left(text: String, bold: Boolean = false) = apply {
        text.split("\n").forEach { lines += SlipLine(it, Align.LEFT, bold, raster = needsRaster(it)) }
    }

    fun center(text: String, bold: Boolean = false, big: Boolean = false) = apply {
        text.split("\n").forEach {
            lines += SlipLine(it, Align.CENTER, bold, big, raster = needsRaster(it))
        }
    }

    fun right(text: String, bold: Boolean = false) = apply {
        lines += SlipLine(text, Align.RIGHT, bold, raster = needsRaster(text))
    }

    /** "Subtotal                 325.00" — label left, value hard right. */
    fun pair(label: String, value: String, bold: Boolean = false) = apply {
        val room = cols - value.length
        val text = if (room <= 0) "$label $value"
        else label.take(room - 1).padEnd(room) + value
        lines += SlipLine(text, Align.LEFT, bold, raster = needsRaster(text))
    }

    /**
     * Item row: name on the left, then qty / rate / amount in fixed columns.
     * Long names wrap onto a second line so nothing is silently cut.
     */
    fun item(name: String, qty: String, rate: String, amount: String) = apply {
        val qtyW = 3
        val rateW = if (cols >= 48) 8 else 5
        val amtW = if (cols >= 48) 9 else 6
        val nameW = cols - qtyW - rateW - amtW - 1
        val head = name.take(nameW)
        val row = head.padEnd(nameW + 1) +
            qty.padStart(qtyW) + rate.padStart(rateW) + amount.padStart(amtW)
        lines += SlipLine(row, Align.LEFT, raster = needsRaster(row))
        if (name.length > nameW) {
            val rest = "  " + name.substring(nameW).take(cols - 2)
            lines += SlipLine(rest, Align.LEFT, raster = needsRaster(rest))
        }
    }

    /** Column header for the item block. */
    fun itemHeader() = apply {
        item("Item", "Qty", "Rate", "Amt")
    }

    fun note(text: String) = apply {
        val row = "  * " + text.take(cols - 4)
        lines += SlipLine(row, Align.LEFT, raster = needsRaster(row))
    }

    fun qr(data: String, caption: String = "") = apply {
        qr = SlipQr(data, caption)
        qrAfter = lines.size - 1
    }

    fun build() = Slip(lines.toList(), qr, qrAfter, cols)

    /** Anything outside Latin-1 cannot be sent as text to an ESC/POS printer. */
    private fun needsRaster(s: String) = s.any { it.code > 0xFF }
}
