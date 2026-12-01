package com.kps.kcanteen.database

import android.content.ContentValues
import com.kps.kcanteen.database.DbContract.DayClose as D
import com.kps.kcanteen.model.DayClose

class DayCloseDao(private val helper: AppDatabase) {

    fun get(businessDate: String): DayClose? = helper.readableDatabase.query(
        DbContract.TABLE_DAYCLOSE, null, "${D.BIZ_DATE}=?", arrayOf(businessDate), null, null, null
    ).firstOrNull { c ->
        DayClose(
            businessDate = c.str(D.BIZ_DATE),
            totalSales = c.long(D.SALES),
            billCount = c.int(D.BILLS),
            cashExpected = c.long(D.CASH_EXP),
            cashActual = c.long(D.CASH_ACT),
            difference = c.long(D.DIFF),
            closedBy = c.long(D.CLOSED_BY),
            closedAt = c.long(D.CLOSED_AT)
        )
    }

    fun isClosed(businessDate: String) = get(businessDate) != null

    fun save(dc: DayClose) {
        helper.writableDatabase.insertWithOnConflict(
            DbContract.TABLE_DAYCLOSE, null,
            ContentValues().apply {
                put(D.BIZ_DATE, dc.businessDate)
                put(D.SALES, dc.totalSales)
                put(D.BILLS, dc.billCount)
                put(D.CASH_EXP, dc.cashExpected)
                put(D.CASH_ACT, dc.cashActual)
                put(D.DIFF, dc.difference)
                put(D.CLOSED_BY, dc.closedBy)
                put(D.CLOSED_AT, dc.closedAt)
            },
            android.database.sqlite.SQLiteDatabase.CONFLICT_REPLACE
        )
    }

    fun lastClosedDate(): String? = helper.readableDatabase.rawQuery(
        "SELECT ${D.BIZ_DATE} FROM ${DbContract.TABLE_DAYCLOSE} ORDER BY ${D.BIZ_DATE} DESC LIMIT 1",
        null
    ).firstOrNull { it.getString(0) }
}
