package com.kps.kcanteen.model

enum class GstMode {
    /** Not registered: no tax lines, no GSTIN on the bill. */
    NONE,
    /** Registered: bill is a "TAX INVOICE", CGST + SGST shown. */
    REGULAR,
    /** Composition scheme: "BILL OF SUPPLY", GSTIN shown, no tax collected. */
    COMPOSITION;

    companion object {
        fun from(s: String?) = values().firstOrNull { it.name == s } ?: NONE
    }
}

enum class Role { OWNER, CASHIER;
    companion object { fun from(s: String?) = values().firstOrNull { it.name == s } ?: CASHIER }
}

enum class OrderType { DINE_IN, TAKEAWAY, ROOM;
    val label: String get() = when (this) {
        DINE_IN -> "Dine-in"; TAKEAWAY -> "Takeaway"; ROOM -> "Room service"
    }
    companion object { fun from(s: String?) = values().firstOrNull { it.name == s } ?: TAKEAWAY }
}

enum class OrderStatus { OPEN, BILLED, CANCELLED;
    companion object { fun from(s: String?) = values().firstOrNull { it.name == s } ?: OPEN }
}

enum class Portion { FULL, HALF;
    companion object { fun from(s: String?) = values().firstOrNull { it.name == s } ?: FULL }
}

enum class LineStatus { ACTIVE, CANCELLED;
    companion object { fun from(s: String?) = values().firstOrNull { it.name == s } ?: ACTIVE }
}

enum class BillStatus { PAID, CANCELLED;
    companion object { fun from(s: String?) = values().firstOrNull { it.name == s } ?: PAID }
}

/** Phase 1 ships CASH, UPI and CARD. ROOM and DUE are reserved for phase 2. */
enum class PayMode { CASH, UPI, CARD, ROOM, DUE;
    val label: String get() = when (this) {
        CASH -> "Cash"; UPI -> "UPI"; CARD -> "Card"; ROOM -> "Room credit"; DUE -> "Due"
    }
    companion object {
        fun from(s: String?) = values().firstOrNull { it.name == s } ?: CASH
        val phase1 = listOf(CASH, UPI, CARD)
    }
}

enum class DiscountType { NONE, AMOUNT, PERCENT;
    companion object { fun from(s: String?) = values().firstOrNull { it.name == s } ?: NONE }
}

enum class PrinterType { NONE, BT, WIFI;
    companion object { fun from(s: String?) = values().firstOrNull { it.name == s } ?: NONE }
}
