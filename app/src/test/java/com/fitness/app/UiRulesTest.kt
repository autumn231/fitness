package com.fitness.app

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import com.fitness.app.data.prefs.ThemeMode
import com.fitness.app.ui.feature.*
import com.fitness.app.ui.nav.Destinations
import com.fitness.app.ui.nav.tabs
import com.fitness.app.ui.theme.*
import org.junit.Assert.*
import org.junit.Test

class UiRulesTest {
    private fun contrast(fg: Color, bg: Color, minimum: Float = 4.5f) {
        val a = fg.luminance()
        val b = bg.luminance()
        val ratio = (maxOf(a, b) + 0.05f) / (minOf(a, b) + 0.05f)
        assertTrue("$fg / $bg = $ratio", ratio >= minimum)
    }

    @Test fun semanticColorsMeetContrastInBothThemes() {
        listOf(LightColors, DarkColors).forEach { colors ->
            with(colors) {
                listOf(surface, background, surfaceVariant, surfaceContainerHigh).forEach {
                    contrast(onSurface, it)
                    contrast(onSurfaceVariant, it)
                    contrast(primary, it)
                    contrast(error, it)
                    contrast(outline, it, 3f)
                }
                contrast(onPrimary, primary)
                contrast(onPrimaryContainer, primaryContainer)
                contrast(onSecondaryContainer, secondaryContainer)
                contrast(onTertiaryContainer, tertiaryContainer)
                contrast(tertiary, surface, 3f)
            }
        }
    }

    @Test fun roundingAndUnitsAreConsistent() {
        assertEquals("101 kcal", 100.5.kcal())
        assertEquals("0.1 g", 0.05.grams())
        assertEquals("100 g", 100.01.grams())
        assertEquals("72.4", formatKg(72.35))
        assertEquals("-2", (-1.5).display())
        assertEquals("00:00:00", formatClock(-1))
        assertEquals("101:01:01", formatClock(363661))
        assertEquals("添加到 2026-12-29 · 午餐", mealLabel("2026-12-29", "午餐"))
        assertEquals("tnum", Typography.displayMedium.fontFeatureSettings)
        assertEquals("tnum", Typography.bodyLarge.fontFeatureSettings)
    }

    @Test fun resultCountsPreserveTotalAndOnlyMarkActualTruncation() {
        assertEquals("共 0 个食物", emptyList<Int>().page(50).label("食物"))
        assertEquals("共 50 个食物", (1..50).toList().page(50).label("食物"))
        val page = (1..51).toList().page(50)
        assertEquals((1..50).toList(), page.rows)
        assertEquals("共 51 个食物 · 显示前 50 条", page.label("食物"))
    }

    @Test fun forcedThemesOverrideSystem() {
        for (dark in listOf(true, false)) {
            assertEquals(dark, ThemeMode.SYSTEM.isDark(dark))
            assertFalse(ThemeMode.LIGHT.isDark(dark))
            assertTrue(ThemeMode.DARK.isDark(dark))
        }
    }

    @Test fun libraryKeepsFourthRouteAndFiveUniqueTabs() {
        assertEquals(listOf("今日", "营养", "训练", "动作库", "我的"), tabs.map { it.label })
        assertSame(Destinations.Search, tabs[3].dest)
        assertEquals(5, tabs.map { it.dest.route }.distinct().size)
    }

    @Test fun firstRunListsProfileAndWeightSeparately() {
        assertEquals(listOf("性别", "出生年", "身高", "体重"), missingFields(null, null, 2026))
        assertFalse("体重" in missingFields(null, 65.0, 2026))
    }
}
