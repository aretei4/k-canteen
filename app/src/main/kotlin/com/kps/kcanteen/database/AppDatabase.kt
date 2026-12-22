package com.kps.kcanteen.database

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import android.util.Log
import com.kps.kcanteen.model.DefaultMenu

/**
 * Thin SQLiteOpenHelper: schema creation, upgrade and first-run seed only.
 * Every read and write lives in a DAO.
 */
class AppDatabase private constructor(context: Context) :
    SQLiteOpenHelper(context.applicationContext, DB_NAME, null, DB_VERSION) {

    companion object {
        private const val TAG = "AppDatabase"
        const val DB_NAME = "kcanteen.db"
        const val DB_VERSION = 2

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

    /**
     * Migrations only ever add. A canteen that has been billing for a year
     * must come through an update with every bill intact, so nothing here
     * drops or recreates a table.
     */
    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        Log.i(TAG, "migrating database $oldVersion -> $newVersion")
        if (oldVersion < 2) {
            DbContract.Profile.MIGRATE_V2.forEach { sql ->
                try {
                    db.execSQL(sql)
                } catch (e: Exception) {
                    // A column already there is not a failure worth crashing on.
                    Log.w(TAG, "v2 migration step skipped: ${e.message}")
                }
            }
        }
    }

    override fun onConfigure(db: SQLiteDatabase) {
        super.onConfigure(db)
        db.setForeignKeyConstraintsEnabled(true)
    }

    /**
     * One blank profile row and one blank printer row so updates never miss,
     * plus a starter menu, so a new canteen can take an order on day one
     * instead of typing forty items in first. All of it is editable and
     * deletable; none of it is assumed to be right for a given kitchen.
     */
    private fun seed(db: SQLiteDatabase) {
        db.insert(DbContract.TABLE_PROFILE, null, ContentValues().apply {
            put(DbContract.Profile.ID, 1)
        })
        db.insert(DbContract.TABLE_PRINTER, null, ContentValues().apply {
            put(DbContract.Printer.ID, 1)
        })
        val categoryIds = mutableMapOf<String, Long>()
        DefaultMenu.categories.forEachIndexed { index, name ->
            val id = db.insert(DbContract.TABLE_CATEGORY, null, ContentValues().apply {
                put(DbContract.Category.NAME, name)
                put(DbContract.Category.SORT, index + 1)
                put(DbContract.Category.ACTIVE, 1)
            })
            categoryIds[name] = id
        }

        val sort = mutableMapOf<String, Int>()
        DefaultMenu.items.forEach { starter ->
            val categoryId = categoryIds[starter.category] ?: return@forEach
            val order = (sort[starter.category] ?: 0) + 1
            sort[starter.category] = order
            db.insert(DbContract.TABLE_ITEM, null, ContentValues().apply {
                put(DbContract.Item.CATEGORY, categoryId)
                put(DbContract.Item.NAME, starter.name)
                put(DbContract.Item.SHORT_CODE, starter.shortCode)
                put(DbContract.Item.PRICE, starter.price)
                put(DbContract.Item.HALF_PRICE, starter.halfPrice)
                put(DbContract.Item.HAS_HALF, if (starter.hasHalf) 1 else 0)
                put(DbContract.Item.IS_VEG, if (starter.isVeg) 1 else 0)
                put(DbContract.Item.AVAILABLE, 1)
                put(DbContract.Item.SORT, order)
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
