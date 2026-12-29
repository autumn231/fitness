package com.fitness.app.ui.viewmodel

import android.content.Context
import android.os.VibrationEffect
import android.os.VibratorManager
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.fitness.app.data.ExerciseRepository
import com.fitness.app.data.local.PlanWithItems
import com.fitness.app.data.local.WorkoutSessionEntity
import com.fitness.app.data.local.WorkoutSetEntity
import com.fitness.app.data.RecordingNumber
import com.fitness.app.data.SetField
import com.fitness.app.data.SetMode
import com.fitness.app.data.elapsedSeconds
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** 训练总结数据（完成时算一次，含 PR 判定）。 */
data class SessionSummary(
    val session: WorkoutSessionEntity,
    val durationSec: Long,
    val volumeKg: Double,
    val doneSets: Int,
    val totalSets: Int,
    val prs: List<String>
)

/**
 * 训练页状态机（第 3 期从 TrainingScreen 迁出）：
 * 会话/组表数据、总用时计时、组间歇计时、计划选择与全部对话框状态都在这里，
 * 页面只负责渲染与转发点击。计时在 viewModelScope 里跑，切 Tab 不丢。
 */
@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class TrainingViewModel(
    private val repo: ExerciseRepository,
    private val appContext: Context,
    private val initialPlanId: Long = 0,
    private val scheduleId: String? = null
) : ViewModel() {

    val plans: StateFlow<List<PlanWithItems>> = repo.observePlans()
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val activeSession: StateFlow<WorkoutSessionEntity?> = repo.observeActiveSession()
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    val allSessions: StateFlow<List<WorkoutSessionEntity>> = repo.observeSessions()
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val sets: StateFlow<List<WorkoutSetEntity>> = activeSession
        .map { it?.id }.distinctUntilChanged()
        .flatMapLatest { id -> if (id == null) flowOf(emptyList()) else repo.observeSets(id) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    private val _prevMap = MutableStateFlow<Map<Pair<String, String>, List<WorkoutSetEntity>>>(emptyMap())
    val prevMap: StateFlow<Map<Pair<String, String>, List<WorkoutSetEntity>>> = _prevMap.asStateFlow()

    private val _selectedPlanId = MutableStateFlow(initialPlanId)
    val selectedPlanId: StateFlow<Long> = _selectedPlanId.asStateFlow()

    // ---- 总用时 ----
    private val _totalSeconds = MutableStateFlow(0L)
    val totalSeconds: StateFlow<Long> = _totalSeconds.asStateFlow()
    private val _timerRunning = MutableStateFlow(false)
    val timerRunning: StateFlow<Boolean> = _timerRunning.asStateFlow()
    private var timerJob: Job? = null

    private val _restTotal = MutableStateFlow(90)
    val restTotal = _restTotal.asStateFlow()
    private val _restRemaining = MutableStateFlow(0)
    val restRemaining = _restRemaining.asStateFlow()
    private val _restRunning = MutableStateFlow(false)
    val restRunning = _restRunning.asStateFlow()

    private val commands = Channel<suspend () -> Unit>(Channel.UNLIMITED)
    val feedback = Channel<String>(Channel.UNLIMITED)
    private val _emptyFinish = MutableStateFlow(false)
    val emptyFinish = _emptyFinish.asStateFlow()
    private val _starting = MutableStateFlow(false)
    val starting = _starting.asStateFlow()
    private val _removedExercise = MutableStateFlow<List<WorkoutSetEntity>>(emptyList())
    val removedExercise = _removedExercise.asStateFlow()
    private val unsavedFields = mutableSetOf<Pair<Long, SetField>>()
    private val draftErrors = mutableSetOf<Pair<Long, SetField>>()

    private fun enqueue(action: suspend () -> Unit) {
        commands.trySend(action)
    }

    // ---- 对话框状态 ----
    private val _showPicker = MutableStateFlow(false)
    val showPicker: StateFlow<Boolean> = _showPicker.asStateFlow()
    private val _summary = MutableStateFlow<SessionSummary?>(null)
    val summary: StateFlow<SessionSummary?> = _summary.asStateFlow()
    private val _historyDetail = MutableStateFlow<WorkoutSessionEntity?>(null)
    val historyDetail: StateFlow<WorkoutSessionEntity?> = _historyDetail.asStateFlow()
    private val _confirmAbandon = MutableStateFlow(false)
    val confirmAbandon: StateFlow<Boolean> = _confirmAbandon.asStateFlow()
    private val _confirmDeleteHistory = MutableStateFlow<WorkoutSessionEntity?>(null)
    val confirmDeleteHistory: StateFlow<WorkoutSessionEntity?> = _confirmDeleteHistory.asStateFlow()

    init {
        viewModelScope.launch {
            for (command in commands) {
                try {
                    command()
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Exception) {
                    android.util.Log.e("TrainingViewModel", "Workout update failed", error)
                    feedback.send("训练记录保存失败，请重试")
                }
            }
        }
        viewModelScope.launch {
            plans.collect { list ->
                if (initialPlanId == 0L && list.isNotEmpty() && list.none { it.plan.id == _selectedPlanId.value }) {
                    _selectedPlanId.value = list.first().plan.id
                }
            }
        }
        viewModelScope.launch {
            var previousDeadline: Long? = null
            activeSession.collect { session ->
                timerJob?.cancel()
                _timerRunning.value = session != null && session.pausedAt == null
                val deadline = session?.restEndAt
                val allowVibration = deadline != null &&
                    (deadline > System.currentTimeMillis() || deadline == previousDeadline && _restRunning.value)
                previousDeadline = deadline
                timerJob = viewModelScope.launch {
                    var alert = allowVibration
                    do {
                        val now = System.currentTimeMillis()
                        _totalSeconds.value = session?.elapsedSeconds(now) ?: 0
                        _restRemaining.value = (((deadline ?: now) - now + 999) / 1000)
                            .coerceIn(0, Int.MAX_VALUE.toLong()).toInt()
                        _restRunning.value = _restRemaining.value > 0
                        if (!_restRunning.value && alert) {
                            vibrateOnce()
                            alert = false
                        }
                        if (session != null) delay(200)
                    } while (session != null)
                }
            }
        }
        viewModelScope.launch {
            sets.map { rows -> rows.firstOrNull()?.sessionId to rows.map { it.exerciseId to it.mode }.distinct() }
                .distinctUntilChanged().collect { (id, keys) ->
                    _prevMap.value = if (id == null) emptyMap()
                    else keys.associateWith { (exercise, mode) -> repo.previousSets(exercise, id, mode) }
                }
        }
    }

    private fun changeTimer(edit: (WorkoutSessionEntity, Long) -> WorkoutSessionEntity) {
        val id = activeSession.value?.id ?: return
        enqueue { repo.changeActiveSession(id, edit) }
    }

    fun toggleTimer() = changeTimer { session, now ->
        val paused = session.pausedAt
        if (paused == null) session.copy(pausedAt = now)
        else session.copy(pausedAt = null, pausedMillis = session.pausedMillis + (now - paused).coerceAtLeast(0))
    }

    fun resetTimer() = changeTimer { session, now ->
        session.copy(pausedAt = null, pausedMillis = (now - session.startedAt).coerceAtLeast(0))
    }

    fun restPreset(seconds: Int) {
        _restTotal.value = seconds
        changeTimer { session, now -> session.copy(restEndAt = now + seconds * 1000L) }
    }

    fun extendRest(seconds: Int) = changeTimer { session, now ->
        session.copy(restEndAt = maxOf(now, session.restEndAt ?: now) + seconds * 1000L)
    }

    fun toggleRest() = changeTimer { session, now ->
        session.copy(restEndAt = if ((session.restEndAt ?: 0) > now) null else now + _restTotal.value * 1000L)
    }

    fun resetRest() = changeTimer { session, _ -> session.copy(restEndAt = null) }

    /** 组间歇结束震动提醒（minSdk 31，直接用 VibratorManager）。 */
    private fun vibrateOnce() {
        val vibrator = (appContext.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)
            ?.defaultVibrator ?: return
        if (!vibrator.hasVibrator()) return
        vibrator.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 320, 180, 320), -1))
    }

    // ---------- 计划与会话 ----------
    fun selectPlan(id: Long) {
        _selectedPlanId.value = id
    }

    private fun start(action: suspend () -> Unit) {
        if (_starting.value || activeSession.value != null) return
        _starting.value = true
        enqueue {
            try {
                action()
            } finally {
                _starting.value = false
            }
        }
    }

    fun startFromPlan() {
        val plan = plans.value.firstOrNull { it.plan.id == _selectedPlanId.value } ?: return
        start { repo.startSessionFromPlan(plan, scheduleId.takeIf { plan.plan.id == initialPlanId }) }
    }

    fun startFree() = start { repo.startFreeSession() }

    fun resumeParked(id: Long) = start { repo.resumeParkedSession(id) }

    fun editSet(set: WorkoutSetEntity, field: SetField, text: String) {
        val value = RecordingNumber.setValue(field, text)
        val key = set.id to field
        if (value == null) {
            if (text.isBlank()) draftErrors.remove(key) else draftErrors.add(key)
        } else {
            draftErrors.remove(key)
            enqueue {
                unsavedFields.add(key)
                repo.editSet(set.sessionId, set.id, field, value)
                unsavedFields.remove(key)
            }
        }
    }

    fun toggleDone(set: WorkoutSetEntity) {
        if (!set.done && draftErrors.any { it.first == set.id }) {
            feedback.trySend("请先修正这组的输入")
            return
        }
        enqueue {
            if (!set.done && unsavedFields.any { it.first == set.id }) {
                feedback.send("这组有未保存的输入，请重新编辑后重试")
                return@enqueue
            }
            if (!repo.setDone(set.sessionId, set.id, !set.done, _restTotal.value))
                feedback.send("请填写有效的次数或秒数，并停止组内计时")
        }
    }

    fun toggleSetTimer(set: WorkoutSetEntity) {
        enqueue { repo.toggleSetTimer(set.sessionId, set.id) }
    }

    fun addSet(instanceId: Int) {
        val s = activeSession.value ?: return
        enqueue { repo.addSetToExercise(s.id, instanceId) }
    }

    fun removeSet(set: WorkoutSetEntity) {
        draftErrors.removeAll { it.first == set.id }
        enqueue {
            repo.removeSet(set.sessionId, set.id)
            unsavedFields.removeAll { it.first == set.id }
        }
    }

    fun removeExercise(instanceId: Int, undoable: Boolean) {
        val s = activeSession.value ?: return
        sets.value.filter { it.exerciseInstanceId == instanceId }.forEach { set ->
            draftErrors.removeAll { it.first == set.id }
        }
        enqueue {
            val removed = repo.removeExerciseFromSession(s.id, instanceId)
            val removedIds = removed.map { it.id }.toSet()
            unsavedFields.removeAll { it.first in removedIds }
            if (undoable) _removedExercise.value = removed
        }
    }

    fun clearRemovedExercise() { _removedExercise.value = emptyList() }

    fun restoreExercise(rows: List<WorkoutSetEntity>) {
        val id = rows.firstOrNull()?.sessionId ?: return
        enqueue { repo.restoreExercise(id, rows) }
    }

    fun addExercise(exerciseId: String, mode: SetMode) {
        val s = activeSession.value ?: return
        if (!_showPicker.value) return
        _showPicker.value = false
        enqueue { repo.addExerciseToSession(s.id, exerciseId, mode) }
    }

    fun finish() {
        val s = activeSession.value ?: return
        if (draftErrors.isNotEmpty()) {
            feedback.trySend("请先修正训练组的输入")
            return
        }
        // Every valid draft is enqueued as it is entered. Finish runs after all of them.
        enqueue {
            if (unsavedFields.isNotEmpty()) {
                feedback.send("有训练输入未保存，请重新编辑后再完成训练")
                return@enqueue
            }
            val finished = repo.finishSession(s.id)
            if (finished == null) {
                if (_summary.value?.session?.id == s.id) return@enqueue
                if (repo.sessionSets(s.id).none { it.done }) _emptyFinish.value = true
                else feedback.send("请检查已完成组的次数或秒数")
            } else {
                val done = finished.sets.filter { it.done }
                _summary.value = SessionSummary(
                    finished.session, finished.session.durationSec,
                    done.filter { it.mode == SetMode.REPS.name }.sumOf { it.weightKg * it.reps },
                    done.size, finished.sets.size, finished.session.records.lines().filter { it.isNotBlank() }
                )
                draftErrors.clear()
            }
        }
    }

    fun dismissEmptyFinish() { _emptyFinish.value = false }

    fun dismissSummary() {
        _summary.value = null
    }

    fun saveSummaryAsPlan(name: String) {
        val s = _summary.value?.session ?: return
        viewModelScope.launch {
            repo.saveSessionAsPlan(s, name)
            _summary.value = null
        }
    }

    // ---------- 对话框 ----------
    fun setShowPicker(show: Boolean) {
        _showPicker.value = show
    }

    fun openHistoryDetail(session: WorkoutSessionEntity) {
        _historyDetail.value = session
    }

    fun dismissHistoryDetail() {
        _historyDetail.value = null
    }

    fun setConfirmAbandon(show: Boolean) {
        _confirmAbandon.value = show
    }

    fun confirmAbandonSession() {
        val s = activeSession.value ?: return
        enqueue {
            if (activeSession.value?.id == s.id && repo.discardActiveSession(s.id)) {
                draftErrors.clear()
                unsavedFields.clear()
                _confirmAbandon.value = false
                _emptyFinish.value = false
            }
        }
    }

    fun requestDeleteHistory(session: WorkoutSessionEntity) {
        _confirmDeleteHistory.value = session
    }

    fun dismissDeleteHistory() {
        _confirmDeleteHistory.value = null
    }

    fun confirmDeleteHistorySession() {
        val s = _confirmDeleteHistory.value ?: return
        enqueue { repo.deleteSession(s.id); _confirmDeleteHistory.value = null }
    }

    /** 历史详情的组记录（对话框打开时一次性加载）。 */
    suspend fun historySets(sessionId: Long): List<WorkoutSetEntity> = repo.sessionSets(sessionId)
}
