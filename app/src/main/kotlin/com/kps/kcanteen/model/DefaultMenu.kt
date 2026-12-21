package com.kps.kcanteen.model

/**
 * The menu a canteen starts with, so the first order can be taken before
 * anyone has typed anything in.
 *
 * Everyday Indian canteen fare, priced for a small-town counter. The owner
 * is expected to edit the prices and throw away what they do not sell —
 * these exist to save the blank-screen half hour on day one, not to be
 * right for every kitchen.
 *
 * Local (Odia) names are deliberately left blank. They print on the
 * customer's bill, and a wrong spelling shipped as a default is worse than
 * an empty field the owner fills in once.
 */
object DefaultMenu {

    data class Starter(
        val category: String,
        val name: String,
        val shortCode: String,
        /** Paise, like every other amount in the app. */
        val price: Long,
        val halfPrice: Long = 0,
        val isVeg: Boolean = true
    ) {
        val hasHalf get() = halfPrice > 0
    }

    val categories = listOf("Breakfast", "Meals", "Snacks", "Beverages")

    val items = listOf(
        // ── Breakfast ──────────────────────────────────────────────────────
        Starter("Breakfast", "Idli (2 pc)", "ID", 4_000),
        Starter("Breakfast", "Masala Dosa", "MD", 6_000, halfPrice = 3_500),
        Starter("Breakfast", "Upma", "UP", 3_500),
        Starter("Breakfast", "Puri Sabji", "PS", 5_000),

        // ── Meals ──────────────────────────────────────────────────────────
        Starter("Meals", "Veg Thali", "VT", 12_000),
        Starter("Meals", "Dal Rice", "DR", 7_000, halfPrice = 4_500),
        Starter("Meals", "Egg Curry", "EC", 7_000, isVeg = false),
        Starter("Meals", "Chicken Curry", "CC", 16_000, halfPrice = 9_000, isVeg = false),

        // ── Snacks ─────────────────────────────────────────────────────────
        Starter("Snacks", "Samosa", "SM", 1_500),
        Starter("Snacks", "Pakoda", "PK", 2_500),
        Starter("Snacks", "Veg Chowmein", "VC", 6_000, halfPrice = 3_500),
        Starter("Snacks", "Egg Roll", "ER", 5_000, isVeg = false),

        // ── Beverages ──────────────────────────────────────────────────────
        Starter("Beverages", "Tea", "TE", 1_500),
        Starter("Beverages", "Coffee", "CF", 2_000),
        Starter("Beverages", "Lassi", "LS", 3_000),
        Starter("Beverages", "Lime Water", "LW", 2_000)
    )

    /** Items of one category, in the order they should appear. */
    fun of(category: String) = items.filter { it.category == category }
}
