package com.fitness.app.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color

// ── 品牌：一个锐利的焦橙作唯一强调色，其余全部中性冷灰（石墨）──
val BrandInk = Color(0xFF14161A)
val OrangeAction = Color(0xFFA8360C)   // 浅色主色：白底 ≥ 6:1
val CoralAction = Color(0xFF3E4756)    // 浅色 secondary：石墨蓝灰（按钮/指示器不再偏粉）
val TealAction = Color(0xFF006573)

// 兼容旧引用
val Orange = Color(0xFFFF6B35)
val OrangeDark = Color(0xFFE0552A)
val OrangeLight = Color(0xFFFF9B6A)    // 深色主色
val Coral = Color(0xFFB4C0D4)
val Teal = Color(0xFF4FD1E5)
val Mint = Color(0xFF34D399)

// ── 浅色：canvas 与 surface 同色（顶栏/页面无接缝），卡片用纯白 surfaceContainerLowest ──
val LightBackground = Color(0xFFF4F5F7)
val LightSurface = Color(0xFFF4F5F7)
val LightSurfaceLowest = Color(0xFFFFFFFF)
val LightSurfaceVariant = Color(0xFFE9ECF1)
val LightSurfaceContainer = Color(0xFFFFFFFF)
val LightSurfaceContainerHigh = Color(0xFFE4E7ED)
val LightOnSurface = Color(0xFF14161A)
val LightOnSurfaceVariant = Color(0xFF4B5262)
val LightOutline = Color(0xFFE3E6EB)       // 发丝线（outlineVariant）
val LightOutlineStrong = Color(0xFF727A8A) // 控件描边（outline），对 surfaceContainerHigh ≥ 3:1

// ── 深色：近黑冷底 + 三档抬升 ──
val DarkBackground = Color(0xFF0B0C10)
val DarkSurface = Color(0xFF0B0C10)
val DarkSurfaceLowest = Color(0xFF16181F)
val DarkSurfaceVariant = Color(0xFF242833)
val DarkSurfaceContainer = Color(0xFF16181F)
val DarkSurfaceContainerHigh = Color(0xFF262A35)
val DarkOnSurface = Color(0xFFEEF0F5)
val DarkOnSurfaceVariant = Color(0xFFB6BDCC)
val DarkOutline = Color(0xFF2C303B)
val DarkOutlineStrong = Color(0xFF8E96A8)

/** 业务语义色：热量 / 蛋白 / 碳水 / 脂肪 / 训练完成。图形用途（进度条、圆点），对各自 surface ≥ 3:1。 */
@Immutable
data class SemanticColors(
    val kcal: Color,
    val protein: Color,
    val carbs: Color,
    val fat: Color,
    val success: Color,
    val track: Color
)

val LightSemanticColors = SemanticColors(
    kcal = Color(0xFFA8360C),
    protein = Color(0xFF0B7A8C),
    carbs = Color(0xFFB7791F),
    fat = Color(0xFF7B54C9),
    success = Color(0xFF1F7A4D),
    track = Color(0xFFE4E7ED)
)

val DarkSemanticColors = SemanticColors(
    kcal = Color(0xFFFF9B6A),
    protein = Color(0xFF4FD1E5),
    carbs = Color(0xFFF2B84B),
    fat = Color(0xFFB79CFF),
    success = Color(0xFF5FD39A),
    track = Color(0xFF2C303B)
)
