package com.kps.kcanteen.util

import com.kps.kcanteen.model.BillTotals
import com.kps.kcanteen.model.DiscountType
import com.kps.kcanteen.model.GstMode
import com.kps.kcanteen.model.Profile
import kotlin.math.max
import kotlin.math.roundToLong

/**
 * Bill arithmetic, kept in one place because the owner will check it against
 * a calculator and a mismatch of one paise is a support call.
 *
 * CGST and SGST are each computed and rounded on their own half of the rate,
 * which is how a 5% slab on 325.00 gives 8.13 + 8.13 rather than 8.12 + 8.13.
 */
object GstCalc {

    fun totals(
        subtotal: Long,
        discountType: DiscountType,
        discountValue: Long,
        profile: Profile
    ): BillTotals {
        val discount = discountFor(subtotal, discountType, discountValue)
        val net = max(0L, subtotal - discount)

        if (profile.gstMode != GstMode.REGULAR || profile.gstRateBp <= 0) {
            // No GST and Composition both charge nothing; the bill only
            // differs in its title and footer line.
            val total = Money.toNearestRupee(net)
            return BillTotals(
                subtotal = subtotal,
                discount = discount,
                taxable = net,
                roundOff = total - net,
                total = total,
                gstMode = profile.gstMode,
                gstRateBp = 0
            )
        }

        val halfBp = profile.gstRateBp / 2.0   // e.g. 250 = 2.5%
        val taxable: Long
        val cgst: Long
        val sgst: Long

        if (profile.taxInclusive) {
            // Menu prices already contain the tax: strip it back out.
            val base = (net * 10_000.0 / (10_000.0 + profile.gstRateBp)).roundToLong()
            taxable = base
            val half = (net - base) / 2
            cgst = half
            sgst = (net - base) - half
        } else {
            taxable = net
            cgst = (taxable * halfBp / 10_000.0).roundToLong()
            sgst = cgst
        }

        val beforeRound = taxable + cgst + sgst
        val total = Money.toNearestRupee(beforeRound)

        return BillTotals(
            subtotal = subtotal,
            discount = discount,
            taxable = taxable,
            cgst = cgst,
            sgst = sgst,
            roundOff = total - beforeRound,
            total = total,
            gstMode = GstMode.REGULAR,
            gstRateBp = profile.gstRateBp
        )
    }

    /** `value` is paise for AMOUNT and percent x 100 for PERCENT. */
    fun discountFor(subtotal: Long, type: DiscountType, value: Long): Long = when (type) {
        DiscountType.NONE -> 0L
        DiscountType.AMOUNT -> value.coerceIn(0L, subtotal)
        DiscountType.PERCENT ->
            (subtotal * value.coerceIn(0L, 10_000L) / 10_000.0).roundToLong().coerceAtMost(subtotal)
    }
}
