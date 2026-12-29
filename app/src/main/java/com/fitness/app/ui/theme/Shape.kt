package com.fitness.app.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.ui.unit.dp

// 现代圆角体系：大圆角 + 弧形层次
val Shapes = Shapes(
    extraSmall = RoundedCornerShape(4.dp),
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(32.dp)
)

// 通用圆角预设
val CardShape = RoundedCornerShape(16.dp)
val ChipShape = RoundedCornerShape(12.dp)
val PillShape = RoundedCornerShape(50)
val ImageShape = RoundedCornerShape(12.dp)

object Spacing {
    val page = 16.dp
    val card = 16.dp
    val row = 12.dp
    val gap = 8.dp
    val touch = 48.dp
}
