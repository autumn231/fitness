package com.fitness.app

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CorePagesTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    @Test fun launchAndOpenCoreTabs() {
        compose.waitUntil(timeoutMillis = 15000) { compose.onAllNodesWithText("今日").fetchSemanticsNodes().isNotEmpty() }
        compose.onNode(hasText("营养") and hasClickAction()).performClick()
        compose.onNodeWithText("食谱").assertIsDisplayed()
        compose.onNode(hasText("训练") and hasClickAction()).performClick()
        compose.onNodeWithText("管理计划").assertIsDisplayed()
        compose.onNode(hasText("搜索") and hasClickAction()).performClick()
        compose.onNodeWithText("搜索动作、肌群、器械…").assertIsDisplayed()
        compose.onNode(hasText("我的") and hasClickAction()).performClick()
        compose.onNodeWithText("个人档案").assertIsDisplayed()
    }
}
