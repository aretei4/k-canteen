package com.kps.kcanteen.print

import android.content.Context
import com.kps.kcanteen.database.Repo
import com.kps.kcanteen.model.Bill
import com.kps.kcanteen.model.DaySummary
import com.kps.kcanteen.model.Order
import com.kps.kcanteen.model.OrderLine
import com.kps.kcanteen.model.Payment
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * What the screens call. Builds the slip, hands it to the gateway off the
 * main thread, and reports a message a cashier can act on.
 */
class PrintService(private val context: Context) {

    private val repo = Repo.get(context)

    data class Outcome(val ok: Boolean, val message: String, val slip: Slip)

    suspend fun printBill(
        bill: Bill,
        order: Order,
        lines: List<OrderLine>,
        payments: List<Payment>,
        duplicate: Boolean
    ): Outcome = withContext(Dispatchers.IO) {
        val profile = repo.profile.get()
        val cfg = repo.printer.get()
        val cashier = repo.users.byId(bill.createdBy)?.name.orEmpty()
        val slip = SlipBuilder.bill(
            profile, order, lines, bill, payments, cashier, cfg.cols, duplicate
        )
        deliver(slip, "Bill printed.")
    }

    suspend fun printKot(order: Order, newLines: List<OrderLine>, kotNo: Int, cashier: String):
        Outcome = withContext(Dispatchers.IO) {
        val cfg = repo.printer.get()
        val slip = SlipBuilder.kot(order, newLines, kotNo, cashier, cfg.cols)
        deliver(slip, "KOT sent to kitchen.")
    }

    suspend fun printDayEnd(summary: DaySummary, closedBy: String): Outcome =
        withContext(Dispatchers.IO) {
            val cfg = repo.printer.get()
            val slip = SlipBuilder.dayEnd(repo.profile.get(), summary, closedBy, cfg.cols)
            deliver(slip, "Day-end summary printed.")
        }

    suspend fun printTest(): Outcome = withContext(Dispatchers.IO) {
        val cfg = repo.printer.get()
        val slip = SlipBuilder.test(repo.profile.get(), cfg.cols)
        deliver(slip, "Test slip sent.")
    }

    /** Builds the bill slip without printing — used by the preview and share. */
    fun previewBill(
        bill: Bill,
        order: Order,
        lines: List<OrderLine>,
        payments: List<Payment>,
        duplicate: Boolean = false
    ): Slip {
        val cfg = repo.printer.get()
        val cashier = repo.users.byId(bill.createdBy)?.name.orEmpty()
        return SlipBuilder.bill(
            repo.profile.get(), order, lines, bill, payments, cashier, cfg.cols, duplicate
        )
    }

    private fun deliver(slip: Slip, okMessage: String): Outcome {
        val cfg = repo.printer.get()
        if (!cfg.configured) {
            return Outcome(false, "No printer set up yet. Settings > Printer.", slip)
        }
        val payload = EscPos.encode(slip, cfg.paperWidth)
        var last: PrinterGateway.Result = PrinterGateway.Result.Failed("Not sent.")
        repeat(cfg.copies.coerceIn(1, 3)) {
            last = PrinterGateway.send(context, cfg, payload)
            if (last is PrinterGateway.Result.Failed) return@repeat
        }
        return when (val r = last) {
            is PrinterGateway.Result.Ok -> Outcome(true, okMessage, slip)
            is PrinterGateway.Result.Failed -> Outcome(false, r.message, slip)
        }
    }
}
