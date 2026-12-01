package com.kps.kcanteen

import com.kps.kcanteen.model.DiscountType
import com.kps.kcanteen.model.GstMode
import com.kps.kcanteen.model.Profile
import com.kps.kcanteen.util.CsvUtil
import com.kps.kcanteen.util.GstCalc
import com.kps.kcanteen.util.Money
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The bill arithmetic is the one thing an owner will check against a
 * calculator, so it is the one thing with tests.
 *
 * The reference case is the sample bill in the requirements: subtotal 325.00
 * at 5% GST gives CGST 8.13, SGST 8.13 and a total of 341.00 after a round
 * off of -0.26.
 */
class BillMathTest {

    private val gstProfile = Profile(
        gstMode = GstMode.REGULAR,
        gstRateBp = 500,
        taxInclusive = false
    )

    @Test
    fun `sample bill from the requirements`() {
        val totals = GstCalc.totals(32_500, DiscountType.NONE, 0, gstProfile)

        assertEquals(32_500, totals.subtotal)
        assertEquals(32_500, totals.taxable)
        assertEquals(813, totals.cgst)
        assertEquals(813, totals.sgst)
        assertEquals(-26, totals.roundOff)
        assertEquals(34_100, totals.total)
        assertEquals("2.5", totals.halfRateText)
    }

    @Test
    fun `no gst mode charges nothing and still rounds`() {
        val profile = Profile(gstMode = GstMode.NONE)
        val totals = GstCalc.totals(32_550, DiscountType.NONE, 0, profile)

        assertEquals(0, totals.cgst)
        assertEquals(0, totals.sgst)
        assertEquals(32_600, totals.total)
        assertEquals(50, totals.roundOff)
    }

    @Test
    fun `composition scheme shows a gstin but collects no tax`() {
        val profile = Profile(gstMode = GstMode.COMPOSITION, gstRateBp = 500)
        val totals = GstCalc.totals(32_500, DiscountType.NONE, 0, profile)

        assertEquals(0, totals.tax)
        assertEquals(32_500, totals.total)
        assertEquals(GstMode.COMPOSITION, totals.gstMode)
    }

    @Test
    fun `inclusive prices are stripped back to a taxable value`() {
        val profile = gstProfile.copy(taxInclusive = true)
        val totals = GstCalc.totals(10_500, DiscountType.NONE, 0, profile)

        // 105.00 inclusive of 5% is 100.00 plus 5.00 of tax.
        assertEquals(10_000, totals.taxable)
        assertEquals(500, totals.cgst + totals.sgst)
        assertEquals(10_500, totals.total)
    }

    @Test
    fun `percent discount comes off before tax`() {
        val totals = GstCalc.totals(
            subtotal = 100_000,
            discountType = DiscountType.PERCENT,
            discountValue = 1_000,          // 10.00%
            profile = gstProfile
        )

        assertEquals(10_000, totals.discount)
        assertEquals(90_000, totals.taxable)
        assertEquals(2_250, totals.cgst)
        assertEquals(94_500, totals.total)
    }

    @Test
    fun `a discount can never exceed the subtotal`() {
        val flat = GstCalc.discountFor(5_000, DiscountType.AMOUNT, 9_999)
        val percent = GstCalc.discountFor(5_000, DiscountType.PERCENT, 50_000)

        assertEquals(5_000, flat)
        assertEquals(5_000, percent)
    }

    @Test
    fun `rounding to the nearest rupee goes half away from zero`() {
        assertEquals(34_100, Money.toNearestRupee(34_126))
        assertEquals(34_100, Money.toNearestRupee(34_149))
        assertEquals(34_200, Money.toNearestRupee(34_150))
        assertEquals(-34_200, Money.toNearestRupee(-34_150))
    }

    @Test
    fun `money is grouped the indian way`() {
        assertEquals("325.00", Money.plain(32_500))
        assertEquals("325", Money.short(32_500))
        assertEquals("1,234", Money.short(123_400))
        assertEquals("12,34,567", Money.group(1_234_567))
        assertEquals("8,460", Money.short(846_000))
    }

    @Test
    fun `money parsing accepts what people actually type`() {
        assertEquals(12_000L, Money.parse("120"))
        assertEquals(12_050L, Money.parse("120.50"))
        assertEquals(120_000L, Money.parse("1,200"))
        assertEquals(6_000L, Money.parse("₹ 60"))
        assertNull(Money.parse(""))
        assertNull(Money.parse("abc"))
    }

    @Test
    fun `csv parser handles quotes commas and crlf`() {
        val rows = CsvUtil.parse("a,b\r\n\"x,1\",\"he said \"\"hi\"\"\"\r\n")

        assertEquals(2, rows.size)
        assertEquals(listOf("a", "b"), rows[0])
        assertEquals("x,1", rows[1][0])
        assertEquals("he said \"hi\"", rows[1][1])
    }

    @Test
    fun `compact amounts shrink for chart labels`() {
        assertTrue(Money.compact(1_390_000).startsWith("13.9"))
        assertEquals("920", Money.compact(92_000))
    }
}
