package com.kps.kcanteen

import com.kps.kcanteen.util.CsvUtil
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Header detection, pinned because a spreadsheet exported from Excel on a
 * Windows laptop is the normal case, not the edge case.
 */
class CsvHeaderTest {

    private fun headerOf(text: String): List<String> =
        CsvUtil.parse(text).first().map { it.trim().lowercase().replace(" ", "_") }

    @Test
    fun `crlf header parses into three clean columns`() {
        val text = "category,name,price\r\nBreakfast,Masala Dosa,65.00\r\nMeals,Chicken Curry,170.00\r\n"
        val rows = CsvUtil.parse(text)

        assertEquals(3, rows.size)
        assertEquals(listOf("category", "name", "price"), headerOf(text))
        assertEquals("Masala Dosa", rows[1][1])
        assertEquals("65.00", rows[1][2])
    }

    @Test
    fun `lf header parses the same way`() {
        val text = "category,name,price\nBreakfast,Masala Dosa,65.00\n"
        assertEquals(listOf("category", "name", "price"), headerOf(text))
    }

    @Test
    fun `a byte order mark does not swallow the first column`() {
        val text = "﻿category,name,price\r\nBreakfast,Masala Dosa,65.00\r\n"
        assertEquals(listOf("category", "name", "price"), headerOf(text))
    }

    @Test
    fun `header with spaces and capitals still matches`() {
        val text = "Category,Item Name,Price\r\nBreakfast,Masala Dosa,65.00\r\n"
        assertEquals(listOf("category", "item_name", "price"), headerOf(text))
    }

    @Test
    fun `exported menu round trips its own header`() {
        assertEquals(CsvUtil.MENU_HEADER, headerOf(CsvUtil.sampleMenuCsv()))
    }
}
