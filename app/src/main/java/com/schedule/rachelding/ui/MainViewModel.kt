package com.schedule.rachelding.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.schedule.rachelding.TimetableApp
import com.schedule.rachelding.data.TermSpec
import com.schedule.rachelding.data.local.*
import com.schedule.rachelding.data.model.*
import com.schedule.rachelding.widget.WidgetUpdater
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.time.LocalDate

data class MainUiState(
    val bootstrapped: Boolean = false,
    val settings: AppSettings = AppSettings(),
    val week: Int = 1,
    val courseNotes: List<CourseNote> = emptyList(),
    val courseAdjustments: List<CourseAdjustment> = emptyList(),
    val courseNotesLoaded: Boolean = false,
    val widgetCourseKey: String? = null,
    val quickAppIds: List<String> = QuickAppsConfig.DEFAULT_IDS,
    val calendarRequest: LocalDate? = null,
    val noteCourseRequested: String? = null,
) {
    val term: TermSpec get() = settings.term
}

class MainViewModel(app: Application) : AndroidViewModel(app) {

    private val container get() = (getApplication() as TimetableApp).container

    /** 底栏配置：顺序 + 显隐。改完立刻推给 UI，无需重启 */
    private val _bottomBar = MutableStateFlow(container.bottomBar.load())
    val bottomBar: StateFlow<BottomBarConfig> = _bottomBar.asStateFlow()

    /** 更新底栏配置（拖动排序 / 隐藏 / 恢复都走这里） */
    fun updateBottomBar(config: BottomBarConfig) {
        _bottomBar.value = container.bottomBar.save(config)
    }

    private fun homeTab() = CampusNavigation.home(_bottomBar.value.visible)

    // Tab changes must not invalidate data subscribers (root, settings, course grid and agenda).
    private val _navigation = MutableStateFlow(CampusNavigation(selectedTab = homeTab()))
    val navigation = _navigation.asStateFlow()

    private val _state = MutableStateFlow(MainUiState())
    val state: StateFlow<MainUiState> = _state.asStateFlow()


    private val quickApps = QuickAppsStore(app)
    private val quickWrites = Mutex()
    private var lastDate = LocalDate.now()

    init {
        viewModelScope.launch {
            reloadAdjustments()
            val shortcuts = withContext(Dispatchers.IO) { quickApps.load().ids }
            _state.update { it.copy(quickAppIds = shortcuts) }
            container.settings.flow.collect { settings ->
                com.schedule.rachelding.ui.theme.ThemePreference.mode =
                    com.schedule.rachelding.ui.theme.ThemeMode.of(settings.themeMode)
                com.schedule.rachelding.ui.theme.ThemePreference.glassEnabled = settings.glassEnabled
                _state.update { old ->
                    val reset = !old.bootstrapped || old.term != settings.term ||
                        old.settings.firstDay != settings.firstDay
                    val week = if (reset) settings.todayWeek() else old.week
                    old.copy(bootstrapped = true, settings = settings, week = week.coerceIn(1, settings.termWeeks))
                }
                // DataStore has committed: read the same term, bells and manual classes as the grid.
                com.schedule.rachelding.notify.ClassLiveScheduler.requestSync(getApplication())
                WidgetUpdater.requestUpdateAll(getApplication())
            }
        }
    }

    fun onForeground() {
        if (state.value.settings.let { it.classReminderEnabled || it.wakeReminderEnabled }) {
            com.schedule.rachelding.notify.ClassLiveScheduler.requestSync(getApplication())
        }
        val today = LocalDate.now()
        if (lastDate != today) {
            val s = state.value.settings
            if (s.todayWeek(lastDate) == state.value.week) jumpToday()
            lastDate = today
        }
    }

    private fun edit(transform: (AppSettings) -> AppSettings) {
        viewModelScope.launch { container.settings.update(transform) }
    }

