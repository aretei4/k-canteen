package com.kps.kcanteen.database

import android.content.ContentValues
import android.database.Cursor
import com.kps.kcanteen.database.DbContract.Order as O
import com.kps.kcanteen.database.DbContract.OrderItem as OI
import com.kps.kcanteen.model.CartLine
import com.kps.kcanteen.model.LineStatus
import com.kps.kcanteen.model.OpenOrderRow
import com.kps.kcanteen.model.Order
import com.kps.kcanteen.model.OrderLine
import com.kps.kcanteen.model.OrderStatus
import com.kps.kcanteen.model.OrderType
import com.kps.kcanteen.model.Portion

/** Orders and their lines, including the running-table list. */
class OrderDao(private val helper: AppDatabase) {

    private fun mapOrder(c: Cursor) = Order(
        id = c.long(O.ID),
        orderNo = c.int(O.ORDER_NO),
        type = OrderType.from(c.str(O.TYPE)),
        tableNo = c.str(O.TABLE_NO),
        roomNo = c.str(O.ROOM_NO),
        status = OrderStatus.from(c.str(O.STATUS)),
        businessDate = c.str(O.BIZ_DATE),
        note = c.str(O.NOTE),
        createdBy = c.long(O.CREATED_BY),
        createdAt = c.long(O.CREATED_AT),
        updatedAt = c.long(O.UPDATED_AT)
    )

    private fun mapLine(c: Cursor) = OrderLine(
        id = c.long(OI.ID),
        orderId = c.long(OI.ORDER_ID),
        itemId = c.long(OI.ITEM_ID),
        name = c.str(OI.NAME),
        localName = c.str(OI.LOCAL),
        portion = Portion.from(c.str(OI.PORTION)),
        qty = c.int(OI.QTY),
        rate = c.long(OI.RATE),
        note = c.str(OI.NOTE),
        kotNo = c.int(OI.KOT_NO),
        status = LineStatus.from(c.str(OI.STATUS)),
        cancelReason = c.str(OI.REASON),
        createdAt = c.long(OI.CREATED_AT)
    )

    // ── orders ─────────────────────────────────────────────────────────────

    fun create(
        type: OrderType,
        tableNo: String,
        roomNo: String,
        businessDate: String,
        userId: Long
    ): Long {
        val now = System.currentTimeMillis()
        return helper.writableDatabase.insert(DbContract.TABLE_ORDER, null, ContentValues().apply {
            put(O.ORDER_NO, nextOrderNo(businessDate))
            put(O.TYPE, type.name)
            put(O.TABLE_NO, tableNo.trim())
            put(O.ROOM_NO, roomNo.trim())
            put(O.STATUS, OrderStatus.OPEN.name)
            put(O.BIZ_DATE, businessDate)
            put(O.CREATED_BY, userId)
            put(O.CREATED_AT, now)
            put(O.UPDATED_AT, now)
        })
    }

    /** Per-day running number, so takeaway slips read "Takeaway #12". */
    private fun nextOrderNo(businessDate: String): Int = helper.readableDatabase.rawQuery(
        "SELECT IFNULL(MAX(${O.ORDER_NO}),0)+1 FROM ${DbContract.TABLE_ORDER} WHERE ${O.BIZ_DATE}=?",
        arrayOf(businessDate)
    ).firstOrNull { it.getInt(0) } ?: 1

    fun byId(id: Long): Order? = helper.readableDatabase
        .query(DbContract.TABLE_ORDER, null, "${O.ID}=?", arrayOf(id.toString()), null, null, null)
        .firstOrNull { mapOrder(it) }

    fun updateHeader(order: Order) {
        helper.writableDatabase.update(
            DbContract.TABLE_ORDER,
            ContentValues().apply {
                put(O.TYPE, order.type.name)
                put(O.TABLE_NO, order.tableNo.trim())
                put(O.ROOM_NO, order.roomNo.trim())
                put(O.NOTE, order.note)
                put(O.UPDATED_AT, System.currentTimeMillis())
            },
            "${O.ID}=?", arrayOf(order.id.toString())
        )
    }

    fun setStatus(orderId: Long, status: OrderStatus) {
        helper.writableDatabase.update(
            DbContract.TABLE_ORDER,
            ContentValues().apply {
                put(O.STATUS, status.name)
                put(O.UPDATED_AT, System.currentTimeMillis())
            },
            "${O.ID}=?", arrayOf(orderId.toString())
        )
    }

