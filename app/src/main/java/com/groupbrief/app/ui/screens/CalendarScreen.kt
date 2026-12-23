package com.groupbrief.app.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.groupbrief.app.domain.calendar.CalendarTodo
import com.groupbrief.app.ui.calendar.CalendarMonth
import com.groupbrief.app.ui.viewmodel.MainViewModel
import java.time.LocalDate

@Composable
fun CalendarScreen(viewModel: MainViewModel, modifier: Modifier = Modifier) {
    val month by viewModel.calendarMonth.collectAsStateWithLifecycle()
    val todos by viewModel.calendarTodos.collectAsStateWithLifecycle()
    val selectedDate by viewModel.selectedCalendarDate.collectAsStateWithLifecycle()
    val selectedTodos by viewModel.selectedCalendarTodos.collectAsStateWithLifecycle()
    val overdue by viewModel.overdueCalendarTodos.collectAsStateWithLifecycle()
    val byDate = todos.groupBy { it.calendarDate }

    Column(
        modifier = modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("日历", style = MaterialTheme.typography.headlineSmall)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            OutlinedButton(onClick = { viewModel.changeCalendarMonth(-1) }) { Text("上一月") }
            Text("${month.year} 年 ${month.monthValue} 月", style = MaterialTheme.typography.titleLarge)
            OutlinedButton(onClick = { viewModel.changeCalendarMonth(1) }) { Text("下一月") }
        }
        Button(onClick = viewModel::calendarToday, modifier = Modifier.fillMaxWidth()) { Text("回到今天") }
        Row(Modifier.fillMaxWidth()) {
            listOf("一", "二", "三", "四", "五", "六", "日").forEach { day ->
                Text(day, modifier = Modifier.weight(1f).padding(4.dp), fontWeight = FontWeight.Medium)
            }
        }
        CalendarMonth.weeks(month).forEach { week ->
            Row(Modifier.fillMaxWidth()) {
                week.forEach { date ->
                    Box(
                        modifier = Modifier.weight(1f).padding(2.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (date == null) {
                            Text(" ", modifier = Modifier.padding(8.dp))
                        } else {
                            val dayTodos = byDate[date].orEmpty()
                            val selected = date == selectedDate
                            Card(Modifier.fillMaxWidth().clickable { viewModel.selectCalendarDate(date) }) {
                                Column(Modifier.padding(6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                    Text(if (selected) "● ${date.dayOfMonth}" else date.dayOfMonth.toString())
                                    if (dayTodos.isNotEmpty()) {
                                        Text(
                                            "${dayTodos.count { it.done }}/${dayTodos.size}",
                                            style = MaterialTheme.typography.labelSmall,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        TodoSection("${selectedDate.monthValue}月${selectedDate.dayOfMonth}日待办", selectedTodos, viewModel)
        if (overdue.isNotEmpty()) {
            TodoSection("逾期未完成", overdue, viewModel)
        }
    }
}

@Composable
private fun TodoSection(title: String, todos: List<CalendarTodo>, viewModel: MainViewModel) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title, style = MaterialTheme.typography.titleMedium)
        if (todos.isEmpty()) {
            Text("没有待办", style = MaterialTheme.typography.bodySmall)
        }
        todos.forEach { todo ->
            Card(Modifier.fillMaxWidth()) {
                Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = todo.done, onCheckedChange = { viewModel.toggleCalendarTodo(todo, it) })
                    Column(Modifier.weight(1f)) {
                        Text(todo.title, style = MaterialTheme.typography.bodyLarge)
                        val deadline = if (todo.deadlineKnown) todo.deadlineAt.orEmpty() else "未指定截止日"
                        Text(deadline, style = MaterialTheme.typography.labelSmall)
                        if (todo.groupName.isNotBlank()) Text(todo.groupName, style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
        }
    }
}
