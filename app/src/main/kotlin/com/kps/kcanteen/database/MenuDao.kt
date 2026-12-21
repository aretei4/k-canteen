package com.kps.kcanteen.database

import android.content.ContentValues
import android.database.Cursor
import com.kps.kcanteen.database.DbContract.Category as C
import com.kps.kcanteen.database.DbContract.Item as I
import com.kps.kcanteen.model.Category
import com.kps.kcanteen.model.MenuItem

/** Categories and items — the menu master. */
class MenuDao(private val helper: AppDatabase) {

    // ── categories ─────────────────────────────────────────────────────────

    private fun mapCategory(c: Cursor) = Category(
        id = c.long(C.ID),
        name = c.str(C.NAME),
        sort = c.int(C.SORT),
        active = c.bool(C.ACTIVE, true),
        itemCount = c.int("item_count")
    )

    fun categories(activeOnly: Boolean = true): List<Category> {
        val where = if (activeOnly) "WHERE c.${C.ACTIVE}=1" else ""
        return helper.readableDatabase.rawQuery(
            """
            SELECT c.*, (SELECT COUNT(*) FROM ${DbContract.TABLE_ITEM} i
                         WHERE i.${I.CATEGORY} = c.${C.ID}) AS item_count
            FROM ${DbContract.TABLE_CATEGORY} c
            $where
            ORDER BY c.${C.SORT} ASC, c.${C.NAME} ASC
            """.trimIndent(), null
        ).mapAll { mapCategory(it) }
    }

    fun categoryById(id: Long): Category? = helper.readableDatabase
        .query(DbContract.TABLE_CATEGORY, null, "${C.ID}=?", arrayOf(id.toString()), null, null, null)
        .firstOrNull { mapCategory(it) }

    fun addCategory(name: String, sort: Int = 0): Long =
        helper.writableDatabase.insert(DbContract.TABLE_CATEGORY, null, ContentValues().apply {
            put(C.NAME, name.trim())
            put(C.SORT, if (sort > 0) sort else nextCategorySort())
            put(C.ACTIVE, 1)
        })

    fun updateCategory(cat: Category) {
        helper.writableDatabase.update(
            DbContract.TABLE_CATEGORY,
            ContentValues().apply {
                put(C.NAME, cat.name.trim())
                put(C.SORT, cat.sort)
                put(C.ACTIVE, cat.active.toInt())
            },
            "${C.ID}=?", arrayOf(cat.id.toString())
        )
    }

    /** Only when empty; otherwise the caller should deactivate instead. */
    fun deleteCategory(id: Long): Boolean {
        if (itemCountIn(id) > 0) return false
        return helper.writableDatabase
            .delete(DbContract.TABLE_CATEGORY, "${C.ID}=?", arrayOf(id.toString())) > 0
    }

    fun itemCountIn(categoryId: Long): Int = helper.readableDatabase.rawQuery(
        "SELECT COUNT(*) FROM ${DbContract.TABLE_ITEM} WHERE ${I.CATEGORY}=?",
        arrayOf(categoryId.toString())
    ).firstOrNull { it.getInt(0) } ?: 0

    private fun nextCategorySort(): Int = helper.readableDatabase
        .rawQuery("SELECT IFNULL(MAX(${C.SORT}),0)+1 FROM ${DbContract.TABLE_CATEGORY}", null)
        .firstOrNull { it.getInt(0) } ?: 1

    // ── items ──────────────────────────────────────────────────────────────

    private fun mapItem(c: Cursor) = MenuItem(
        id = c.long(I.ID),
        categoryId = c.long(I.CATEGORY),
        categoryName = c.str("category_name"),
        name = c.str(I.NAME),
        localName = c.str(I.LOCAL_NAME),
        shortCode = c.str(I.SHORT_CODE),
        price = c.long(I.PRICE),
        halfPrice = c.long(I.HALF_PRICE),
        hasHalf = c.bool(I.HAS_HALF),
        isVeg = c.bool(I.IS_VEG, true),
        available = c.bool(I.AVAILABLE, true),
        outOfStockDate = c.strOrNull(I.OOS_DATE),
        sort = c.int(I.SORT),
        billedOnce = c.bool(I.BILLED)
    )

