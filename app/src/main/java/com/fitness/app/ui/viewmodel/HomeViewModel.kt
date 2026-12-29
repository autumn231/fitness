package com.fitness.app.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.fitness.app.data.DateKeys
import com.fitness.app.data.DayDiaryUiState
import com.fitness.app.data.MealTarget
import kotlinx.coroutines.flow.onStart
import java.util.UUID
import com.fitness.app.data.ExerciseRepository
import com.fitness.app.data.Meals
import com.fitness.app.data.TrendConclusion
import com.fitness.app.data.Trends
import com.fitness.app.data.effectiveTdee
import com.fitness.app.data.estimateBurnKcal
import com.fitness.app.data.local.CalendarPlanEntity
import com.fitness.app.data.local.FoodLogEntity
import com.fitness.app.data.local.PlanWithItems
import com.fitness.app.data.local.ProfileEntity
import com.fitness.app.data.local.WeightLogEntity
import com.fitness.app.data.local.WorkoutSessionEntity
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate

/** 今日页概览卡片定义（顺序即默认顺序）。 */
object HomeCards {
    const val BUDGET = "budget"
    const val WEIGHT = "weight"
    const val TREND = "trend"

    // v3.10 起无「今日训练」卡：训练记录已合并到主页列表区，与卡片重复故移除。
    // 存量配置里若还有 training，parseCardConfig 按 DEFAULT_ORDER 过滤会自动忽略。
    val DEFAULT_ORDER = listOf(BUDGET, WEIGHT, TREND)

    fun titleOf(id: String): String = when (id) {
        BUDGET -> "热量总账"
        WEIGHT -> "体重"
        TREND -> "趋势"
        else -> id
    }
}

data class HomeCardConfig(val id: String, val visible: Boolean)

/** 选中日期当天的聚合数字（今日页总账/训练/体重卡共用）。 */
data class HomeDaySummary(
    val protein: Double = 0.0,
    val carbs: Double = 0.0,
    val fat: Double = 0.0,
    val daySessions: List<WorkoutSessionEntity> = emptyList(),
    val todayPlan: PlanWithItems? = null,
    val latestWeight: WeightLogEntity? = null,
    /** 最新体重与上一次的差（kg），不足两条时为 null。 */
    val weightDelta: Double? = null
)

/**
 * 今日页状态（第 3 期从 HomeScreen 迁出）：查看日期、数据流、当天聚合、
 * 趋势结论、卡片配置与全部对话框状态。餐次时间轴本身只是渲染 logs。
 */
