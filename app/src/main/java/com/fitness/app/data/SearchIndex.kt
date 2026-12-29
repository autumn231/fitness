package com.fitness.app.data

import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

internal const val SEARCH_DEBOUNCE_MS = 140L
private val whitespace = Regex("[\\s\\p{Z}]+")

internal fun normalizeSearch(text: String) = text.replace(whitespace, " ").trim().lowercase()

internal data class IndexedSearchRow<T>(val value: T, val text: String)

internal data class SearchPage<T>(val rows: List<T>, val total: Int, val pending: Boolean = false) {
    fun label(noun: String) = "共 $total 个$noun" +
        if (total > rows.size) " · 显示前 ${rows.size} 条" else ""
}

internal fun <T> List<T>.indexForSearch(fields: (T) -> List<String>): List<IndexedSearchRow<T>> =
    map { IndexedSearchRow(it, normalizeSearch(fields(it).joinToString(" "))) }

internal suspend fun <T> List<IndexedSearchRow<T>>.findPage(
    query: String,
    limit: Int,
    include: (T) -> Boolean = { true }
): SearchPage<T> {
    val context = currentCoroutineContext()
    val words = normalizeSearch(query).split(' ').filter(String::isNotEmpty)
    val rows = ArrayList<T>(minOf(size, limit))
    var total = 0
    for ((i, row) in withIndex()) {
        if (i % 32 == 0) context.ensureActive()
        if (include(row.value) && words.all(row.text::contains)) {
            if (total < limit) rows.add(row.value)
            total++
        }
    }
    return SearchPage(rows, total)
}
