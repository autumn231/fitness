package com.fitness.app.ui.feature

import androidx.compose.runtime.collectAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.outlined.FitnessCenter
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.text.input.ImeAction
import com.fitness.app.data.RecordingNumber
import com.fitness.app.data.local.PlanWithItems
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.fitness.app.data.ExerciseRepository
import com.fitness.app.data.local.PlanItemEntity
import com.fitness.app.i18n.displayName
import com.fitness.app.i18n.subtitle
import com.fitness.app.ui.common.EmptyState
import com.fitness.app.ui.common.LocalAssetImage
import com.fitness.app.ui.theme.CardShape
import com.fitness.app.ui.theme.ImageShape
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlanDetailScreen(
    repo: ExerciseRepository,
    planId: Long,
    onBack: () -> Unit,
    onEdit: () -> Unit,
    onPick: () -> Unit,
    onOpenExercise: (String) -> Unit
) {
    val catalogStatus = repo.catalogs.collectAsState().value[ExerciseRepository.Catalog.Exercises]
    var pw by remember(planId) { mutableStateOf<PlanWithItems?>(null) }
    var loaded by remember(planId) { mutableStateOf(false) }
    LaunchedEffect(repo, planId) {
        repo.observePlan(planId).collect { pw = it; loaded = true }
    }
    val plan = pw
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                title = { Text(pw?.plan?.name ?: "训练计划", fontWeight = FontWeight.SemiBold) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
                    }
                },
                actions = {
                    IconButton(onClick = onEdit, enabled = plan != null) {
                        Icon(Icons.Filled.Edit, contentDescription = "编辑")
                    }
                }
            )
        },
        floatingActionButton = {
            if (plan != null) ExtendedFloatingActionButton(
                onClick = onPick,
                icon = { Icon(Icons.Filled.Add, contentDescription = null) },
                text = { Text("添加动作") }
            )
        }
    ) { inner ->
        when {
            plan == null -> {
                Box(Modifier.fillMaxSize().padding(inner), contentAlignment = Alignment.Center) {
                    Text(if (loaded) "计划不存在或已删除" else "加载中…")
                }
            }
            plan.items.isEmpty() -> {
                EmptyState(
                    icon = Icons.Outlined.FitnessCenter,
                    title = "计划还没有动作",
                    subtitle = "点击右下角按钮从动作库中挑选动作加入此计划",
                    modifier = Modifier.padding(inner)
                )
            }
            else -> {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(inner),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (plan.plan.note.isNotBlank()) {
                        item {
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = CardShape,
                                color = MaterialTheme.colorScheme.surfaceVariant
                            ) {
                                Text(
                                    text = plan.plan.note,
                                    style = MaterialTheme.typography.bodyMedium,
                                    modifier = Modifier.padding(14.dp)
                                )
                            }
                        }
                    }
                    items(plan.items, key = { it.id }) { item ->
                        val ex = repo.byId(item.exerciseId)
                        PlanItemRow(
                            item = item,
                            exerciseName = ex?.displayName() ?: "未知动作",
                            exerciseSubtitle = ex?.subtitle() ?: "",
                            imagePath = ex?.image ?: "",
                            onClick = { ex?.let { onOpenExercise(it.id) } },
                            onDelete = {
                                scope.launch {
                                    repo.deleteItem(item.id)
                                    if (snackbar.showSnackbar("已移除计划动作", "撤销") == SnackbarResult.ActionPerformed) {
                                        repo.restorePlanItem(item)
                                    }
                                }
                            },
                            onUpdateSets = { newSets ->
                                scope.launch {
                                    repo.updateItemSets(item.id, newSets)
                                }
                            },
                            onUpdateReps = { newReps ->
                                scope.launch {
                                    repo.updateItemTarget(item.id, newReps)
                                }
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PlanItemRow(
    item: PlanItemEntity,
    exerciseName: String,
    exerciseSubtitle: String,
    imagePath: String,
    onClick: () -> Unit,
    onDelete: () -> Unit,
    onUpdateSets: (Int) -> Unit,
    onUpdateReps: (String) -> Unit
) {
    var setsText by remember(item.id) { mutableStateOf(item.sets.toString()) }
    val oldSeconds = ExerciseRepository.parseDurationSec(item.reps)
    var timed by remember(item.id) { mutableStateOf(oldSeconds > 0) }
    var repsText by remember(item.id) { mutableStateOf(if (oldSeconds > 0) oldSeconds.toString() else item.reps) }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        shape = CardShape,
        color = MaterialTheme.colorScheme.surface,
        border = androidx.compose.foundation.BorderStroke(
            1.dp,
            MaterialTheme.colorScheme.outlineVariant
        )
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(56.dp)
                        .clip(ImageShape)
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                ) {
                    if (imagePath.isNotBlank()) {
                        LocalAssetImage(
                            path = imagePath,
                            contentDescription = exerciseName,
                            modifier = Modifier.fillMaxSize(),
                            contentScale = ContentScale.Crop
                        )
                    }
                }
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = exerciseName,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1
                    )
                    Text(
                        text = exerciseSubtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1
                    )
                }
                IconButton(onClick = onDelete) {
                    Icon(
                        Icons.Filled.Delete,
                        contentDescription = "移除",
                        tint = MaterialTheme.colorScheme.error
                    )
                }
            }
            TextButton(onClick = {
                timed = !timed
                RecordingNumber.integer(repsText, 1, if (timed) 3600 else 999)
                    ?.let { onUpdateReps(if (timed) "${it}s" else it.toString()) }
            }) { Text(if (timed) "计时 · 切换到计次" else "计次 · 切换到计时") }
            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = setsText,
                    onValueChange = { v ->
                        setsText = v.take(16)
                        RecordingNumber.integer(setsText, 1, 30)?.let(onUpdateSets)
                    },
                    label = { Text("组数（1–30）") },
                    isError = setsText.isNotBlank() && RecordingNumber.integer(setsText, 1, 30) == null,
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Next),
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = repsText,
                    onValueChange = { v ->
                        repsText = v.take(16)
                        RecordingNumber.integer(repsText, 1, if (timed) 3600 else 999)
                            ?.let { onUpdateReps(if (timed) "${it}s" else it.toString()) }
                    },
                    label = { Text(if (timed) "目标（秒）" else "目标（次）") },
                    isError = repsText.isNotBlank() && RecordingNumber.integer(repsText, 1, if (timed) 3600 else 999) == null,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}
