package com.fitness.app.ui.feature

import kotlinx.coroutines.launch
import androidx.compose.runtime.rememberCoroutineScope
import com.fitness.app.data.FoodEntryKind
import com.fitness.app.data.kind
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.platform.testTag
import com.fitness.app.ui.theme.Spacing
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.fitness.app.data.DateKeys
import com.fitness.app.data.ExerciseRepository
import com.fitness.app.data.Meals
import com.fitness.app.data.computeTdee
import com.fitness.app.data.local.WorkoutSessionEntity
import com.fitness.app.ui.common.BorderedCard
import com.fitness.app.ui.nav.Destinations
import com.fitness.app.ui.viewmodel.HomeCards
import com.fitness.app.ui.viewmodel.HomeViewModel
import com.fitness.app.ui.viewmodel.repoViewModelFactory
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale

/**
 * 今日页（原首页）：Diary 式今日记录页——打开 App 第一眼就是今天：
 * 周日期条 → 概览卡片（可自定义增删排序，第 4 期）→ 按餐次的记录，到此为止
 * （v3.5 主页瘦身：动作库区块已移除，入口在训练 Tab；默认只显示热量总账卡）。
 * 状态与聚合在 HomeViewModel（第 3 期迁出）；卡片组件在 HomeCards，
 * 周条/餐次/日记行在 HomeDiary。
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun HomeScreen(
    repo: ExerciseRepository,
    onNavigate: (String) -> Unit
) {
    val vm: HomeViewModel = viewModel(factory = repoViewModelFactory { HomeViewModel(repo) })
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }

    val selectedDate by vm.selectedDate.collectAsStateWithLifecycle()
    val diary by vm.diary.collectAsStateWithLifecycle()
    val day = diary.takeIf { it.loaded && it.date == DateKeys.of(selectedDate) }
    val logs = day?.logs.orEmpty()
    val batch by vm.undoBatch.collectAsStateWithLifecycle()
    LaunchedEffect(batch) {
        batch?.let { (id, count) ->
            if (snackbar.showSnackbar("已复制 $count 条记录", "撤销") == androidx.compose.material3.SnackbarResult.ActionPerformed) {
                vm.undoBatch(id)
            }
            vm.dismissBatch()
        }
    }
    val latestWeights by vm.latestWeights.collectAsStateWithLifecycle()
    val activeSession by vm.activeSession.collectAsStateWithLifecycle()
    val sessions by vm.daySessions.collectAsStateWithLifecycle()
    val tdeeOverride by vm.tdeeOverride.collectAsStateWithLifecycle()
    val profile by vm.profile.collectAsStateWithLifecycle()

    val cardConfigs by vm.cardConfigs.collectAsStateWithLifecycle()
    val editCardsMode by vm.editCardsMode.collectAsStateWithLifecycle()
    val editLog by vm.editLog.collectAsStateWithLifecycle()
    val quickAddMeal by vm.quickAddMeal.collectAsStateWithLifecycle()
    val saveTemplateMeal by vm.saveTemplateMeal.collectAsStateWithLifecycle()
    val showTdee by vm.showTdee.collectAsStateWithLifecycle()
    val showWeight by vm.showWeight.collectAsStateWithLifecycle()
    val showQuickSheet by vm.showQuickSheet.collectAsStateWithLifecycle()

    // 跨天回到前台时若正停在"今天"则跟随刷新
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) vm.onResume()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(vm) {
        vm.messages.collect { snackbar.showSnackbar(it) }
    }

    val isToday = selectedDate == LocalDate.now()
    val dateKey = DateKeys.of(selectedDate)
    val latestWeight = latestWeights.firstOrNull()

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            Column(Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 16.dp)) {
                Text(
                    text = "${selectedDate.monthValue}月${selectedDate.dayOfMonth}日 · ${selectedDate.dayOfWeek.getDisplayName(TextStyle.FULL, Locale.CHINESE)}",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = if (isToday) "今天" else "历史记录（可补记）",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    if (!isToday) TextButton(onClick = vm::backToToday) { Text("回到今天") }
                    if (!editCardsMode) {
                        TextButton(onClick = { vm.setEditCardsMode(true) }) { Text("编辑卡片") }
                    }
                    TextButton(
                        onClick = { vm.setShowQuickSheet(true) },
                        modifier = Modifier.sizeIn(minHeight = Spacing.touch).testTag("home_quick_record")
                    ) {
                        Icon(Icons.Filled.Add, contentDescription = null)
                        Text("快速记录")
                    }
                }
            }
        }
    ) { inner ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(inner)
                .testTag("home_diary"),
            contentPadding = PaddingValues(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            if (activeSession != null) {
                item("resume") {
                    TextButton(onClick = { onNavigate(Destinations.Training.route) }, modifier = Modifier.fillMaxWidth()) {
                        Text("继续进行中的训练 →")
                    }
                }
            }

            // 周日期条
            item {
                WeekStrip(
                    selected = selectedDate,
                    onSelect = { date -> vm.selectDate(date) }
                )
            }

            // 概览卡片（可自定义：第 4 期）
            if (editCardsMode) {
                item {
                    TextButton(onClick = vm::resetCards, modifier = Modifier.padding(horizontal = 16.dp)) {
                        Text("恢复默认卡片")
                    }
                    HomeCardManager(
                        configs = cardConfigs,
                        onMove = { id, up -> vm.moveCard(id, up) },
                        onToggleVisible = { id, visible -> vm.setCardVisible(id, visible) },
                        onDone = { vm.setEditCardsMode(false) },
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                    )
                }
            } else {
                cardConfigs.filter { it.visible }.forEach { cfg ->
                    when (cfg.id) {
                        HomeCards.BUDGET -> item(key = "card_budget") {
                            if (day == null) com.fitness.app.ui.common.LoadingState("正在读取饮食记录…")
                            else BudgetCard(
                                missing = missingFields(profile, latestWeight?.weightKg),
                                onProfile = { onNavigate(Destinations.ProfileEdit.route) },
                                onWeight = { vm.setShowWeight(true) },
                                energy = day.energy,
                                historical = !isToday,
                                protein = logs.sumOf { it.protein },
                                carbs = logs.sumOf { it.carbs },
                                fat = logs.sumOf { it.fat },
                                onClick = { vm.setShowTdee(true) }
                            )
                        }
                        HomeCards.WEIGHT -> item(key = "card_weight") {
                            WeightCard(
                                latestKg = latestWeight?.weightKg,
                                latestDate = latestWeight?.dateKey,
                                delta = latestWeight?.weightKg?.let { latest -> latestWeights.getOrNull(1)?.let { latest - it.weightKg } },
                                onRecord = { vm.setShowWeight(true) },
                                onOpenProgress = { onNavigate(Destinations.Weight.route) },
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
                            )
                        }
                        HomeCards.TREND -> item(key = "card_trend") {
                            val trends by vm.trends.collectAsStateWithLifecycle()
                            TrendCard(
                                trends = trends,
                                onClick = { onNavigate(Destinations.Weight.route) },
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
                            )
                        }
                    }
                }
            }

            // 按餐次记录（主体内容，不参与卡片自定义）
            Meals.ALL.forEach { meal ->
                val mealLogs = logs.filter { it.meal == meal }
                    .sortedBy { it.addedAt }
                item(key = "meal_$meal") {
                    if (mealLogs.any { it.kind == FoodEntryKind.EnergyOnly }) {
                        Text("$meal 合计含仅热量条目", Modifier.padding(horizontal = 20.dp), style = MaterialTheme.typography.labelSmall)
                    }
                    MealSectionHeader(
                        meal = meal,
                        subtotalKcal = mealLogs.sumOf { it.energy },
                        recommended = Meals.recommendedRange(meal, (day?.energy?.target ?: 0)),
                        hasLogs = mealLogs.isNotEmpty(),
                        onAdd = {
                            onNavigate(Destinations.AddFood.create(dateKey, Meals.ALL.indexOf(meal)))
                        },
                        onCopyYesterday = { vm.copyYesterday(meal) },
                        onSaveTemplate = { vm.openSaveTemplate(meal) },
                        onQuickAdd = { vm.openQuickAdd(meal) }
                    )
                }
                if (mealLogs.isEmpty()) {
                    item(key = "meal_${meal}_empty") {
                        Text(
                            text = "暂无记录，点 + 添加",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 20.dp, vertical = 2.dp)
                        )
                    }
                } else {
                    items(mealLogs, key = { it.id }) { log ->
                        DiaryLogRow(
                            log = log,
                            onClick = { vm.openEditLog(log) },
                            onDelete = { scope.launch { deleteDiaryLog(repo, log, snackbar) } },
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 3.dp)
                        )
                    }
                }
            }

            // 训练记录（v3.9 合并到主页；v3.11 改为与页面同一日期口径：
            // 只显示选中当天的会话（含进行中），和四餐记录保持一致）
            val daySessions = sessions.filter { it.dateKey == dateKey }
            item(key = "sessions_header") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 20.dp, end = 8.dp, top = 14.dp, bottom = 2.dp),
                    verticalAlignment = androidx.compose.ui.Alignment.CenterVertically
                ) {
                    Text(
                        text = "训练记录",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = { onNavigate(Destinations.Training.route) }) {
                        Text("去训练")
                    }
                }
            }
            if (daySessions.isEmpty()) {
                item(key = "sessions_empty") {
                    Text(
                        text = if (isToday) "今天还没有训练记录" else "这一天没有训练记录",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 2.dp)
                    )
                }
            } else {
                items(daySessions, key = { "session_${it.id}" }) { session ->
                    SessionRecordRow(
                        session = session,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 3.dp)
                    )
                }
            }

        }
    }

    // ---- 对话框 ----
    editLog?.let { log ->
        DiaryEditDialog(repo, log, snackbar, vm::dismissEditLog)
    }
    quickAddMeal?.let { meal ->
        QuickAddDialog(
            meal = meal,
            onDismiss = { vm.dismissQuickAdd() },
            onConfirm = { kcal, name -> vm.confirmQuickAdd(kcal, name) }
        )
    }
    saveTemplateMeal?.let { meal ->
        val mealLogs = logs.filter { it.meal == meal }
        SaveMealTemplateDialog(
            meal = meal,
            itemCount = mealLogs.size,
            onDismiss = { vm.dismissSaveTemplate() },
            onConfirm = { name -> vm.confirmSaveTemplate(name) }
        )
    }
    if (showTdee) {
        TdeeDialog(
            overrideKcal = tdeeOverride,
            computedKcal = computeTdee(profile, latestWeight?.weightKg),
            onSaveOverride = { v -> vm.saveTdeeOverride(v) },
            onDismiss = { vm.setShowTdee(false) },
            onEditProfile = {
                vm.setShowTdee(false)
                onNavigate(Destinations.ProfileEdit.route)
            }
        )
    }
    if (showWeight) {
        WeightEntryDialog(
            date = LocalDate.now(),
            initialKg = latestWeight?.weightKg,
            weightOn = vm::weightOn,
            onDismiss = { vm.setShowWeight(false) },
            onConfirm = vm::recordWeight
        )
    }
    if (showQuickSheet) {
        ModalBottomSheet(onDismissRequest = { vm.setShowQuickSheet(false) }) {
            Column(Modifier.testTag("home_quick_sheet").verticalScroll(rememberScrollState()).padding(bottom = 32.dp)) {
                QuickActionRow("记饮食", "添加今天吃的食物") {
                    vm.setShowQuickSheet(false)
                    onNavigate(
                        Destinations.AddFood.create(
                            DateKeys.today(),
                            Meals.ALL.indexOf(vm.inferMealNow())
                        )
                    )
                }
                QuickActionRow("记体重", "记录今天的体重") {
                    vm.setShowQuickSheet(false)
                    vm.setShowWeight(true)
                }
                QuickActionRow("开始训练", "去训练页开始一次训练") {
                    vm.setShowQuickSheet(false)
                    onNavigate(Destinations.Training.route)
                }
            }
        }
    }
}

/** 训练记录行：计划名 + 日期/时长/状态，与饮食日记行同款式（BorderedCard）。 */
@Composable
private fun SessionRecordRow(
    session: WorkoutSessionEntity,
    modifier: Modifier = Modifier
) {
    val date = runCatching { LocalDate.parse(session.dateKey) }.getOrNull()
    val today = LocalDate.now()
    val dateText = when (date) {
        today -> "今天"
        today.minusDays(1) -> "昨天"
        null -> session.dateKey
        else -> "${date.monthValue}月${date.dayOfMonth}日"
    }
    val durationText = when {
        session.durationSec >= 3600 ->
            "${session.durationSec / 3600} 小时 ${(session.durationSec % 3600) / 60} 分"
        session.durationSec > 0 -> "${session.durationSec / 60} 分钟"
        else -> ""
    }
    val statusText = if (session.endedAt == null) "进行中" else "已完成"
    BorderedCard(modifier = modifier) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = androidx.compose.ui.Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = session.planName.ifBlank { "自由训练" },
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                )
                Text(
                    text = listOf(dateText, durationText, statusText)
                        .filter { it.isNotEmpty() }
                        .joinToString(" · "),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
