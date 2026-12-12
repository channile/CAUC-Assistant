package com.cauc.campus

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DemoModeTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    @Test fun demoCanBeEnteredWithoutLoginAndExited() {
        compose.waitUntil(15_000) { compose.onAllNodesWithText("体验演示模式").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("体验演示模式").performScrollTo().performClick()
        compose.waitUntil(15_000) { compose.onAllNodesWithText("演示模式").fetchSemanticsNodes().isNotEmpty() }
        compose.waitUntil(15_000) { compose.onAllNodesWithText("正在加载…").fetchSemanticsNodes().isEmpty() }
        compose.onNodeWithText("服务").performClick()
        compose.onNodeWithText("校园网").performScrollTo().performClick()
        compose.onNodeWithText("校园网 · 演示模式").assertIsDisplayed()
        compose.onNodeWithText("认证校园网").assertIsDisplayed()
        compose.waitUntil(10_000) { compose.onAllNodesWithText("演示手机").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithContentDescription("返回").performClick()
        compose.onNodeWithText("我的").performClick()
        compose.onNodeWithText("退出演示").performScrollTo().performClick()
        compose.waitUntil(15_000) { compose.onAllNodesWithText("体验演示模式").fetchSemanticsNodes().isNotEmpty() }
    }

    @Test fun graduateDemoOpensCoursesFromServices() {
        compose.waitUntil(15_000) { compose.onAllNodesWithText("体验演示模式").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("研究生").performScrollTo().performClick()
        compose.onNodeWithText("体验演示模式").performScrollTo().performClick()
        compose.waitUntil(15_000) { compose.onAllNodesWithText("演示模式").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("服务").performClick()
        compose.onNodeWithText("课程表").performScrollTo().performClick()
        compose.onNodeWithText("课程表 · 演示模式").assertIsDisplayed()
        compose.waitUntil(15_000) { compose.onAllNodesWithText("学术英语").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("学术英语").performScrollTo().assertIsDisplayed()
    }
}