    fun selectTerm(t: TermSpec) = edit { it.copy(year = t.xnm, termNumber = t.term) }
    fun termStartOf(s: AppSettings, term: TermSpec) = s.termStartFor(term)
    fun setTermStartEpochDay(value: Long) = edit { s ->
        val day = CampusConfig.monday(LocalDate.ofEpochDay(value))
        s.updateTerm { it.copy(firstMonday = day.toEpochDay()) }
    }
    fun setTermWeeks(value: Int) = edit { s -> s.updateTerm { it.copy(weeks = value.coerceIn(4,30), lastTeachingDay = if (value == it.weeks) it.lastTeachingDay else 7) } }
    fun calibrate(week: Int) = edit { s ->
        val monday = CampusConfig.monday(LocalDate.now()).minusWeeks(week - 1L)
        s.updateTerm { it.copy(firstMonday = monday.toEpochDay(), weeks = maxOf(it.weeks, week)) }
    }
    fun useExampleCourses(remove: Boolean) = edit {
        if (remove) ExampleCourses.remove(it) else ExampleCourses.add(it)
    }
    fun setPeriodPreset(preset: PeriodPreset?) = edit { it.copy(periodPreset = preset?.name.orEmpty()) }
    fun setCalendar(transform: (CampusConfig) -> CampusConfig) = edit { it.copy(campus = transform(it.campus)) }
    fun markPreviewSeen(date: LocalDate) = edit { it.copy(seenMonday = date.toEpochDay()) }
    fun openCalendar(date: LocalDate = LocalDate.now()) = _state.update { it.copy(calendarRequest = date) }
    fun closeCalendar() = _state.update { it.copy(calendarRequest = null) }
    fun setNickname(value: String) = edit { it.copy(nickname = value.trim()) }
    fun setWelcomeComplete(done: Boolean) = edit { it.copy(campusGuideComplete = done, welcomeStep = 0) }
    fun setWelcomeStep(step: Int) = edit { it.copy(welcomeStep = step) }
    fun setWakeReminderEnabled(value: Boolean) = edit { it.copy(wakeReminderEnabled = value) }
    fun setClassReminderEnabled(value: Boolean) = edit { it.copy(classReminderEnabled = value) }
    fun setClassReminderBefore(value: Boolean) = edit { it.copy(classReminderBefore = value) }
    fun setClassReminderOnStart(value: Boolean) = edit { it.copy(classReminderOnStart = value) }
    fun setClassReminderAdvance(minutes: Int) {
        if (minutes in 5..30 && minutes % 5 == 0) edit { it.copy(classReminderAdvanceMinutes = minutes) }
    }
    fun editGrid(change: (com.schedule.rachelding.data.local.GridDisplay) -> com.schedule.rachelding.data.local.GridDisplay) =
        edit { it.copy(gridDisplay = change(it.gridDisplay.normalized()).normalized()) }
    fun editHome(change: (com.schedule.rachelding.data.local.HomeLayout) -> com.schedule.rachelding.data.local.HomeLayout) =
        edit { it.copy(homeLayout = change(it.homeLayout)) }
    fun setShowWeekend(value: Boolean) = edit { it.copy(showWeekend = value) }
    fun setHolidayMark(value: Boolean) = edit { it.copy(holidayMark = value) }
    fun setHolidayRestMark(value: Boolean) = edit { it.copy(holidayRestMark = value) }
    fun toggleHolidayHidden(date: String) = edit { s ->
        s.copy(holidayHidden = if (date in s.holidayHidden) s.holidayHidden - date else s.holidayHidden + date)
    }
    fun setWeatherPlace(lat: Double, lon: Double, city: String) =
        edit { it.copy(weatherLat = lat, weatherLon = lon, weatherCity = city) }
    fun clearWeatherPlace() = setWeatherPlace(0.0, 0.0, "")
    fun saveQuickApps(ids: List<String>) {
        val fixed = QuickAppsConfig.sanitize(ids)
        _state.update { it.copy(quickAppIds = fixed) }
        viewModelScope.launch {
            quickWrites.withLock { withContext(Dispatchers.IO) { quickApps.save(fixed) } }
        }
    }

    fun setTab(index: Int) = _navigation.update { it.select(index) }
    fun openExpress(page: Int = 1) = _navigation.update { it.openExpress(page) }
    fun closeExpress() = _navigation.update { it.copy(expressTab = null) }
    fun openCourseFromWidget(key: String) {
        setTab(0)
        _state.update { it.copy(widgetCourseKey = key) }
    }
    fun consumeWidgetCourseKey() = _state.update { it.copy(widgetCourseKey = null) }
    fun consumeNoteCourseRequest() = _state.update { it.copy(noteCourseRequested = null) }
    fun selectWeek(week: Int) = _state.update { it.copy(week = week.coerceIn(1, it.settings.termWeeks)) }
    fun changeWeek(delta: Int) = selectWeek(state.value.week + delta)
    fun jumpToday() = selectWeek(state.value.settings.todayWeek())

    fun setPredictiveBack(value: Boolean) = viewModelScope.launch {
        container.settings.setPredictiveBack(value)
    }


    fun setGlassEnabled(enabled: Boolean) {
        com.schedule.rachelding.ui.theme.ThemePreference.glassEnabled = enabled
        viewModelScope.launch { container.settings.setGlassEnabled(enabled) }
    }

