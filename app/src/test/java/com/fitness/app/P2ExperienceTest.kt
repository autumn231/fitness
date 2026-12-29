package com.fitness.app

import com.fitness.app.data.SEARCH_DEBOUNCE_MS
import com.fitness.app.data.Trends
import com.fitness.app.data.findPage
import com.fitness.app.data.indexForSearch
import com.fitness.app.data.local.DailyIntake
import com.fitness.app.ui.feature.autoPlayExercise
import com.fitness.app.ui.feature.grams
import com.fitness.app.ui.feature.inputText
import com.fitness.app.ui.feature.kcal
import com.fitness.app.ui.feature.kg
import com.fitness.app.ui.feature.runCatalogSearch
import com.fitness.app.ui.feature.saveWeightEntry
import com.fitness.app.ui.feature.weightDateLabel
import com.fitness.app.ui.viewmodel.encodeCardConfig
import com.fitness.app.ui.viewmodel.parseCardConfig
import java.time.LocalDate
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

class P2ExperienceTest {
    @Test fun searchNormalizesOnceAndCountsAllMatches() = runTest {
        var reads = 0
        val index = (1..55).toList().indexForSearch { row ->
            reads++
            listOf("  Incline\tPress ", if (row < 53) "DUMBBELL　胸部" else "barbell")
        }
        assertEquals("incline press dumbbell 胸部", index.first().text)
        val result = index.findPage("DUMBBELL   incline\n胸部", 50)
        assertEquals((1..50).toList(), result.rows)
        assertEquals(52, result.total)
        assertEquals("共 52 个动作 · 显示前 50 条", result.label("动作"))
        assertEquals(3, index.findPage("barbell", 50).total)
        assertEquals(55, reads)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test fun replacingInputCancelsItsDebounce() = runTest {
        var ran = false
        val old = launch { runCatalogSearch("old") { ran = true } }
        advanceTimeBy(SEARCH_DEBOUNCE_MS - 1)
        assertFalse(ran)
        old.cancel()
        val fresh = async { runCatalogSearch("new") { "new result" } }
        assertEquals("new result", fresh.await())
        assertFalse(ran)
    }

    @Test fun sameDateShowsExistingWeightAndFailedSaveLeavesEditorOpen() = runTest {
        assertEquals("2026-12-29 已有记录 71.3 kg，保存将覆盖", weightDateLabel("2026-12-29", 71.25))
        assertEquals("2026-12-28", weightDateLabel("2026-12-28", null))
        var closed = false
        val failure = IllegalStateException("disk full")
        var error: Exception? = null
        val roomWrite = CompletableDeferred<Unit>()
        val saving = launch { saveWeightEntry({ roomWrite.await() }, { closed = true }, { error = it }) }
        testScheduler.runCurrent()
        assertFalse(closed)
        roomWrite.completeExceptionally(failure)
        saving.join()
        assertEquals(failure.message, error?.message)
        assertFalse(closed)
        saveWeightEntry({}, { closed = true }, { throw it })
        assertTrue(closed)
    }

    @Test fun reducedMotionDefaultsToStaticAndExplicitCardChoicesSurvive() {
        assertFalse(autoPlayExercise(0f))
        assertTrue(autoPlayExercise(0.5f))
        val legacy = "budget:1,training:1,weight:1,trend:1"
        assertEquals(parseCardConfig(""), parseCardConfig(legacy))
        val custom = parseCardConfig("").map { it.copy(visible = true) }.reversed()
        assertEquals(custom, parseCardConfig(encodeCardConfig(custom)))
        assertEquals(listOf("trend", "budget"), parseCardConfig("trend:1,budget:1,weight:0").filter { it.visible }.map { it.id })
    }

    @Test fun intakeUsesTwoInclusiveWindowsAndRoundsUnits() {
        val today = LocalDate.parse("2026-12-29")
        val start = Trends.windowStart(today)
        assertEquals(today.minusDays(179), start)
        val days = listOf(0L, 1L, 2L, 177L, 178L, 179L).map {
            DailyIntake(start.plusDays(it).toString(), if (it < 90) 99.5 else 150.5)
        } + listOf(DailyIntake(start.minusDays(1).toString(), 9000.0),
            DailyIntake(today.plusDays(1).toString(), 9000.0))
        val trend = Trends.dailyIntakeTrend(days, today)
        assertTrue(trend.enoughData)
        assertTrue(trend.detail.contains("151 kcal（3/90 天）"))
        assertTrue(trend.detail.contains("100 kcal（3/90 天）"))
        assertEquals("151 kcal", 150.5.kcal())
        assertEquals("1.3 g", 1.25.grams())
        assertEquals("71.3 kg", 71.25.kg())
        assertEquals("71.253", 71.253.inputText())
    }
}
