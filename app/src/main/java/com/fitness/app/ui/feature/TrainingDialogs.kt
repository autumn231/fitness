package com.fitness.app.ui.feature

import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll

import androidx.compose.material3.FilterChip
import androidx.compose.runtime.collectAsState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.imePadding
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.fitness.app.data.SetMode
import com.fitness.app.data.ExerciseRepository
import com.fitness.app.data.local.WorkoutSessionEntity
import com.fitness.app.data.local.WorkoutSetEntity
import com.fitness.app.i18n.displayName
import com.fitness.app.ui.common.BorderedCard
import com.fitness.app.ui.common.ExerciseCard
import com.fitness.app.ui.viewmodel.SessionSummary

@Composable
fun SessionSummaryDialog(
    summary: SessionSummary,
    canSaveAsPlan: Boolean,
    onSaveAsPlan: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var showNameInput by remember { mutableStateOf(false) }
    var planName by remember {
        mutableStateOf(
            "${summary.session.dateKey} 训练"
        )
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("训练完成 🎉") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("时长：${formatClock(summary.durationSec)}")
                Text("总容量：${summary.volumeKg.kg()}")
                Text("完成组数：${summary.doneSets} / ${summary.totalSets} 组")
                summary.prs.forEach { pr ->
                    Text(
                        text = "🏆 $pr",
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                if (canSaveAsPlan) {
                    if (showNameInput) {
                        Spacer(Modifier.height(6.dp))
                        OutlinedTextField(
                            value = planName,
                            onValueChange = { planName = it.take(30) },
                            label = { Text("计划名称") },
                            singleLine = true,
                            shape = MaterialTheme.shapes.medium,
                            modifier = Modifier.fillMaxWidth()
                        )
                    } else {
                        TextButton(onClick = { showNameInput = true }) {
                            Text("存为新计划（仅保存已完成组）")
                        }
                    }
                }
            }
        },
        confirmButton = {
            if (showNameInput) {
                TextButton(
                    onClick = { if (planName.isNotBlank()) onSaveAsPlan(planName.trim()) },
                    enabled = planName.isNotBlank()
                ) { Text("保存计划") }
            } else {
                TextButton(onClick = onDismiss) { Text("完成") }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("关闭") }
        }
    )
}

@Composable
fun HistoryRow(
    session: WorkoutSessionEntity,
    onClick: () -> Unit,
    onDelete: () -> Unit
) {
    BorderedCard(onClick = onClick) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = session.planName.ifBlank { "自由训练" },
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${session.dateKey} · 时长 ${session.durationSec / 60} 分钟",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            IconButton(onClick = onDelete) {
                Icon(
                    Icons.Filled.Delete,
                    contentDescription = "删除记录",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
fun HistoryDetailDialog(
    repo: ExerciseRepository,
    session: WorkoutSessionEntity,
    onDismiss: () -> Unit
) {
    var sets by remember { mutableStateOf<List<WorkoutSetEntity>>(emptyList()) }
    LaunchedEffect(session.id) { sets = repo.sessionSets(session.id) }
    val grouped = sets.groupBy { it.exerciseInstanceId }
        .entries.sortedBy { e -> e.value.minOf { it.sortOrder } }
    TrainingSheet(session.planName.ifBlank { "自由训练" }, onDismiss) {
        LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item("summary") {
                Text("${session.dateKey} · ${formatClock(session.durationSec)} · 总容量 " +
                    "${sets.filter { it.done && it.mode == SetMode.REPS.name }.sumOf { it.weightKg * it.reps }.kg()}")
                if (session.records.isNotBlank()) Text(session.records, color = MaterialTheme.colorScheme.primary)
            }
            grouped.forEach { (instance, rows) ->
                item("header_$instance") {
                    Text(rows.first().exerciseName, style = MaterialTheme.typography.titleMedium)
                }
                items(rows.sortedBy { it.setIndex }, key = { it.id }) { set ->
                    val result = if (set.mode == SetMode.DURATION.name) "${set.durationSec} 秒"
                        else "${set.weightKg.kg()} × ${set.reps} 次"
                    Text("第 ${set.setIndex + 1} 组 · $result · ${if (set.done) "已完成" else "未完成"}",
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TrainingSheet(title: String, onDismiss: () -> Unit, content: @Composable () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxHeight().imePadding().padding(horizontal = 16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleLarge, maxLines = 1)
                TextButton(onClick = onDismiss) { Text("关闭") }
            }
            content()
        }
    }
}

@Composable
fun ExercisePickerDialog(
    repo: ExerciseRepository,
    onDismiss: () -> Unit,
    onPick: (String, SetMode) -> Unit
) {
    val catalogStatus = repo.catalogs.collectAsState().value[ExerciseRepository.Catalog.Exercises]
    var query by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf("") }
    var mode by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(SetMode.REPS) }
    val favoriteRows by remember(repo) { repo.observeFavorites() }.collectAsState(initial = emptyList())
    val recentRows by remember(repo) { repo.observeRecents() }.collectAsState(initial = emptyList())
    var onlyRecent by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    var onlyFavorites by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    val ids = when {
        onlyFavorites -> favoriteRows.map { it.exerciseId }.toSet()
        onlyRecent -> recentRows.map { it.exerciseId }.toSet()
        else -> null
    }
    val page = catalogSearch(query, ids, catalogStatus) {
        repo.searchExercises(query, ids = ids)
    }
    val results = page.rows
    TrainingSheet("添加动作", onDismiss) {
        OutlinedTextField(query, { query = it }, placeholder = { Text("搜索动作、肌群、器械…") },
            singleLine = true, modifier = Modifier.fillMaxWidth())
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(selected = onlyFavorites, onClick = { onlyFavorites = !onlyFavorites; onlyRecent = false }, label = { Text("收藏") })
            FilterChip(selected = onlyRecent, onClick = { onlyRecent = !onlyRecent; onlyFavorites = false }, label = { Text("最近浏览") })
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            SetMode.entries.forEach { option ->
                FilterChip(selected = mode == option, onClick = { mode = option },
                    label = { Text(if (option == SetMode.REPS) "计次" else "计时") })
            }
            Text(if (page.pending) "正在搜索…" else page.label("动作"), Modifier.padding(start = 16.dp), style = MaterialTheme.typography.bodySmall)
        }
        if (!page.pending && results.isEmpty() && catalogStatus == ExerciseRepository.CatalogStatus.Ready) {
            Text("没有匹配的动作")
            ClearSearchAction(onClick = { query = ""; onlyFavorites = false; onlyRecent = false }, label = "清除筛选")
        }
        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(results, key = { it.id }) { ex ->
                ExerciseCard(ex, onClick = { onPick(ex.id, mode) })
            }
        }
    }
}
