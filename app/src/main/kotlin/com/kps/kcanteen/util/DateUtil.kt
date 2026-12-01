package com.kps.kcanteen.util

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/**
 * The app runs on one phone in one canteen, so everything is device-local time.
 * "Business date" is the day an order belongs to: a 1 a.m. order on a night
 * shift still counts as yesterday's business, up to the cutoff hour.
 */
object DateUtil {

    private val IN = Locale("en", "IN")

    private val keyFmt     = SimpleDateFormat("yyyy-MM-dd", IN)
    private val billFmt    = SimpleDateFormat("dd-MM-yyyy", IN)
    private val timeFmt    = SimpleDateFormat("hh:mm a", IN)
    private val longFmt    = SimpleDateFormat("EEE, dd MMM yyyy", IN)
    private val shortFmt   = SimpleDateFormat("dd MMM", IN)
    private val dowFmt     = SimpleDateFormat("EEE", IN)
    private val stampFmt   = SimpleDateFormat("yyyyMMdd-HHmmss", IN)
    private val backupFmt  = SimpleDateFormat("dd MMM, hh:mm a", IN)

    /** yyyy-MM-dd for the business day that `millis` falls in. */
    fun businessDate(millis: Long = System.currentTimeMillis(), cutoffHour: Int = 5): String {
        val c = Calendar.getInstance().apply { timeInMillis = millis }
        if (c.get(Calendar.HOUR_OF_DAY) < cutoffHour) c.add(Calendar.DAY_OF_YEAR, -1)
        return keyFmt.format(c.time)
    }

    fun key(date: Date): String = keyFmt.format(date)

    fun parseKey(key: String): Date = try {
        keyFmt.parse(key) ?: Date()
    } catch (e: Exception) {
        Date()
    }

    fun keyToLong(key: String): Long = parseKey(key).time

    /** "Tue, 01 Dec 2026" */
    fun longDate(key: String): String = longFmt.format(parseKey(key))

    /** "01 Dec" */
    fun shortDate(key: String): String = shortFmt.format(parseKey(key))

    /** "Tue" */
    fun dayOfWeek(key: String): String = dowFmt.format(parseKey(key))

    /** "01-12-2026" as printed on the slip */
    fun billDate(millis: Long): String = billFmt.format(Date(millis))

    /** "01:42 PM" */
    fun time(millis: Long): String = timeFmt.format(Date(millis))

    fun stamp(millis: Long = System.currentTimeMillis()): String = stampFmt.format(Date(millis))

    fun backupTime(millis: Long): String = backupFmt.format(Date(millis))

    /** "18 min", "2 h 10 m" — used on the open orders list. */
    fun elapsed(sinceMillis: Long, now: Long = System.currentTimeMillis()): String {
        val mins = ((now - sinceMillis) / 60000L).coerceAtLeast(0)
        return when {
            mins < 1   -> "just now"
            mins < 60  -> "$mins min"
            else       -> "${mins / 60} h ${mins % 60} m"
        }
    }

    /** Inclusive list of yyyy-MM-dd keys from `from` to `to`. */
    fun range(from: String, to: String): List<String> {
        val out = mutableListOf<String>()
        val c = Calendar.getInstance().apply { time = parseKey(from) }
        val end = parseKey(to)
        var guard = 0
        while (!c.time.after(end) && guard < 400) {
            out.add(keyFmt.format(c.time))
            c.add(Calendar.DAY_OF_YEAR, 1)
            guard++
        }
        return out
    }

    /** `days` keys ending at and including `to`. */
    fun lastDays(to: String, days: Int): List<String> {
        val c = Calendar.getInstance().apply { time = parseKey(to) }
        c.add(Calendar.DAY_OF_YEAR, -(days - 1))
        return range(keyFmt.format(c.time), to)
    }

    fun plusDays(key: String, days: Int): String {
        val c = Calendar.getInstance().apply { time = parseKey(key) }
        c.add(Calendar.DAY_OF_YEAR, days)
        return keyFmt.format(c.time)
    }

    fun yearOf(key: String): Int {
        val c = Calendar.getInstance().apply { time = parseKey(key) }
        return c.get(Calendar.YEAR)
    }
}
