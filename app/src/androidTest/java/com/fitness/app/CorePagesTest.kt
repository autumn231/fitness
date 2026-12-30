package com.fitness.app

import android.graphics.Bitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import android.view.KeyEvent
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.fitness.app.data.ExerciseRepository
import com.fitness.app.data.prefs.ThemeMode
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import androidx.compose.ui.unit.dp
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class CorePagesTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    private fun awaitNode(matcher: SemanticsMatcher): SemanticsNodeInteraction {
        compose.waitUntil(timeoutMillis = 30000) {
            compose.onAllNodes(matcher).fetchSemanticsNodes().size == 1
        }
        return compose.onNode(matcher)
    }

    private fun tab(name: String) {
        awaitNode(hasTestTag("tab_$name")).performClick()
        compose.waitForIdle()
    }

    private fun assertQuickRecordAboveDiary() {
        val quick = awaitNode(hasTestTag("home_quick_record")).assertIsDisplayed()
        val action = quick.getUnclippedBoundsInRoot()
        val diary = awaitNode(hasTestTag("home_diary")).getUnclippedBoundsInRoot()
        assertTrue(action.bottom - action.top >= 48.dp)
        assertTrue(action.bottom <= diary.top)
        for (description in listOf("添加早餐", "早餐更多操作")) {
            val mealAction = awaitNode(hasContentDescription(description)).assertIsDisplayed()
                .getUnclippedBoundsInRoot()
            assertTrue(mealAction.bottom - mealAction.top >= 48.dp)
            assertTrue(action.bottom <= mealAction.top)
        }
    }

    @Test fun quickRecordAndMealActionsStaySeparateWhileScrolling() {
        assertQuickRecordAboveDiary()
        awaitNode(hasTestTag("home_quick_record")).performClick()
        awaitNode(hasTestTag("home_quick_sheet")).assertIsDisplayed()
        listOf("记饮食", "记体重", "开始训练").forEach { awaitNode(hasText(it)).assertExists() }
        InstrumentationRegistry.getInstrumentation().sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
        compose.waitUntil(timeoutMillis = 10_000) {
            compose.onAllNodes(hasTestTag("home_quick_sheet")).fetchSemanticsNodes().isEmpty()
        }
        awaitNode(hasTestTag("home_diary"))
            .performScrollToNode(hasContentDescription("加餐更多操作"))
        val action = awaitNode(hasTestTag("home_quick_record")).getUnclippedBoundsInRoot()
        val add = awaitNode(hasContentDescription("添加加餐")).assertIsDisplayed().getUnclippedBoundsInRoot()
        val menu = awaitNode(hasContentDescription("加餐更多操作")).assertIsDisplayed().getUnclippedBoundsInRoot()
        assertTrue(action.bottom <= minOf(add.top, menu.top))
        assertTrue(add.right <= menu.left)
    }

    @Test fun launchAndOpenCoreTabs() {
        awaitNode(hasTestTag("tab_今日")).assertIsDisplayed()
        tab("营养")
        awaitNode(hasText("食谱")).assertIsDisplayed()
        tab("训练")
        awaitNode(hasText("管理计划")).assertIsDisplayed()
        tab("动作库")
        awaitNode(hasText("搜索动作、肌群、器械…")).assertIsDisplayed()
        tab("我的")
        awaitNode(hasText("个人档案")).assertIsDisplayed()
    }

    @Test fun captureUiRefactorScreenshots() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val repo = (context.applicationContext as FitnessApp).repository
        val directory = requireNotNull(context.getExternalFilesDir("ui_renders"))
        val original = runBlocking { repo.settings.themeMode.first() }
        var createdSession: Long? = null

        fun render(name: String, ready: SemanticsMatcher) {
            awaitNode(ready).assertIsDisplayed()
            compose.waitForIdle()
            val bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
            val file = File(directory, name)
            file.outputStream().use { check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) }
            check(file.length() > 0)
        }

        try {
            runBlocking { repo.settings.setThemeMode(ThemeMode.LIGHT) }
            awaitNode(hasTestTag("theme_light"))
            compose.waitUntil(30000) {
                repo.catalogs.value.values.all { it == ExerciseRepository.CatalogStatus.Ready }
            }
            assertQuickRecordAboveDiary()
            render("01_home_light.png", hasText("设置目标"))
            tab("营养")
            render("02_nutrition_light.png", hasText("食谱"))
            tab("训练")
            render("03_training_light.png", hasText("开始自由训练"))
            check(runBlocking { repo.observeActiveSession().first() } == null)
            compose.onNodeWithText("开始自由训练").performClick()
            awaitNode(hasText("添加动作")).performClick()
            createdSession = runBlocking { requireNotNull(repo.observeActiveSession().first()).id }
            val exercise = hasTestTag("exercise_" + repo.all().first().id)
            awaitNode(exercise).performClick()
            render("04_training_active_light.png", hasText("上次"))
            tab("动作库")
            render("05_library_light.png", exercise)
            compose.onNode(exercise).performClick()
            render("06_exercise_detail_light.png", hasTestTag("exercise_media_ready"))
            compose.onNodeWithContentDescription("返回").performClick()
            tab("我的")
            render("07_profile_light.png", hasText("个人档案"))
            tab("今日")
            runBlocking { repo.settings.setThemeMode(ThemeMode.DARK) }
            awaitNode(hasTestTag("theme_dark"))
            assertQuickRecordAboveDiary()
            render("08_home_dark.png", hasText("设置目标"))
            tab("营养")
            render("09_nutrition_dark.png", hasText("食谱"))
            tab("训练")
            render("10_training_dark.png", hasText("完成训练"))
        } finally {
            runBlocking {
                repo.settings.setThemeMode(original)
                createdSession?.let { repo.discardActiveSession(it) }
            }
        }
    }
}
