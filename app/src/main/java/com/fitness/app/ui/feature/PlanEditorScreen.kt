package com.fitness.app.ui.feature

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.fitness.app.data.ExerciseRepository
import com.fitness.app.data.local.PlanEntity
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlanEditorScreen(
    repo: ExerciseRepository,
    planId: Long,
    onSaved: (Long) -> Unit,
    onDeleted: () -> Unit,
    onBack: () -> Unit
) {
    val isNew = planId == 0L
    val scope = rememberCoroutineScope()

    var existing by remember { mutableStateOf<PlanEntity?>(null) }
    var name by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    var loadedExisting by remember { mutableStateOf(false) }
    var showDeleteDialog by remember { mutableStateOf(false) }

    if (!isNew) {
        val planState = repo.observePlan(planId).collectAsStateWithLifecycle(initialValue = null)
        LaunchedEffect(planState.value) {
            val pw = planState.value
            if (pw != null && !loadedExisting) {
                existing = pw.plan
                name = pw.plan.name
                note = pw.plan.note
                loadedExisting = true
            }
        }
    }

    var saving by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }

    suspend fun save() {
        if (saving) return
        saving = true
        failed = false
        try {
            val id = if (isNew) repo.createPlan(name.trim(), note.trim()) else {
                val plan = existing ?: return
                repo.updatePlan(plan.copy(name = name.trim(), note = note.trim()))
                plan.id
            }
            onSaved(id)
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            android.util.Log.e("PlanEditor", "Save failed", error)
            failed = true
        } finally {
            saving = false
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(if (isNew) "新建计划" else "编辑计划", fontWeight = FontWeight.SemiBold) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
                    }
                },
                actions = {
                    IconButton(
                        onClick = {
                            if (name.isBlank()) return@IconButton
                            scope.launch {
                                save()
                            }
                        },
                        enabled = !saving && name.isNotBlank() && (isNew || loadedExisting)
                    ) {
                        Icon(Icons.Filled.Check, contentDescription = "保存")
                    }
                }
            )
        }
    ) { inner ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(inner)
                .padding(16.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text("计划名称") },
                placeholder = { Text("例如：胸部日 / 推日 / 全身循环") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = note,
                onValueChange = { note = it },
                label = { Text("备注（可选）") },
                placeholder = { Text("写一些训练备注，比如组间休息、目标部位等") },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(140.dp)
            )

            if (failed) Text("计划保存失败，请重试", color = MaterialTheme.colorScheme.error)
            Spacer(Modifier.height(8.dp))
            Button(
                onClick = {
                    if (name.isBlank()) return@Button
                    scope.launch {
                        save()
                    }
                },
                enabled = !saving && name.isNotBlank() && (isNew || loadedExisting),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(if (isNew) "创建计划" else "保存修改")
            }
            if (!isNew && existing != null) {
                OutlinedButton(
                    onClick = { showDeleteDialog = true },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("删除计划", color = MaterialTheme.colorScheme.error)
                }
            }
        }
    }

    if (showDeleteDialog) {
        AlertDialog(
            onDismissRequest = { showDeleteDialog = false },
            title = { Text("删除这个计划？") },
            text = { Text("计划下的动作、以及日历里已安排的日期会一并移除，此操作无法撤销。") },
            confirmButton = {
                TextButton(onClick = {
                    showDeleteDialog = false
                    scope.launch {
                        repo.deletePlan(planId)
                        onDeleted()
                    }
                }) { Text("删除", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteDialog = false }) { Text("取消") }
            }
        )
    }
}
