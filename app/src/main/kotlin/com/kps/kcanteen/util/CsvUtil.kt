package com.kps.kcanteen.util

import android.content.Context
import android.net.Uri
import com.kps.kcanteen.database.Repo
import com.kps.kcanteen.model.MenuItem
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader

/**
 * Menu import / export as CSV (FR-2.5), plus report export (FR-7.9).
 *
 * Owners build these in Excel on a laptop, so the parser forgives quoting,
 * a UTF-8 BOM, blank lines and columns in a different order.
 */
object CsvUtil {

    val MENU_HEADER = listOf(
        "category", "name", "local_name", "short_code",
        "price", "half_price", "veg", "available"
    )

    data class ImportReport(
        val added: Int = 0,
        val updated: Int = 0,
        val skipped: Int = 0,
        val errors: List<String> = emptyList()
    ) {
        val total get() = added + updated
        fun summary(): String = buildString {
            append("$added added")
            if (updated > 0) append(", $updated updated")
            if (skipped > 0) append(", $skipped skipped")
        }
    }

    // ── export ─────────────────────────────────────────────────────────────

    fun menuCsv(repo: Repo): String = buildString {
        appendLine(MENU_HEADER.joinToString(","))
        repo.menu.items().forEach { item ->
            appendLine(
                listOf(
                    item.categoryName,
                    item.name,
                    item.localName,
                    item.shortCode,
                    Money.plain(item.price),
                    if (item.hasHalf) Money.plain(item.halfPrice) else "",
                    if (item.isVeg) "veg" else "non-veg",
                    if (item.available) "yes" else "no"
                ).joinToString(",") { escape(it) }
            )
        }
    }

    fun rowsToCsv(header: List<String>, rows: List<List<String>>): String = buildString {
        appendLine(header.joinToString(",") { escape(it) })
        rows.forEach { appendLine(it.joinToString(",") { cell -> escape(cell) }) }
    }

    fun sampleMenuCsv(): String = buildString {
        appendLine(MENU_HEADER.joinToString(","))
        appendLine("Breakfast,Masala Dosa,,MD,60.00,35.00,veg,yes")
        appendLine("Breakfast,Idli (2 pc),,ID,40.00,,veg,yes")
        appendLine("Meals,Veg Thali,,VT,120.00,,veg,yes")
        appendLine("Meals,Chicken Curry,,CC,160.00,90.00,non-veg,yes")
        appendLine("Beverages,Tea,,TE,15.00,,veg,yes")
    }

    fun writeToCache(context: Context, name: String, content: String): File {
        val dir = File(context.filesDir, "shared").apply { mkdirs() }
        return File(dir, name).apply { writeText(content, Charsets.UTF_8) }
    }

    fun writeToUri(context: Context, uri: Uri, content: String): Boolean = try {
        context.contentResolver.openOutputStream(uri)?.use {
            it.write(content.toByteArray(Charsets.UTF_8))
        } != null
    } catch (e: Exception) {
        false
    }

    // ── import ─────────────────────────────────────────────────────────────

    fun importMenu(context: Context, repo: Repo, uri: Uri): ImportReport {
        val text = try {
            context.contentResolver.openInputStream(uri)?.use { input ->
                BufferedReader(InputStreamReader(input, Charsets.UTF_8)).readText()
            } ?: return ImportReport(errors = listOf("Could not open that file."))
        } catch (e: Exception) {
            return ImportReport(errors = listOf(e.message ?: "Could not read that file."))
        }
        return importMenu(repo, text)
    }