    fun setThemeMode(mode: com.schedule.rachelding.ui.theme.ThemeMode) {
        // 先落内存偏好，界面立即切换；随后写入设置供冷启动读取。
        com.schedule.rachelding.ui.theme.ThemePreference.mode = mode
        // 同步给系统：下次冷启动的系统 splash 才会用对深浅（Android 12+）
        com.schedule.rachelding.ui.theme.applyApplicationNightMode(
            getApplication<android.app.Application>(), mode,
        )
        viewModelScope.launch { container.settings.setThemeMode(mode.stored) }
    }

    /**
     * 小组件外观：深浅。
     *
     * 写盘后立刻 requestUpdateAll —— 否则要等下一次分钟级刷新
     * 才能在桌面上看到变化，用户会以为设置没生效。
     */
    fun setWidgetDarkMode(mode: com.schedule.rachelding.widget.WidgetDarkMode) {
        viewModelScope.launch {
            container.settings.setWidgetDarkMode(mode.stored)
            com.schedule.rachelding.widget.WidgetUpdater.requestUpdateAll(getApplication())
        }
    }


    fun saveCustomCourse(c: CustomCourse) = edit { s ->
        s.updateTerm { sem ->
            val next = if (sem.courses.any { it.id == c.id })
                sem.courses.map { if (it.id == c.id) c else it } else sem.courses + c
            sem.copy(courses = next)
        }
    }
    internal suspend fun importCourses(
        preview: com.schedule.rachelding.data.courseimport.ImportPreview, includeConflicts: Boolean,
    ) {
        withContext(Dispatchers.IO) {
            container.settings.importCourses(preview, includeConflicts) { container.adjustments.load() }
        }
    }

    internal suspend fun importHistory() = withContext(Dispatchers.IO) { container.settings.importHistory() }
    internal suspend fun undoImport(id: String) = withContext(Dispatchers.IO) {
        container.settings.undoImport(id)
    }

    fun addCustomCourse(c: CustomCourse) = saveCustomCourse(c)
    fun addCourses(courses: List<CustomCourse>) = edit { s -> s.updateTerm { it.copy(courses = it.courses + courses) } }
    fun removeCustomCourse(c: CustomCourse) = edit { s ->
        s.updateTerm { it.copy(courses = it.courses.filterNot { old -> old.id == c.id }, hidden = it.hidden - c.id) }
    }
    fun toggleCourseHidden(key: String) = edit { s ->
        s.updateTerm { it.copy(hidden = if (key in it.hidden) it.hidden - key else it.hidden + key) }
    }
    fun restoreAllCourses() = edit { s -> s.updateTerm { it.copy(hidden = emptySet()) } }
    fun loadCourseNotes() = viewModelScope.launch {
        val notes = withContext(Dispatchers.IO) { container.notes.all() }
        _state.update { it.copy(courseNotes = notes, courseNotesLoaded = true) }
    }
    fun saveCourseNote(note: CourseNote) = viewModelScope.launch {
        withContext(Dispatchers.IO) { container.notes.upsert(note) }
        loadCourseNotes()
        Unit
    }
    fun deleteCourseNote(id: String) = viewModelScope.launch {
        withContext(Dispatchers.IO) { container.notes.delete(id) }
        loadCourseNotes()
        Unit
    }
    fun setCourseNoteDone(id: String, done: Boolean) = viewModelScope.launch {
        withContext(Dispatchers.IO) { container.notes.setDone(id, done) }
        loadCourseNotes()
        Unit
    }
    suspend fun importNoteImage(bytes: ByteArray): String? = withContext(Dispatchers.IO) {
        container.notes.addImageBytes(bytes)
    }
    fun saveCourseAdjustment(a: com.schedule.rachelding.data.model.CourseAdjustment) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { container.adjustments.upsert(a) }
            reloadAdjustments()
        }
    }

    /** 撤销一条规则。 */
    fun removeCourseAdjustment(a: com.schedule.rachelding.data.model.CourseAdjustment) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { container.adjustments.remove(a) }
            reloadAdjustments()
        }
    }
    private suspend fun reloadAdjustments() {
        val list = withContext(Dispatchers.IO) { container.adjustments.load() }
        _state.update { it.copy(courseAdjustments = list) }
        if (state.value.settings.let { it.classReminderEnabled || it.wakeReminderEnabled }) {
            com.schedule.rachelding.notify.ClassLiveScheduler.requestSync(getApplication())
        }
        WidgetUpdater.requestUpdateAll(getApplication())
    }
}