@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class HomeViewModel(
    private val repo: ExerciseRepository
) : ViewModel() {

    private val _selectedDate = MutableStateFlow(LocalDate.now())
    val selectedDate: StateFlow<LocalDate> = _selectedDate.asStateFlow()
    private val _followingToday = MutableStateFlow(true)
    val followingToday: StateFlow<Boolean> = _followingToday.asStateFlow()

    val diary: StateFlow<DayDiaryUiState> = _selectedDate.flatMapLatest { date ->
        val key = DateKeys.of(date)
        repo.observeDayDiary(key).onStart { emit(DayDiaryUiState(key, loaded = false)) }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, DayDiaryUiState(DateKeys.today(), loaded = false))

    val tdeeOverride: StateFlow<Int> = repo.settings.tdee
        .stateIn(viewModelScope, SharingStarted.Eagerly, 0)
    val profile: StateFlow<ProfileEntity?> = repo.observeProfile()
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)
    val weights: StateFlow<List<WeightLogEntity>> = repo.observeWeights()
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val sessions: StateFlow<List<WorkoutSessionEntity>> = repo.observeSessions()
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val activeSession: StateFlow<WorkoutSessionEntity?> = repo.observeActiveSession()
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)
    val calendarPlans: StateFlow<List<CalendarPlanEntity>> = repo.observeCalendarPlans()
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val plans: StateFlow<List<PlanWithItems>> = repo.observePlans()
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    private val allFoodLogs: StateFlow<List<FoodLogEntity>> = repo.observeAllFoodLogs()
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val daySummary: StateFlow<HomeDaySummary> = combine(
        diary, weights, sessions, calendarPlans, plans
    ) { values ->
        @Suppress("UNCHECKED_CAST")
        val diary = values[0] as DayDiaryUiState
        @Suppress("UNCHECKED_CAST")
        val allWeights = values[1] as List<WeightLogEntity>
        @Suppress("UNCHECKED_CAST")
        val allSessions = values[2] as List<WorkoutSessionEntity>
        @Suppress("UNCHECKED_CAST")
        val calPlans = values[3] as List<CalendarPlanEntity>
        @Suppress("UNCHECKED_CAST")
        val allPlans = values[4] as List<PlanWithItems>
        val dateKey = diary.date
        val latestWeight = allWeights.lastOrNull()
        val dayLogs = diary.logs
        val daySessions = allSessions.filter { it.dateKey == dateKey && it.endedAt != null }
        val plan = calPlans.firstOrNull { it.dateKey == dateKey }
            ?.let { entry -> allPlans.firstOrNull { it.plan.id == entry.planId } }
        HomeDaySummary(
            protein = dayLogs.sumOf { it.protein },
            carbs = dayLogs.sumOf { it.carbs },
            fat = dayLogs.sumOf { it.fat },
            daySessions = daySessions,
            todayPlan = plan,
            latestWeight = latestWeight,
            weightDelta = if (allWeights.size >= 2)
                allWeights.last().weightKg - allWeights[allWeights.size - 2].weightKg
            else null
        )
    }.stateIn(viewModelScope, SharingStarted.Eagerly, HomeDaySummary())

    /** 趋势结论：体重 / 训练 / 摄入三条（第 4 期）。 */
    val trends: StateFlow<List<TrendConclusion>> = combine(weights, sessions, allFoodLogs) { w, s, l ->
        listOf(Trends.weightTrend(w), Trends.trainingTrend(s), Trends.intakeTrend(l))
    }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    // ---------- 卡片配置 ----------
    private val _cardConfigs = MutableStateFlow(parseCardConfig(""))
    val cardConfigs: StateFlow<List<HomeCardConfig>> = _cardConfigs.asStateFlow()

    private val _editCardsMode = MutableStateFlow(false)
    val editCardsMode: StateFlow<Boolean> = _editCardsMode.asStateFlow()

    init {
        viewModelScope.launch {
            repo.settings.homeCardsConfig.collect { raw -> _cardConfigs.value = parseCardConfig(raw) }
        }
    }

    /** v3.5 新默认：顺序不变，仅热量总账（BUDGET）默认显示，其余默认隐藏。 */
    private fun defaultCardConfigs(): List<HomeCardConfig> =
        HomeCards.DEFAULT_ORDER.map { HomeCardConfig(it, visible = it == HomeCards.BUDGET) }

    private fun parseCardConfig(raw: String): List<HomeCardConfig> {
        // 存量迁移（v3.5）：v3.4 的默认是四张卡全显示，用户刚装上时落盘的配置串
        // 很可能就是这个旧默认值。若存量串与旧默认完全一致，说明用户从未在
        // 「编辑卡片」里改过，按 v3.5 新默认（仅热量总账）生效；只要与旧默认有
        // 任何不同，就是用户手动改过的，一律尊重存量、不做处理。
        if (raw.isBlank() || raw == LEGACY_DEFAULT_RAW) return defaultCardConfigs()
        val parsed = raw.split(",").mapNotNull { part ->
            val seg = part.trim().split(":")
            val id = seg.getOrNull(0) ?: return@mapNotNull null
            if (id !in HomeCards.DEFAULT_ORDER) return@mapNotNull null
            HomeCardConfig(id, visible = seg.getOrNull(1) != "0")
        }
        val missing = HomeCards.DEFAULT_ORDER.filter { id -> parsed.none { it.id == id } }
        return parsed + missing.map { HomeCardConfig(it, visible = it == HomeCards.BUDGET) }
    }

    private fun persistCardConfig() {
        val raw = _cardConfigs.value.joinToString(",") { "${it.id}:${if (it.visible) 1 else 0}" }
        viewModelScope.launch { repo.settings.setHomeCardsConfig(raw) }
    }

    fun setEditCardsMode(on: Boolean) {
        _editCardsMode.value = on
    }

    fun setCardVisible(id: String, visible: Boolean) {
        _cardConfigs.value = _cardConfigs.value.map {
            if (it.id == id) it.copy(visible = visible) else it
        }
        persistCardConfig()
    }

    fun moveCard(id: String, up: Boolean) {
        val list = _cardConfigs.value.toMutableList()
        val idx = list.indexOfFirst { it.id == id }
        if (idx < 0) return
        val target = if (up) idx - 1 else idx + 1
        if (target !in list.indices) return
        val item = list.removeAt(idx)
        list.add(target, item)
        _cardConfigs.value = list
        persistCardConfig()
    }

    // ---------- 日期 ----------
    fun selectDate(date: LocalDate) {
        dismissSaveTemplate()
        dismissQuickAdd()
        _selectedDate.value = date
        _followingToday.value = date == LocalDate.now()
    }

    fun backToToday() {
        selectDate(LocalDate.now())
    }

    /** 回到前台时调用：停在「今天」则跟随跨天刷新（与旧页 ON_RESUME 逻辑一致）。 */
    fun onResume() {
        viewModelScope.launch { repo.refreshEnergyTarget() }
        if (_followingToday.value && _selectedDate.value != LocalDate.now()) backToToday()
    }

    // ---------- 一次性提示（Snackbar） ----------
    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val messages: SharedFlow<String> = _messages.asSharedFlow()

    // ---------- 对话框状态 ----------
    private val _editLog = MutableStateFlow<FoodLogEntity?>(null)
    val editLog: StateFlow<FoodLogEntity?> = _editLog.asStateFlow()
    private val _quickAddMeal = MutableStateFlow<String?>(null)
    val quickAddMeal: StateFlow<String?> = _quickAddMeal.asStateFlow()
    private val _saveTemplateMeal = MutableStateFlow<String?>(null)
    val saveTemplateMeal: StateFlow<String?> = _saveTemplateMeal.asStateFlow()
    private val _showTdee = MutableStateFlow(false)
    val showTdee: StateFlow<Boolean> = _showTdee.asStateFlow()
    private val _showWeight = MutableStateFlow(false)
    val showWeight: StateFlow<Boolean> = _showWeight.asStateFlow()
    private val _showQuickSheet = MutableStateFlow(false)
    val showQuickSheet: StateFlow<Boolean> = _showQuickSheet.asStateFlow()

    fun openEditLog(log: FoodLogEntity) { _editLog.value = log }
    fun dismissEditLog() { _editLog.value = null }
    fun confirmEditLog(grams: Double) {
        val log = _editLog.value ?: return
        viewModelScope.launch {
            repo.updateFoodLogAmount(log, grams)
            _editLog.value = null
        }
    }

    fun deleteLog(log: FoodLogEntity) {
        viewModelScope.launch { repo.removeFoodLog(log.id) }
    }

    fun openQuickAdd(meal: String) { _quickAddMeal.value = meal }
    fun dismissQuickAdd() { _quickAddMeal.value = null }
    fun confirmQuickAdd(kcal: Double, name: String) {
        val meal = _quickAddMeal.value ?: return
        val dateKey = DateKeys.of(_selectedDate.value)
        viewModelScope.launch {
            repo.quickAddFoodLog(kcal, name, dateKey, meal)
            _quickAddMeal.value = null
            _messages.tryEmit("已入账 ${kcal.toInt()} kcal")
        }
    }

    private var savingTemplate = false
    private var copyingMeal = false
    private var templateOperation = UUID.randomUUID().toString()
    private val _undoBatch = MutableStateFlow<Pair<String, Int>?>(null)
    val undoBatch = _undoBatch.asStateFlow()
    fun dismissBatch() { _undoBatch.value = null }
    fun undoBatch(id: String) { viewModelScope.launch { repo.undoMealBatch(id) } }

    fun openSaveTemplate(meal: String) {
        if (!diary.value.loaded || diary.value.date != DateKeys.of(_selectedDate.value)) return
        templateOperation = UUID.randomUUID().toString()
        _saveTemplateMeal.value = meal
    }
    fun dismissSaveTemplate() { _saveTemplateMeal.value = null }
    fun confirmSaveTemplate(name: String) {
        val meal = _saveTemplateMeal.value ?: return
        val day = diary.value
        if (savingTemplate || !day.loaded || day.date != DateKeys.of(_selectedDate.value)) return
        val mealLogs = day.logs.filter { it.meal == meal }
        if (mealLogs.isEmpty()) return
        val operation = templateOperation
        savingTemplate = true
        viewModelScope.launch {
            try {
                repo.saveMealTemplate(name, mealLogs, operation)
                _saveTemplateMeal.value = null
                _messages.emit("已存为常用餐「$name」")
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                android.util.Log.e("HomeViewModel", "Template save failed", error)
                _messages.emit("常用餐保存失败，请重试")
            } finally {
                savingTemplate = false
            }
        }
    }

    fun copyYesterday(meal: String) {
        if (copyingMeal) return
        copyingMeal = true
        val date = _selectedDate.value
        val operation = UUID.randomUUID().toString()
        viewModelScope.launch {
            try {
                val count = repo.copyMeal(DateKeys.of(date.minusDays(1)), MealTarget(DateKeys.of(date), meal), operation)
                if (count > 0) _undoBatch.value = operation to count
                else _messages.emit("前一天${meal}没有记录可复制")
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                android.util.Log.e("HomeViewModel", "Meal copy failed", error)
                _messages.emit("复制失败，请重试")
            } finally {
                copyingMeal = false
            }
        }
    }

    fun setShowTdee(show: Boolean) { _showTdee.value = show }
    fun saveTdeeOverride(value: Int) {
        viewModelScope.launch {
            repo.settings.setTdee(value)
            _showTdee.value = false
        }
    }

    fun setShowWeight(show: Boolean) { _showWeight.value = show }
    fun recordWeight(dateKey: String, kg: Double) {
        viewModelScope.launch {
            repo.setWeight(dateKey, kg)
            _showWeight.value = false
            _messages.tryEmit("已记录体重 $kg kg")
        }
    }

    fun setShowQuickSheet(show: Boolean) { _showQuickSheet.value = show }

    /** 快速记录面板里「记饮食」的默认餐次（按当前时间推断）。 */
    fun inferMealNow(): String = Meals.inferNow()

    companion object {
        /** v3.4 默认配置的序列化值（四张卡全显、默认顺序），用作存量迁移的比对基准。 */
        private const val LEGACY_DEFAULT_RAW = "budget:1,training:1,weight:1,trend:1"
    }
}
