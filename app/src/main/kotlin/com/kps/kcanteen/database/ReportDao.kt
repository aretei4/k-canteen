package com.kps.kcanteen.database

import com.kps.kcanteen.database.DbContract.Bill as B
import com.kps.kcanteen.database.DbContract.Category as C
import com.kps.kcanteen.database.DbContract.Item as I
import com.kps.kcanteen.database.DbContract.OrderItem as OI
import com.kps.kcanteen.database.DbContract.Payment as PY
import com.kps.kcanteen.model.CategorySalesRow
import com.kps.kcanteen.model.DayPoint
import com.kps.kcanteen.model.DaySummary
import com.kps.kcanteen.model.ItemSalesRow
import com.kps.kcanteen.model.ModeSalesRow
import com.kps.kcanteen.model.PayMode
import com.kps.kcanteen.util.DateUtil

/**
 * Every report reads from bills and their order lines. Cancelled bills are
 * excluded from sales totals but counted separately, because the owner wants
 * to see both "what I earned" and "what went wrong".
 */
class ReportDao(private val helper: AppDatabase) {

    private val paidBills = "${DbContract.TABLE_BILL} b"
    private val paidOnly = "b.${B.STATUS}='PAID'"

    // ── headline numbers ───────────────────────────────────────────────────

    fun salesOn(businessDate: String): Long = helper.readableDatabase.rawQuery(
        "SELECT IFNULL(SUM(b.${B.TOTAL}),0) FROM $paidBills WHERE $paidOnly AND b.${B.BIZ_DATE}=?",
        arrayOf(businessDate)
    ).firstOrNull { it.getLong(0) } ?: 0L

    fun billCountOn(businessDate: String): Int = helper.readableDatabase.rawQuery(
        "SELECT COUNT(*) FROM $paidBills WHERE $paidOnly AND b.${B.BIZ_DATE}=?",
        arrayOf(businessDate)
    ).firstOrNull { it.getInt(0) } ?: 0

    fun salesBetween(from: String, to: String): Long = helper.readableDatabase.rawQuery(
        "SELECT IFNULL(SUM(b.${B.TOTAL}),0) FROM $paidBills " +
            "WHERE $paidOnly AND b.${B.BIZ_DATE} BETWEEN ? AND ?",
        arrayOf(from, to)
    ).firstOrNull { it.getLong(0) } ?: 0L

    fun billCountBetween(from: String, to: String): Int = helper.readableDatabase.rawQuery(
        "SELECT COUNT(*) FROM $paidBills WHERE $paidOnly AND b.${B.BIZ_DATE} BETWEEN ? AND ?",
        arrayOf(from, to)
    ).firstOrNull { it.getInt(0) } ?: 0

    // ── payment split ──────────────────────────────────────────────────────

    fun byModeOn(businessDate: String): Map<PayMode, Long> = byModeBetween(businessDate, businessDate)

    fun byModeBetween(from: String, to: String): Map<PayMode, Long> {
        val sql = """
            SELECT p.${PY.MODE} AS mode, IFNULL(SUM(p.${PY.AMOUNT}),0) AS amt
            FROM ${DbContract.TABLE_PAYMENT} p
            JOIN ${DbContract.TABLE_BILL} b ON b.${B.ID} = p.${PY.BILL_ID}
            WHERE b.${B.STATUS}='PAID' AND b.${B.BIZ_DATE} BETWEEN ? AND ?
            GROUP BY p.${PY.MODE}
        """.trimIndent()
        val out = linkedMapOf<PayMode, Long>()
        helper.readableDatabase.rawQuery(sql, arrayOf(from, to)).mapAll { c ->
            out[PayMode.from(c.str("mode"))] = c.long("amt")
        }
        return out
    }

    fun modeRows(from: String, to: String): List<ModeSalesRow> {
        val sql = """
            SELECT p.${PY.MODE} AS mode, COUNT(DISTINCT p.${PY.BILL_ID}) AS cnt,
                   IFNULL(SUM(p.${PY.AMOUNT}),0) AS amt
            FROM ${DbContract.TABLE_PAYMENT} p
            JOIN ${DbContract.TABLE_BILL} b ON b.${B.ID} = p.${PY.BILL_ID}
            WHERE b.${B.STATUS}='PAID' AND b.${B.BIZ_DATE} BETWEEN ? AND ?
            GROUP BY p.${PY.MODE}
            ORDER BY amt DESC
        """.trimIndent()
        return helper.readableDatabase.rawQuery(sql, arrayOf(from, to)).mapAll { c ->
            ModeSalesRow(PayMode.from(c.str("mode")), c.int("cnt"), c.long("amt"))
        }
    }

    // ── discounts and cancellations ────────────────────────────────────────

    fun discountsBetween(from: String, to: String): Long = helper.readableDatabase.rawQuery(
        "SELECT IFNULL(SUM(b.${B.DISCOUNT}),0) FROM $paidBills " +
            "WHERE $paidOnly AND b.${B.BIZ_DATE} BETWEEN ? AND ?",
        arrayOf(from, to)
    ).firstOrNull { it.getLong(0) } ?: 0L

