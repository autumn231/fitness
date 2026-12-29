package com.fitness.app.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.fitness.app.data.DateKeys
import com.fitness.app.data.DayDiaryUiState
import com.fitness.app.data.MealTarget
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.map
import java.util.UUID
import com.fitness.app.data.ExerciseRepository
import com.fitness.app.data.Meals
import com.fitness.app.data.TrendConclusion
import com.fitness.app.data.Trends
import com.fitness.app.ui.feature.display
import com.fitness.app.ui.feature.kg
import com.fitness.app.data.local.FoodLogEntity
import com.fitness.app.data.local.ProfileEntity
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
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), DayDiaryUiState(DateKeys.today(), loaded = false))

    val tdeeOverride: StateFlow<Int> = repo.settings.tdee
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0)
    val profile: StateFlow<ProfileEntity?> = repo.observeProfile()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    val latestWeights = repo.observeLatestWeightPair()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val activeSession = repo.observeActiveSession()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    val daySessions = _selectedDate.flatMapLatest { date ->
        val key = DateKeys.of(date)
        repo.observeDaySessions(key).onStart { emit(emptyList()) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val trendToday = MutableStateFlow(LocalDate.now())
    val trends = trendToday.flatMapLatest { today ->
        val from = DateKeys.of(Trends.windowStart(today))
        val through = DateKeys.of(today)
        combine(
            repo.observeWeightWindow(from, through),
            repo.observeCompletedSessions(from, through),
            repo.observeDailyIntake(from, through)
        ) { weights, sessions, intake ->
            listOf(Trends.weightTrend(weights, today), Trends.trainingTrend(sessions, today),
                Trends.dailyIntakeTrend(intake, today))
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    // ---------- 卡片配置 ----------
    val cardConfigs = repo.settings.homeCardsConfig
        .map(::parseCardConfig)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), defaultCardConfigs())

    private val _editCardsMode = MutableStateFlow(false)
    val editCardsMode: StateFlow<Boolean> = _editCardsMode.asStateFlow()

    fun resetCards() {
        viewModelScope.launch { repo.settings.setHomeCardsConfig("") }
    }

    fun setEditCardsMode(on: Boolean) {
        _editCardsMode.value = on
    }

    fun setCardVisible(id: String, visible: Boolean) {
        viewModelScope.launch {
            repo.settings.updateHomeCardsConfig { raw ->
                encodeCardConfig(parseCardConfig(raw).map { if (it.id == id) it.copy(visible = visible) else it })
            }
        }
    }

    fun moveCard(id: String, up: Boolean) {
        viewModelScope.launch {
            repo.settings.updateHomeCardsConfig { raw ->
                val cards = parseCardConfig(raw).toMutableList()
                val index = cards.indexOfFirst { it.id == id }
                val target = index + if (up) -1 else 1
                if (index < 0 || target !in cards.indices) raw
                else {
                    val card = cards.removeAt(index)
                    cards.add(target, card)
                    encodeCardConfig(cards)
                }
            }
        }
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
        trendToday.value = LocalDate.now()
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
            _messages.tryEmit("已入账 ${kcal.display()} kcal")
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
    fun weightOn(date: String) = repo.observeWeightOn(date)

    suspend fun recordWeight(dateKey: String, kg: Double) {
        repo.setWeight(dateKey, kg)
        _messages.tryEmit("已记录体重 ${kg.kg()}")
    }

    fun setShowQuickSheet(show: Boolean) { _showQuickSheet.value = show }

    /** 快速记录面板里「记饮食」的默认餐次（按当前时间推断）。 */
    fun inferMealNow(): String = Meals.inferNow()

}

private const val LEGACY_DEFAULT_RAW = "budget:1,training:1,weight:1,trend:1"
private const val CUSTOM_CARDS_PREFIX = "custom|"

private fun defaultCardConfigs() =
    HomeCards.DEFAULT_ORDER.map { HomeCardConfig(it, visible = it == HomeCards.BUDGET) }

internal fun parseCardConfig(raw: String): List<HomeCardConfig> {
    if (raw.isBlank() || raw == LEGACY_DEFAULT_RAW) return defaultCardConfigs()
    val parsed = raw.removePrefix(CUSTOM_CARDS_PREFIX).split(",").mapNotNull { part ->
        val (id, value) = part.split(":", limit = 2).takeIf { it.size == 2 } ?: return@mapNotNull null
        if (id !in HomeCards.DEFAULT_ORDER || value !in setOf("0", "1")) return@mapNotNull null
        HomeCardConfig(id, visible = value == "1")
    }.distinctBy { it.id }
    return parsed + defaultCardConfigs().filter { card -> parsed.none { it.id == card.id } }
}

internal fun encodeCardConfig(cards: List<HomeCardConfig>): String =
    cards.joinToString(",", prefix = CUSTOM_CARDS_PREFIX) { "${it.id}:${if (it.visible) 1 else 0}" }
