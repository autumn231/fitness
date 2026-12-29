package com.fitness.app.ui.feature

import android.util.Log
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.fitness.app.data.DateKeys
import com.fitness.app.data.RecordingNumber
import com.fitness.app.data.local.WeightLogEntity
import java.time.LocalDate
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

internal fun weightDateLabel(date: String, oldKg: Double?) =
    if (oldKg == null) date else "$date 已有记录 ${oldKg.kg()}，保存将覆盖"

internal suspend fun saveWeightEntry(
    write: suspend () -> Unit,
    onSaved: () -> Unit,
    onFailure: (Exception) -> Unit
) {
    try {
        write()
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (error: Exception) {
        onFailure(error)
        return
    }
    onSaved()
}

@Composable
fun WeightEntryDialog(
    date: LocalDate = LocalDate.now(),
    initialKg: Double? = null,
    weightOn: (String) -> Flow<WeightLogEntity?>,
    onDismiss: () -> Unit,
    onConfirm: suspend (dateKey: String, kg: Double) -> Unit
) {
    val dateKey = DateKeys.of(date)
    // Wrap the result so an empty day is distinguishable from a query still loading.
    val current by remember(dateKey) { weightOn(dateKey).map { listOfNotNull(it) } }
        .collectAsStateWithLifecycle(initialValue = null)
    var draft by rememberSaveable(dateKey) { mutableStateOf<String?>(null) }
    val text = draft ?: (current?.firstOrNull()?.weightKg ?: initialKg)?.inputText().orEmpty()
    var error by rememberSaveable(dateKey) { mutableStateOf<String?>(null) }
    var saving by remember(dateKey) { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val submit: () -> Unit = submit@{
        if (saving || current == null) return@submit
        val kg = RecordingNumber.decimal(text, 25.0, 350.0)
        if (kg == null) {
            error = "请输入 25 ~ 350 之间的数值"
            return@submit
        }
        draft = text
        saving = true
        error = null
        scope.launch {
            try {
                saveWeightEntry(
                    write = { onConfirm(dateKey, kg) },
                    onSaved = onDismiss,
                    onFailure = {
                        Log.e("WeightEntry", "Weight save failed", it)
                        error = "体重保存失败，请重试"
                    }
                )
            } finally {
                saving = false
            }
        }
    }
    val dismiss = { if (!saving) onDismiss() }
    AlertDialog(
        onDismissRequest = dismiss,
        title = { Text("记录体重") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(weightDateLabel(dateKey, current?.firstOrNull()?.weightKg),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                OutlinedTextField(
                    value = text,
                    onValueChange = { draft = it.take(24); error = null },
                    label = { Text("体重 (kg)") },
                    singleLine = true,
                    enabled = !saving,
                    isError = error != null,
                    supportingText = error?.let { { Text(it) } },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { submit() }),
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            TextButton(onClick = submit, enabled = !saving && current != null) {
                Text(if (saving) "保存中…" else "保存")
            }
        },
        dismissButton = { TextButton(onClick = dismiss, enabled = !saving) { Text("取消") } }
    )
}
