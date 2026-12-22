package com.kps.kcanteen.database

import android.content.ContentValues
import com.kps.kcanteen.database.DbContract.Profile as P
import com.kps.kcanteen.model.GstMode
import com.kps.kcanteen.model.Profile
import com.kps.kcanteen.util.DateUtil

/** The canteen's own details. Exactly one row, id = 1. */
class ProfileDao(private val helper: AppDatabase) {

    fun get(): Profile = helper.readableDatabase
        .query(DbContract.TABLE_PROFILE, null, "${P.ID}=1", null, null, null, null)
        .firstOrNull { c ->
            Profile(
                name = c.str(P.NAME),
                localName = c.str(P.LOCAL_NAME),
                address = c.str(P.ADDRESS),
                phone = c.str(P.PHONE),
                email = c.str(P.EMAIL),
                gstin = c.str(P.GSTIN),
                fssai = c.str(P.FSSAI),
                logoPath = c.str(P.LOGO_PATH),
                footer = c.str(P.FOOTER, "Thank you! Visit again"),
                upiId = c.str(P.UPI_ID),
                gstMode = GstMode.from(c.str(P.GST_MODE)),
                gstRateBp = c.int(P.GST_RATE, 500),
                taxInclusive = c.bool(P.TAX_INCL),
                billPrefix = c.str(P.BILL_PREFIX, "HC"),
                billYear = c.int(P.BILL_YEAR),
                billSeq = c.int(P.BILL_SEQ),
                dayCutoffHour = c.int(P.DAY_CUTOFF, 5),
                setupDone = c.bool(P.SETUP_DONE),
                askPinOnOpen = c.bool(P.ASK_PIN),
                discountLimitBp = c.int(P.DISC_LIMIT, 1000)
            )
        } ?: Profile()

    fun save(p: Profile) {
        val cv = ContentValues().apply {
            put(P.NAME, p.name)
            put(P.LOCAL_NAME, p.localName)
            put(P.ADDRESS, p.address)
            put(P.PHONE, p.phone)
            put(P.EMAIL, p.email)
            put(P.GSTIN, p.gstin)
            put(P.FSSAI, p.fssai)
            put(P.LOGO_PATH, p.logoPath)
            put(P.FOOTER, p.footer)
            put(P.UPI_ID, p.upiId)
            put(P.GST_MODE, p.gstMode.name)
            put(P.GST_RATE, p.gstRateBp)
            put(P.TAX_INCL, p.taxInclusive.toInt())
            put(P.BILL_PREFIX, p.billPrefix)
            put(P.DAY_CUTOFF, p.dayCutoffHour)
            put(P.SETUP_DONE, p.setupDone.toInt())
            put(P.ASK_PIN, p.askPinOnOpen.toInt())
            put(P.DISC_LIMIT, p.discountLimitBp)
        }
        val db = helper.writableDatabase
        val rows = db.update(DbContract.TABLE_PROFILE, cv, "${P.ID}=1", null)
        if (rows == 0) {
            cv.put(P.ID, 1)
            db.insert(DbContract.TABLE_PROFILE, null, cv)
        }
    }

    fun setAskPinOnOpen(ask: Boolean) {
        helper.writableDatabase.execSQL(
            "UPDATE ${DbContract.TABLE_PROFILE} SET ${P.ASK_PIN}=? WHERE ${P.ID}=1",
            arrayOf<Any>(if (ask) 1 else 0)
        )
    }

    fun setDiscountLimit(percentBp: Int) {
        helper.writableDatabase.execSQL(
            "UPDATE ${DbContract.TABLE_PROFILE} SET ${P.DISC_LIMIT}=? WHERE ${P.ID}=1",
            arrayOf<Any>(percentBp.coerceIn(0, 10_000))
        )
    }

    fun markSetupDone() {
        helper.writableDatabase.execSQL(
            "UPDATE ${DbContract.TABLE_PROFILE} SET ${P.SETUP_DONE}=1 WHERE ${P.ID}=1"
        )
    }

    fun isSetupDone(): Boolean = helper.readableDatabase
        .rawQuery("SELECT ${P.SETUP_DONE} FROM ${DbContract.TABLE_PROFILE} WHERE ${P.ID}=1", null)
        .firstOrNull { it.getInt(0) == 1 } ?: false

    /**
     * Reserves the next bill number. Resets to 1 each calendar year, so
     * HC-2026-0001 follows HC-2025-0318.
     *
     * Runs inside a transaction: two taps on Print must never get one number.
     */
    @Synchronized
    fun nextBillNo(businessDate: String): String {
        val db = helper.writableDatabase
        val year = DateUtil.yearOf(businessDate)
        db.beginTransaction()
        try {
            val cur = db.rawQuery(
                "SELECT ${P.BILL_PREFIX}, ${P.BILL_YEAR}, ${P.BILL_SEQ} " +
                    "FROM ${DbContract.TABLE_PROFILE} WHERE ${P.ID}=1", null
            )
            var prefix = "HC"
            var storedYear = 0
            var seq = 0
            cur.use { if (it.moveToFirst()) { prefix = it.getString(0) ?: "HC"; storedYear = it.getInt(1); seq = it.getInt(2) } }

            val nextSeq = if (storedYear == year) seq + 1 else 1
            db.execSQL(
                "UPDATE ${DbContract.TABLE_PROFILE} SET ${P.BILL_YEAR}=?, ${P.BILL_SEQ}=? WHERE ${P.ID}=1",
                arrayOf<Any>(year, nextSeq)
            )
            db.setTransactionSuccessful()
            return "%s-%d-%04d".format(prefix, year, nextSeq)
        } finally {
            db.endTransaction()
        }
    }

    /** Today's business date, honouring the canteen's cutoff hour. */
    fun today(): String = DateUtil.businessDate(cutoffHour = get().dayCutoffHour)
}
