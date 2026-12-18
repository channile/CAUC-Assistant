package com.cauc.campus

import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnySibling
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.cauc.campus.data.HttpResponse
import com.cauc.campus.data.SchoolClient
import com.cauc.campus.data.SchoolTransport
import com.cauc.campus.data.VenueSport
import com.cauc.campus.data.formatBeijing
import com.cauc.campus.ui.theme.CampusTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Rule
import org.junit.Test
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.runner.RunWith
import java.net.URI

@RunWith(AndroidJUnit4::class)
class VenueScreenTest {
    @get:Rule val compose = createComposeRule()

    @Test fun successfulBookingShowsWhereToFindTheOrder() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val school = SchoolClient.fromVenueSession(JSONObject().put("portalToken", "test"), ScreenSchool())
        val controller = VenueController(context, school, "booking-test", CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate))
        var opened = false
        compose.setContent { CampusTheme { VenueScreen(controller) { opened = true } } }
        compose.waitUntil(15_000) { controller.state.value.places.isNotEmpty() && !controller.state.value.busy }
        compose.onNodeWithText("明天").performClick()
        compose.waitUntil(15_000) { controller.state.value.places.isNotEmpty() && !controller.state.value.busy }
        compose.onNodeWithText("可预约").performClick()
        compose.onNodeWithText("立即预约").performClick()
        compose.runOnIdle { controller.phone("13800000000") }
        compose.onNodeWithText("确认提交").performClick()
        compose.waitUntil(15_000) { !controller.state.value.busy && controller.state.value.bookingSuccess != null }
        compose.onNodeWithText("预约成功").assertIsDisplayed()
        compose.onNodeWithText("我的预约").performClick()
        compose.runOnIdle { check(opened) }
    }

    @Test fun wideScheduleLoadsDistantCourtsAsTheHeaderScrolls() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val school = SchoolClient.fromVenueSession(JSONObject().put("portalToken", "test"), ScreenSchool(courtCount = 12))
        val controller = VenueController(context, school, "screen-test", CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate))
        compose.setContent { CampusTheme { Box(Modifier.size(300.dp, 480.dp)) { VenueScreen(controller) } } }
        compose.waitUntil(15_000) { controller.state.value.places.isNotEmpty() && !controller.state.value.busy }
        compose.onNodeWithText("明天").performClick()
        compose.waitUntil(15_000) { controller.state.value.places.isNotEmpty() && !controller.state.value.busy }
        compose.onNodeWithText("12号场").assertDoesNotExist()
        compose.onNode(hasScrollAction() and hasAnySibling(hasText("时间")))
            .performSemanticsAction(SemanticsActions.ScrollBy) { it(5000f, 0f) }
        compose.onNodeWithText("12号场").assertIsDisplayed()
        compose.onNodeWithText("23:00–24:00").assertIsDisplayed()
        compose.onNodeWithText("可预约").assertIsDisplayed().performClick()
        assertEquals("12号场", controller.state.value.selected?.court?.name)
    }

    @Test fun narrowScreenKeepsTimeCourtAndSelectionVisibleWhileScrolling() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val controller = VenueController(context, SchoolClient.demo(), "demo", CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate))
        compose.setContent { CampusTheme { Box(Modifier.size(300.dp, 480.dp)) { VenueScreen(controller) } } }
        compose.waitUntil(15_000) { controller.state.value.places.isNotEmpty() && !controller.state.value.busy }
        compose.onNodeWithText("明天").performClick()
        compose.waitUntil(15_000) { controller.state.value.places.isNotEmpty() && !controller.state.value.busy }
        compose.onNodeWithText("3号场").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("08:00–09:00").assertIsDisplayed()
        compose.onAllNodesWithText("未开放")[11].performClick()
        compose.onNodeWithText("11:00–12:00").assertIsDisplayed()
        compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("21:00–22:00"))
        compose.onNodeWithText("3号场").assertIsDisplayed()
        compose.onNodeWithText("已选：羽毛球馆（演示） · 3号场", substring = true).assertIsDisplayed()
        compose.onNodeWithText("定时预约").assertIsDisplayed()
        compose.onNodeWithText("清除").performClick()
        assertNull(controller.state.value.selected)
    }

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
        compose.onNodeWithText("已选：第一体育馆 · 1号场", substring = true).assertIsDisplayed()
        compose.onNodeWithText("立即预约").assertIsDisplayed()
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
        compose.onNodeWithTag("pullRefresh").performTouchInput { swipeDown() }
        compose.waitUntil(15_000) { controller.state.value.places.isNotEmpty() && !controller.state.value.busy }
        compose.onNodeWithText("可预约").performScrollTo().assertIsDisplayed()
    }

    @Test fun gymSwitchShowsRemainingPlacesAndKeepsTheChosenDate() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val fake = ScreenSchool()
        val school = SchoolClient.fromVenueSession(JSONObject().put("portalToken", "test"), fake)
        val controller = VenueController(context, school, "screen-test", CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate))
        compose.setContent { CampusTheme { VenueScreen(controller) } }
        compose.waitUntil(15_000) { controller.state.value.places.isNotEmpty() && !controller.state.value.busy }
        val tomorrow = formatBeijing(System.currentTimeMillis() + 86_400_000L, "yyyy-MM-dd")
        compose.onNodeWithText("明天").performClick()
        compose.waitUntil(15_000) { controller.state.value.date == tomorrow && !controller.state.value.busy }
        compose.onNodeWithText("可预约").performScrollTo().performClick()
        compose.onNodeWithText("健身房").performScrollTo().performClick()
        compose.waitUntil(15_000) { controller.state.value.sport == VenueSport.GYM && controller.state.value.places.isNotEmpty() && !controller.state.value.busy }
        assertEquals(tomorrow, controller.state.value.date)
        assertNull(controller.state.value.selected)
        compose.onNodeWithText("可预约 · 余17名").performScrollTo().performClick()
        compose.onNodeWithText("已选：南院健身房", substring = true).assertIsDisplayed()
        compose.onNodeWithText("已约满").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("宁河校区").performScrollTo().performClick()
        compose.waitUntil(15_000) { controller.state.value.campus?.name == "宁河校区" && controller.state.value.places.isNotEmpty() && !controller.state.value.busy }
        compose.onNodeWithText("宁河校区健身房").performScrollTo().assertIsDisplayed()
        assertNull(controller.state.value.selected)
        assertEquals(tomorrow, controller.state.value.date)
        compose.onNodeWithText("羽毛球").performScrollTo().performClick()
        compose.waitUntil(15_000) { controller.state.value.sport == VenueSport.BADMINTON && !controller.state.value.busy }
        assertEquals("东丽校区", controller.state.value.campus?.name)
    }

    @Test fun demoGymCanScheduleASelectedSession() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val controller = VenueController(context, SchoolClient.demo(), "demo", CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate))
        compose.setContent { CampusTheme { VenueScreen(controller) } }
        compose.waitUntil(15_000) { controller.state.value.places.isNotEmpty() && !controller.state.value.busy }
        val tomorrow = formatBeijing(System.currentTimeMillis() + 86_400_000L, "yyyy-MM-dd")
        compose.onNodeWithText("明天").performClick()
        compose.waitUntil(15_000) { controller.state.value.date == tomorrow && !controller.state.value.busy }
        compose.onNodeWithText("健身房").performScrollTo().performClick()
        compose.waitUntil(15_000) { controller.state.value.sport == VenueSport.GYM && controller.state.value.places.isNotEmpty() && !controller.state.value.busy }
        compose.onAllNodesWithText("未开放 · 余50名")[0].performScrollTo().performClick()
        compose.onNodeWithText("定时预约").assertIsDisplayed().performClick()
        compose.onNodeWithText("确认定时预约").performClick()
        compose.onNodeWithText("演示定时预约已设置，不会实际执行").assertIsDisplayed()
        assertTrue(controller.state.value.taskPending)
        assertTrue(controller.state.value.task.contains("南院健身房"))
        assertNull(controller.state.value.selected)
    }
}

