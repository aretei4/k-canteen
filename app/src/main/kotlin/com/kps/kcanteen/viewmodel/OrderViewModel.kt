package com.kps.kcanteen.viewmodel

import androidx.lifecycle.ViewModel
import com.kps.kcanteen.model.DiscountType
import com.kps.kcanteen.model.OrderType

/**
 * State shared by the order screens.
 *
 * The order itself lives in SQLite from the moment the first item is added,
 * so a crash, a dead battery or a phone call never loses a table's food.
 * Only the things that are not yet committed — the discount, the customer —
 * are held here until the bill is written.
 */
class OrderViewModel : ViewModel() {

    var orderId: Long = 0
    var orderType: OrderType = OrderType.DINE_IN
    var seat: String = ""

    var discountType: DiscountType = DiscountType.NONE
    /** Paise for AMOUNT, percent x 100 for PERCENT. */
    var discountValue: Long = 0

    var customerName: String = ""
    var customerPhone: String = ""

    /** Set once the bill is written, so the slip screen can load it back. */
    var billId: Long = 0

    fun clearDiscount() {
        discountType = DiscountType.NONE
        discountValue = 0
    }
}
