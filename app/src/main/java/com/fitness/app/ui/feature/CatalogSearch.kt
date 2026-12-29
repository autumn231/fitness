package com.fitness.app.ui.feature

import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.fitness.app.data.SEARCH_DEBOUNCE_MS
import com.fitness.app.data.SearchPage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

// Used for already-materialized small lists and the display contract tests.
internal fun <T> List<T>.page(limit: Int) = SearchPage(take(limit), size)

internal suspend fun <T> runCatalogSearch(query: String, search: suspend () -> T): T {
    if (query.isNotBlank()) delay(SEARCH_DEBOUNCE_MS)
    return withContext(Dispatchers.Default) { search() }
}

/** A new input cancels both the debounce and the cooperative background scan. */
@Composable
internal fun <T> catalogSearch(query: String, vararg keys: Any?, search: suspend () -> SearchPage<T>): SearchPage<T> {
    var page by remember(query, *keys) { mutableStateOf(SearchPage<T>(emptyList(), 0, pending = true)) }
    LaunchedEffect(query, *keys) {
        page = runCatalogSearch(query, search)
    }
    return page
}

@Composable
internal fun ClearSearchAction(onClick: () -> Unit, label: String = "清空搜索") {
    TextButton(onClick = onClick) { Text(label) }
}
