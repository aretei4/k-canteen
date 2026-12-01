package com.kps.kcanteen.util

import kotlin.math.abs

/**
 * Everything in the app is paise (Long). These helpers are the only place
 * that turns paise into something a person reads.
 */
object Money {

    const val PAISE = 100L

    fun fromRupees(rupees: Double): Long = Math.round(rupees * PAISE)

    /** Parses "120", "120.50", "1,200" and blank. Returns null if unusable. */
    fun parse(text: String?): Long? {
        val clean = text?.replace(",", "")?.replace("\u20b9", "")?.trim().orEmpty()
        if (clean.isEmpty()) return null
        val value = clean.toDoubleOrNull() ?: return null
        return Math.round(value * PAISE)
    }

    fun parseOrZero(text: String?): Long = parse(text) ?: 0L

    /** 34100 -> "341.00" */
    fun plain(paise: Long): String {
        val sign = if (paise < 0) "-" else ""
        val a = abs(paise)
        return "$sign${group(a / PAISE)}.${(a % PAISE).toString().padStart(2, '0')}"
    }

    /** 34100 -> "341", 34150 -> "341.50" (drops .00 so grids stay quiet) */
    fun short(paise: Long): String {
        val sign = if (paise < 0) "-" else ""
        val a = abs(paise)
        val rupees = group(a / PAISE)
        val p = a % PAISE
        return if (p == 0L) "$sign$rupees" else "$sign$rupees.${p.toString().padStart(2, '0')}"
    }

    /** With the rupee sign, for anything on screen. */
    fun rs(paise: Long): String = "\u20b9 ${short(paise)}"

    fun rsPlain(paise: Long): String = "\u20b9 ${plain(paise)}"

    /** 1234567 paise -> "12.3k" for chart labels. */
    fun compact(paise: Long): String {
        val r = paise / PAISE
        return when {
            r >= 10_000_000 -> String.format("%.1fcr", r / 10_000_000.0)
            r >= 100_000    -> String.format("%.1fL", r / 100_000.0)
            r >= 1_000      -> String.format("%.1fk", r / 1_000.0)
            else            -> r.toString()
        }
    }

    /** Indian digit grouping: 12,34,567 */
    fun group(n: Long): String {
        val s = n.toString()
        if (s.length <= 3) return s
        val head = s.substring(0, s.length - 3)
        val tail = s.substring(s.length - 3)
        val sb = StringBuilder()
        var count = 0
        for (i in head.length - 1 downTo 0) {
            sb.append(head[i])
            count++
            if (count % 2 == 0 && i != 0) sb.append(',')
        }
        return sb.reverse().toString() + "," + tail
    }

    /** Rounds paise to the nearest rupee, half away from zero. */
    fun toNearestRupee(paise: Long): Long {
        val sign = if (paise < 0) -1 else 1
        val a = abs(paise)
        val rem = a % PAISE
        val base = a - rem
        return sign * (if (rem >= 50) base + PAISE else base)
    }
}
