package com.fitness.app.data

import com.fitness.app.data.local.EnergyTargetEntity
import com.fitness.app.data.local.WorkoutSessionEntity
import com.fitness.app.data.local.WorkoutSetEntity

data class MealTarget(val date: String, val meal: String) {
    init {
        require(DateKeys.parse(date) != null && meal in Meals.ALL)
    }
}

enum class FoodEntryKind { CatalogFood, EnergyOnly }

val com.fitness.app.data.local.FoodLogEntity.kind: FoodEntryKind
    get() = if (foodId == "quick_add") FoodEntryKind.EnergyOnly else FoodEntryKind.CatalogFood

data class DayDiaryUiState(
    val date: String,
    val logs: List<com.fitness.app.data.local.FoodLogEntity> = emptyList(),
    val energy: DailyEnergySummary = DailyEnergySummary(null, 0.0, 0),
    val loaded: Boolean = true
)

enum class SetMode { REPS, DURATION }
enum class SetField { WEIGHT, REPS, DURATION }

object RecordingNumber {
    fun decimal(text: String, min: Double, max: Double): Double? {
        val normalized = text.trim().replace('，', '.').replace(',', '.').replace('．', '.')
        if (!normalized.matches(Regex("""(?:[0-9]+(?:\.[0-9]+)?|\.[0-9]+)"""))) return null
        return normalized.toDoubleOrNull()?.takeIf { it in min..max }
    }

    fun integer(text: String, min: Int, max: Int): Int? =
        text.trim().takeIf { it.matches(Regex("[0-9]+")) }?.toIntOrNull()?.takeIf { it in min..max }

    fun grams(text: String) = decimal(text, 0.1, 5000.0)
    fun kcal(text: String) = decimal(text, 1.0, 10000.0)
    fun setValue(field: SetField, text: String): Double? = when (field) {
        SetField.WEIGHT -> decimal(text, 0.0, 1000.0)
        SetField.REPS -> integer(text, 1, 999)?.toDouble()
        SetField.DURATION -> integer(text, 1, 3600)?.toDouble()
    }
}

fun WorkoutSetEntity.canComplete(): Boolean = weightKg in 0.0..1000.0 &&
    if (mode == SetMode.DURATION.name) durationSec in 1..3600 else reps in 1..999

fun WorkoutSessionEntity.elapsedSeconds(now: Long): Long =
    (((pausedAt ?: now) - startedAt - pausedMillis).coerceAtLeast(0)) / 1000

data class DailyEnergySummary(val target: Int?, val intake: Double, val workoutEstimate: Int) {
    val balance: Double? get() = target?.minus(intake)
}

fun effectiveEnergyTarget(date: String, targets: List<EnergyTargetEntity>): Int? =
    targets.filter { it.effectiveDate <= date }.maxByOrNull { it.effectiveDate }?.kcal

sealed interface RecipeSaveResult {
    data class Saved(val id: Long) : RecipeSaveResult
    data object Missing : RecipeSaveResult
    data object ValidationFailed : RecipeSaveResult
    data object WriteFailed : RecipeSaveResult
}
