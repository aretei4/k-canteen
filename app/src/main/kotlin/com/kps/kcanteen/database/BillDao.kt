package com.kps.kcanteen.database

import android.content.ContentValues
import android.database.Cursor
import com.kps.kcanteen.database.DbContract.Bill as B
import com.kps.kcanteen.database.DbContract.Order as O
import com.kps.kcanteen.database.DbContract.OrderItem as OI
import com.kps.kcanteen.database.DbContract.Payment as PY
import com.kps.kcanteen.model.Bill
import com.kps.kcanteen.model.BillListRow
import com.kps.kcanteen.model.BillStatus
import com.kps.kcanteen.model.DiscountType
import com.kps.kcanteen.model.GstMode
import com.kps.kcanteen.model.OrderStatus
import com.kps.kcanteen.model.PayMode
import com.kps.kcanteen.model.Payment

/**
 * Bills and their payments.
 *
 * FR-4.5: a bill is never deleted. Cancelling sets a status and a reason and
 * leaves every figure in place, so the day-end and the GST report still tie out.
 */
class BillDao(private val helper: AppDatabase) {

    private fun map(c: Cursor) = Bill(
        id = c.long(B.ID),
        billNo = c.str(B.BILL_NO),
        orderId = c.long(B.ORDER_ID),
        businessDate = c.str(B.BIZ_DATE),
        subtotal = c.long(B.SUBTOTAL),
        discountType = DiscountType.from(c.str(B.DISC_TYPE)),
        discountValue = c.long(B.DISC_VAL),
        discount = c.long(B.DISCOUNT),
        taxable = c.long(B.TAXABLE),
        cgst = c.long(B.CGST),
        sgst = c.long(B.SGST),
        roundOff = c.long(B.ROUND_OFF),
        total = c.long(B.TOTAL),
        gstMode = GstMode.from(c.str(B.GST_MODE)),
        gstRateBp = c.int(B.GST_RATE),
        customerName = c.str(B.CUST_NAME),
        customerPhone = c.str(B.CUST_PHONE),
        status = BillStatus.from(c.str(B.STATUS)),
        cancelReason = c.str(B.REASON),
        printCount = c.int(B.PRINTS),
        locked = c.bool(B.LOCKED),
        createdBy = c.long(B.CREATED_BY),
        createdAt = c.long(B.CREATED_AT)
    )

    private fun mapPayment(c: Cursor) = Payment(
        id = c.long(PY.ID),
        billId = c.long(PY.BILL_ID),
        mode = PayMode.from(c.str(PY.MODE)),
        amount = c.long(PY.AMOUNT),
        tendered = c.long(PY.TENDERED),
        paidAt = c.long(PY.PAID_AT)
    )

    /**
     * Writes bill + payments and closes the order, all or nothing. If the
     * printer then fails the bill still exists and can be reprinted.
     */
    fun createBill(bill: Bill, payments: List<Payment>): Long {
        val db = helper.writableDatabase
        db.beginTransaction()
        try {
            val id = db.insert(DbContract.TABLE_BILL, null, ContentValues().apply {
                put(B.BILL_NO, bill.billNo)
                put(B.ORDER_ID, bill.orderId)
                put(B.BIZ_DATE, bill.businessDate)
                put(B.SUBTOTAL, bill.subtotal)
                put(B.DISC_TYPE, bill.discountType.name)
                put(B.DISC_VAL, bill.discountValue)
                put(B.DISCOUNT, bill.discount)
                put(B.TAXABLE, bill.taxable)
                put(B.CGST, bill.cgst)
                put(B.SGST, bill.sgst)
                put(B.ROUND_OFF, bill.roundOff)
                put(B.TOTAL, bill.total)
                put(B.GST_MODE, bill.gstMode.name)
                put(B.GST_RATE, bill.gstRateBp)
                put(B.CUST_NAME, bill.customerName)
                put(B.CUST_PHONE, bill.customerPhone)
                put(B.STATUS, BillStatus.PAID.name)
                put(B.PRINTS, 0)
                put(B.LOCKED, 0)
                put(B.CREATED_BY, bill.createdBy)
                put(B.CREATED_AT, bill.createdAt)
            })
            if (id <= 0) return -1L

            payments.forEach { p ->
                db.insert(DbContract.TABLE_PAYMENT, null, ContentValues().apply {
                    put(PY.BILL_ID, id)
                    put(PY.MODE, p.mode.name)
                    put(PY.AMOUNT, p.amount)
                    put(PY.TENDERED, p.tendered)
                    put(PY.PAID_AT, if (p.paidAt > 0) p.paidAt else System.currentTimeMillis())
                })
            }

            db.update(
                DbContract.TABLE_ORDER,
                ContentValues().apply {
                    put(O.STATUS, OrderStatus.BILLED.name)
                    put(O.UPDATED_AT, System.currentTimeMillis())
                },
                "${O.ID}=?", arrayOf(bill.orderId.toString())
            )

            // Items that have been billed can no longer be hard-deleted.
            db.execSQL(
                "UPDATE ${DbContract.TABLE_ITEM} SET ${DbContract.Item.BILLED}=1 " +
                    "WHERE ${DbContract.Item.ID} IN (SELECT ${OI.ITEM_ID} FROM ${DbContract.TABLE_ORDITEM} " +
                    "WHERE ${OI.ORDER_ID}=? AND ${OI.STATUS}='ACTIVE')",
                arrayOf<Any>(bill.orderId)
            )

            db.setTransactionSuccessful()
            return id
        } finally {
            db.endTransaction()
        }
    }

