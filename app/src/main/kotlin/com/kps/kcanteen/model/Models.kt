package com.kps.kcanteen.model

/** Every amount field below is PAISE. */

data class Profile(
    val name: String = "",
    val localName: String = "",
    val address: String = "",
    val phone: String = "",
    val email: String = "",
    val gstin: String = "",
    val fssai: String = "",
    val logoPath: String = "",
    val footer: String = "Thank you! Visit again",
    val upiId: String = "",
    val gstMode: GstMode = GstMode.NONE,
    /** percent x 100, so 5% is 500. */
    val gstRateBp: Int = 500,
    val taxInclusive: Boolean = false,
    val billPrefix: String = "HC",
    val billYear: Int = 0,
    val billSeq: Int = 0,
    val dayCutoffHour: Int = 5,
    val setupDone: Boolean = false,
    /** FR change CR-1: off means the app opens straight to Home as owner. */
    val askPinOnOpen: Boolean = false,
    /** Percent x 100. A discount above this needs the owner's PIN. */
    val discountLimitBp: Int = 1000
) {
    val discountLimitText: String
        get() = (discountLimitBp / 100.0).let {
            if (it % 1.0 == 0.0) "${it.toInt()}" else "$it"
        }

    val gstRateText: String
        get() = (gstRateBp / 100.0).let { if (it % 1.0 == 0.0) "${it.toInt()}" else "$it" }
    /** Half the rate, as CGST and SGST each take half. */
    val halfRateText: String
        get() = (gstRateBp / 200.0).let { if (it % 1.0 == 0.0) "${it.toInt()}" else "$it" }
}

data class User(
    val id: Long = 0,
    val name: String = "",
    val mobile: String = "",
    val pinHash: String = "",
    val role: Role = Role.CASHIER,
    val active: Boolean = true,
    val createdAt: Long = 0
) {
    val isOwner get() = role == Role.OWNER
}

data class Category(
    val id: Long = 0,
    val name: String = "",
    val sort: Int = 0,
    val active: Boolean = true,
    val itemCount: Int = 0
)

data class MenuItem(
    val id: Long = 0,
    val categoryId: Long = 0,
    val categoryName: String = "",
    val name: String = "",
    val localName: String = "",
    val shortCode: String = "",
    val price: Long = 0,
    val halfPrice: Long = 0,
    val hasHalf: Boolean = false,
    val isVeg: Boolean = true,
    val available: Boolean = true,
    val outOfStockDate: String? = null,
    val sort: Int = 0,
    val billedOnce: Boolean = false
) {
    fun outOfStockOn(businessDate: String) = outOfStockDate == businessDate
    fun sellableOn(businessDate: String) = available && !outOfStockOn(businessDate)
    fun rateFor(portion: Portion) =
        if (portion == Portion.HALF && hasHalf) halfPrice else price
}

data class Order(
    val id: Long = 0,
    val orderNo: Int = 0,
    val type: OrderType = OrderType.TAKEAWAY,
    val tableNo: String = "",
    val roomNo: String = "",
    val status: OrderStatus = OrderStatus.OPEN,
    val businessDate: String = "",
    val note: String = "",
    val createdBy: Long = 0,
    val createdAt: Long = 0,
    val updatedAt: Long = 0
) {
    /** "Table 4", "Room 203" or "Takeaway #12" — the line every screen shows. */
    val title: String
        get() = when (type) {
            OrderType.DINE_IN  -> if (tableNo.isBlank()) "Dine-in" else "Table $tableNo"
            OrderType.ROOM     -> if (roomNo.isBlank()) "Room service" else "Room $roomNo"
            OrderType.TAKEAWAY -> "Takeaway #$orderNo"
        }

    val badge: String
        get() = when (type) {
            OrderType.DINE_IN  -> if (tableNo.isBlank()) "DI" else "T$tableNo"
            OrderType.ROOM     -> if (roomNo.isBlank()) "RM" else "R$roomNo"
            OrderType.TAKEAWAY -> "TA"
        }
}

data class OrderLine(
    val id: Long = 0,
    val orderId: Long = 0,
    val itemId: Long = 0,
    val name: String = "",
    val localName: String = "",
    val portion: Portion = Portion.FULL,
    val qty: Int = 1,
    val rate: Long = 0,
    val note: String = "",
    val kotNo: Int = 0,
    val status: LineStatus = LineStatus.ACTIVE,
    val cancelReason: String = "",
    val createdAt: Long = 0
) {
    val amount: Long get() = rate * qty
    val isActive get() = status == LineStatus.ACTIVE
    val displayName: String get() = if (portion == Portion.HALF) "$name (Half)" else name
}

data class Bill(
    val id: Long = 0,
    val billNo: String = "",
    val orderId: Long = 0,
    val businessDate: String = "",
    val subtotal: Long = 0,
    val discountType: DiscountType = DiscountType.NONE,
    val discountValue: Long = 0,
    val discount: Long = 0,
    val taxable: Long = 0,
    val cgst: Long = 0,
    val sgst: Long = 0,
    val roundOff: Long = 0,
    val total: Long = 0,
    val gstMode: GstMode = GstMode.NONE,
    val gstRateBp: Int = 0,
    val customerName: String = "",
    val customerPhone: String = "",
    val status: BillStatus = BillStatus.PAID,
    val cancelReason: String = "",
    val printCount: Int = 0,
    val locked: Boolean = false,
    val createdBy: Long = 0,
    val createdAt: Long = 0
) {
    val tax: Long get() = cgst + sgst
    val halfRateText: String
        get() = (gstRateBp / 200.0).let { if (it % 1.0 == 0.0) "${it.toInt()}" else "$it" }
}

data class Payment(
    val id: Long = 0,
    val billId: Long = 0,
    val mode: PayMode = PayMode.CASH,
    val amount: Long = 0,
    val tendered: Long = 0,
    val paidAt: Long = 0
) {
    val change: Long get() = if (mode == PayMode.CASH && tendered > amount) tendered - amount else 0
}

data class DayClose(
    val businessDate: String = "",
    val totalSales: Long = 0,
    val billCount: Int = 0,
    val cashExpected: Long = 0,
    val cashActual: Long = 0,
    val difference: Long = 0,
    val closedBy: Long = 0,
    val closedAt: Long = 0
)

data class PrinterConfig(
    val type: PrinterType = PrinterType.NONE,
    val address: String = "",
    val name: String = "",
    val paperWidth: Int = 58,
    val printKot: Boolean = false,
    val copies: Int = 1
) {
    val configured get() = type != PrinterType.NONE && address.isNotBlank()
    /** Characters per line for Font A on this paper width. */
    val cols get() = if (paperWidth >= 80) 48 else 32
}
