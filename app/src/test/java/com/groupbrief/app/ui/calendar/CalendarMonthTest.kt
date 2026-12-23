package com.groupbrief.app.ui.calendar

import java.time.LocalDate
import java.time.YearMonth
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CalendarMonthTest {
    @Test
    fun `october 2026 starts on thursday and has six rows`() {
        val weeks = CalendarMonth.weeks(YearMonth.of(2026, 10))
        assertEquals(6, weeks.size)
        assertEquals(LocalDate.of(2026, 10, 1), weeks.first()[3])
        assertNull(weeks.first()[0])
    }

    @Test
    fun `leap year february keeps six stable rows`() {
        val weeks = CalendarMonth.weeks(YearMonth.of(2024, 2))
        assertEquals(6, weeks.size)
        assertEquals(LocalDate.of(2024, 2, 29), weeks.flatten().filterNotNull().last())
    }
}
