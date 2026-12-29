package com.fitness.app.ui.feature

import androidx.compose.runtime.collectAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.fitness.app.data.ExerciseRepository
import com.fitness.app.data.model.Food
import com.fitness.app.ui.common.EmptyState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FoodListScreen(
    repo: ExerciseRepository,
    category: String,
    target: com.fitness.app.data.MealTarget,
    onBack: () -> Unit,
    onOpenFood: (String) -> Unit
) {
    val catalogStatus = repo.catalogs.collectAsState().value[ExerciseRepository.Catalog.Foods]
    var query by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf("") }
    val page = catalogSearch(query, category, catalogStatus) {
        repo.searchFoods(query, if (query.isBlank()) Int.MAX_VALUE else 50, category)
    }
    val results = page.rows

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Column { Text(category, maxLines = 1); Text(mealLabel(target.date, target.meal), style = MaterialTheme.typography.labelMedium) } },
                navigationIcon = {
                    com.fitness.app.ui.common.BackButton(onBack)
                }
            )
        }
    ) { inner ->
        Column(modifier = Modifier
            .fillMaxSize()
            .padding(inner)) {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                placeholder = { Text("在该分类中搜索…") },
                leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                trailingIcon = {
                    if (query.isNotEmpty()) {
                        IconButton(onClick = { query = "" }) {
                            Icon(Icons.Filled.Clear, contentDescription = "清除")
                        }
                    }
                },
                singleLine = true,
                shape = MaterialTheme.shapes.medium
            )

            if (page.pending) {
                Text("正在搜索…", Modifier.padding(16.dp))
            } else if (results.isEmpty()) {
                if (catalogStatus == ExerciseRepository.CatalogStatus.Ready && query.isNotBlank()) {
                    ClearSearchAction(onClick = { query = "" })
                }
                when (catalogStatus) {
                    ExerciseRepository.CatalogStatus.Loading, null -> EmptyState(title = "正在读取食物库", subtitle = "")
                    ExerciseRepository.CatalogStatus.Failed -> EmptyState(title = "食物库读取失败", subtitle = "可在页面上方重试")
                    ExerciseRepository.CatalogStatus.Ready -> EmptyState(title = "未找到相关食物", subtitle = "试试其他关键词")
                }
            } else {
                Text(
                    text = page.label("食物"),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
                )
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(results, key = { it.id }) { food ->
                        FoodCard(
                            food = food,
                            onClick = { onOpenFood(food.id) }
                        )
                    }
                }
            }
        }
    }
}
