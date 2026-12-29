package com.fitness.app.ui.feature

import java.math.BigDecimal
import java.math.RoundingMode

/** 仅用于展示，编辑框保留原始精度。 */
fun Number.display(digits: Int = 0): String =
    BigDecimal(toString()).setScale(digits, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString()

fun Number.kcal() = "${display()} kcal"
fun Number.grams() = "${display(1)} g"
fun Number.kg() = "${display(1)} kg"
fun Double.inputText() = BigDecimal.valueOf(this).stripTrailingZeros().toPlainString()
fun formatKg(v: Double) = v.display(1)
fun mealLabel(date: String, meal: String) = "添加到 $date · $meal"

/** 格式化秒为 hh:mm:ss（始终显示小时，支持长时间训练）。 */
fun formatClock(seconds: Long): String {
    val s = seconds.coerceAtLeast(0L)
    val h = s / 3600
    val m = (s % 3600) / 60
    val sec = s % 60
    return "%02d:%02d:%02d".format(java.util.Locale.ROOT, h, m, sec)
}
