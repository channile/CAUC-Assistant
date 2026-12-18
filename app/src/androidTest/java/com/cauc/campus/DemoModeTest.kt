package com.cauc.campus

import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.cauc.campus.data.formatBeijing
import org.junit.Assert.assertTrue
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
        val academic = compose.onNodeWithText("教务").fetchSemanticsNode().positionInRoot.y
        val campusLife = compose.onNodeWithText("校园生活").fetchSemanticsNode().positionInRoot.y
        assertTrue(academic < campusLife)
        compose.onNodeWithText("考试安排").assertExists()
        compose.onNodeWithText("成绩").assertExists()
        compose.onNodeWithText("课程表").performScrollTo().performClick()
        compose.onNodeWithText("课程表 · 演示模式").assertIsDisplayed()
        compose.waitUntil(15_000) { compose.onAllNodesWithText("学术英语").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("学术英语").performScrollTo().assertIsDisplayed()
    }

    @Test fun demoCanReserveAShuttleAndSearchFoundCards() {
        compose.waitUntil(15_000) { compose.onAllNodesWithText("体验演示模式").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("体验演示模式").performScrollTo().performClick()
        compose.waitUntil(15_000) { compose.onAllNodesWithText("演示模式").fetchSemanticsNodes().isNotEmpty() }
        compose.waitUntil(15_000) { compose.onAllNodesWithText("正在加载…").fetchSemanticsNodes().isEmpty() }
        compose.onNodeWithText("服务").performClick()
        compose.onNodeWithText("班车预约").performScrollTo().performClick()
        compose.onNodeWithText("班车预约 · 演示模式").assertIsDisplayed()

        val now = System.currentTimeMillis()
        compose.waitUntil(10_000) { compose.onAllNodesWithText("正在加载…").fetchSemanticsNodes().isEmpty() }
        compose.onNodeWithText("查看通勤车运行时刻表").performScrollTo().performClick()
        compose.waitUntil(10_000) { compose.onAllNodesWithContentDescription("通勤车运行时刻表，第 1 张").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithContentDescription("通勤车运行时刻表，第 1 张").assertIsDisplayed()
        compose.onNodeWithText("下一张").performClick()
        compose.waitUntil(10_000) { compose.onAllNodesWithContentDescription("通勤车运行时刻表，第 2 张").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithContentDescription("通勤车运行时刻表，第 2 张").assertIsDisplayed()
        compose.onNodeWithText("关闭").performClick()
        compose.onNodeWithText(formatBeijing(now, "yyyy-MM-dd")).performScrollTo().performClick()
        compose.onNodeWithText("确定").assertIsDisplayed()
        compose.onNodeWithText("取消").performClick()
        compose.onNodeWithText("前一天").performScrollTo().performClick()
        val yesterday = formatBeijing(now - 86_400_000, "yyyy-MM-dd")
        compose.waitUntil(10_000) { compose.onAllNodesWithText(yesterday).fetchSemanticsNodes().isNotEmpty() }
        compose.waitUntil(10_000) { compose.onAllNodesWithText("正在加载…").fetchSemanticsNodes().isEmpty() }
        compose.onNodeWithText("后一天").performScrollTo().performClick()
        if (formatBeijing(now, "HH:mm") >= "09:00") {
            compose.waitUntil(10_000) { compose.onAllNodesWithText("正在加载…").fetchSemanticsNodes().isEmpty() }
            compose.onNodeWithText("后一天").performScrollTo().performClick()
            val tomorrow = formatBeijing(now + 86_400_000, "yyyy-MM-dd")
            compose.waitUntil(10_000) { compose.onAllNodesWithText(tomorrow).fetchSemanticsNodes().isNotEmpty() }
        }
        compose.waitUntil(10_000) { compose.onAllNodesWithText("预约此班次").fetchSemanticsNodes().isNotEmpty() }
        compose.onAllNodesWithText("预约此班次")[0].performScrollTo().performClick()
        compose.onNodeWithText("确认班车预约？").assertIsDisplayed()
        compose.waitUntil(10_000) { compose.onAllNodesWithText("请按所选班次的发车时间乘车。").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("确认预约").performClick()
        compose.waitUntil(10_000) { compose.onAllNodesWithText("已预约").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("已预约").performScrollTo().assertIsDisplayed()

        compose.onNodeWithText("我的").performClick()
        compose.onNodeWithText("我的预约").performScrollTo().performClick()
        compose.waitUntil(10_000) { compose.onAllNodesWithText("已预约").fetchSemanticsNodes().isNotEmpty() }
        compose.waitUntil(10_000) { compose.onAllNodesWithText("正在加载…").fetchSemanticsNodes().isEmpty() }
        compose.onNodeWithText("当前预约").assertIsSelected()
        compose.onNodeWithText("场馆预约").assertDoesNotExist()
        compose.onNodeWithText("班车预约").assertDoesNotExist()
        compose.onNodeWithText("东丽校区 → 宁河校区").assertIsDisplayed()
        compose.onNodeWithText("已预约").assertIsDisplayed()
        compose.onNodeWithTag("pullRefresh").performTouchInput { swipeDown() }
        compose.waitUntil(10_000) { compose.onAllNodesWithText("已预约").fetchSemanticsNodes().isNotEmpty() }
        compose.waitUntil(10_000) { compose.onAllNodesWithText("正在加载…").fetchSemanticsNodes().isEmpty() }
        compose.onNodeWithText("取消预约").performScrollTo().performClick()
        compose.onNodeWithText("确认取消此班车预约？").assertIsDisplayed()
        compose.onNodeWithText("确认取消").performClick()
        compose.waitUntil(10_000) { compose.onAllNodesWithText("暂无预约记录").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("已取消").assertDoesNotExist()
        compose.onNodeWithText("历史预约").performClick()
        compose.waitUntil(10_000) { compose.onAllNodesWithText("已取消").fetchSemanticsNodes().isNotEmpty() }
        compose.waitUntil(10_000) { compose.onAllNodesWithText("正在加载…").fetchSemanticsNodes().isEmpty() }
        compose.onNodeWithText("东丽校区 → 宁河校区").assertIsDisplayed()
        compose.onNodeWithText("取消预约").assertDoesNotExist()
        compose.onNodeWithTag("pullRefresh").performTouchInput { swipeDown() }
        compose.waitUntil(10_000) { compose.onAllNodesWithText("已取消").fetchSemanticsNodes().isNotEmpty() }
        compose.waitUntil(10_000) { compose.onAllNodesWithText("正在加载…").fetchSemanticsNodes().isEmpty() }
        compose.onNodeWithText("当前预约").performClick()
        compose.waitUntil(10_000) { compose.onAllNodesWithText("暂无预约记录").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithContentDescription("返回").performClick()
        compose.onNodeWithText("服务").performClick()
        compose.onNodeWithText("失物招领").performScrollTo().performClick()
        compose.onNodeWithText("失物招领 · 演示模式").assertIsDisplayed()
        compose.waitUntil(10_000) { compose.onAllNodesWithText("李同学").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("姓名、卡号或学工号").performTextInput("李")
        compose.onNodeWithText("查询").performClick()
        compose.waitUntil(10_000) { compose.onAllNodesWithText("陈同学").fetchSemanticsNodes().isEmpty() }
        compose.onNodeWithText("领取地点 宁河校区校园卡服务点").performScrollTo().assertIsDisplayed()
    }
}
