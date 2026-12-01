package com.kps.kcanteen.database

import android.content.ContentValues
import com.kps.kcanteen.database.DbContract.Printer as Pr
import com.kps.kcanteen.model.PrinterConfig
import com.kps.kcanteen.model.PrinterType

/** Single-row printer settings. */
class PrinterDao(private val helper: AppDatabase) {

    fun get(): PrinterConfig = helper.readableDatabase
        .query(DbContract.TABLE_PRINTER, null, "${Pr.ID}=1", null, null, null, null)
        .firstOrNull { c ->
            PrinterConfig(
                type = PrinterType.from(c.str(Pr.TYPE)),
                address = c.str(Pr.ADDRESS),
                name = c.str(Pr.NAME),
                paperWidth = c.int(Pr.WIDTH, 58),
                printKot = c.bool(Pr.PRINT_KOT),
                copies = c.int(Pr.COPIES, 1)
            )
        } ?: PrinterConfig()

    fun save(cfg: PrinterConfig) {
        val cv = ContentValues().apply {
            put(Pr.TYPE, cfg.type.name)
            put(Pr.ADDRESS, cfg.address)
            put(Pr.NAME, cfg.name)
            put(Pr.WIDTH, cfg.paperWidth)
            put(Pr.PRINT_KOT, cfg.printKot.toInt())
            put(Pr.COPIES, cfg.copies.coerceIn(1, 3))
        }
        val db = helper.writableDatabase
        if (db.update(DbContract.TABLE_PRINTER, cv, "${Pr.ID}=1", null) == 0) {
            cv.put(Pr.ID, 1)
            db.insert(DbContract.TABLE_PRINTER, null, cv)
        }
    }
}
