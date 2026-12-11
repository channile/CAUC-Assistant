package com.cauc.campus.data

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.net.URI

class VenueApiTest {
    @Test fun `availability preserves occupied courts and normalizes a one hour free slot`() {
        val fake = VenueSchool()
        val api = VenueApi(SchoolClient(fake), "portal")
        val campuses = api.campuses()
        assertEquals(listOf("东丽校区"), campuses.map { it.name })
        val place = api.availability(campuses.single(), fake.date).single()
        assertEquals("第一体育馆", place.name)
        assertEquals(listOf("可预约", "教学占用"), place.courts.map { it.slots.single().state })
        val slot = place.courts.first().slots.single()
        assertEquals("15:00", slot.start)
        assertEquals("16:00", slot.end)
        assertTrue(slot.bookable)
        assertTrue(slot.schedulable)
        assertFalse(place.courts.last().slots.single().bookable)
    }

    @Test fun `booking rechecks selected court and submits the fresh school slot id`() {
        val fake = VenueSchool()
        val api = VenueApi(SchoolClient(fake), "portal")
        val place = api.availability(api.campuses().single(), fake.date).single()
        val court = place.courts.first()
        val selection = VenueSelection(place, court, court.slots.single(), fake.date)
        val result = api.book(selection.json(), "13800000000")
        assertEquals("success", result.status)
        assertEquals(1, fake.creations)
        val submitted = fake.createdBody!!
        assertEquals("13800000000", submitted.getString("tel"))
        assertEquals(907, submitted.getJSONArray("bookingList").getJSONObject(0).getInt("id"))
        assertEquals(1, submitted.getJSONArray("bookingList").length())
    }

    @Test fun `ambiguous order response is not marked retryable`() {
        val fake = VenueSchool(disconnectOnCreate = true)
        val api = VenueApi(SchoolClient(fake), "portal")
        val place = api.availability(api.campuses().single(), fake.date).single()
        val court = place.courts.first()
        val result = api.book(VenueSelection(place, court, court.slots.single(), fake.date).json(), "13800000000")
        assertEquals("uncertain", result.status)
        assertFalse(result.retryable)
        assertEquals(1, fake.creations)
    }

    @Test fun `expired read renews the venue session`() {
        val fake = VenueSchool(expireFirstRead = true)
        val api = VenueApi(SchoolClient(fake), "portal")
        assertEquals(1, api.campuses().size)
        assertEquals(2, fake.logins)
    }

    @Test fun `orders detail check in and cancellation use selected order`() {
        val fake = VenueSchool()
        val api = VenueApi(SchoolClient(fake), "portal")
        val order = api.orders(1, false).first.single()
        assertEquals("order-1", order.id)
        val detail = api.orderDetail(order)
        assertTrue(detail.canCancel)
        assertTrue(detail.canShowQr)
        assertEquals("1号场", detail.slots.single().court)
        assertEquals("check-in-secret", api.checkInCodes(order.id).single().code)
        assertEquals("success", api.cancel(order).status)
        assertEquals("order-1", fake.cancelled)
    }

    @Test fun `beijing trigger respects opening and cutoff windows`() {
        val date = "2028-05-12"
        val job = JSONObject().put("date", date).put("start", "15:00").put("end", "16:00").put("deadline", 30)
            .put("opensAt", beijingTime("2028-05-12 07:00:04", "yyyy-MM-dd HH:mm:ss")).put("runTime", "07:00")
        val now = beijingTime("2028-05-11 20:00", "yyyy-MM-dd HH:mm")
        assertEquals(beijingTime("2028-05-11 23:00", "yyyy-MM-dd HH:mm") + 8 * 3_600_000L, venueTrigger(job, now))
        job.put("opensAt", beijingTime("2028-05-12 07:00:05", "yyyy-MM-dd HH:mm:ss"))
        assertThrows(IllegalArgumentException::class.java) { venueTrigger(job, now) }
        job.put("opensAt", beijingTime("2028-05-12 07:00", "yyyy-MM-dd HH:mm")).put("runTime", "14:30")
        assertThrows(IllegalArgumentException::class.java) { venueTrigger(job, now) }
        job.put("runTime", "07:00").put("end", "17:00")
        assertThrows(IllegalArgumentException::class.java) { venueTrigger(job, now) }
    }

    @Test fun `not yet open and occupied slots remain visible but cannot be booked immediately`() {
        val date = "2028-05-12"
        val now = beijingTime("2028-05-12 06:59", "yyyy-MM-dd HH:mm")
        val slot = VenueSchool.slot("42", date).put("YYTime", "$date 07:00:00")
        val waiting = parseVenueSlot(slot, date, 30, now)!!
        assertEquals("未开放", waiting.state)
        assertFalse(waiting.bookable)
        assertTrue(waiting.schedulable)
        slot.put("orderType", 3)
        val occupied = parseVenueSlot(slot, date, 30, now)!!
        assertEquals("教学占用", occupied.state)
        assertFalse(occupied.schedulable)
    }
}

