package com.fitness.app.data

import com.fitness.app.data.local.FoodLogEntity
import com.fitness.app.data.local.WeightLogEntity
import com.fitness.app.data.local.WorkoutSessionEntity
import com.fitness.app.ui.feature.kcal
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.abs

data class TrendConclusion(
    /** 指标键：weight / training / intake。 */
    val key: String,
    /** 人话结论，如「体重下降中」。 */
    val headline: String,
    /** 数字依据，如「近90天周均 -0.3 kg · 近期均值 71.2 kg（长期 73.5 kg）」。 */
    val detail: String,
    val enoughData: Boolean
)

object Trends {

    const val WINDOW_DAYS = 90L

    private fun fmt1(v: Double): String = "%.1f".format(v)

    private fun fmtSigned1(v: Double): String = if (v > 0) "+${fmt1(v)}" else fmt1(v)

    private fun insufficient(key: String, reason: String) =
        TrendConclusion(key, "数据不足，继续记录", reason, enoughData = false)

    fun windowStart(today: LocalDate): LocalDate = today.minusDays(2 * WINDOW_DAYS - 1)

    private fun windows(today: LocalDate): Pair<ClosedRange<LocalDate>, ClosedRange<LocalDate>> {
        val start = today.minusDays(WINDOW_DAYS - 1)
        return (start..today) to (start.minusDays(WINDOW_DAYS)..start.minusDays(1))
    }

    fun weightTrend(weights: List<WeightLogEntity>, today: LocalDate = LocalDate.now()): TrendConclusion {
        val (recent, prior) = windows(today)
        val rows = weights.mapNotNull { row -> DateKeys.parse(row.dateKey)?.let { it to row.weightKg } }
        val current = rows.filter { it.first in recent }.sortedBy { it.first }
        val previous = rows.filter { it.first in prior }
        val span = if (current.size >= 2) ChronoUnit.DAYS.between(current.first().first, current.last().first) else 0
        if (span < 1 || previous.map { it.first }.distinct().size < 2)
            return insufficient("weight", "两个 90 天窗口各需至少 2 个体重记录日")
        val rate = (current.last().second - current.first().second) / (span / 7.0)
        val direction = when {
            rate <= -0.10 -> "下降中"
            rate >= 0.10 -> "上升中"
            else -> "平稳"
        }
        return TrendConclusion("weight", "体重$direction",
            "近期周均 ${fmtSigned1(rate)} kg · 近期均值 ${fmt1(current.map { it.second }.average())} kg · 前期均值 ${fmt1(previous.map { it.second }.average())} kg", true)
    }

    fun trainingTrend(sessions: List<WorkoutSessionEntity>, today: LocalDate = LocalDate.now()): TrendConclusion {
        val (recent, prior) = windows(today)
        val dates = sessions.filter { it.endedAt != null }.mapNotNull { DateKeys.parse(it.dateKey) }
        val current = dates.count { it in recent }
        val previous = dates.count { it in prior }
        if (current < 2 || previous < 2)
            return insufficient("training", "近期 $current 次 · 前期 $previous 次 · 每个 90 天窗口至少 2 次")
        val ratio = (current - previous).toDouble() / previous
        val headline = when {
            ratio >= 0.15 -> "训练更勤了"
            ratio <= -0.15 -> "训练变少了"
            else -> "训练节奏平稳"
        }
        val weeks = WINDOW_DAYS / 7.0
        return TrendConclusion("training", headline,
            "近期周均 ${fmt1(current / weeks)} 次（$current 次）· 前期周均 ${fmt1(previous / weeks)} 次（$previous 次）", true)
    }

    fun intakeTrend(logs: List<FoodLogEntity>, today: LocalDate = LocalDate.now()): TrendConclusion {
        return dailyIntakeTrend(logs.groupBy { it.dateKey }.map { (date, rows) ->
            com.fitness.app.data.local.DailyIntake(date, rows.sumOf { it.energy })
        }, today)
    }

    fun dailyIntakeTrend(rows: List<com.fitness.app.data.local.DailyIntake>, today: LocalDate): TrendConclusion {
        val (recent, prior) = windows(today)
        val daily = rows.associate { DateKeys.parse(it.dateKey) to it.kcal }
        val current = daily.filterKeys { it != null && it in recent }
        val previous = daily.filterKeys { it != null && it in prior }
        if (current.size < 3 || previous.size < 3)
            return insufficient("intake", "近期 ${current.size}/90 天有记录 · 前期 ${previous.size}/90 天有记录 · 每期至少 3 天")
        val mean = current.values.average()
        val previousMean = previous.values.average()
        if (previousMean <= 0) return insufficient("intake", "前期有记录日均值无法用于比较")
        val ratio = (mean - previousMean) / previousMean
        val headline = when {
            ratio >= 0.03 -> "摄入上升"
            ratio <= -0.03 -> "摄入下降"
            else -> "摄入平稳"
        }
        return TrendConclusion("intake", headline,
            "有记录日均值 · 近期 ${mean.kcal()}（${current.size}/90 天）· 前期 ${previousMean.kcal()}（${previous.size}/90 天）", true)
    }
}

fun dateFraction(date: LocalDate, start: LocalDate, end: LocalDate): Float {
    val days = ChronoUnit.DAYS.between(start, end)
    return if (days <= 0) 0f else (ChronoUnit.DAYS.between(start, date).toFloat() / days).coerceIn(0f, 1f)
}
