package com.kps.kcanteen.print

import com.kps.kcanteen.model.Bill
import com.kps.kcanteen.model.DaySummary
import com.kps.kcanteen.model.GstMode
import com.kps.kcanteen.model.Order
import com.kps.kcanteen.model.OrderLine
import com.kps.kcanteen.model.PayMode
import com.kps.kcanteen.model.Payment
import com.kps.kcanteen.model.Profile
import com.kps.kcanteen.util.DateUtil
import com.kps.kcanteen.util.Money

/**
 * Lays out the three slips this app prints: the customer bill, the kitchen
 * order ticket, and the day-end summary.
 *
 * The bill's title and tax block follow the GST mode frozen on the bill, not
 * the canteen's current setting — an old bill must keep printing the way it
 * was issued.
 */
object SlipBuilder {

    fun bill(
        profile: Profile,
        order: Order,
        lines: List<OrderLine>,
        bill: Bill,
        payments: List<Payment>,
        cashierName: String,
        cols: Int,
        duplicate: Boolean = false
    ): Slip {
        val w = SlipWriter(cols)

        if (duplicate) {
            w.center("** DUPLICATE **", bold = true).blank()
        }

        w.center(profile.name.uppercase(), bold = true, big = cols >= 48)
        if (profile.localName.isNotBlank()) w.center(profile.localName)
        if (profile.address.isNotBlank()) w.center(profile.address)
        if (profile.phone.isNotBlank()) w.center("Ph: ${profile.phone}")
        if (profile.fssai.isNotBlank()) w.center("FSSAI: ${profile.fssai}")
        if (bill.gstMode != GstMode.NONE && profile.gstin.isNotBlank()) {
            w.center("GSTIN: ${profile.gstin}")
        }

        w.blank()
        w.center(titleFor(bill.gstMode), bold = true)
        w.rule()

        w.pair("Bill: ${bill.billNo}", DateUtil.billDate(bill.createdAt))
        w.pair(orderLineText(order), DateUtil.time(bill.createdAt))
        if (cashierName.isNotBlank()) w.left("Cashier: $cashierName")
        if (bill.customerName.isNotBlank()) {
            w.left("Customer: ${bill.customerName}")
        }
        if (bill.customerPhone.isNotBlank()) w.left("Mobile: ${bill.customerPhone}")

        w.rule()
        w.itemHeader()

        lines.filter { it.isActive }.forEach { line ->
            w.item(
                line.displayName,
                line.qty.toString(),
                Money.short(line.rate),
                Money.short(line.amount)
            )
            if (line.localName.isNotBlank()) w.left("  ${line.localName}")
            if (line.note.isNotBlank()) w.note(line.note)
        }

        w.rule()
        w.pair("Subtotal", Money.plain(bill.subtotal))
        if (bill.discount > 0) w.pair("Discount", "- " + Money.plain(bill.discount))

        if (bill.gstMode == GstMode.REGULAR && bill.tax > 0) {
            w.pair("CGST ${bill.halfRateText}%", Money.plain(bill.cgst))
            w.pair("SGST ${bill.halfRateText}%", Money.plain(bill.sgst))
        }
        if (bill.roundOff != 0L) w.pair("Round off", Money.plain(bill.roundOff))

        w.rule()
        w.pair("TOTAL", "Rs " + Money.plain(bill.total), bold = true)

        if (payments.isNotEmpty()) {
            val text = payments.joinToString(" + ") { p ->
                if (payments.size == 1) p.mode.label
                else "${p.mode.label} ${Money.short(p.amount)}"
            }
            w.left("Paid: $text")
            payments.firstOrNull { it.mode == PayMode.CASH && it.change > 0 }?.let {
                w.pair("Cash given", Money.plain(it.tendered))
                w.pair("Change", Money.plain(it.change))
            }
        }

        if (bill.status.name == "CANCELLED") {
            w.rule()
            w.center("*** CANCELLED ***", bold = true)
            if (bill.cancelReason.isNotBlank()) w.center(bill.cancelReason)
        }

        w.rule()

        if (bill.gstMode == GstMode.COMPOSITION) {
            w.center("Composition taxable person, not")
            w.center("eligible to collect tax on supplies")
            w.blank()
        }

        if (profile.upiId.isNotBlank()) {
            w.center("Scan to pay")
            w.qr(upiUri(profile, bill), profile.upiId)
            w.blank()
        }

        if (profile.footer.isNotBlank()) w.center(profile.footer)
        w.blank(2)
        return w.build()
    }

