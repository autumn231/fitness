package com.fitness.app.ui.feature

import androidx.compose.foundation.layout.Row
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.fitness.app.data.local.WorkoutSetEntity
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.outlined.History
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import com.fitness.app.ui.common.BorderedCard
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.IconButton
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.fitness.app.data.ExerciseRepository
import com.fitness.app.i18n.displayName
import com.fitness.app.i18n.subtitle
import com.fitness.app.ui.common.EmptyState
import com.fitness.app.ui.nav.Destinations
import com.fitness.app.ui.viewmodel.TrainingViewModel
import com.fitness.app.ui.viewmodel.repoViewModelFactory

/**
 * 训练页（Strong 式组表执行）：
 * - 无进行中会话：选计划 → 开始训练（或空白训练），下方是训练历史
 * - 有进行中会话：按动作分组的组表——上次成绩内联、重量/次数预填上次值、
 *   打勾即落库并自动开始组间歇；会话存数据库，切 Tab/杀进程都能恢复
 * - 完成训练出总结页（时长/总容量/完成组数/PR 高亮），自由训练可反存为计划
 *
 * 状态与计时在 TrainingViewModel（第 3 期迁出），本文件只做渲染与事件转发；
 * 组表/计时卡/对话框分别在 TrainingSetTable / TrainingCards / TrainingDialogs。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TrainingScreen(
    repo: ExerciseRepository,
    onNavigate: (String) -> Unit,
    planId: Long = 0,
    scheduleId: String? = null,
    onBack: (() -> Unit)? = null
) {
    val appContext = LocalContext.current.applicationContext
    val vm: TrainingViewModel = viewModel(
        factory = repoViewModelFactory { TrainingViewModel(repo, appContext, planId, scheduleId) }
    )

    val plans by vm.plans.collectAsStateWithLifecycle()
    val session = vm.activeSession.collectAsStateWithLifecycle().value
    val allSessions by vm.allSessions.collectAsStateWithLifecycle()
    val observedSets by vm.sets.collectAsStateWithLifecycle()
    val (previousSession, previousRows) = vm.previous.collectAsStateWithLifecycle().value
    val sets = observedSets.takeIf { it.firstOrNull()?.sessionId == session?.id }.orEmpty()
    val prevMap = previousRows.takeIf { previousSession == session?.id }.orEmpty()
    val selectedPlanId by vm.selectedPlanId.collectAsStateWithLifecycle()
    val showPicker by vm.showPicker.collectAsStateWithLifecycle()
    val summary by vm.summary.collectAsStateWithLifecycle()
    val historyDetail by vm.historyDetail.collectAsStateWithLifecycle()
    val confirmAbandon by vm.confirmAbandon.collectAsStateWithLifecycle()
    val confirmDeleteHistory by vm.confirmDeleteHistory.collectAsStateWithLifecycle()

    val starting by vm.starting.collectAsStateWithLifecycle()
    val emptyFinish by vm.emptyFinish.collectAsStateWithLifecycle()
    val removed by vm.removedExercise.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    var removeGroup by remember { mutableStateOf<WorkoutSetEntity?>(null) }
    var removeInstance by remember { mutableStateOf<Int?>(null) }
    LaunchedEffect(vm) {
        for (message in vm.feedback) snackbar.showSnackbar(message)
    }
    LaunchedEffect(removed) {
        if (removed.isNotEmpty()) {
            if (snackbar.showSnackbar("已移除动作", "撤销") == SnackbarResult.ActionPerformed) {
                vm.restoreExercise(removed)
            }
            vm.clearRemovedExercise()
        }
    }

    val currentPlan = plans.firstOrNull { it.plan.id == selectedPlanId }

    val groupedSets = remember(sets) {
        sets.groupBy { it.exerciseInstanceId }
            .entries.sortedBy { e -> e.value.minOf { it.sortOrder } }
            .map { (exerciseId, list) -> exerciseId to list.sortedBy { it.setIndex } }
    }
    val doneCount = sets.count { it.done }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            TopAppBar(
                title = { Text("训练", fontWeight = FontWeight.SemiBold) },
                navigationIcon = {
                    onBack?.let { back ->
                        com.fitness.app.ui.common.BackButton(back)
                    }
                },
                actions = {
                    TextButton(onClick = { onNavigate(Destinations.Calendar.route) }) {
                        Text("日历")
                    }
                    TextButton(onClick = { onNavigate(Destinations.Plans.route) }) {
                        Text("管理计划")
                    }
                }
            )
        },
        bottomBar = {
            // 训练进行中：完成/放弃固定在底部，不用滑过全部动作卡才找得到
            if (session != null) {
                Surface(shadowElevation = 8.dp) {
                    Column(
                        modifier = Modifier
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        RestControls(vm)
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            OutlinedButton(
                                onClick = { vm.setShowPicker(true) },
                                modifier = Modifier.weight(1f).heightIn(min = 52.dp)
                            ) {
                                Text("添加动作")
                            }
                            Button(
                                onClick = vm::finish,
                                modifier = Modifier.weight(1.4f).heightIn(min = 52.dp)
                            ) {
                                Text("完成训练", fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }
            }
        }
    ) { inner ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(inner),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            if (session == null) {
                // ---------- 未开始：选计划 + 开始 ----------
                item {
                    PlanSelector(
                        plans = plans,
                        current = currentPlan,
                        onSelect = { vm.selectPlan(it.plan.id) }
                    )
                }
                if (currentPlan == null) {
                    item {
                        EmptyState(
                            icon = Icons.Filled.PlayArrow,
                            title = "还没有可选的计划",
                            subtitle = "可以先创建计划，也可以直接开始一次空白训练",
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                } else {
                    item {
                        PlanPreviewCard(
                            plan = currentPlan,
                            exerciseName = { repo.byId(it)?.displayName() ?: "未知动作" },
                            exerciseSub = { repo.byId(it)?.subtitle() ?: "" }
                        )
                    }
                }
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Button(
                            onClick = { vm.startFromPlan() },
                            enabled = !starting && currentPlan != null && currentPlan.items.isNotEmpty(),
                            modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)
                        ) {
                            Icon(Icons.Filled.PlayArrow, contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text("按计划开始训练", fontWeight = FontWeight.SemiBold)
                        }
                        OutlinedButton(
                            onClick = { vm.startFree() },
                            enabled = !starting,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("开始自由训练")
                        }
                    }
                }

                // ---------- 历史 ----------
                items(allSessions.filter { it.parked && it.endedAt == null }, key = { "parked_${it.id}" }) { draft ->
                    OutlinedButton(onClick = { vm.resumeParked(draft.id) }, enabled = !starting) {
                        Text("恢复训练草稿 · ${draft.dateKey} · ${draft.planName.ifBlank { "自由训练" }}")
                    }
                }
                val history = allSessions.filter { it.endedAt != null }
                item {
                    Text(
                        text = "训练历史",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(top = 8.dp, start = 4.dp)
                    )
                }
                if (history.isEmpty()) {
                    item {
                        BorderedCard {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 24.dp, vertical = 40.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(16.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(56.dp)
                                        .clip(CircleShape)
                                        .background(MaterialTheme.colorScheme.surfaceVariant),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        Icons.Outlined.History,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Text(
                                    text = "还没有完成的训练。完成第一次训练后，这里会留下记录。",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    textAlign = androidx.compose.ui.text.style.TextAlign.Center
                                )
                            }
                        }
                    }
                } else {
                    items(history, key = { it.id }) { s ->
                        HistoryRow(
                            session = s,
                            onClick = { vm.openHistoryDetail(s) },
                            onDelete = { vm.requestDeleteHistory(s) }
                        )
                    }
                }
            } else {
                // ---------- 进行中：组表执行 ----------
                item {
                    TotalTimeCard(
                        vm = vm,
                        completed = doneCount,
                        total = sets.size,
                        unitLabel = "组",
                        onToggle = { vm.toggleTimer() },
                        onReset = { vm.resetTimer() }
                    )
                }
                if (groupedSets.isEmpty()) {
                    item {
                        EmptyState(
                            icon = Icons.Filled.Add,
                            title = "还没有动作",
                            subtitle = "点下方「添加动作」开始记录",
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
                groupedSets.forEach { (instanceId, exSets) ->
                    item(key = "ex_${session.id}_$instanceId") {
                        val exerciseId = exSets.first().exerciseId
                        val ex = repo.byId(exerciseId)
                        ExerciseSetCard(
                            name = ex?.displayName() ?: exSets.first().exerciseName,
                            subtitle = ex?.subtitle() ?: "",
                            imagePath = ex?.image ?: "",
                            sets = exSets,
                            previous = prevMap[exerciseId to exSets.first().mode] ?: emptyList(),
                            onOpenDetail = {
                                onNavigate(Destinations.Exercise.create(exerciseId))
                            },
                            onUpdateSet = vm::editSet,
                            onTimer = vm::toggleSetTimer,
                            onDeleteDoneSet = { removeGroup = it },
                            onToggleDone = vm::toggleDone,
                            onAddSet = { vm.addSet(instanceId) },
                            onRemoveExercise = {
                                if (exSets.any { it.done }) removeInstance = instanceId
                                else vm.removeExercise(instanceId, undoable = true)
                            }
                        )
                    }
                }

                item("abandon") {
                    com.fitness.app.ui.common.DangerAction("放弃这次训练") { vm.setConfirmAbandon(true) }
                }
            }
        }
    }

    // ---- 添加动作 ----
    if (showPicker && session != null) {
        ExercisePickerDialog(
            repo = repo,
            onDismiss = { vm.setShowPicker(false) },
            onPick = vm::addExercise
        )
    }

    // ---- 完成总结 ----
    summary?.let { s ->
        SessionSummaryDialog(
            summary = s,
            canSaveAsPlan = s.session.planId == null,
            onSaveAsPlan = { name -> vm.saveSummaryAsPlan(name) },
            onDismiss = { vm.dismissSummary() }
        )
    }

    // ---- 历史详情 ----
    historyDetail?.let { s ->
        HistoryDetailDialog(
            repo = repo,
            session = s,
            onDismiss = { vm.dismissHistoryDetail() }
        )
    }

    removeGroup?.let { group ->
        ConfirmTrainingRemoval("删除已完成组？", "此组成绩将从本次训练和总结中移除。", { removeGroup = null }) {
            vm.removeSet(group)
            removeGroup = null
        }
    }
    removeInstance?.let { instance ->
        ConfirmTrainingRemoval("移除含已完成组的动作？", "该动作实例的所有组及成绩都会删除。", { removeInstance = null }) {
            vm.removeExercise(instance, undoable = false)
            removeInstance = null
        }
    }

    if ((confirmAbandon || emptyFinish) && session != null) {
        AlertDialog(
            onDismissRequest = { vm.setConfirmAbandon(false); vm.dismissEmptyFinish() },
            title = { Text(if (emptyFinish) "还没有完成任何组" else "放弃这次训练？") },
            text = { Text("这次训练的全部组记录都会删除，无法恢复。") },
            confirmButton = {
                TextButton(onClick = { vm.confirmAbandonSession() }) {
                    Text("放弃", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { vm.setConfirmAbandon(false); vm.dismissEmptyFinish() }) { Text("继续训练") }
            }
        )
    }

    confirmDeleteHistory?.let { s ->
        AlertDialog(
            onDismissRequest = { vm.dismissDeleteHistory() },
            title = { Text("删除这条训练记录？") },
            text = { Text("删除后，这次训练的组记录与日历完成标记都会消失。") },
            confirmButton = {
                TextButton(onClick = { vm.confirmDeleteHistorySession() }) {
                    Text("删除", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { vm.dismissDeleteHistory() }) { Text("取消") }
            }
        )
    }
}

@Composable
private fun ConfirmTrainingRemoval(title: String, message: String, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(message) },
        confirmButton = { TextButton(onClick = onConfirm) { Text("删除") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } }
    )
}

@Composable
private fun RestControls(vm: TrainingViewModel) {
    val restTotal by vm.restTotal.collectAsStateWithLifecycle()
    val restRemaining by vm.restRemaining.collectAsStateWithLifecycle()
    val restRunning by vm.restRunning.collectAsStateWithLifecycle()
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceVariant
    ) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            TextButton(onClick = vm::toggleRest, modifier = Modifier.weight(1f)) {
                Text(if (restRunning) "休息 ${restRemaining} 秒 · 跳过" else "休息 ${restTotal} 秒")
            }
            TextButton(onClick = { vm.extendRest(15) }) { Text("+15 秒") }
            TextButton(onClick = { vm.extendRest(30) }) { Text("+30 秒") }
        }
    }
}
