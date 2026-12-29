package com.fitness.app.ui.feature

import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll

import kotlinx.coroutines.launch
import kotlinx.coroutines.CancellationException
import com.fitness.app.data.ExerciseRepository
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.rememberCoroutineScope
import com.fitness.app.data.FoodEntryKind
import com.fitness.app.data.kind
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.ui.text.input.ImeAction
import com.fitness.app.data.RecordingNumber
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.fitness.app.data.local.FoodLogEntity
import com.fitness.app.data.model.Food

/**
 * 添加食物对话框：输入克数时实时预览这一份的营养构成（Cronometer 式），
 * 确认后留在原地继续添加，不打断记录流。
 */
@Composable
fun AddFoodDialog(
    food: Food,
    initialGrams: Double = 100.0,
    onDismiss: () -> Unit,
    onConfirm: (Double) -> Unit
) {
    var text by remember(food.id) {
        mutableStateOf(
            initialGrams.inputText()
        )
    }
    val grams = RecordingNumber.grams(text) ?: 0.0
    val f = grams / 100.0
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(food.name) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(
                    text = "每 100 g：${food.energy.kcal()} · 蛋白 ${food.protein.grams()} · 碳水 ${food.carbs.grams()} · 脂肪 ${food.fat.grams()}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = text,
                    isError = text.isNotBlank() && grams == 0.0,
                    supportingText = { if (text.isNotBlank() && grams == 0.0) Text("请输入 0.1–5000 g") },
                    keyboardActions = KeyboardActions(onDone = { if (grams > 0) onConfirm(grams) }),
                    onValueChange = { s -> text = s.take(24) },
                    label = { Text("可食部重量（g）") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Done),
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(12.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    PreviewMetric("能量", "${(food.energy * f).kcal()}")
                    PreviewMetric("蛋白", "${(food.protein * f).grams()}")
                    PreviewMetric("碳水", "${(food.carbs * f).grams()}")
                    PreviewMetric("脂肪", "${(food.fat * f).grams()}")
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { if (grams > 0) onConfirm(grams) },
                enabled = grams > 0
            ) { Text("添加") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        }
    )
}

@Composable
private fun PreviewMetric(label: String, value: String) {
    Column {
        Text(
            text = value,
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

/** 修改已记录条目的克数。 */
@Composable
fun EditGramsDialog(
    log: FoodLogEntity,
    onDismiss: () -> Unit,
    onConfirm: (Double) -> Unit
) {
    var text by remember(log.id) {
        mutableStateOf(
            log.amountGram.inputText()
        )
    }
    val grams = RecordingNumber.grams(text) ?: 0.0
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(log.foodName) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(
                    text = "当前 ${log.amountGram.grams()} · ${log.energy.kcal()}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = text,
                    isError = text.isNotBlank() && grams == 0.0,
                    supportingText = { if (text.isNotBlank() && grams == 0.0) Text("请输入 0.1–5000 g") },
                    keyboardActions = KeyboardActions(onDone = { if (grams > 0) onConfirm(grams) }),
                    onValueChange = { s -> text = s.take(24) },
                    label = { Text("可食部重量（g）") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Done),
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.fillMaxWidth()
                )
                if (grams > 0 && log.amountGram > 0) {
                    val ratio = grams / log.amountGram
                    Text("预计 ${(log.energy * ratio).kcal()} · 蛋白 ${(log.protein * ratio).grams()} · 碳水 ${(log.carbs * ratio).grams()} · 脂肪 ${(log.fat * ratio).grams()}")
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { if (grams > 0) onConfirm(grams) },
                enabled = grams > 0
            ) { Text("保存") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        }
    )
}

/** 快速添加：只知道总热量时直接入账（外食/打包餐）。 */
@Composable
fun QuickAddDialog(
    meal: String,
    onDismiss: () -> Unit,
    initial: FoodLogEntity? = null,
    onConfirm: (kcal: Double, name: String) -> Unit
) {
    var kcalText by remember(initial?.id) { mutableStateOf(initial?.energy?.toString().orEmpty()) }
    var name by remember(initial?.id) { mutableStateOf(initial?.foodName.orEmpty()) }
    val kcal = RecordingNumber.kcal(kcalText) ?: 0.0
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "快速添加 · $meal" else "编辑仅热量记录") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(
                    text = "仅记录热量，蛋白质、碳水和脂肪均未记录。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = kcalText,
                    isError = kcalText.isNotBlank() && kcal == 0.0,
                    supportingText = { if (kcalText.isNotBlank() && kcal == 0.0) Text("请输入 1–10000 kcal") },
                    onValueChange = { s -> kcalText = s.take(24) },
                    label = { Text("热量 (kcal)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Done),
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it.take(20) },
                    label = { Text("名称（可选，如：食堂套餐）") },
                    singleLine = true,
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { if (kcal > 0) onConfirm(kcal, name.trim()) },
                enabled = kcal > 0
            ) { Text(if (initial == null) "入账" else "保存") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        }
    )
}

/** 把当前餐存为常用餐时的命名对话框。 */
@Composable
fun SaveMealTemplateDialog(
    meal: String,
    itemCount: Int,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    var name by remember { mutableStateOf("${meal}常用餐") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("存为常用餐") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(
                    text = "把这一餐的 $itemCount 样食物存成模板，下次在添加页一键整餐带入。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it.take(20) },
                    label = { Text("模板名称") },
                    singleLine = true,
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { if (name.isNotBlank()) onConfirm(name.trim()) },
                enabled = name.isNotBlank()
            ) { Text("保存") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        }
    )
}


internal suspend fun diaryWrite(snackbar: SnackbarHostState, action: suspend () -> Unit) {
    try {
        action()
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (error: Exception) {
        android.util.Log.e("Diary", "Cannot save diary change", error)
        snackbar.showSnackbar("饮食记录保存失败，请重试")
    }
}

internal suspend fun deleteDiaryLog(repo: ExerciseRepository, log: FoodLogEntity, snackbar: SnackbarHostState) {
    diaryWrite(snackbar) {
        repo.removeFoodLog(log.id)
        if (snackbar.showSnackbar("已删除 ${log.foodName}", "撤销") == SnackbarResult.ActionPerformed) {
            repo.restoreFoodLog(log)
        }
    }
}

@Composable
internal fun DiaryEditDialog(
    repo: ExerciseRepository,
    log: FoodLogEntity,
    snackbar: SnackbarHostState,
    onDismiss: () -> Unit
) {
    val scope = rememberCoroutineScope()
    var saving by remember(log.id) { mutableStateOf(false) }
    val dismiss = { if (!saving) onDismiss() }
    val save: (suspend () -> Unit) -> Unit = { action ->
        if (!saving) {
            saving = true
            scope.launch {
                try {
                    diaryWrite(snackbar) {
                        action()
                        onDismiss()
                    }
                } finally {
                    saving = false
                }
            }
        }
    }
    if (log.kind == FoodEntryKind.EnergyOnly) {
        QuickAddDialog(log.meal, dismiss, initial = log) { kcal, name ->
            save { repo.editEnergyLog(log, name, kcal) }
        }
    } else {
        EditGramsDialog(log, dismiss) { grams ->
            save { repo.updateFoodLogAmount(log, grams) }
        }
    }
}