    fun importMenu(repo: Repo, text: String): ImportReport {
        val rows = parse(text)
        if (rows.isEmpty()) return ImportReport(errors = listOf("The file is empty."))

        val header = rows.first().map { it.trim().lowercase().replace(" ", "_") }
        fun col(vararg names: String): Int =
            names.firstNotNullOfOrNull { n -> header.indexOf(n).takeIf { it >= 0 } } ?: -1

        val cCat = col("category")
        val cName = col("name", "item", "item_name")
        val cLocal = col("local_name", "odia", "odia_name")
        val cCode = col("short_code", "code")
        val cPrice = col("price", "full_price", "rate")
        val cHalf = col("half_price", "half")
        val cVeg = col("veg", "food_type", "type")
        val cAvail = col("available", "active")

        if (cName < 0 || cPrice < 0) {
            return ImportReport(
                errors = listOf("The file needs at least a 'name' and a 'price' column.")
            )
        }

        var added = 0
        var updated = 0
        var skipped = 0
        val errors = mutableListOf<String>()
        val categoryCache = mutableMapOf<String, Long>()

        repo.menu.transaction {
            rows.drop(1).forEachIndexed { index, row ->
                val lineNo = index + 2
                fun cell(i: Int) = if (i in row.indices) row[i].trim() else ""

                val name = cell(cName)
                if (name.isBlank()) {
                    skipped++
                    return@forEachIndexed
                }
                val price = Money.parse(cell(cPrice))
                if (price == null) {
                    errors += "Line $lineNo: price '${cell(cPrice)}' is not a number"
                    skipped++
                    return@forEachIndexed
                }

                val categoryName = cell(cCat).ifBlank { "General" }
                val categoryId = categoryCache.getOrPut(categoryName.lowercase()) {
                    repo.menu.findCategoryByName(categoryName)?.id
                        ?: repo.menu.addCategory(categoryName)
                }

                val existing = repo.menu.findByNameAndCategory(name, categoryId)

                // A column the file leaves out is a column the owner did not
                // mean to change. Dropping the Odia names from a spreadsheet
                // that only fixes prices must not erase them from the menu.
                val half = if (cHalf >= 0) Money.parse(cell(cHalf)) ?: 0L
                else existing?.halfPrice ?: 0L

                val isVeg = if (cVeg >= 0) {
                    val vegCell = cell(cVeg).lowercase()
                    !(vegCell.startsWith("non") || vegCell == "n" || vegCell == "no")
                } else {
                    existing?.isVeg ?: true
                }

                val available = if (cAvail >= 0) {
                    val availCell = cell(cAvail).lowercase()
                    availCell.isBlank() || availCell !in listOf("no", "n", "0", "false")
                } else {
                    existing?.available ?: true
                }

                val item = MenuItem(
                    id = existing?.id ?: 0,
                    categoryId = categoryId,
                    name = name,
                    localName = if (cLocal >= 0) cell(cLocal) else existing?.localName.orEmpty(),
                    shortCode = if (cCode >= 0) cell(cCode) else existing?.shortCode.orEmpty(),
                    price = price,
                    halfPrice = half,
                    hasHalf = half > 0,
                    isVeg = isVeg,
                    available = available,
                    outOfStockDate = existing?.outOfStockDate,
                    sort = existing?.sort ?: repo.menu.nextItemSort(categoryId)
                )

                if (existing == null) {
                    repo.menu.addItem(item)
                    added++
                } else {
                    repo.menu.updateItem(item)
                    updated++
                }
            }
        }

        return ImportReport(added, updated, skipped, errors.take(10))
    }

    // ── parsing ────────────────────────────────────────────────────────────

    /** RFC-4180-ish: handles quoted cells, doubled quotes and CRLF. */
    fun parse(text: String): List<List<String>> {
        val clean = text.removePrefix("\uFEFF")
        val rows = mutableListOf<List<String>>()
        var row = mutableListOf<String>()
        val cell = StringBuilder()
        var inQuotes = false
        var i = 0

        while (i < clean.length) {
            val ch = clean[i]
            when {
                inQuotes && ch == '"' && i + 1 < clean.length && clean[i + 1] == '"' -> {
                    cell.append('"'); i++
                }
                ch == '"' -> inQuotes = !inQuotes
                ch == ',' && !inQuotes -> {
                    row.add(cell.toString()); cell.setLength(0)
                }
                (ch == '\n' || ch == '\r') && !inQuotes -> {
                    if (ch == '\r' && i + 1 < clean.length && clean[i + 1] == '\n') i++
                    row.add(cell.toString()); cell.setLength(0)
                    if (row.any { it.isNotBlank() }) rows.add(row)
                    row = mutableListOf()
                }
                else -> cell.append(ch)
            }
            i++
        }
        row.add(cell.toString())
        if (row.any { it.isNotBlank() }) rows.add(row)
        return rows
    }

    private fun escape(value: String): String =
        if (value.contains(',') || value.contains('"') || value.contains('\n')) {
            "\"" + value.replace("\"", "\"\"") + "\""
        } else {
            value
        }
}
