package com.kps.kcanteen.print

import android.content.Context
import com.kps.kcanteen.database.Repo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Prints a slip that was built outside PrintService, such as a report. */
object PrintJob {

    suspend fun send(context: Context, slip: Slip): String = withContext(Dispatchers.IO) {
        val cfg = Repo.get(context).printer.get()
        if (!cfg.configured) return@withContext "No printer set up yet. Settings > Printer."
        when (val result = PrinterGateway.send(context, cfg, EscPos.encode(slip, cfg.paperWidth))) {
            is PrinterGateway.Result.Ok -> "Printed."
            is PrinterGateway.Result.Failed -> result.message
        }
    }
}