    private val selectItems = """
        SELECT i.*, c.${C.NAME} AS category_name
        FROM ${DbContract.TABLE_ITEM} i
        LEFT JOIN ${DbContract.TABLE_CATEGORY} c ON c.${C.ID} = i.${I.CATEGORY}
    """.trimIndent()

    fun items(categoryId: Long = 0, search: String = "", availableOnly: Boolean = false): List<MenuItem> {
        val where = mutableListOf<String>()
        val args = mutableListOf<String>()
        if (categoryId > 0) {
            where += "i.${I.CATEGORY}=?"
            args += categoryId.toString()
        }
        if (search.isNotBlank()) {
            // Name, Odia name or short code — "MD" must find Masala Dosa.
            where += "(i.${I.NAME} LIKE ? OR i.${I.LOCAL_NAME} LIKE ? OR i.${I.SHORT_CODE} LIKE ?)"
            val like = "%${search.trim()}%"
            args += listOf(like, like, "${search.trim()}%")
        }
        if (availableOnly) where += "i.${I.AVAILABLE}=1"

        val sql = buildString {
            append(selectItems)
            if (where.isNotEmpty()) append("\nWHERE ").append(where.joinToString(" AND "))
            append("\nORDER BY c.${C.SORT} ASC, i.${I.SORT} ASC, i.${I.NAME} ASC")
        }
        return helper.readableDatabase.rawQuery(sql, args.toTypedArray()).mapAll { mapItem(it) }
    }

    fun itemById(id: Long): MenuItem? = helper.readableDatabase
        .rawQuery("$selectItems WHERE i.${I.ID}=?", arrayOf(id.toString()))
        .firstOrNull { mapItem(it) }

    fun itemCount(): Int = helper.readableDatabase
        .rawQuery("SELECT COUNT(*) FROM ${DbContract.TABLE_ITEM}", null)
        .firstOrNull { it.getInt(0) } ?: 0

    private fun itemValues(item: MenuItem) = ContentValues().apply {
        put(I.CATEGORY, item.categoryId)
        put(I.NAME, item.name.trim())
        put(I.LOCAL_NAME, item.localName.trim())
        put(I.SHORT_CODE, item.shortCode.trim().uppercase())
        put(I.PRICE, item.price)
        put(I.HALF_PRICE, if (item.hasHalf) item.halfPrice else 0L)
        put(I.HAS_HALF, item.hasHalf.toInt())
        put(I.IS_VEG, item.isVeg.toInt())
        put(I.AVAILABLE, item.available.toInt())
        put(I.OOS_DATE, item.outOfStockDate)
        put(I.SORT, item.sort)
    }

    fun addItem(item: MenuItem): Long =
        helper.writableDatabase.insert(DbContract.TABLE_ITEM, null, itemValues(item))

    fun updateItem(item: MenuItem): Boolean = helper.writableDatabase.update(
        DbContract.TABLE_ITEM, itemValues(item), "${I.ID}=?", arrayOf(item.id.toString())
    ) > 0

    /** Allowed only while the item has never appeared on a bill (FR-2.2). */
    fun deleteItem(id: Long): Boolean {
        val item = itemById(id) ?: return false
        if (item.billedOnce) return false
        return helper.writableDatabase
            .delete(DbContract.TABLE_ITEM, "${I.ID}=?", arrayOf(id.toString())) > 0
    }

    fun setAvailable(id: Long, available: Boolean) {
        helper.writableDatabase.update(
            DbContract.TABLE_ITEM,
            ContentValues().apply { put(I.AVAILABLE, available.toInt()) },
            "${I.ID}=?", arrayOf(id.toString())
        )
    }

