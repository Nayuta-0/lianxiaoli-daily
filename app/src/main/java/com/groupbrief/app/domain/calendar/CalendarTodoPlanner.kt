package com.groupbrief.app.domain.calendar

import com.groupbrief.app.domain.report.DailyReport
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneId

object CalendarTodoPlanner {
    fun plan(report: DailyReport, reportDate: LocalDate, zone: ZoneId): CalendarPlanResult {
        val items = ArrayList<CalendarTodoDraft>()
        val invalid = ArrayList<String>()
        val seen = HashSet<String>()
        for (todo in report.todos) {
            val deadline = todo.deadlineIso
            val parsed = when {
                deadline.isNullOrBlank() -> null
                else -> parseDeadline(deadline, zone)
            }
            if (!deadline.isNullOrBlank() && parsed == null) {
                invalid += todo.title
                continue
            }
            val date = parsed?.first ?: reportDate
            val sourceIds = todo.sourceMessageIds.filter(String::isNotBlank).sorted()
            val key = digest(
                listOf(
                    sourceIds.joinToString(","),
                    normalize(todo.title),
                    date.toString(),
                ).joinToString("\u0001"),
            )
            if (!seen.add(key)) continue
            items += CalendarTodoDraft(
                dedupeKey = key,
                calendarDate = date,
                deadlineAt = parsed?.second ?: deadline,
                deadlineKnown = parsed != null,
                title = todo.title,
                detail = "",
                groupId = todo.groupId,
                groupName = todo.groupName,
                sourceMessageIds = sourceIds,
                origin = if (sourceIds.isNotEmpty()) "merged" else "rule",
            )
        }
        return CalendarPlanResult(items, invalid)
    }

    private fun parseDeadline(value: String, zone: ZoneId): Pair<LocalDate, String>? {
        runCatching { OffsetDateTime.parse(value) }.getOrNull()?.let {
            return it.atZoneSameInstant(zone).toLocalDate() to it.toString()
        }
        runCatching { LocalDateTime.parse(value) }.getOrNull()?.let {
            return it.toLocalDate() to it.toString()
        }
        runCatching { LocalDate.parse(value) }.getOrNull()?.let {
            return it to it.toString()
        }
        return null
    }

    private fun normalize(value: String) = value.replace(Regex("""\s+"""), "").lowercase()
    private fun digest(value: String): String =
        MessageDigest.getInstance("SHA-256").digest(value.toByteArray(StandardCharsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
}
