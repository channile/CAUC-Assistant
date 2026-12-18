package com.cauc.campus

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.cauc.campus.data.SchoolClient
import com.cauc.campus.ui.theme.CampusTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class NetworkScreenTest {
    @get:Rule val compose = createComposeRule()

    @Test fun demoDevicesRequireConfirmationAndHistoryUsesDemoData() {
        val controller = NetworkController(SchoolClient.demo(), CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate))
        controller.refresh()
        compose.setContent { CampusTheme { NetworkScreen(controller) } }
        compose.waitUntil(10_000) { !controller.state.value.busy && controller.state.value.devices != null }
        compose.onNodeWithText("校园网余额  20.00 元").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("演示手机").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("下线").performScrollTo().performClick()
        compose.onNodeWithText("确认下线此设备？").assertIsDisplayed()
        compose.onNodeWithText("取消").performClick()
        compose.onNodeWithText("演示手机").assertIsDisplayed()
        compose.onNodeWithText("下线").performClick()
        compose.onNodeWithText("确认下线此设备？").assertIsDisplayed()
        compose.onNodeWithText("确认下线").performClick()
        compose.waitUntil(10_000) { !controller.state.value.busy && controller.state.value.devices?.isEmpty() == true }
        compose.onNodeWithText("演示手机").assertDoesNotExist()
        compose.onNodeWithText("查询记录").performScrollTo().performClick()
        compose.waitUntil(10_000) { !controller.state.value.busy && controller.state.value.records != null }
        compose.onNodeWithText("共 1 条").performScrollTo().assertIsDisplayed()
    }
}
