package com.cauc.campus

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.cauc.campus.data.AccountStore
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AccountFeaturesTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    @Test fun ordersAndAppearanceAreAvailableFromAccount() {
        val store = AccountStore(compose.activity.applicationContext)
        val previousPalette = runBlocking { store.themePalette() }
        val previousMode = runBlocking { store.themeMode() }
        try {
            compose.waitUntil(15_000) { compose.onAllNodesWithText("体验演示模式").fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithText("体验演示模式").performScrollTo().performClick()
            compose.waitUntil(15_000) { compose.onAllNodesWithText("正在加载…").fetchSemanticsNodes().isEmpty() }
            compose.onNodeWithText("我的").performClick()
            compose.onNodeWithText("我的预约").performScrollTo().performClick()
            compose.waitUntil(15_000) { compose.onAllNodesWithText("暂无预约记录").fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithText("历史预约").performClick()
            compose.waitUntil(15_000) { compose.onAllNodesWithText("暂无预约记录").fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithText("当前预约").performClick()
            compose.waitUntil(15_000) { compose.onAllNodesWithText("暂无预约记录").fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithContentDescription("返回").performClick()
            compose.onNodeWithText("外观与配色").performScrollTo().assertIsDisplayed()

            compose.onNodeWithText("服务").performClick()
            compose.onNodeWithText("场馆预约").performScrollTo().performClick()
            compose.waitUntil(15_000) { compose.onAllNodesWithContentDescription("选择预约日期").fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithText("我的预约").assertDoesNotExist()
            compose.waitUntil(15_000) { compose.onAllNodesWithText("正在加载…").fetchSemanticsNodes().isEmpty() }
            compose.onNodeWithContentDescription("返回").performClick()
            compose.onNodeWithText("我的").performClick()
            compose.onNodeWithText("外观与配色").performScrollTo().performClick()
            compose.onNodeWithText("浅色").performClick().assertIsSelected()
            fun brandSwatchColor(): Color {
                val pixels = compose.onNodeWithTag("palette_swatch_BRAND", useUnmergedTree = true).captureToImage().toPixelMap()
                return pixels[pixels.width / 4, pixels.height / 2]
            }
            compose.waitUntil(5_000) { brandSwatchColor() == Color(0xFF485D92) }
            compose.onNodeWithText("航大蓝").assertIsDisplayed().performClick().assertIsSelected()
            compose.onNodeWithText("深色").performClick().assertIsSelected()
            compose.waitUntil(5_000) { brandSwatchColor() == Color(0xFFB1C5FF) }
            compose.onNodeWithText("松绿").performScrollTo().performClick().assertIsSelected()
            compose.onNodeWithText("完成").performScrollTo().performClick()
            compose.waitUntil(15_000) { runBlocking { store.themePalette().name == "GREEN" && store.themeMode().name == "DARK" } }

            compose.activityRule.scenario.recreate()
            compose.onNodeWithText("外观与配色").performScrollTo().performClick()
            compose.onNodeWithText("松绿").performScrollTo().assertIsSelected()
            compose.onNodeWithText("深色").performScrollTo().assertIsSelected()
        } finally {
            runBlocking { store.saveThemePalette(previousPalette); store.saveThemeMode(previousMode) }
        }
    }
}
