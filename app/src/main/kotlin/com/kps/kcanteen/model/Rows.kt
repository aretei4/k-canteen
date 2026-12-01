package com.kps.kcanteen.model

/** Read-only shapes built by report / list queries. */

data class OpenOrderRow(
    val order: Order,
    val itemCount: Int,
    val total: Long
)

data class CartLine(
    val item: MenuItem,
    val portion: Portion,
    val qty: Int,
    val note: String = ""
) {
    val rate: Long get() = item.rateFor(portion)
    val amount: Long get() = rate * qty
}

data class BillTotals(
    val subtotal: Long = 0,
    val discount: Long = 0,
    val taxable: Long = 0,
    val cgst: Long = 0,
    val sgst: Long = 0,
    val roundOff: Long = 0,
    val total: Long = 0,
    val gstMode: GstMode = GstMode.NONE,
    val gstRateBp: Int = 0
) {
    val tax get() = cgst + sgst
    val halfRateText: String
        get() = (gstRateBp / 200.0).let { if (it % 1.0 == 0.0) "${it.toInt()}" else "$it" }
}

data class DaySummary(
    val businessDate: String = "",
    val totalSales: Long = 0,
    val billCount: Int = 0,
    val byMode: Map<PayMode, Long> = emptyMap(),
    val discounts: Long = 0,
    val cancelledCount: Int = 0,
    val cancelledValue: Long = 0,
    val openOrders: List<OpenOrderRow> = emptyList(),
    val closed: DayClose? = null
) {
    val cash get() = byMode[PayMode.CASH] ?: 0L
}

data class DayPoint(val businessDate: String, val label: String, val total: Long)

data class ItemSalesRow(
    val itemId: Long,
    val name: String,
    val qty: Int,
    val amount: Long
)

data class CategorySalesRow(
    val name: String,
    val qty: Int,
    val amount: Long
)

data class ModeSalesRow(val mode: PayMode, val count: Int, val amount: Long)

data class BillListRow(
    val bill: Bill,
    val orderTitle: String,
    val modes: String
)
