package com.groupbrief.app.data.repository

import com.groupbrief.app.data.local.dao.CalendarTodoDao
import com.groupbrief.app.data.local.entity.CalendarTodoEntity
import com.groupbrief.app.domain.calendar.CalendarTodo
import com.groupbrief.app.domain.calendar.CalendarTodoDraft
import java.time.LocalDate
import java.time.YearMonth
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import org.json.JSONArray

data class CalendarReconcileResult(val upserted: Int, val invalid: List<String> = emptyList())

class CalendarTodoRepository(
    private val dao: CalendarTodoDao,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    fun observeMonth(yearMonth: YearMonth): Flow<List<CalendarTodo>> =
        dao.observeBetween(yearMonth.atDay(1).toString(), yearMonth.atEndOfMonth().toString()).map { list -> list.map(::toDomain) }

    fun observeDate(date: LocalDate): Flow<List<CalendarTodo>> =
        dao.observeDate(date.toString()).map { list -> list.map(::toDomain) }

    fun observeOverdue(today: LocalDate = LocalDate.now()): Flow<List<CalendarTodo>> =
        dao.observeOverdue(today.toString()).map { list -> list.map(::toDomain) }

    suspend fun reconcile(drafts: List<CalendarTodoDraft>): CalendarReconcileResult {
        val now = clock()
        var count = 0
        for (draft in drafts) {
            val existing = dao.findByKey(draft.dedupeKey)
            dao.upsert(
                CalendarTodoEntity(
                    id = existing?.id ?: 0,
                    dedupeKey = draft.dedupeKey,
                    calendarDate = draft.calendarDate.toString(),
                    deadlineAt = draft.deadlineAt,
                    deadlineKnown = draft.deadlineKnown,
                    title = draft.title,
                    detail = draft.detail,
                    groupId = draft.groupId,
                    groupName = draft.groupName,
                    sourceMessageIdsJson = JSONArray(draft.sourceMessageIds).toString(),
                    origin = draft.origin,
                    done = existing?.done ?: false,
                    doneAt = existing?.doneAt,
                    createdAt = existing?.createdAt ?: now,
                    updatedAt = now,
                ),
            )
            count++
        }
        return CalendarReconcileResult(count)
    }

    suspend fun setDone(todo: CalendarTodo, done: Boolean) {
        dao.setDone(todo.id, done, if (done) clock() else null, clock())
    }

    private fun toDomain(entity: CalendarTodoEntity) = CalendarTodo(
        id = entity.id,
        calendarDate = LocalDate.parse(entity.calendarDate),
        deadlineAt = entity.deadlineAt,
        deadlineKnown = entity.deadlineKnown,
        title = entity.title,
        detail = entity.detail,
        groupId = entity.groupId,
        groupName = entity.groupName,
        sourceMessageIds = decodeIds(entity.sourceMessageIdsJson),
        origin = entity.origin,
        done = entity.done,
        doneAt = entity.doneAt,
    )

    private fun decodeIds(raw: String): List<String> = runCatching {
        val array = JSONArray(raw)
        buildList { for (index in 0 until array.length()) add(array.optString(index)) }
    }.getOrDefault(emptyList())
}