    /** count to value, for the "2 · ₹185" line on the day-end screen. */
    fun cancelledBetween(from: String, to: String): Pair<Int, Long> =
        helper.readableDatabase.rawQuery(
            "SELECT COUNT(*), IFNULL(SUM(b.${B.TOTAL}),0) FROM $paidBills " +
                "WHERE b.${B.STATUS}='CANCELLED' AND b.${B.BIZ_DATE} BETWEEN ? AND ?",
            arrayOf(from, to)
        ).firstOrNull { it.getInt(0) to it.getLong(1) } ?: (0 to 0L)

    // ── day-wise series for the bar chart ──────────────────────────────────

    fun dayPoints(from: String, to: String): List<DayPoint> {
        val sql = """
            SELECT b.${B.BIZ_DATE} AS d, IFNULL(SUM(b.${B.TOTAL}),0) AS amt
            FROM $paidBills
            WHERE $paidOnly AND b.${B.BIZ_DATE} BETWEEN ? AND ?
            GROUP BY b.${B.BIZ_DATE}
        """.trimIndent()
        val totals = mutableMapOf<String, Long>()
        helper.readableDatabase.rawQuery(sql, arrayOf(from, to)).mapAll { c ->
            totals[c.str("d")] = c.long("amt")
        }
        // Fill the gaps so a closed day still shows as an empty bar.
        return DateUtil.range(from, to).map { key ->
            DayPoint(key, DateUtil.dayOfWeek(key), totals[key] ?: 0L)
        }
    }

    // ── item and category sales ────────────────────────────────────────────

    fun itemSales(from: String, to: String, limit: Int = 0): List<ItemSalesRow> {
        val cap = if (limit > 0) "LIMIT $limit" else ""
        val sql = """
            SELECT oi.${OI.ITEM_ID} AS item_id, oi.${OI.NAME} AS name,
                   SUM(oi.${OI.QTY}) AS qty,
                   SUM(oi.${OI.QTY} * oi.${OI.RATE}) AS amt
            FROM ${DbContract.TABLE_ORDITEM} oi
            JOIN ${DbContract.TABLE_BILL} b ON b.${B.ORDER_ID} = oi.${OI.ORDER_ID}
            WHERE b.${B.STATUS}='PAID' AND oi.${OI.STATUS}='ACTIVE'
              AND b.${B.BIZ_DATE} BETWEEN ? AND ?
            GROUP BY oi.${OI.NAME}
            ORDER BY amt DESC
            $cap
        """.trimIndent()
        return helper.readableDatabase.rawQuery(sql, arrayOf(from, to)).mapAll { c ->
            ItemSalesRow(c.long("item_id"), c.str("name"), c.int("qty"), c.long("amt"))
        }
    }

    fun categorySales(from: String, to: String): List<CategorySalesRow> {
        val sql = """
            SELECT IFNULL(c.${C.NAME}, 'Uncategorised') AS name,
                   SUM(oi.${OI.QTY}) AS qty,
                   SUM(oi.${OI.QTY} * oi.${OI.RATE}) AS amt
            FROM ${DbContract.TABLE_ORDITEM} oi
            JOIN ${DbContract.TABLE_BILL} b ON b.${B.ORDER_ID} = oi.${OI.ORDER_ID}
            LEFT JOIN ${DbContract.TABLE_ITEM} i ON i.${I.ID} = oi.${OI.ITEM_ID}
            LEFT JOIN ${DbContract.TABLE_CATEGORY} c ON c.${C.ID} = i.${I.CATEGORY}
            WHERE b.${B.STATUS}='PAID' AND oi.${OI.STATUS}='ACTIVE'
              AND b.${B.BIZ_DATE} BETWEEN ? AND ?
            GROUP BY name
            ORDER BY amt DESC
        """.trimIndent()
        return helper.readableDatabase.rawQuery(sql, arrayOf(from, to)).mapAll { c ->
            CategorySalesRow(c.str("name"), c.int("qty"), c.long("amt"))
        }
    }

    // ── GST (kept for the day-end slip; the report tab is phase 2) ──────────

    fun gstBetween(from: String, to: String): Triple<Long, Long, Long> =
        helper.readableDatabase.rawQuery(
            "SELECT IFNULL(SUM(b.${B.TAXABLE}),0), IFNULL(SUM(b.${B.CGST}),0), " +
                "IFNULL(SUM(b.${B.SGST}),0) FROM $paidBills " +
                "WHERE $paidOnly AND b.${B.BIZ_DATE} BETWEEN ? AND ?",
            arrayOf(from, to)
        ).firstOrNull { Triple(it.getLong(0), it.getLong(1), it.getLong(2)) }
            ?: Triple(0L, 0L, 0L)

    // ── the one call the day-end screen needs ──────────────────────────────

    fun daySummary(businessDate: String, openOrders: List<com.kps.kcanteen.model.OpenOrderRow>,
                   closed: com.kps.kcanteen.model.DayClose?): DaySummary {
        val (cancelCount, cancelValue) = cancelledBetween(businessDate, businessDate)
        return DaySummary(
            businessDate = businessDate,
            totalSales = salesOn(businessDate),
            billCount = billCountOn(businessDate),
            byMode = byModeOn(businessDate),
            discounts = discountsBetween(businessDate, businessDate),
            cancelledCount = cancelCount,
            cancelledValue = cancelValue,
            openOrders = openOrders,
            closed = closed
        )
    }
}
