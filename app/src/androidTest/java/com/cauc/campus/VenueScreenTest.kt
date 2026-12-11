package com.cauc.campus

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.cauc.campus.data.HttpResponse
import com.cauc.campus.data.SchoolClient
import com.cauc.campus.data.SchoolTransport
import com.cauc.campus.data.formatBeijing
import com.cauc.campus.ui.theme.CampusTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.net.URI

@RunWith(AndroidJUnit4::class)
class VenueScreenTest {
    @get:Rule val compose = createComposeRule()

    @Test fun singleSlotCanBeSelectedAndDeselected() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val fake = ScreenSchool()
        val school = SchoolClient.fromVenueSession(JSONObject().put("portalToken", "test"), fake)
        val controller = VenueController(context, school, "screen-test", CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate))
        compose.setContent { CampusTheme { VenueScreen(controller) } }
        compose.waitUntil(15_000) { controller.state.value.places.isNotEmpty() && !controller.state.value.busy }
        compose.onNodeWithText("我的预约").assertDoesNotExist()
        compose.onNodeWithText("教学占用").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("可预约").performScrollTo().performClick()
        compose.onNodeWithText("已选：第一体育馆 · 1号场", substring = true).performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("可预约").performScrollTo().performClick()
        compose.onNodeWithText("已选：第一体育馆 · 1号场", substring = true).assertDoesNotExist()
    }

    @Test fun refreshingRetriesAnInitialCampusLoadFailure() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val fake = ScreenSchool(failFirstGroups = true)
        val school = SchoolClient.fromVenueSession(JSONObject().put("portalToken", "test"), fake)
        val controller = VenueController(context, school, "screen-test", CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate))
        compose.setContent { CampusTheme { VenueScreen(controller) } }
        compose.waitUntil(15_000) { controller.state.value.message != null && !controller.state.value.busy }
        compose.onNodeWithText("刷新").performScrollTo().performClick()
        compose.waitUntil(15_000) { controller.state.value.places.isNotEmpty() && !controller.state.value.busy }
        compose.onNodeWithText("可预约").performScrollTo().assertIsDisplayed()
    }
}

private class ScreenSchool(var failFirstGroups: Boolean = false) : SchoolTransport {
    private val date = formatBeijing(System.currentTimeMillis(), "yyyy-MM-dd")
    override fun clear() = Unit
    override fun request(url: String, method: String, headers: Map<String, String>, body: String?): HttpResponse {
        val path = URI(url).path
        if (path.endsWith("berserker-base/redirect")) return HttpResponse(302, "", mapOf("Location" to listOf("https://ec.cauc.edu.cn/hycdyy/BookingPlatform/h5/?ticket=test")))
        val action = path.substringAfter("/api/h5/")
        if (action == "RelationBuildingV/GetBuildingTree" && failFirstGroups) {
            failFirstGroups = false
            return HttpResponse(200, JSONObject().put("code", 1).put("msg", "请重试").toString(), emptyMap())
        }
        fun slot(type: Int) = JSONObject().put("id", 5).put("spanBeginTime", "23:00:00").put("spanEndTime", "23:59:59")
            .put("YYTime", "2020-01-01 07:00:00").put("isDisabled", 1).put("orderType", type).put("bookingType", "1")
            .put("placeApacityNO", 1).put("syCount", 1).put("price", 0).put("paymentMode", 0).put("isSelSeat", 0)
        val value = when (action) {
            "Login/HXLogin" -> JSONObject().put("data", JSONObject().put("token", "venue"))
            "RelationBuildingV/GetBuildingTree" -> JSONObject().put("data", JSONArray().put(JSONObject().put("id", 1).put("name", "东丽校区").put("isDisabled", 1)
                .put("Child", JSONArray().put(JSONObject().put("id", 2).put("name", "羽毛球").put("isDisabled", 1)))))
            "RelationBuildingV/GetList" -> JSONObject().put("data", JSONArray().put(JSONObject().put("placeVenueInfo", JSONObject().put("id", 3).put("venueName", "第一体育馆").put("isDisabled", 1))))
            "SystemConf/GetSystemConfig" -> JSONObject().put("data", JSONObject().put("deadlineAdvance", 0))
            "ProjectSchedule/PSQueryByPage" -> JSONObject().put("data", JSONArray()
                .put(JSONObject().put("timeDate", date).put("placeId", "1").put("placeName", "1号场").put("pTSLists", JSONArray().put(slot(0))))
                .put(JSONObject().put("timeDate", date).put("placeId", "2").put("placeName", "2号场").put("pTSLists", JSONArray().put(slot(3)))))
            else -> error("Unexpected $action")
        }
        return HttpResponse(200, value.put("code", 0).toString(), emptyMap())
    }
}