    fun byId(id: Long): Bill? = helper.readableDatabase
        .query(DbContract.TABLE_BILL, null, "${B.ID}=?", arrayOf(id.toString()), null, null, null)
        .firstOrNull { map(it) }

    fun byOrderId(orderId: Long): Bill? = helper.readableDatabase.query(
        DbContract.TABLE_BILL, null, "${B.ORDER_ID}=?", arrayOf(orderId.toString()),
        null, null, "${B.ID} DESC", "1"
    ).firstOrNull { map(it) }

    fun payments(billId: Long): List<Payment> = helper.readableDatabase.query(
        DbContract.TABLE_PAYMENT, null, "${PY.BILL_ID}=?", arrayOf(billId.toString()),
        null, null, "${PY.ID} ASC"
    ).mapAll { mapPayment(it) }

    /** Reprints are marked DUPLICATE on the slip, so the count matters. */
    fun bumpPrintCount(billId: Long): Int {
        helper.writableDatabase.execSQL(
            "UPDATE ${DbContract.TABLE_BILL} SET ${B.PRINTS}=${B.PRINTS}+1 WHERE ${B.ID}=?",
            arrayOf<Any>(billId)
        )
        return byId(billId)?.printCount ?: 1
    }

    fun cancel(billId: Long, reason: String): Boolean {
        val bill = byId(billId) ?: return false
        if (bill.locked) return false
        helper.writableDatabase.update(
            DbContract.TABLE_BILL,
            ContentValues().apply {
                put(B.STATUS, BillStatus.CANCELLED.name)
                put(B.REASON, reason)
            },
            "${B.ID}=?", arrayOf(billId.toString())
        )
        return true
    }

    fun setCustomer(billId: Long, name: String, phone: String) {
        helper.writableDatabase.update(
            DbContract.TABLE_BILL,
            ContentValues().apply {
                put(B.CUST_NAME, name)
                put(B.CUST_PHONE, phone)
            },
            "${B.ID}=?", arrayOf(billId.toString())
        )
    }

    fun lockDay(businessDate: String): Int = helper.writableDatabase.update(
        DbContract.TABLE_BILL,
        ContentValues().apply { put(B.LOCKED, 1) },
        "${B.BIZ_DATE}=?", arrayOf(businessDate)
    )

    fun billsOn(businessDate: String, includeCancelled: Boolean = true): List<BillListRow> {
        val extra = if (includeCancelled) "" else " AND b.${B.STATUS}='PAID'"
        val sql = """
            SELECT b.*, o.${O.TYPE} AS o_type, o.${O.TABLE_NO} AS o_table,
                   o.${O.ROOM_NO} AS o_room, o.${O.ORDER_NO} AS o_no,
                   (SELECT GROUP_CONCAT(p.${PY.MODE}, ' + ') FROM ${DbContract.TABLE_PAYMENT} p
                    WHERE p.${PY.BILL_ID} = b.${B.ID}) AS modes
            FROM ${DbContract.TABLE_BILL} b
            LEFT JOIN ${DbContract.TABLE_ORDER} o ON o.${O.ID} = b.${B.ORDER_ID}
            WHERE b.${B.BIZ_DATE}=?$extra
            ORDER BY b.${B.ID} DESC
        """.trimIndent()
        return helper.readableDatabase.rawQuery(sql, arrayOf(businessDate)).mapAll { c ->
            BillListRow(
                bill = map(c),
                orderTitle = orderTitleOf(
                    c.str("o_type"), c.str("o_table"), c.str("o_room"), c.int("o_no")
                ),
                modes = c.str("modes", "-")
            )
        }
    }

    fun recent(limit: Int = 30): List<BillListRow> {
        val sql = """
            SELECT b.*, o.${O.TYPE} AS o_type, o.${O.TABLE_NO} AS o_table,
                   o.${O.ROOM_NO} AS o_room, o.${O.ORDER_NO} AS o_no,
                   (SELECT GROUP_CONCAT(p.${PY.MODE}, ' + ') FROM ${DbContract.TABLE_PAYMENT} p
                    WHERE p.${PY.BILL_ID} = b.${B.ID}) AS modes
            FROM ${DbContract.TABLE_BILL} b
            LEFT JOIN ${DbContract.TABLE_ORDER} o ON o.${O.ID} = b.${B.ORDER_ID}
            ORDER BY b.${B.ID} DESC LIMIT $limit
        """.trimIndent()
        return helper.readableDatabase.rawQuery(sql, null).mapAll { c ->
            BillListRow(
                bill = map(c),
                orderTitle = orderTitleOf(
                    c.str("o_type"), c.str("o_table"), c.str("o_room"), c.int("o_no")
                ),
                modes = c.str("modes", "-")
            )
        }
    }

    private fun orderTitleOf(type: String, table: String, room: String, no: Int) = when (type) {
        "DINE_IN" -> if (table.isBlank()) "Dine-in" else "Table $table"
        "ROOM"    -> if (room.isBlank()) "Room service" else "Room $room"
        else      -> "Takeaway #$no"
    }
}
