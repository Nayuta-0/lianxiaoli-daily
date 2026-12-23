package com.groupbrief.app.ui.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.groupbrief.app.GroupBriefApplication
import com.groupbrief.app.data.local.entity.DailyReportEntity
import com.groupbrief.app.data.local.entity.TargetGroupEntity
import com.groupbrief.app.data.repository.DailyReportBundle
import com.groupbrief.app.data.network.BridgeConfig
import com.groupbrief.app.data.network.BridgeGroupDto
import com.groupbrief.app.data.network.BridgeStatusDto
import com.groupbrief.app.data.network.HttpBridgeClient
import com.groupbrief.app.data.repository.TargetGroupDraft
import com.groupbrief.app.domain.calendar.CalendarTodo
import com.groupbrief.app.domain.calendar.CalendarTodoPlanner
import com.groupbrief.app.domain.collector.CollectionGuard
import com.groupbrief.app.domain.model.PlatformType
import com.groupbrief.app.usecase.CollectOnceResult
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.YearMonth
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flatMapLatest

@OptIn(ExperimentalCoroutinesApi::class)
class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as GroupBriefApplication

    val groups: StateFlow<List<TargetGroupEntity>> = app.groupRepository
        .observeGroups()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val reports: StateFlow<List<DailyReportEntity>> = app.reportRepository
        .observeReports()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _todayBundle = MutableStateFlow<DailyReportBundle?>(null)
    val todayBundle: StateFlow<DailyReportBundle?> = _todayBundle.asStateFlow()

    private val _collecting = MutableStateFlow(false)
    val collecting: StateFlow<Boolean> = _collecting.asStateFlow()

    private val _progress = MutableStateFlow<String?>(null)
    val progress: StateFlow<String?> = _progress.asStateFlow()

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    private val _calendarMonth = MutableStateFlow(YearMonth.now())
    val calendarMonth: StateFlow<YearMonth> = _calendarMonth.asStateFlow()
    private val _selectedCalendarDate = MutableStateFlow(LocalDate.now())
    val selectedCalendarDate: StateFlow<LocalDate> = _selectedCalendarDate.asStateFlow()
    val calendarTodos: StateFlow<List<CalendarTodo>> = _calendarMonth.flatMapLatest {
        app.calendarTodoRepository.observeMonth(it)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val selectedCalendarTodos: StateFlow<List<CalendarTodo>> = _selectedCalendarDate.flatMapLatest {
        app.calendarTodoRepository.observeDate(it)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val overdueCalendarTodos: StateFlow<List<CalendarTodo>> = app.calendarTodoRepository
        .observeOverdue()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _bridgeStatus = MutableStateFlow<BridgeStatusDto?>(null)
    val bridgeStatus: StateFlow<BridgeStatusDto?> = _bridgeStatus.asStateFlow()
    private val _remoteGroups = MutableStateFlow<List<BridgeGroupDto>>(emptyList())
    val remoteGroups: StateFlow<List<BridgeGroupDto>> = _remoteGroups.asStateFlow()

    init {
        loadToday(force = false)
    }

    fun addGroup(platform: PlatformType, name: String, aliases: String = "") {
        viewModelScope.launch {
            runCatching { app.groupRepository.addGroup(TargetGroupDraft(platform, name, aliases)) }
                .onSuccess { _message.value = "已添加「$name」" }
                .onFailure { _message.value = it.message ?: "添加失败" }
        }
    }

    fun updateGroup(group: TargetGroupEntity, platform: PlatformType, name: String, aliases: String) {
        viewModelScope.launch {
            runCatching { app.groupRepository.updateGroup(group, TargetGroupDraft(platform, name, aliases)) }
                .onSuccess { _message.value = "已保存修改" }
                .onFailure { _message.value = it.message ?: "保存失败" }
        }
    }

    fun setGroupEnabled(group: TargetGroupEntity, enabled: Boolean) {
        viewModelScope.launch { app.groupRepository.setEnabled(group, enabled) }
    }

    fun deleteGroup(group: TargetGroupEntity) {
        viewModelScope.launch { app.groupRepository.delete(group) }
    }

    fun regenerateToday() {
        loadToday(force = true)
    }

    fun collectNow() {
        _collecting.value = true
        _progress.value = "正在启动采集…"
        viewModelScope.launch {
            try {
                val bridge = app.createBridgeSyncUseCase()
                if (bridge == null) {
                    _message.value = "请先在设置中配置电脑 Bridge"
                } else {
                    val result = bridge.sync(
                        date = LocalDate.now(),
                        window = app.collectionSettings.collectWindow,
                        onProgress = { _progress.value = it },
                    )
                    _message.value = when {
                        result.loginRequired -> "QQ 未登录，请在电脑上打开 NapCat WebUI 登录"
                        result.cancelled -> "已停止同步"
                        result.error != null -> result.error
                        else -> "同步完成，新增 ${result.insertedCount} 条"
                    }
                }
                loadToday(force = true)
            } finally {
                _collecting.value = false
                _progress.value = null
            }
        }
    }

    fun stopCollecting() {
        com.groupbrief.app.service.CollectionForegroundService.stop(getApplication())
    }

    fun isCollecting(): Boolean = _collecting.value || CollectionGuard.isRunning

    fun changeCalendarMonth(delta: Long) {
        _calendarMonth.value = _calendarMonth.value.plusMonths(delta)
    }

    fun calendarToday() {
        _calendarMonth.value = YearMonth.now()
        _selectedCalendarDate.value = LocalDate.now()
    }

    fun selectCalendarDate(date: LocalDate) {
        _selectedCalendarDate.value = date
    }

    fun toggleCalendarTodo(todo: CalendarTodo, done: Boolean) {
        viewModelScope.launch { app.calendarTodoRepository.setDone(todo, done) }
    }

    fun saveAndTestBridge(url: String, token: String) {
        viewModelScope.launch {
            runCatching {
                val config = BridgeConfig.fromUserInput(url, token)
                val status = HttpBridgeClient(config).status()
                app.bridgeSettings.baseUrl = config.baseUrl
                app.bridgeSettings.token = config.token
                _bridgeStatus.value = status
                _message.value = if (status.qqLoggedIn) "Bridge 已连接，QQ 已登录" else "Bridge 已连接，但 QQ 未登录"
            }.onFailure { _message.value = it.message ?: "Bridge 连接失败" }
        }
    }

    fun loadRemoteGroups() {
        viewModelScope.launch {
            val config = app.bridgeSettings.configOrNull()
            if (config == null) {
                _message.value = "请先保存 Bridge 地址和令牌"
                return@launch
            }
            runCatching { HttpBridgeClient(config).groups() }
                .onSuccess { _remoteGroups.value = it }
                .onFailure { _message.value = it.message ?: "读取群列表失败" }
        }
    }

    fun importRemoteGroup(group: BridgeGroupDto) {
        viewModelScope.launch {
            runCatching {
                app.groupRepository.addGroup(
                    TargetGroupDraft(
                        platform = PlatformType.QQ,
                        displayName = group.groupName,
                        remoteGroupId = group.groupId,
                    ),
                )
            }.onSuccess { _message.value = "已导入「${group.groupName}」" }
                .onFailure { _message.value = it.message ?: "导入失败" }
        }
    }

    fun clearMessage() {
        _message.value = null
    }

    fun pruneMessages() {
        viewModelScope.launch {
            app.pruneOldMessages()
            _message.value = "已清理 ${app.collectionSettings.retentionDays} 天前的原始消息"
        }
    }

    fun setRetentionDays(days: Int) {
        app.collectionSettings.retentionDays = days
    }

    fun setCollectWindow(window: com.groupbrief.app.data.settings.CollectWindow) {
        app.collectionSettings.collectWindow = window
    }

    fun setScrollLimit(limit: com.groupbrief.app.data.settings.ScrollLimit) {
        app.collectionSettings.scrollLimit = limit
    }

    fun refreshCollectingState() {
        if (!_collecting.value && CollectionGuard.isRunning) _collecting.value = true
        if (_collecting.value && !CollectionGuard.isRunning) _collecting.value = false
    }

    private fun loadToday(force: Boolean) {
        viewModelScope.launch {
            val bundle = runCatching {
                app.reportRepository.getOrGenerate(LocalDate.now(), force)
            }.getOrNull()
            _todayBundle.value = bundle
            bundle?.report?.let { report ->
                val plan = CalendarTodoPlanner.plan(
                    report = report,
                    reportDate = LocalDate.parse(report.date),
                    zone = java.time.ZoneId.systemDefault(),
                )
                app.calendarTodoRepository.reconcile(plan.items)
            }
        }
    }
}