    /** One tap marks an item gone for today only; it comes back tomorrow. */
    fun setOutOfStock(id: Long, businessDate: String?) {
        helper.writableDatabase.update(
            DbContract.TABLE_ITEM,
            ContentValues().apply { put(I.OOS_DATE, businessDate) },
            "${I.ID}=?", arrayOf(id.toString())
        )
    }

    fun markBilled(itemIds: Collection<Long>) {
        if (itemIds.isEmpty()) return
        val ids = itemIds.filter { it > 0 }.joinToString(",")
        if (ids.isEmpty()) return
        helper.writableDatabase.execSQL(
            "UPDATE ${DbContract.TABLE_ITEM} SET ${I.BILLED}=1 WHERE ${I.ID} IN ($ids)"
        )
    }

    /**
     * Sets a half price on many items at once, as a percentage of each full
     * price rounded to the nearest rupee. Canteens price a half plate as a
     * fraction of the full one, so setting it item by item is busywork.
     */
    fun applyHalfPrices(items: List<MenuItem>, percentBp: Int): Int {
        var changed = 0
        transaction {
            items.forEach { item ->
                if (item.price <= 0) return@forEach
                val half = com.kps.kcanteen.util.Money.toNearestRupee(
                    Math.round(item.price * percentBp / 10_000.0)
                )
                if (half <= 0 || half >= item.price) return@forEach
                if (updateItem(item.copy(halfPrice = half, hasHalf = true))) changed++
            }
        }
        return changed
    }

    /** Turns half portions off again without touching anything else. */
    fun clearHalfPrices(items: List<MenuItem>): Int {
        var changed = 0
        transaction {
            items.forEach { item ->
                if (!item.hasHalf) return@forEach
                if (updateItem(item.copy(halfPrice = 0, hasHalf = false))) changed++
            }
        }
        return changed
    }

    /**
     * Adds whatever the starter menu has that this one does not, matching on
     * name within a category. Safe to run twice: nothing is duplicated and
     * nothing already on the menu is touched, so an owner who has edited a
     * price keeps their price.
     */
    fun addStarterMenu(): Int {
        var added = 0
        transaction {
            com.kps.kcanteen.model.DefaultMenu.items.forEach { starter ->
                val categoryId = findCategoryByName(starter.category)?.id
                    ?: addCategory(starter.category)
                if (findByNameAndCategory(starter.name, categoryId) != null) return@forEach
                addItem(
                    MenuItem(
                        categoryId = categoryId,
                        name = starter.name,
                        shortCode = starter.shortCode,
                        price = starter.price,
                        halfPrice = starter.halfPrice,
                        hasHalf = starter.hasHalf,
                        isVeg = starter.isVeg,
                        available = true,
                        sort = nextItemSort(categoryId)
                    )
                )
                added++
            }
        }
        return added
    }

    fun nextItemSort(categoryId: Long): Int = helper.readableDatabase.rawQuery(
        "SELECT IFNULL(MAX(${I.SORT}),0)+1 FROM ${DbContract.TABLE_ITEM} WHERE ${I.CATEGORY}=?",
        arrayOf(categoryId.toString())
    ).firstOrNull { it.getInt(0) } ?: 1

    /** Used by the CSV import to match an existing row before inserting. */
    fun findByNameAndCategory(name: String, categoryId: Long): MenuItem? =
        helper.readableDatabase.rawQuery(
            "$selectItems WHERE i.${I.NAME}=? AND i.${I.CATEGORY}=? LIMIT 1",
            arrayOf(name.trim(), categoryId.toString())
        ).firstOrNull { mapItem(it) }

    fun findCategoryByName(name: String): Category? = helper.readableDatabase.rawQuery(
        "SELECT c.*, 0 AS item_count FROM ${DbContract.TABLE_CATEGORY} c WHERE c.${C.NAME}=? LIMIT 1",
        arrayOf(name.trim())
    ).firstOrNull { mapCategory(it) }

    fun transaction(block: () -> Unit) {
        val db = helper.writableDatabase
        db.beginTransaction()
        try {
            block()
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }
}