private class ScreenSchool(var failFirstGroups: Boolean = false, val courtCount: Int = 2) : SchoolTransport {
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
        fun slot(type: Int, remaining: Int = 1) = JSONObject().put("id", 5).put("spanBeginTime", "23:00:00").put("spanEndTime", "23:59:59")
            .put("YYTime", "2020-01-01 07:00:00").put("isDisabled", 1).put("orderType", type).put("bookingType", "1")
            .put("placeApacityNO", remaining).put("syCount", 20).put("price", 0).put("paymentMode", 0).put("isSelSeat", 0)
        val params = JSONObject(body ?: "{}")
        val value = when (action) {
            "Login/HXLogin" -> JSONObject().put("data", JSONObject().put("token", "venue"))
            "RelationBuildingV/GetBuildingTree" -> JSONObject().put("data", JSONArray().put(JSONObject().put("id", 1).put("name", "东丽校区").put("isDisabled", 1)
                .put("Child", JSONArray().put(JSONObject().put("id", 2).put("name", "羽毛球").put("isDisabled", 1))
                    .put(JSONObject().put("id", 74).put("name", "健身房").put("isDisabled", 1))))
                .put(JSONObject().put("id", 4).put("name", "宁河校区").put("isDisabled", 1)
                    .put("Child", JSONArray().put(JSONObject().put("id", 75).put("name", "健身房").put("isDisabled", 1)))))
            "RelationBuildingV/GetList" -> {
                val category = params.getInt("id")
                val place = when (category) {
                    74 -> JSONObject().put("id", 74).put("venueName", "南院健身房")
                    75 -> JSONObject().put("id", 75).put("venueName", "宁河校区健身房")
                    else -> JSONObject().put("id", 3).put("venueName", "第一体育馆")
                }
                JSONObject().put("data", JSONArray().put(JSONObject().put("placeVenueInfo", place.put("isDisabled", 1))))
            }
            "SystemConf/GetSystemConfig" -> JSONObject().put("data", JSONObject().put("deadlineAdvance", 0))
            "Order/Create" -> JSONObject().put("data", JSONObject().put("orderCode", "test-order").put("payStatus", 1).put("actualPrice", 0))
            "ProjectSchedule/PSQueryByPage" -> {
                val requestedDate = params.optString("timeDate", date)
                val gym = params.getString("placeVenueId") in listOf("74", "75")
                JSONObject().put("data", JSONArray()
                    .put(JSONObject().put("timeDate", requestedDate).put("placeId", "1").put("placeName", if (gym) "健身房1" else "1号场")
                        .put("pTSLists", JSONArray().put(slot(0, if (gym) 17 else 1))))
                    .put(JSONObject().put("timeDate", requestedDate).put("placeId", "2").put("placeName", if (gym) "健身房2" else "2号场")
                        .put("pTSLists", JSONArray().put(if (gym) slot(0, 0) else slot(3))))
                    .apply {
                        for (i in 3..courtCount) put(JSONObject().put("timeDate", requestedDate).put("placeId", i.toString())
                            .put("placeName", "${i}号场").put("pTSLists", JSONArray().put(slot(if (i == courtCount) 0 else 3))))
                    })
            }
            else -> error("Unexpected $action")
        }
        return HttpResponse(200, value.put("code", 0).toString(), emptyMap())
    }
}
