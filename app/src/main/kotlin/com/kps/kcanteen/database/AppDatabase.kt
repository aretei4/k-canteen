package com.kps.kcanteen.database

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import android.util.Log

/**
 * Thin SQLiteOpenHelper: schema creation, upgrade and first-run seed only.
 * Every read and write lives in a DAO.
 */
class AppDatabase private constructor(context: Context) :
    SQLiteOpenHelper(context.applicationContext, DB_NAME, null, DB_VERSION) {

    companion object {
        private const val TAG = "AppDatabase"
        const val DB_NAME = "kcanteen.db"
        const val DB_VERSION = 1

        @Volatile private var instance: AppDatabase? = null

        fun get(ctx: Context): AppDatabase =
            instance ?: synchronized(this) {
                instance ?: AppDatabase(ctx).also { instance = it }
            }

        /** Forces the next get() to reopen the file — used after a restore. */
        fun reset() = synchronized(this) {
            instance?.close()
            instance = null
        }
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(DbContract.Profile.CREATE)
        db.execSQL(DbContract.User.CREATE)
        db.execSQL(DbContract.Category.CREATE)
        db.execSQL(DbContract.Item.CREATE)
        db.execSQL(DbContract.Order.CREATE)
        db.execSQL(DbContract.OrderItem.CREATE)
        db.execSQL(DbContract.Bill.CREATE)
        db.execSQL(DbContract.Payment.CREATE)
        db.execSQL(DbContract.DayClose.CREATE)
        db.execSQL(DbContract.Printer.CREATE)
        DbContract.INDEXES.forEach { db.execSQL(it) }
        seed(db)
        Log.d(TAG, "database created")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        // v1 is the first shipped schema; future versions add migrations here
        // rather than dropping, so nobody loses a year of bills to an update.
        Log.w(TAG, "no migration path $oldVersion -> $newVersion")
    }

    override fun onConfigure(db: SQLiteDatabase) {
        super.onConfigure(db)
        db.setForeignKeyConstraintsEnabled(true)
    }

    /**
     * One blank profile row and one blank printer row so updates never miss,
     * plus the four categories every canteen turns out to need. They can be
     * renamed or deleted; they exist so the first item has somewhere to go.
     */
    private fun seed(db: SQLiteDatabase) {
        db.insert(DbContract.TABLE_PROFILE, null, ContentValues().apply {
            put(DbContract.Profile.ID, 1)
        })
        db.insert(DbContract.TABLE_PRINTER, null, ContentValues().apply {
            put(DbContract.Printer.ID, 1)
        })
        listOf("Breakfast", "Meals", "Snacks", "Beverages").forEachIndexed { index, name ->
            db.insert(DbContract.TABLE_CATEGORY, null, ContentValues().apply {
                put(DbContract.Category.NAME, name)
                put(DbContract.Category.SORT, index + 1)
                put(DbContract.Category.ACTIVE, 1)
            })
        }
    }

    /** Wipes transactional data but keeps menu, users and settings. */
    fun clearTransactions() {
        writableDatabase.apply {
            delete(DbContract.TABLE_PAYMENT, null, null)
            delete(DbContract.TABLE_BILL, null, null)
            delete(DbContract.TABLE_ORDITEM, null, null)
            delete(DbContract.TABLE_ORDER, null, null)
            delete(DbContract.TABLE_DAYCLOSE, null, null)
        }
    }
}
