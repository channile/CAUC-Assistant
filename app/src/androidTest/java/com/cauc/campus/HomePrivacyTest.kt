package com.cauc.campus

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.cauc.campus.data.ElectricityResult
import com.cauc.campus.data.CampusCard
import com.cauc.campus.data.MeterReading
import com.cauc.campus.data.NetworkFlow
import com.cauc.campus.data.RoomSelection
import com.cauc.campus.data.SchoolOption
import com.cauc.campus.ui.theme.CampusTheme
import org.json.JSONObject
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.math.BigDecimal

@RunWith(AndroidJUnit4::class)
class HomePrivacyTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun onlyCardBalanceIsHiddenAcrossUpdates() {
        fun option(idKey: String, id: String, nameKey: String, name: String) =
            SchoolOption.from(JSONObject().put(idKey, id).put(nameKey, name), idKey, nameKey)
        val room = RoomSelection(option("area", "1", "areaname", "宁河校区"),
            option("buildingid", "1", "building", "1号楼"), option("floorid", "2", "floor", "2层"),
            option("roomid", "201", "room", "201"))
        var state by mutableStateOf(CampusState(initialized = true, signedIn = true, room = room))
        var flow by mutableStateOf<NetworkFlow?>(null)
        var networkBalance by mutableStateOf<BigDecimal?>(null)
        compose.setContent {
            CampusTheme {
                HomeScreen(state, openElectricity = {}, openCard = {}, togglePrivacy = { state = state.copy(privateBalance = !state.privateBalance) },
                    networkFlow = flow, networkBalance = networkBalance)
            }
        }
        compose.onAllNodesWithText("****").assertCountEquals(1)
        compose.runOnUiThread {
            state = state.copy(campusCard = CampusCard("account", "", "", 1234, false),
                electricity = ElectricityResult(room, mapOf("电费余额" to MeterReading(28.58, null, null, "元"))))
            flow = NetworkFlow(12500.0, 2500.0, "")
        }
        compose.onAllNodesWithText("****").assertCountEquals(1)
        compose.onNodeWithText("¥12.34").assertDoesNotExist()
        compose.onNodeWithText("28.58 元").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("12.50 GB").performScrollTo().assertIsDisplayed()
        compose.onNodeWithContentDescription("显示校园卡余额").performScrollTo().performClick()
        compose.onNodeWithText("¥12.34").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("28.58 元").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("12.50 GB").performScrollTo().assertIsDisplayed()
        compose.onNodeWithContentDescription("隐藏校园卡余额").performScrollTo().performClick()
        compose.runOnUiThread {
            state = state.copy(campusCard = CampusCard("account", "", "", 4567, false),
                electricity = ElectricityResult(room, mapOf("电费余额" to MeterReading(19.0, null, null, "元"))))
        }
        compose.onAllNodesWithText("****").assertCountEquals(1)
        compose.onNodeWithText("¥45.67").assertDoesNotExist()
        compose.onNodeWithText("19 元").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("12.50 GB").performScrollTo().assertIsDisplayed()
        compose.runOnUiThread { networkBalance = BigDecimal("20.00") }
        compose.onNodeWithText("12.50 GB").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("20.00 元").assertDoesNotExist()
        compose.runOnUiThread { flow = NetworkFlow(0.0, 15000.0, "") }
        compose.onNodeWithText("校园网余额").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("20.00 元").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("剩余流量").assertDoesNotExist()
        compose.runOnUiThread { networkBalance = BigDecimal.ZERO }
        compose.onNodeWithText("0.00 元").performScrollTo().assertIsDisplayed()
        compose.runOnUiThread { flow = NetworkFlow(4.5, 14995.5, "") }
        compose.onNodeWithText("剩余流量").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("4.5 MB").performScrollTo().assertIsDisplayed()
    }
}
