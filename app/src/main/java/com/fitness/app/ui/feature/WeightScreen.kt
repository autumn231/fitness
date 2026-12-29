package com.fitness.app.ui.feature

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.fitness.app.data.DateKeys
import com.fitness.app.data.ExerciseRepository
import com.fitness.app.data.TrendConclusion
import com.fitness.app.data.local.WeightLogEntity
import com.fitness.app.ui.common.EmptyState
import com.fitness.app.ui.viewmodel.WeightViewModel
import com.fitness.app.ui.viewmodel.repoViewModelFactory

/**
 * 体重进度页：最新体重 + 趋势结论卡（第 4 期）+ 趋势折线（最近 90 条）+ 历史列表。
 * 状态在 WeightViewModel（第 3 期迁出），本文件只做渲染。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WeightScreen(
    repo: ExerciseRepository,
    onBack: () -> Unit
) {
    val vm: WeightViewModel = viewModel(factory = repoViewModelFactory { WeightViewModel(repo) })
    val weights by vm.weights.collectAsStateWithLifecycle()
    val trend by vm.trend.collectAsStateWithLifecycle()
    val showAdd by vm.showAdd.collectAsStateWithLifecycle()
    val editTarget by vm.editTarget.collectAsStateWithLifecycle()
    val deleteTarget by vm.deleteTarget.collectAsStateWithLifecycle()

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("体重进度", fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    com.fitness.app.ui.common.BackButton(onBack)
                }
            )
        },
        floatingActionButton = {
            FloatingActionButton(onClick = { vm.setShowAdd(true) }) {
                Icon(Icons.Filled.Add, contentDescription = "记体重")
            }
        }
    ) { padding ->
        if (weights.isEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .padding(24.dp),
                verticalArrangement = Arrangement.Center
            ) {
                EmptyState(
                    title = "还没有体重记录",
                    subtitle = "点右下角 + 记下今天的体重，攒起来就能看趋势了"
                )
            }
        } else {
            // observeWeights 为日期升序：末条是最新
            val latest = weights.last()
            val previous = weights.getOrNull(weights.size - 2)
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item {
                    Spacer(Modifier.height(4.dp))
                    Card(
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceVariant
                        )
                    ) {
                        Column(Modifier.padding(16.dp)) {
                            Text("最新体重", style = MaterialTheme.typography.labelMedium)
                            Row(verticalAlignment = Alignment.Bottom) {
                                Text(
                                    "${latest.weightKg.kg()}",
                                    style = MaterialTheme.typography.headlineMedium,
                                    fontWeight = FontWeight.Bold
                                )
                                if (previous != null) {
                                    val delta = latest.weightKg - previous.weightKg
                                    val arrow = when {
                                        delta > 0.05 -> "▲ +${formatKg(delta)}"
                                        delta < -0.05 -> "▼ ${formatKg(delta)}"
                                        else -> "→ 持平"
                                    }
                                    Text(
                                        "  $arrow（较上次 ${previous.dateKey}）",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            if (weights.size >= 2) {
                                Spacer(Modifier.height(12.dp))
                                WeightTrendChart(
                                    entries = weights.takeLast(90),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(140.dp)
                                )
                            }
                        }
                    }
                }
                item {
                    WeightTrendConclusionCard(trend)
                }
                item {
                    Text(
                        "历史记录",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                }
                items(weights.reversed(), key = { it.dateKey }) { entry ->
                    Card(onClick = { vm.openEdit(entry) }) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(entry.dateKey, style = MaterialTheme.typography.bodyMedium)
                                Text(
                                    "点按修改",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Text(
                                "${entry.weightKg.kg()}",
                                fontWeight = FontWeight.SemiBold
                            )
                            IconButton(onClick = { vm.openDelete(entry) }) {
                                Icon(
                                    Icons.Filled.Delete,
                                    contentDescription = "删除",
                                    tint = MaterialTheme.colorScheme.error
                                )
                            }
                        }
                    }
                }
                item { Spacer(Modifier.height(72.dp)) }
            }
        }
    }

    if (showAdd) {
        WeightEntryDialog(
            initialKg = weights.lastOrNull()?.weightKg,
            onDismiss = { vm.setShowAdd(false) },
            weightOn = vm::weightOn,
            onConfirm = vm::saveWeight
        )
    }
    editTarget?.let { entry ->
        WeightEntryDialog(
            date = DateKeys.parse(entry.dateKey) ?: java.time.LocalDate.now(),
            initialKg = entry.weightKg,
            onDismiss = { vm.dismissEdit() },
            weightOn = vm::weightOn,
            onConfirm = vm::saveWeight
        )
    }
    deleteTarget?.let { entry ->
        AlertDialog(
            onDismissRequest = { vm.dismissDelete() },
            title = { Text("删除这条体重记录？") },
            text = { Text("${entry.dateKey}：${entry.weightKg.kg()}") },
            confirmButton = {
                TextButton(onClick = { vm.confirmDelete() }) {
                    Text("删除", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { vm.dismissDelete() }) { Text("取消") }
            }
        )
    }
}

/** 趋势结论卡（第 4 期）：近 90 天与此前 90 天均值给方向结论，数据不足时显示空状态文案。 */
@Composable
private fun WeightTrendConclusionCard(trend: TrendConclusion) {
    Card(
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.primaryContainer
        )
    ) {
        Column(Modifier.padding(16.dp)) {
            Text(
                "趋势结论 · 近 90 天与此前 90 天",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onPrimaryContainer
            )
            Spacer(Modifier.height(4.dp))
            Text(
                trend.headline,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onPrimaryContainer
            )
            Spacer(Modifier.height(4.dp))
            Text(
                trend.detail,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f)
            )
        }
    }
}