    fun cancelOrder(orderId: Long, reason: String) {
        val db = helper.writableDatabase
        db.beginTransaction()
        try {
            db.update(
                DbContract.TABLE_ORDITEM,
                ContentValues().apply {
                    put(OI.STATUS, LineStatus.CANCELLED.name)
                    put(OI.REASON, reason)
                },
                "${OI.ORDER_ID}=? AND ${OI.STATUS}='ACTIVE'", arrayOf(orderId.toString())
            )
            db.update(
                DbContract.TABLE_ORDER,
                ContentValues().apply {
                    put(O.STATUS, OrderStatus.CANCELLED.name)
                    put(O.NOTE, reason)
                    put(O.UPDATED_AT, System.currentTimeMillis())
                },
                "${O.ID}=?", arrayOf(orderId.toString())
            )
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    /** Running tables and rooms, newest activity last so the oldest shows first. */
    fun openOrders(businessDate: String? = null): List<OpenOrderRow> {
        val where = StringBuilder("o.${O.STATUS}='OPEN'")
        val args = mutableListOf<String>()
        if (businessDate != null) {
            where.append(" AND o.${O.BIZ_DATE}=?")
            args += businessDate
        }
        val sql = """
            SELECT o.*,
                   IFNULL(SUM(CASE WHEN oi.${OI.STATUS}='ACTIVE' THEN oi.${OI.QTY} END),0) AS item_count,
                   IFNULL(SUM(CASE WHEN oi.${OI.STATUS}='ACTIVE'
                        THEN oi.${OI.QTY} * oi.${OI.RATE} END),0) AS total
            FROM ${DbContract.TABLE_ORDER} o
            LEFT JOIN ${DbContract.TABLE_ORDITEM} oi ON oi.${OI.ORDER_ID} = o.${O.ID}
            WHERE $where
            GROUP BY o.${O.ID}
            ORDER BY o.${O.CREATED_AT} ASC
        """.trimIndent()
        return helper.readableDatabase.rawQuery(sql, args.toTypedArray()).mapAll { c ->
            OpenOrderRow(mapOrder(c), c.int("item_count"), c.long("total"))
        }
    }

    fun openOrderCount(businessDate: String? = null): Int = openOrders(businessDate).size

    /** Stops two cashiers opening "Table 4" twice. */
    fun findOpenByTable(type: OrderType, tableOrRoom: String): Order? {
        val col = if (type == OrderType.ROOM) O.ROOM_NO else O.TABLE_NO
        return helper.readableDatabase.query(
            DbContract.TABLE_ORDER, null,
            "${O.STATUS}='OPEN' AND ${O.TYPE}=? AND $col=?",
            arrayOf(type.name, tableOrRoom.trim()), null, null, "${O.CREATED_AT} DESC", "1"
        ).firstOrNull { mapOrder(it) }
    }

    // ── lines ──────────────────────────────────────────────────────────────

    fun lines(orderId: Long, activeOnly: Boolean = false): List<OrderLine> {
        val where = StringBuilder("${OI.ORDER_ID}=?")
        if (activeOnly) where.append(" AND ${OI.STATUS}='ACTIVE'")
        return helper.readableDatabase.query(
            DbContract.TABLE_ORDITEM, null, where.toString(),
            arrayOf(orderId.toString()), null, null, "${OI.ID} ASC"
        ).mapAll { mapLine(it) }
    }

    fun addLine(orderId: Long, line: CartLine): Long =
        helper.writableDatabase.insert(DbContract.TABLE_ORDITEM, null, ContentValues().apply {
            put(OI.ORDER_ID, orderId)
            put(OI.ITEM_ID, line.item.id)
            put(OI.NAME, line.item.name)
            put(OI.LOCAL, line.item.localName)
            put(OI.PORTION, line.portion.name)
            put(OI.QTY, line.qty)
            put(OI.RATE, line.rate)
            put(OI.NOTE, line.note)
            put(OI.KOT_NO, 0)
            put(OI.STATUS, LineStatus.ACTIVE.name)
            put(OI.CREATED_AT, System.currentTimeMillis())
        })

    fun setQty(lineId: Long, qty: Int) {
        if (qty <= 0) {
            helper.writableDatabase.delete(
                DbContract.TABLE_ORDITEM,
                "${OI.ID}=? AND ${OI.KOT_NO}=0", arrayOf(lineId.toString())
            )
            return
        }
        helper.writableDatabase.update(
            DbContract.TABLE_ORDITEM,
            ContentValues().apply { put(OI.QTY, qty) },
            "${OI.ID}=?", arrayOf(lineId.toString())
        )
    }

    fun setNote(lineId: Long, note: String) {
        helper.writableDatabase.update(
            DbContract.TABLE_ORDITEM,
            ContentValues().apply { put(OI.NOTE, note) },
            "${OI.ID}=?", arrayOf(lineId.toString())
        )
    }

    fun setPortion(lineId: Long, portion: Portion, rate: Long) {
        helper.writableDatabase.update(
            DbContract.TABLE_ORDITEM,
            ContentValues().apply {
                put(OI.PORTION, portion.name)
                put(OI.RATE, rate)
            },
            "${OI.ID}=?", arrayOf(lineId.toString())
        )
    }

    /** Cancelling keeps the row, with the reason, so the day-end adds up. */
    fun cancelLine(lineId: Long, reason: String) {
        helper.writableDatabase.update(
            DbContract.TABLE_ORDITEM,
            ContentValues().apply {
                put(OI.STATUS, LineStatus.CANCELLED.name)
                put(OI.REASON, reason)
            },
            "${OI.ID}=?", arrayOf(lineId.toString())
        )
    }

    fun deleteLine(lineId: Long) {
        helper.writableDatabase
            .delete(DbContract.TABLE_ORDITEM, "${OI.ID}=?", arrayOf(lineId.toString()))
    }

    /** Stamps not-yet-sent lines with the next KOT number for this order. */
    fun stampKot(orderId: Long): Int {
        val next = (helper.readableDatabase.rawQuery(
            "SELECT IFNULL(MAX(${OI.KOT_NO}),0)+1 FROM ${DbContract.TABLE_ORDITEM} WHERE ${OI.ORDER_ID}=?",
            arrayOf(orderId.toString())
        ).firstOrNull { it.getInt(0) } ?: 1)
        helper.writableDatabase.execSQL(
            "UPDATE ${DbContract.TABLE_ORDITEM} SET ${OI.KOT_NO}=? " +
                "WHERE ${OI.ORDER_ID}=? AND ${OI.KOT_NO}=0 AND ${OI.STATUS}='ACTIVE'",
            arrayOf<Any>(next, orderId)
        )
        return next
    }

    fun subtotal(orderId: Long): Long = helper.readableDatabase.rawQuery(
        "SELECT IFNULL(SUM(${OI.QTY} * ${OI.RATE}),0) FROM ${DbContract.TABLE_ORDITEM} " +
            "WHERE ${OI.ORDER_ID}=? AND ${OI.STATUS}='ACTIVE'",
        arrayOf(orderId.toString())
    ).firstOrNull { it.getLong(0) } ?: 0L

    fun hasActiveLines(orderId: Long): Boolean = helper.readableDatabase.rawQuery(
        "SELECT COUNT(*) FROM ${DbContract.TABLE_ORDITEM} " +
            "WHERE ${OI.ORDER_ID}=? AND ${OI.STATUS}='ACTIVE'",
        arrayOf(orderId.toString())
    ).firstOrNull { it.getInt(0) > 0 } ?: false

    /** Deletes an order that never got a line — avoids ghost tables. */
    fun discardIfEmpty(orderId: Long) {
        if (!hasActiveLines(orderId) && lines(orderId).isEmpty()) {
            helper.writableDatabase
                .delete(DbContract.TABLE_ORDER, "${O.ID}=?", arrayOf(orderId.toString()))
        }
    }

    /** Moves open orders onto the new business date at day close (FR-6.2). */
    fun carryForward(fromDate: String, toDate: String): Int = helper.writableDatabase.run {
        val cv = ContentValues().apply { put(O.BIZ_DATE, toDate) }
        update(DbContract.TABLE_ORDER, cv, "${O.STATUS}='OPEN' AND ${O.BIZ_DATE}=?", arrayOf(fromDate))
    }
}
