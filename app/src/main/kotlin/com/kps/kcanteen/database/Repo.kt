package com.kps.kcanteen.database

import android.content.Context

/**
 * One place that owns the DAOs, so screens never build their own.
 * Deliberately not an injection framework — this app has one database and
 * one process, and a singleton is easier to follow at 11 p.m. in a canteen.
 */
class Repo private constructor(context: Context) {

    private val helper = AppDatabase.get(context)

    val profile = ProfileDao(helper)
    val users = UserDao(helper)
    val menu = MenuDao(helper)
    val orders = OrderDao(helper)
    val bills = BillDao(helper)
    val dayClose = DayCloseDao(helper)
    val printer = PrinterDao(helper)
    val reports = ReportDao(helper)

    val db: AppDatabase get() = helper

    /** Business date for "now", honouring the canteen's cutoff hour. */
    fun today(): String = profile.today()

    companion object {
        @Volatile private var instance: Repo? = null

        fun get(context: Context): Repo =
            instance ?: synchronized(this) {
                instance ?: Repo(context.applicationContext).also { instance = it }
            }

        /** Called after a restore replaces the database file. */
        fun reset() = synchronized(this) {
            AppDatabase.reset()
            instance = null
        }
    }
}
