package com.fitness.app.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.ui.unit.dp

// 圆角阶梯（4 的倍数）：4 / 8 / 12 / 16 / 24
//   控件(输入框) 12 · 卡片 16 · 大面板/Sheet 24 · 胶囊 50%
val Shapes = Shapes(
    extraSmall = RoundedCornerShape(4.dp),
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(12.dp),
    large = RoundedCornerShape(16.dp),
    extraLarge = RoundedCornerShape(24.dp)
)

// 通用圆角预设
val CardShape = RoundedCornerShape(16.dp)
val ChipShape = RoundedCornerShape(50)
val PillShape = RoundedCornerShape(50)
val ImageShape = RoundedCornerShape(12.dp)

// 间距（4/8dp 基准）
object Spacing {
    val page = 16.dp
    val card = 16.dp
    val row = 12.dp
    val gap = 8.dp
    val touch = 48.dp
}
