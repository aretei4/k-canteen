package com.kps.kcanteen.database

import android.database.Cursor

/** Column-name readers that tolerate a missing column instead of throwing. */

fun Cursor.str(name: String, fallback: String = ""): String {
    val i = getColumnIndex(name)
    return if (i < 0 || isNull(i)) fallback else getString(i)
}

fun Cursor.strOrNull(name: String): String? {
    val i = getColumnIndex(name)
    return if (i < 0 || isNull(i)) null else getString(i)
}

fun Cursor.long(name: String, fallback: Long = 0L): Long {
    val i = getColumnIndex(name)
    return if (i < 0 || isNull(i)) fallback else getLong(i)
}

fun Cursor.int(name: String, fallback: Int = 0): Int {
    val i = getColumnIndex(name)
    return if (i < 0 || isNull(i)) fallback else getInt(i)
}

fun Cursor.bool(name: String, fallback: Boolean = false): Boolean {
    val i = getColumnIndex(name)
    return if (i < 0 || isNull(i)) fallback else getInt(i) == 1
}

inline fun <T> Cursor.mapAll(map: (Cursor) -> T): List<T> =
    use { c -> buildList { while (c.moveToNext()) add(map(c)) } }

inline fun <T> Cursor.firstOrNull(map: (Cursor) -> T): T? =
    use { c -> if (c.moveToFirst()) map(c) else null }

fun Boolean.toInt() = if (this) 1 else 0
