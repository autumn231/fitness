package com.fitness.app.ui.feature

import com.fitness.app.data.findPage

import androidx.compose.runtime.collectAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.RestaurantMenu
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.fitness.app.data.ExerciseRepository
import com.fitness.app.data.Meals
import com.fitness.app.data.MealTarget
import com.fitness.app.data.DateKeys
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarResult
import java.util.UUID
import com.fitness.app.data.model.Recipe
import com.fitness.app.ui.common.EmptyState
import com.fitness.app.ui.nav.Destinations
import com.fitness.app.ui.theme.CardShape
import kotlinx.coroutines.launch

private val CATEGORY_FILTERS = listOf("全部", "增肌", "减脂", "家常")

/** 食谱列表：内置 + 用户自建，按分类筛选，营养数字由食物库实时汇总。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RecipeListScreen(
    repo: ExerciseRepository,
    target: MealTarget?,
    onNavigate: (String) -> Unit,
    onBack: () -> Unit
) {
    val recipeStatus = repo.catalogs.collectAsState().value[ExerciseRepository.Catalog.Recipes]
    var filter by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf("全部") }
    var query by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf("") }
    val flow = remember(repo) { repo.observeRecipeSearch() }
    val all by flow.collectAsStateWithLifecycle(initialValue = null)
    val page = catalogSearch(query, filter, all) {
        all.orEmpty().findPage(query, if (query.isBlank()) Int.MAX_VALUE else 50) {
            filter == "全部" || it.category == filter
        }
    }
    val shown = page.rows

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Column { Text("食谱"); target?.let { Text(mealLabel(it.date, it.meal), style = MaterialTheme.typography.labelMedium) } } },
                navigationIcon = {
                    com.fitness.app.ui.common.BackButton(onBack)
                }
            )
        }
    ) { inner ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(inner),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                OutlinedTextField(query, { query = it }, label = { Text("搜索食谱") },
                    singleLine = true, modifier = Modifier.fillMaxWidth())
            }
            item {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(CATEGORY_FILTERS, key = { it }) { cat ->
                        FilterChip(
                            selected = filter == cat,
                            onClick = { filter = cat },
                            label = { Text(cat) }
                        )
                    }
                }
            }
            item {
                OutlinedButton(
                    onClick = { onNavigate(Destinations.RecipeEditor.create("new")) },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Outlined.Add, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text("新建食谱")
                }
            }
            if (all == null || recipeStatus == ExerciseRepository.CatalogStatus.Loading) {
                item { Text("正在读取食谱…") }
            } else if (recipeStatus == ExerciseRepository.CatalogStatus.Failed) {
                item { Text("内置食谱读取失败，可在页面上方重试") }
            } else if (page.pending) {
                item { Text("正在搜索…") }
            } else if (shown.isEmpty()) {
                item {
                    EmptyState(
                        icon = Icons.Outlined.RestaurantMenu,
                        title = if (query.isBlank()) "这个分类下还没有食谱" else "没有匹配的食谱",
                        subtitle = "点上方「新建食谱」，把你常做的菜存下来",
                        modifier = Modifier.padding(top = 24.dp)
                    )
                }
            }
            if (!page.pending && shown.isEmpty() && (query.isNotBlank() || filter != "全部")) {
                item { ClearSearchAction(onClick = { query = ""; filter = "全部" }, label = "清除筛选") }
            }
            if (page.total > 0) item { Text(page.label("食谱"), style = MaterialTheme.typography.bodySmall) }
            items(shown, key = { it.id }) { recipe ->
                RecipeCard(repo, recipe) { onNavigate(Destinations.RecipeDetail.create(recipe.id, target)) }
            }
        }
    }
}

@Composable
private fun RecipeCard(repo: ExerciseRepository, recipe: Recipe, onClick: () -> Unit) {
    val totals = repo.recipeNutrition(recipe)
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        shape = CardShape,
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(modifier = Modifier.padding(18.dp)) {
            Text(
                text = recipe.title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = "${recipe.category} · 约 ${recipe.minutes} 分钟" +
                    (if (recipe.tags.isNotEmpty()) " · " + recipe.tags.joinToString(" / ") else "") +
                    (if (recipe.editable) " · 自建" else ""),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.Medium
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = "约 ${totals.energy.kcal()} · 蛋白质 ${fmt(totals.protein)} g · ${recipe.ingredients.size} 样食材",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

/** 食谱详情：食材（可按份数缩放）、营养汇总、做法，一键整单加入今日饮食。自建食谱可编辑/删除。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RecipeDetailScreen(
    repo: ExerciseRepository,
    recipeId: String,
    target: MealTarget?,
    onNavigate: (String) -> Unit,
    onBack: () -> Unit
) {
    val catalogStates by repo.catalogs.collectAsState()
    val foodStatus = catalogStates[ExerciseRepository.Catalog.Foods]
    val recipeStatus = catalogStates[ExerciseRepository.Catalog.Recipes]
    val isBuiltIn = !recipeId.startsWith("user_")
    val flow = remember(repo) { repo.observeAllRecipes() }
    val allRecipes by flow.collectAsStateWithLifecycle(initialValue = null)
    val recipe = allRecipes?.firstOrNull { it.id == recipeId }
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    var servings by remember { mutableIntStateOf(1) }
    var meal by remember(target) { mutableStateOf(target?.meal ?: Meals.inferNow()) }
    val date = target?.date ?: DateKeys.today()
    var adding by remember { mutableStateOf(false) }
    var showDeleteDialog by remember { mutableStateOf(false) }

    if (showDeleteDialog && recipe != null) {
        AlertDialog(
            onDismissRequest = { showDeleteDialog = false },
            title = { Text("删除食谱") },
            text = { Text("确定删除「${recipe.title}」吗？删除后不可恢复。") },
            confirmButton = {
                TextButton(onClick = {
                    showDeleteDialog = false
                    scope.launch {
                        repo.deleteUserRecipe(recipe)
                        onBack()
                    }
                }) { Text("删除", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteDialog = false }) { Text("取消") }
            }
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(recipe?.title ?: "食谱", fontWeight = FontWeight.SemiBold) },
                navigationIcon = {
                    com.fitness.app.ui.common.BackButton(onBack)
                },
                actions = {
                    if (recipe?.editable == true) {
                        IconButton(onClick = {
                            onNavigate(Destinations.RecipeEditor.create(recipe.id))
                        }) {
                            Icon(Icons.Outlined.Edit, contentDescription = "编辑食谱")
                        }
                    }
                }
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
        bottomBar = {
            if (recipe != null) {
                Surface(shadowElevation = 8.dp) {
                    Button(
                        onClick = {
                            if (!adding) {
                                adding = true
                                scope.launch {
                                    val operation = UUID.randomUUID().toString()
                                    try {
                                        val count = repo.addRecipeToDate(recipe, servings.toDouble(), MealTarget(date, meal), operation)
                                        if (snackbar.showSnackbar("已追加 $count 样食材", "撤销") == SnackbarResult.ActionPerformed) {
                                            repo.undoMealBatch(operation)
                                        }
                                    } catch (cancelled: kotlinx.coroutines.CancellationException) {
                                        throw cancelled
                                    } catch (error: IllegalArgumentException) {
                                        snackbar.showSnackbar(error.message ?: "请检查食材和份量")
                                    } catch (error: Exception) {
                                        android.util.Log.e("RecipeDetail", "Meal write failed", error)
                                        snackbar.showSnackbar("加入失败，请重试")
                                    } finally {
                                        adding = false
                                    }
                                }
                            }
                        },
                        enabled = !adding && foodStatus == ExerciseRepository.CatalogStatus.Ready,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp)
                    ) {
                        Text(if (adding) "正在加入…" else "${mealLabel(date, meal)} · $servings 份")
                    }
                }
            }
        }
    ) { inner ->
        if (recipe == null) {
            EmptyState(
                icon = Icons.Outlined.RestaurantMenu,
                title = when {
                    allRecipes == null || isBuiltIn && recipeStatus == ExerciseRepository.CatalogStatus.Loading -> "正在读取食谱…"
                    isBuiltIn && recipeStatus == ExerciseRepository.CatalogStatus.Failed -> "内置食谱读取失败"
                    else -> "食谱不存在"
                },
                subtitle = if (isBuiltIn && recipeStatus == ExerciseRepository.CatalogStatus.Failed) "可在页面上方重试" else "",
                modifier = Modifier.padding(inner)
            )
        } else {
            val totals = repo.recipeNutrition(recipe, servings.toDouble())
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(inner),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item {
                    Text(
                        text = "${recipe.category} · 约 ${recipe.minutes} 分钟" +
                            if (recipe.tags.isNotEmpty()) " · " + recipe.tags.joinToString(" / ") else "",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Medium
                    )
                }

                // 份数与餐次
                item {
                    Surface(
                        shape = CardShape,
                        color = MaterialTheme.colorScheme.surfaceContainerLowest,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text("份数", fontWeight = FontWeight.SemiBold)
                                Spacer(Modifier.weight(1f))
                                IconButton(onClick = { if (servings > 1) servings-- }) {
                                    Text("－", style = MaterialTheme.typography.titleLarge)
                                }
                                Text(
                                    "$servings 份",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold
                                )
                                IconButton(onClick = { if (servings < 4) servings++ }) {
                                    Text("＋", style = MaterialTheme.typography.titleLarge)
                                }
                            }
                            Spacer(Modifier.height(6.dp))
                            Text("加入到", fontWeight = FontWeight.SemiBold)
                            Spacer(Modifier.height(6.dp))
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                items(Meals.ALL, key = { it }) { m ->
                                    FilterChip(
                                        selected = meal == m,
                                        onClick = { meal = m },
                                        label = { Text(m) }
                                    )
                                }
                            }
                        }
                    }
                }

                // 营养汇总
                item {
                    Surface(
                        shape = CardShape,
                        color = MaterialTheme.colorScheme.primaryContainer,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            NutritionCell("热量", "${totals.energy.kcal()}")
                            NutritionCell("蛋白质", "${fmt(totals.protein)} g")
                            NutritionCell("碳水", "${fmt(totals.carbs)} g")
                            NutritionCell("脂肪", "${fmt(totals.fat)} g")
                        }
                    }
                }

                item {
                    Text(
                        "食材",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(top = 4.dp)
                    )
                }
                items(recipe.ingredients, key = { it.foodId }) { ing ->
                    val food = repo.foodById(ing.foodId)
                    Surface(
                        shape = CardShape,
                        color = MaterialTheme.colorScheme.surfaceContainerLowest,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(food?.name ?: ing.foodId, style = MaterialTheme.typography.bodyMedium)
                                if (ing.note.isNotBlank()) {
                                    Text(
                                        ing.note,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            Text(
                                "${fmt(ing.gram * servings)} g",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                item {
                    Text(
                        "做法",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(top = 4.dp)
                    )
                }
                items(recipe.steps.withIndex().toList(), key = { it.index }) { (idx, step) ->
                    Row(modifier = Modifier.fillMaxWidth()) {
                        Text(
                            "${idx + 1}.",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(step, style = MaterialTheme.typography.bodyMedium)
                    }
                }
                if (recipe.editable) {
                    item {
                        TextButton(
                            onClick = { showDeleteDialog = true },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("删除这道食谱", color = MaterialTheme.colorScheme.error)
                        }
                    }
                }
                item { Spacer(Modifier.height(8.dp)) }
            }
        }
    }
}

@Composable
private fun NutritionCell(label: String, value: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            value,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onPrimaryContainer
        )
        Text(
            label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onPrimaryContainer
        )
    }
}

private fun fmt(v: Double): String =
    v.display(1)