    /** Only the items that have not gone to the kitchen yet (FR-3.6). */
    fun kot(
        order: Order,
        newLines: List<OrderLine>,
        kotNo: Int,
        cashierName: String,
        cols: Int
    ): Slip {
        val w = SlipWriter(cols)
        w.center("KOT #$kotNo", bold = true, big = true)
        w.center(order.title, bold = true)
        w.rule()
        w.pair("Order #${order.orderNo}", DateUtil.time(System.currentTimeMillis()))
        if (cashierName.isNotBlank()) w.left("By: $cashierName")
        w.rule()

        newLines.filter { it.isActive }.forEach { line ->
            w.left("${line.qty} x ${line.displayName}", bold = true)
            if (line.localName.isNotBlank()) w.left("    ${line.localName}")
            if (line.note.isNotBlank()) w.note(line.note)
        }

        w.rule()
        w.blank(2)
        return w.build()
    }

    fun dayEnd(
        profile: Profile,
        summary: DaySummary,
        closedByName: String,
        cols: Int
    ): Slip {
        val w = SlipWriter(cols)
        w.center(profile.name.uppercase(), bold = true)
        w.center("DAY-END SUMMARY", bold = true)
        w.rule()
        w.left(DateUtil.longDate(summary.businessDate))
        if (closedByName.isNotBlank()) w.left("Closed by: $closedByName")
        w.rule()
        w.pair("Total sales", Money.plain(summary.totalSales), bold = true)
        w.pair("Bills", summary.billCount.toString())
        w.rule()
        PayMode.values().forEach { mode ->
            val amount = summary.byMode[mode] ?: return@forEach
            w.pair(mode.label, Money.plain(amount))
        }
        w.rule()
        w.pair("Discounts given", Money.plain(summary.discounts))
        w.pair(
            "Cancelled bills",
            "${summary.cancelledCount} / " + Money.plain(summary.cancelledValue)
        )
        summary.closed?.let { close ->
            w.rule()
            w.pair("Cash expected", Money.plain(close.cashExpected))
            w.pair("Cash counted", Money.plain(close.cashActual))
            val label = when {
                close.difference < 0 -> "Short"
                close.difference > 0 -> "Excess"
                else -> "Tallied"
            }
            w.pair(label, Money.plain(kotlin.math.abs(close.difference)), bold = true)
        }
        if (summary.openOrders.isNotEmpty()) {
            w.rule()
            w.left("Carried forward:", bold = true)
            summary.openOrders.forEach {
                w.pair("  ${it.order.title}", Money.plain(it.total))
            }
        }
        w.rule()
        w.center(DateUtil.time(System.currentTimeMillis()))
        w.blank(2)
        return w.build()
    }

    fun test(profile: Profile, cols: Int): Slip {
        val w = SlipWriter(cols)
        w.center("PRINTER TEST", bold = true, big = true)
        w.rule()
        w.center(profile.name.ifBlank { "K-Canteen" })
        if (profile.localName.isNotBlank()) w.center(profile.localName)
        w.rule()
        w.itemHeader()
        w.item("Masala Dosa", "2", "60", "120")
        w.item("Tea", "3", "15", "45")
        w.rule()
        w.pair("TOTAL", "Rs 165.00", bold = true)
        w.rule()
        w.center("$cols columns on this paper")
        w.center(DateUtil.time(System.currentTimeMillis()))
        w.blank(2)
        return w.build()
    }

    private fun titleFor(mode: GstMode) = when (mode) {
        GstMode.REGULAR -> "TAX INVOICE"
        GstMode.COMPOSITION -> "BILL OF SUPPLY"
        GstMode.NONE -> "BILL"
    }

    private fun orderLineText(order: Order) = when (order.type.name) {
        "DINE_IN" -> "Table: ${order.tableNo.ifBlank { "-" }} (Dine-in)"
        "ROOM" -> "Room: ${order.roomNo.ifBlank { "-" }}"
        else -> "Takeaway #${order.orderNo}"
    }

    /** Standard UPI deep link; the amount makes the QR one-scan for the guest. */
    fun upiUri(profile: Profile, bill: Bill): String {
        val name = profile.name.ifBlank { "Canteen" }
            .replace("&", " ").replace("#", " ")
        val amount = "%.2f".format(bill.total / 100.0)
        return "upi://pay?pa=${profile.upiId}&pn=${name.replace(" ", "%20")}" +
            "&am=$amount&cu=INR&tn=${bill.billNo}"
    }
}