private class VenueSchool(val disconnectOnCreate: Boolean = false, var expireFirstRead: Boolean = false) : SchoolTransport {
    val date = formatBeijing(System.currentTimeMillis() + 86_400_000L, "yyyy-MM-dd")
    var logins = 0
    var creations = 0
    var schedules = 0
    var createdBody: JSONObject? = null
    var cancelled = ""
    override fun clear() = Unit
    override fun request(url: String, method: String, headers: Map<String, String>, body: String?): HttpResponse {
        val path = URI(url).path
        if (path.endsWith("/berserker-base/redirect")) return response(302, "", mapOf("Location" to listOf("https://ec.cauc.edu.cn/hycdyy/BookingPlatform/h5/?ticket=abc")))
        val action = path.substringAfter("/api/h5/")
        if (action == "Login/HXLogin") { logins++; return json(JSONObject().put("code", 0).put("data", JSONObject().put("token", "venue-token"))) }
        if (expireFirstRead) { expireFirstRead = false; return response(401) }
        val params = JSONObject(body ?: "{}")
        val data = when (action) {
            "RelationBuildingV/GetBuildingTree" -> JSONObject().put("data", JSONArray().put(JSONObject().put("id", 1).put("name", "东丽校区")
                .put("isDisabled", 1).put("Child", JSONArray().put(JSONObject().put("id", 2).put("name", "羽毛球").put("isDisabled", 1)))))
            "RelationBuildingV/GetList" -> JSONObject().put("data", JSONArray().put(JSONObject().put("placeVenueInfo", JSONObject()
                .put("id", 10).put("venueName", "第一体育馆").put("isDisabled", 1))))
            "SystemConf/GetSystemConfig" -> JSONObject().put("data", JSONObject().put("deadlineAdvance", 30))
            "ProjectSchedule/PSQueryByPage" -> {
                schedules++
                val one = JSONObject().put("timeDate", date).put("placeId", "court-1").put("placeName", "1号场")
                    .put("pTSLists", JSONArray().put(slot(if (schedules == 1) "906" else "907", date)))
                val two = JSONObject().put("timeDate", date).put("placeId", "court-2").put("placeName", "2号场")
                    .put("pTSLists", JSONArray().put(slot("908", date).put("orderType", 3)))
                JSONObject().put("data", JSONArray().put(one).put(two))
            }
            "Order/Create" -> {
                creations++; createdBody = params
                if (disconnectOnCreate) throw IOException("connection closed")
                JSONObject().put("data", JSONObject().put("orderCode", "O-1").put("actualPrice", 0).put("payStatus", 1))
            }
            "Order/GetOrderList", "Order/GetOrderHisList" -> JSONObject().put("page", JSONObject().put("data", JSONArray().put(order())).put("pageCount", 1))
            "Order/GetOrderDetailList" -> JSONObject().put("page", JSONObject().put("data", JSONArray().put(order())))
            "Order/GetMyOrderDetailDto" -> JSONObject().put("page", JSONObject().put("pageCount", 1).put("data", JSONArray().put(
                JSONObject().put("orderId", "order-1").put("bookingDay", date).put("checkInFW", "00:00-23:59")
                    .put("bookingCode", "check-in-secret").put("place", "1号场").put("spanBeginTime", "15:00:00").put("spanEndTime", "15:59:59"))))
            "Order/Cancel" -> { cancelled = params.getString("orderId"); JSONObject() }
            else -> error("Unexpected request $action")
        }
        return json(data.put("code", 0))
    }
    private fun order(): JSONObject = JSONObject().put("orderId", "order-1").put("orderNo", "O-1").put("venueName", "第一体育馆")
        .put("status", 1).put("effectiveDate", date).put("orderCancelTimeZW", "$date 23:59:59")
        .put("bookingList", JSONArray().put(JSONObject().put("place", "1号场").put("timeSpan", "15:00-16:00").put("orderState", 1)))
    private fun json(value: JSONObject) = response(200, value.toString())
    private fun response(status: Int, value: String = "", headers: Map<String, List<String>> = emptyMap()) = HttpResponse(status, value, headers)
    companion object {
        fun slot(id: String, date: String): JSONObject = JSONObject().put("id", id).put("spanBeginTime", "15:00:00").put("spanEndTime", "15:59:59")
            .put("YYTime", "2020-01-01 07:00:00").put("orderType", 0).put("isDisabled", 1).put("placeApacityNO", 1)
            .put("syCount", 1).put("bookingType", "1").put("price", 0).put("paymentMode", 0).put("isSelSeat", 0)
    }
}
