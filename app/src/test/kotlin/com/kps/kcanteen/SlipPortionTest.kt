package com.kps.kcanteen

import com.kps.kcanteen.model.Bill
import com.kps.kcanteen.model.GstMode
import com.kps.kcanteen.model.Order
import com.kps.kcanteen.model.OrderLine
import com.kps.kcanteen.model.OrderType
import com.kps.kcanteen.model.PayMode
import com.kps.kcanteen.model.Payment
import com.kps.kcanteen.model.Portion
import com.kps.kcanteen.model.Profile
import com.kps.kcanteen.print.SlipBuilder
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A half plate costs half the money, so the paper has to say which one the
 * guest got — and say it in full. 58 mm paper leaves 17 characters for the
 * item name, which is where this used to go wrong: "Chicken Curry (Half)"
 * printed as "Chicken Curry (Ha".
 */
class SlipPortionTest {

    private val profile = Profile(
        name = "Sai Hotel Canteen",
        address = "Saleswar, Bhubaneswar",
        phone = "9861000000",
        gstMode = GstMode.NONE
    )

    private val order = Order(
        id = 1, orderNo = 7, type = OrderType.DINE_IN, tableNo = "4",
        businessDate = "2026-12-22", createdAt = 1_766_000_000_000
    )

    private fun lineOf(name: String, portion: Portion, rate: Long, qty: Int = 1) = OrderLine(
        id = 1, orderId = 1, itemId = 1, name = name,
        portion = portion, qty = qty, rate = rate
    )

    private fun render(lines: List<OrderLine>, cols: Int): String {
        val subtotal = lines.sumOf { it.amount }
        val bill = Bill(
            billNo = "HC-2026-0001", orderId = 1, businessDate = "2026-12-22",
            subtotal = subtotal, taxable = subtotal, total = subtotal,
            gstMode = GstMode.NONE, createdAt = 1_766_000_000_000
        )
        return SlipBuilder.bill(
            profile, order, lines, bill,
            listOf(Payment(mode = PayMode.CASH, amount = subtotal)),
            "Subash", cols, duplicate = false
        ).asText()
    }

    /** Nothing may be chopped so that "(Half)" survives only in part. */
    private fun assertPortionIntact(text: String, cols: Int) {
        assertTrue("the slip never says Half:\n$text", text.contains("(Half)"))
        val broken = Regex("""\(Ha(?!lf\))|\(Hal(?!f\))|\(Half(?!\))""")
        assertTrue("a cut-off portion marker:\n$text", !broken.containsMatchIn(text))
        text.lines().forEach {
            assertTrue("line wider than $cols: <$it>", it.length <= cols)
        }
    }

    @Test
    fun `58 mm prints Half in full for a short name`() {
        val text = render(listOf(lineOf("Masala Dosa", Portion.HALF, 3_500, qty = 2)), 32)
        println("\n--- 58 mm, short name ---\n$text")
        assertPortionIntact(text, 32)
    }

    @Test
    fun `58 mm prints Half in full for a name that does not fit`() {
        val text = render(listOf(lineOf("Chicken Curry", Portion.HALF, 9_000)), 32)
        println("\n--- 58 mm, long name ---\n$text")
        assertPortionIntact(text, 32)
    }

    @Test
    fun `80 mm prints Half in full`() {
        val text = render(listOf(lineOf("Chicken Curry", Portion.HALF, 9_000)), 48)
        println("\n--- 80 mm ---\n$text")
        assertPortionIntact(text, 48)
    }

    @Test
    fun `a full plate carries no marker`() {
        val text = render(listOf(lineOf("Masala Dosa", Portion.FULL, 6_000)), 32)
        assertTrue("a full plate needs no marker:\n$text", !text.contains("Half"))
    }

    @Test
    fun `a long name breaks at a space, not mid-word`() {
        val text = render(listOf(lineOf("Chicken Biryani Special", Portion.FULL, 18_000)), 32)
        println("\n--- 58 mm, long full name ---\n$text")
        val first = text.lines().first { it.contains("Chicken") }
        val namePart = first.substringBefore("   ").trimEnd()
        assertTrue(
            "name was cut mid-word: <$namePart>",
            namePart == "Chicken" || namePart == "Chicken Biryani"
        )
        assertTrue("the rest of the name is missing:\n$text", text.contains("Special"))
    }

    @Test
    fun `the kitchen ticket says Half in full too`() {
        val lines = listOf(
            lineOf("Chicken Biryani Special", Portion.HALF, 9_000),
            lineOf("Masala Dosa", Portion.HALF, 3_500, qty = 2)
        )
        val text = SlipBuilder.kot(order, lines, kotNo = 1, cashierName = "Subash", cols = 32)
            .asText()
        println("\n--- KOT, 58 mm ---\n$text")
        assertPortionIntact(text, 32)
        assertTrue("the long name lost its tail:\n$text", text.contains("Special"))
    }

    @Test
    fun `a kitchen note is not cut off`() {
        val lines = listOf(
            lineOf("Masala Dosa", Portion.FULL, 6_000).copy(note = "less spicy and no onion please")
        )
        val text = SlipBuilder.kot(order, lines, kotNo = 2, cashierName = "Subash", cols = 32)
            .asText()
        println("\n--- KOT note, 58 mm ---\n$text")
        assertTrue("the note lost its tail:\n$text", text.contains("onion") && text.contains("please"))
        text.lines().forEach { assertTrue("line too wide: <$it>", it.length <= 32) }
    }

    @Test
    fun `half and full of the same dish are told apart on one bill`() {
        val text = render(
            listOf(
                lineOf("Masala Dosa", Portion.FULL, 6_000),
                lineOf("Masala Dosa", Portion.HALF, 3_500)
            ),
            32
        )
        println("\n--- both portions ---\n$text")
        assertTrue("the half one is not marked:\n$text", text.contains("(Half)"))
        assertTrue("both lines are missing:\n$text", text.contains("60") && text.contains("35"))
    }
}