@Composable
private fun WeightTrendChart(entries: List<WeightLogEntity>, modifier: Modifier = Modifier) {
    val lineColor = MaterialTheme.colorScheme.primary
    val gridColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.25f)
    val dates = entries.mapNotNull { e -> com.fitness.app.data.DateKeys.parse(e.dateKey)?.let { it to e } }
        .sortedBy { it.first }
    if (dates.size < 2) return
    val start = dates.first().first
    val end = dates.last().first
    val rows = dates.map { it.second }
    Column {
    Canvas(modifier = modifier) {
        if (rows.size < 2) return@Canvas
        val minKg = rows.minOf { it.weightKg }
        val maxKg = rows.maxOf { it.weightKg }
        val span = (maxKg - minKg).coerceAtLeast(1.0)
        val padY = size.height * 0.12f
        fun point(i: Int): Offset {
            val frac = ((rows[i].weightKg - minKg) / span).toFloat()
            return Offset(
                x = size.width * com.fitness.app.data.dateFraction(dates[i].first, start, end),
                y = size.height - padY - frac * (size.height - 2 * padY)
            )
        }
        if (java.time.temporal.ChronoUnit.DAYS.between(start, end) >= 4) {
            drawLine(gridColor, Offset(size.width / 2, padY), Offset(size.width / 2, size.height - padY))
        }
        // 网格线（最高/最低）
        drawLine(gridColor, Offset(0f, padY), Offset(size.width, padY), strokeWidth = 1f)
        drawLine(gridColor, Offset(0f, size.height - padY), Offset(size.width, size.height - padY), strokeWidth = 1f)
        val path = Path()
        rows.indices.forEach { i ->
            val p = point(i)
            if (i == 0) path.moveTo(p.x, p.y) else path.lineTo(p.x, p.y)
        }
        drawPath(path, color = lineColor, style = Stroke(width = 3f, cap = StrokeCap.Round))
        rows.indices.forEach { i ->
            drawCircle(color = lineColor, radius = 4f, center = point(i))
        }
    }
    val days = java.time.temporal.ChronoUnit.DAYS.between(start, end)
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(start.toString(), style = MaterialTheme.typography.labelSmall)
        if (days >= 4) Text(start.plusDays(days / 2).toString().takeLast(5), style = MaterialTheme.typography.labelSmall)
        Text(end.toString(), style = MaterialTheme.typography.labelSmall)
    }
    }
}
