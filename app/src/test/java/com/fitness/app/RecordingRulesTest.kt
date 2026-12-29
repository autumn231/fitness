package com.fitness.app

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import com.fitness.app.data.*
import com.fitness.app.data.local.*
import com.fitness.app.data.model.Exercise
import com.fitness.app.i18n.displayName
import com.fitness.app.i18n.searchExercises
import com.fitness.app.ui.theme.*
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class RecordingRulesTest {
    @Test fun balanceExcludesEstimatedWorkout() {
        val summary = DailyEnergySummary(2200, 1800.5, 420)
        assertEquals(399.5, summary.balance!!, 0.0)
        assertNull(summary.copy(target = null).balance)
    }

    @Test fun historicalTargetsUseLatestEffectiveDateIncludingClearedTarget() {
        val snapshots = listOf(EnergyTargetEntity("2026-12-10", 2000),
            EnergyTargetEntity("2026-12-20", null), EnergyTargetEntity("2026-12-02", 2500))
        assertNull(effectiveEnergyTarget("2026-12-01", snapshots))
        assertEquals(2500, effectiveEnergyTarget("2026-12-09", snapshots))
        assertEquals(2000, effectiveEnergyTarget("2026-12-10", snapshots))
        assertNull(effectiveEnergyTarget("2026-12-21", snapshots))
    }

    @Test fun decimalInputChecksBlankPastedTextAndBusinessLimits() {
        assertEquals(15.5, RecordingNumber.grams(" 15，5 ")!!, 0.0)
        assertEquals(0.0, RecordingNumber.setValue(SetField.WEIGHT, "0")!!, 0.0)
        listOf("", "-100", "12kg", "1.2.3", "NaN", "1e3", "0", "5000.1").forEach {
            assertNull(it, RecordingNumber.grams(it))
        }
        assertNull(RecordingNumber.kcal("10001"))
        assertEquals(30, RecordingNumber.integer("30", 1, 30))
        assertNull(RecordingNumber.integer("31", 1, 30))
    }

    @Test fun groupValidationUsesModeAndAllowsBodyWeight() {
        val reps = WorkoutSetEntity(sessionId = 1, exerciseId = "row", exerciseName = "划船", setIndex = 0, reps = 8)
        assertTrue(reps.canComplete())
        assertFalse(reps.copy(reps = 0).canComplete())
        assertFalse(reps.copy(weightKg = 1001.0).canComplete())
        assertFalse(reps.copy(mode = SetMode.DURATION.name).canComplete())
        assertTrue(reps.copy(mode = SetMode.DURATION.name, durationSec = 45, reps = 0).canComplete())
    }

    @Test fun pausedClockUsesPersistedPause() {
        val session = WorkoutSessionEntity(dateKey = "2026-12-29", startedAt = 1000, pausedAt = 11000, pausedMillis = 2000)
        assertEquals(8L, session.elapsedSeconds(90000))
        assertEquals(12L, session.copy(pausedAt = null, pausedMillis = 72000).elapsedSeconds(85000))
    }

    @Test fun mealTargetAndEntryKindKeepTheirMeaning() {
        val target = MealTarget("2026-12-10", "午餐")
        val row = FoodLogEntity(dateKey = target.date, meal = target.meal, foodId = "quick_add",
            foodName = "套餐", amountGram = 0.0, energy = 750.0, protein = 0.0, carbs = 0.0, fat = 0.0, batchId = "copy")
        assertEquals(target, MealTarget(row.dateKey, row.meal))
        assertEquals(FoodEntryKind.EnergyOnly, row.kind)
        assertEquals(FoodEntryKind.CatalogFood, row.copy(foodId = "item").kind)
        assertThrows(IllegalArgumentException::class.java) { MealTarget("invalid", "午餐") }
    }

    @Test fun comparableTrainingWindowsExcludeFutureAndDoNotOverlap() {
        val end = LocalDate.of(2026, 12, 29)
        fun session(offset: Long) = WorkoutSessionEntity(dateKey = end.minusDays(offset).toString(), startedAt = 1, endedAt = 2)
        val recent = listOf(session(0), session(89), session(-1), session(180))
        assertFalse(Trends.trainingTrend(recent, end).enoughData)
        val result = Trends.trainingTrend(recent + listOf(session(90), session(179)), end)
        assertTrue(result.enoughData)
        assertEquals("训练节奏平稳", result.headline)
    }

    @Test fun intakeUsesRecordedDaysAndWeightXUsesDates() {
        val end = LocalDate.of(2026, 12, 29)
        fun row(days: Long) = FoodLogEntity(dateKey = end.minusDays(days).toString(), foodId = "a", foodName = "a",
            amountGram = 100.0, energy = 1200.0, protein = 0.0, carbs = 0.0, fat = 0.0)
        val trend = Trends.intakeTrend(listOf(0L, 1, 89, 90, 91, 179, -1).map(::row), end)
        assertTrue(trend.enoughData)
        assertTrue(trend.detail.contains("1200 kcal（3/90 天）"))
        assertEquals(0.1f, dateFraction(end.minusDays(9), end.minusDays(10), end), 0.0001f)
    }

    @Test fun variantNamesAndSharedSearchKeepStableIdentity() {
        val a = Exercise("1", "dumbbell incline press", body_part = "chest", target = "pectorals", equipment = "dumbbell")
        val b = a.copy(id = "2", name = "dumbbell decline press")
        assertNotEquals(a.displayName(), b.displayName())
        assertEquals(listOf(a), searchExercises(listOf(a, b), "上斜 哑铃"))
        assertEquals(listOf(b), searchExercises(listOf(a, b), "chest dumbbell", ids = setOf("2")))
    }

    @Test fun primaryActionsAndGradientForegroundMeetWcagAa() {
        val pairs = listOf(
            Color.White to OrangeAction, Color.White to CoralAction, Color.White to TealAction,
            OrangeAction to LightSurface, CoralAction to LightSurface, TealAction to LightSurface,
            BrandInk to Orange, BrandInk to OrangeDark, BrandInk to OrangeLight,
            BrandInk to Coral, BrandInk to Teal, BrandInk to Mint,
            DarkOnSurfaceVariant to DarkSurface
        )
        pairs.forEach { (foreground, background) ->
            val a = foreground.luminance()
            val b = background.luminance()
            val ratio = (maxOf(a, b) + 0.05f) / (minOf(a, b) + 0.05f)
            assertTrue("$foreground on $background = $ratio", ratio >= 4.5f)
        }
    }
}
