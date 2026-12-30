package com.fitness.app.ui.feature

import com.fitness.app.data.findPage
import com.fitness.app.data.indexForSearch

import androidx.compose.runtime.collectAsState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.outlined.RestaurantMenu
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import android.widget.Toast
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.fitness.app.data.ExerciseRepository
import com.fitness.app.data.MealTarget
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.material3.SnackbarResult
import java.util.UUID
import com.fitness.app.data.local.MealTemplateWithItems
import com.fitness.app.data.model.Food
import com.fitness.app.data.model.Recipe
import com.fitness.app.ui.common.EmptyState
import com.fitness.app.ui.common.SectionHeader
import com.fitness.app.ui.theme.CardShape
import kotlinx.coroutines.launch

/**
 * 添加食物页：默认落地「最近/最常吃 + 常用餐」，搜索退居其次——
 * 大多数记录是重复记录，不该每次都从搜索框开始。
 * 加入一条后留在本页继续添加（配合调用方保留列表状态，现场不丢）。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddFoodScreen(
    repo: ExerciseRepository,
    dateKey: String,
    meal: String,
    onBack: () -> Unit
) {
    val catalogStatus = repo.catalogs.collectAsState().value[ExerciseRepository.Catalog.Foods]
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }

    var query by rememberSaveable { mutableStateOf("") }
    val page = catalogSearch(query, catalogStatus) {
        repo.searchFoods(query, limit = 50)
    }
    val results = page.rows

    // 最近/最常吃：(食物, 上次克数)
    var recentFoods by remember { mutableStateOf<List<Pair<Food, Double>>>(emptyList()) }
    var frequentFoods by remember { mutableStateOf<List<Pair<Food, Double>>>(emptyList()) }
    var reloadTick by remember { mutableStateOf(0) }
    LaunchedEffect(reloadTick, catalogStatus) {
        val entries = repo.recentFoodEntries()
            .filter { it.foodId != ExerciseRepository.QUICK_ADD_FOOD_ID }
        recentFoods = entries
            .mapNotNull { e -> repo.foodById(e.foodId)?.let { it to e.amountGram } }
            .distinctBy { it.first.id }
            .take(15)
        frequentFoods = entries.groupBy { it.foodId }
            .entries.sortedByDescending { it.value.size }
            .mapNotNull { (foodId, list) ->
                repo.foodById(foodId)?.let { it to (list.first().amountGram) }
            }
            .take(15)
    }

    val templates by repo.observeMealTemplates()
        .collectAsStateWithLifecycle(initialValue = emptyList())

    val recipeIndex by remember(repo) { repo.observeRecipeSearch() }
        .collectAsStateWithLifecycle(initialValue = emptyList())
    val templateIndex = remember(templates) { templates.indexForSearch { listOf(it.template.name) } }
    val recipePage = catalogSearch(query, recipeIndex) {
        recipeIndex.findPage(query, if (query.isBlank()) Int.MAX_VALUE else 50)
    }
    val templatePage = catalogSearch(query, templateIndex) {
        templateIndex.findPage(query, if (query.isBlank()) Int.MAX_VALUE else 50)
    }

    val target = remember(dateKey, meal) { MealTarget(dateKey, meal) }
    var selectedFood by remember { mutableStateOf<Food?>(null) }
    var dialogFood by remember { mutableStateOf<Pair<Food, Double>?>(null) }
    LaunchedEffect(selectedFood) {
        selectedFood?.let { food ->
            val grams = try {
                repo.lastFoodAmount(food.id) ?: 100.0
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                android.util.Log.e("AddFood", "Could not read last amount", error)
                selectedFood = null
                snackbar.showSnackbar("读取上次用量失败，请重试")
                return@LaunchedEffect
            }
            dialogFood = food to grams
            selectedFood = null
        }
    }
    var pending by remember { mutableStateOf<MealAddition?>(null) }
    var submitting by remember { mutableStateOf(false) }
    val q = query.trim()
    val shownTemplates = templatePage.rows
    val shownRecipes = recipePage.rows
    val searching = page.pending || recipePage.pending || templatePage.pending

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("添加食物", fontWeight = FontWeight.SemiBold)
                        Text(
                            text = mealLabel(dateKey, meal),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                navigationIcon = {
                    com.fitness.app.ui.common.BackButton(onBack)
                }
            )
        },
        snackbarHost = { SnackbarHost(snackbar) }
    ) { inner ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(inner),
            contentPadding = PaddingValues(bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            item {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    placeholder = { Text("搜索食物、食谱、常用餐") },
                    leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                    singleLine = true,
                    shape = MaterialTheme.shapes.medium
                )
            }

            if (q.isBlank()) {
                if (recentFoods.isNotEmpty()) {
                    item { SectionHeader(title = "最近吃过") }
                    items(recentFoods, key = { "r_" + it.first.id }) { (food, grams) ->
                        RecentFoodRow(
                            food = food,
                            lastGrams = grams,
                            onClick = { selectedFood = food },
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
                        )
                    }
                }

                if (frequentFoods.isNotEmpty()) {
                    item { SectionHeader(title = "最常吃 · 近 300 条记录") }
                    items(frequentFoods, key = { "f_" + it.first.id }) { (food, grams) ->
                        RecentFoodRow(
                            food = food,
                            lastGrams = grams,
                            onClick = { selectedFood = food },
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
                        )
                    }
                }

            }
            if (shownTemplates.isNotEmpty()) {
                item { SectionHeader(title = if (q.isBlank()) "常用餐" else templatePage.label("常用餐")) }
                items(shownTemplates, key = { "template_${it.template.id}" }) { template ->
                    MealTemplateRow(
                        template = template,
                        onApply = {
                            pending = MealAddition(template.template.name, "按常用餐保存的克数追加", UUID.randomUUID().toString()) {
                                repo.applyMealTemplate(template, target, it)
                            }
                        },
                        onDelete = {
                            scope.launch {
                                repo.deleteMealTemplate(template.template.id)
                                if (snackbar.showSnackbar("已删除常用餐", "撤销") == SnackbarResult.ActionPerformed) {
                                    repo.restoreMealTemplate(template)
                                }
                            }
                        },
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
                    )
                }
            }
            if (shownRecipes.isNotEmpty()) {
                item { SectionHeader(title = if (q.isBlank()) "食谱" else recipePage.label("食谱")) }
                items(shownRecipes, key = { "recipe_" + it.id }) { recipe ->
                    RecipePickRow(repo, recipe, onApply = {
                        pending = MealAddition(recipe.title, "按食谱的 1 份追加", UUID.randomUUID().toString()) {
                            repo.addRecipeToDate(recipe, 1.0, target, it)
                        }
                    }, modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
                }
            }
            if (q.isNotBlank() && results.isNotEmpty()) {
                item { SectionHeader(title = page.label("食物")) }
                items(results, key = { "food_${it.id}" }) { food ->
                    FoodCard(food, onClick = { selectedFood = food },
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
                }
            } else if (q.isNotBlank() && searching) {
                item { Text("正在搜索…", Modifier.padding(16.dp)) }
            } else if (q.isNotBlank() && shownTemplates.isEmpty() && shownRecipes.isEmpty()) {
                item {
                    EmptyState(title = "未找到食物、食谱或常用餐", subtitle = "试试其他关键词")
                    ClearSearchAction(onClick = { query = "" })
                }
            }

        }
    }

    pending?.let { addition ->
        AlertDialog(
            onDismissRequest = { if (!submitting) pending = null },
            title = { Text("追加 ${addition.name}？") },
            text = { Text("$dateKey $meal · ${addition.description}。这餐的已有记录会保留。") },
            dismissButton = { TextButton(onClick = { pending = null }, enabled = !submitting) { Text("取消") } },
            confirmButton = {
                TextButton(enabled = !submitting, onClick = {
                    if (!submitting) {
                        submitting = true
                        scope.launch {
                            try {
                                val count = addition.write(addition.id)
                                pending = null
                                reloadTick++
                                if (snackbar.showSnackbar("已追加 $count 条记录", "撤销") == SnackbarResult.ActionPerformed) {
                                    repo.undoMealBatch(addition.id)
                                    reloadTick++
                                }
                            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                                throw cancelled
                            } catch (error: IllegalArgumentException) {
                                snackbar.showSnackbar(error.message ?: "请检查食材和份量")
                            } catch (error: Exception) {
                                android.util.Log.e("AddFood", "Meal write failed", error)
                                snackbar.showSnackbar("追加失败，请重试")
                            } finally {
                                submitting = false
                            }
                        }
                    }
                }) { Text("确认追加") }
            }
        )
    }

    dialogFood?.let { (food, grams) ->
        AddFoodDialog(
            food = food,
            initialGrams = grams,
            onDismiss = { if (!submitting) dialogFood = null },
            onConfirm = { g ->
                if (!submitting) {
                    submitting = true
                    scope.launch {
                        try {
                            diaryWrite(snackbar) {
                                repo.addFoodLog(food, g, MealTarget(dateKey, meal))
                                dialogFood = null
                                reloadTick++
                            }
                        } finally { submitting = false }
                    }
                }
            }
        )
    }
}

@Composable
private fun RecentFoodRow(
    food: Food,
    lastGrams: Double,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        shape = CardShape,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        border = androidx.compose.foundation.BorderStroke(
            1.dp,
            MaterialTheme.colorScheme.outlineVariant
        )
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = food.name,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "上次 ${lastGrams.grams()} · ${food.energy.kcal()} / 100 g",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(Modifier.width(8.dp))
            Icon(
                imageVector = Icons.Filled.Add,
                contentDescription = "添加",
                tint = MaterialTheme.colorScheme.primary
            )
        }
    }
}

@Composable
private fun MealTemplateRow(
    template: MealTemplateWithItems,
    onApply: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier
) {
    val totalKcal = template.items.sumOf { it.energy }
    Card(
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onApply),
        shape = CardShape,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.primaryContainer
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = template.template.name,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${template.items.size} 样 · 共 ${totalKcal.kcal()}，点按整餐加入",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f)
                )
            }
            IconButton(onClick = onDelete) {
                Icon(
                    imageVector = Icons.Filled.Delete,
                    contentDescription = "删除模板",
                    tint = MaterialTheme.colorScheme.onPrimaryContainer
                )
            }
        }
    }
}

/** 食谱整单加入行：与「常用餐」同款式，点按按 1 份把全部食材写入当前日期餐次。 */
@Composable
private fun RecipePickRow(
    repo: ExerciseRepository,
    recipe: Recipe,
    onApply: () -> Unit,
    modifier: Modifier = Modifier
) {
    val totals = repo.recipeNutrition(recipe)
    Card(
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onApply),
        shape = CardShape,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.primaryContainer
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = recipe.title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${recipe.ingredients.size} 样食材 · 约 ${totals.energy.kcal()}，点按整单加入",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f)
                )
            }
            Spacer(Modifier.width(8.dp))
            Icon(
                imageVector = Icons.Filled.Add,
                contentDescription = "整单加入",
                tint = MaterialTheme.colorScheme.onPrimaryContainer
            )
        }
    }
}

private data class MealAddition(
    val name: String,
    val description: String,
    val id: String,
    val write: suspend (String) -> Int
)
