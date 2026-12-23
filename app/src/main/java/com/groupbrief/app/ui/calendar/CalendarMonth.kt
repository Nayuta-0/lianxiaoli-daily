package com.groupbrief.app.ui.calendar

import java.time.LocalDate
import java.time.YearMonth

object CalendarMonth {
    fun weeks(yearMonth: YearMonth): List<List<LocalDate?>> {
        val leading = yearMonth.atDay(1).dayOfWeek.value - 1
        val days = yearMonth.lengthOfMonth()
        return (0 until 42).map { index ->
            val day = index - leading + 1
            if (day in 1..days) yearMonth.atDay(day) else null
        }.chunked(7)
    }
}
