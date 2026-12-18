package com.cauc.campus.data

import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.URI
import java.net.URLDecoder
import java.net.URLEncoder

internal class VenueApi(private val school: SchoolClient, private val portalToken: String, private var venueToken: String = "") {
    private val origin = "https://ec.cauc.edu.cn"
    private val platform = "$origin/hycdyy/BookingPlatform"
    private val demoOrders = mutableListOf<Pair<VenueOrder, VenueOrderSlot>>()
    fun savedToken(): String = venueToken

    private fun login() {
        val auth = "bearer $portalToken"
        val url = "$origin/berserker-base/redirect?appId=380&type=app&nodeId=-380&synAccessSource=app&synjones-auth=${URLEncoder.encode(auth, "UTF-8")}" 
        val response = school.venueRequest(url, headers = mapOf("synjones-auth" to auth, "synAccessSource" to "app"))
        val location = response.header("Location") ?: throw SchoolException("无法登录场馆系统，请重新登录")
        val redirect = URI(url).resolve(location)
        if (response.status !in 300..399 || redirect.path != "/hycdyy/BookingPlatform/h5/" ||
            !(redirect.host == "ec.cauc.edu.cn" || redirect.host == "https-ec-cauc-edu-cn-443.webvpn.cauc.edu.cn")) {
            throw SchoolException("无法登录场馆系统，请重新登录")
        }
        val ticket = redirect.rawQuery.orEmpty().split('&').map { it.split('=', limit = 2) }
            .firstOrNull { it.size == 2 && it[0] == "ticket" }?.get(1)?.let { URLDecoder.decode(it, "UTF-8") }
            ?: throw SchoolException("场馆系统未返回登录票据")
        val data = post("Login/HXLogin", JSONObject().put("code", ticket).put("source", 6), "", "/h5/")
        venueToken = data.optJSONObject("data")?.optString("token").orEmpty()
        if (data.optInt("code", -1) != 0 || venueToken.isBlank()) throw SchoolException("场馆系统登录失败")
    }

    private class Expired : IOException()
    private class RateLimited : IOException()
    private fun post(path: String, data: JSONObject, token: String, page: String = "/h5/pages/chooseVenue/chooseVenue"): JSONObject {
        val headers = mutableMapOf("Content-Type" to "application/json", "Accept" to "application/json", "Origin" to origin,
            "Referer" to platform + page, "X-Requested-With" to "com.synjones.xuepay.cauc")
        if (token.isNotEmpty()) headers["Authorization"] = "Bearer $token"
        val response = school.venueRequest("$platform/api/h5/$path", "POST", headers, data.toString())
        if (response.status == 401) throw Expired()
        if (response.status == 429) throw RateLimited()
        if (response.status == 409 && path == "Order/Create") return JSONObject().put("code", 409).put("msg", "场地已被预约或预约冲突")
        if (response.status != 200) throw IOException("场馆系统请求失败（HTTP ${response.status}）")
        val result = JSONObject(response.body)
        if (result.optInt("code", -1) == 401) throw Expired()
        if (result.optInt("code", -1) == 429) throw RateLimited()
        return result
    }

    private fun read(path: String, body: JSONObject, page: String = "/h5/pages/chooseVenue/chooseVenue"): JSONObject {
        if (venueToken.isBlank()) login()
        val response = try { post(path, body, venueToken, page) } catch (_: Expired) { login(); post(path, body, venueToken, page) }
        if (response.optInt("code", -1) != 0) throw SchoolException(response.optString("msg").ifBlank { "无法读取场馆信息" })
        return response
    }

    fun campuses(): List<VenueCampus> {
        if (school.isDemo) {
            val categories = mapOf(VenueSport.BADMINTON to listOf("demo-badminton"), VenueSport.GYM to listOf("demo-gym"))
            return listOf(VenueCampus("demo-east", "东丽校区", categories), VenueCampus("demo-ninghe", "宁河校区", categories))
        }
        val data = read("RelationBuildingV/GetBuildingTree", JSONObject().put("isPage", false).put("conditions", JSONObject())).optJSONArray("data")
            ?: throw SchoolException("学校未返回场馆分类")
        return data.objects().mapNotNull { node ->
            val name = node.optString("name").trim()
            val children = node.optJSONArray("Child")?.objects().orEmpty().filter { it.optInt("isDisabled") == 1 }
            val categories = VenueSport.entries.mapNotNull { sport ->
                val ids = children.filter { it.optString("name").contains(sport.category) }
                    .map { it.optString("id") }.filter { it.isNotBlank() }
                if (ids.isEmpty()) null else sport to ids
            }.toMap()
            if (node.optInt("isDisabled") == 1 && name.endsWith("校区") && categories.isNotEmpty()) VenueCampus(node.optString("id"), name, categories) else null
        }
    }

    fun availability(campus: VenueCampus, sport: VenueSport, date: String): List<VenuePlace> {
        if (school.isDemo) {
            val now = System.currentTimeMillis()
            val gym = sport == VenueSport.GYM
            val ninghe = campus.id == "demo-ninghe"
            val count = if (!gym) 3 else if (ninghe) 2 else 1
            val capacity = if (!gym) 1 else if (ninghe) 15 else 50
            val hours = if (!gym) (8..21).toList() else if (ninghe) (8..11).toList() + (13..20).toList() else (12..20).toList()
            val courts = (1..count).map { court ->
                val slots = hours.mapNotNull { hour ->
                    val minute = if (gym && ninghe) 30 else 0
                    val start = "%02d:%02d:00".format(hour, minute)
                    val end = if (minute == 0) "%02d:59:59".format(hour) else "%02d:%02d:00".format(hour + 1, minute)
                    val remaining = if (gym && court == 2 && hour == 15) 0 else capacity
                    parseVenueSlot(JSONObject().put("id", court * 100 + hour).put("spanBeginTime", start).put("spanEndTime", end)
                        .put("YYTime", "$date 00:00:00").put("orderType", if (!gym && court == 2 && hour == 15) 3 else 0)
                        .put("isDisabled", 1).put("placeApacityNO", remaining).put("syCount", capacity).put("bookingType", "1")
                        .put("price", 0).put("paymentMode", 0).put("isSelSeat", 0), date, 30, now)
                }
                val name = if (!gym) "${court}号场" else if (ninghe) "健身房$court" else "南院健身房"
                VenueCourt("demo-$court", name, slots)
            }
            val name = if (!gym) "羽毛球馆（演示）" else if (ninghe) "宁河健身房（演示）" else "南院健身房（演示）"
            return listOf(VenuePlace("demo-venue", name, campus.name, 30, courts))
        }
        val deadline = runCatching { read("SystemConf/GetSystemConfig", JSONObject()).optJSONObject("data")?.optInt("deadlineAdvance", -1) ?: -1 }.getOrDefault(-1)
        return campus.categories[sport].orEmpty().flatMap { category ->
            val data = read("RelationBuildingV/GetList", JSONObject().put("id", category.toLongOrNull() ?: category)).optJSONArray("data")
                ?: throw SchoolException("学校未返回场馆列表")
            data.objects().mapNotNull { it.optJSONObject("placeVenueInfo") }.filter {
                it.optInt("isDisabled") == 1 && it.optString("id").isNotBlank() && it.optString("venueName").isNotBlank()
            }.map { place ->
                val id = place.optString("id")
                val dataResult = runCatching { courts(id, date, deadline) }
                VenuePlace(id, place.optString("venueName"), place.optString("venueAddress"), deadline, dataResult.getOrDefault(emptyList()), dataResult.isFailure)
            }
        }
    }

    private fun courts(venue: String, date: String, deadline: Int): List<VenueCourt> {
        val data = read("ProjectSchedule/PSQueryByPage", JSONObject().put("placeVenueId", venue).put("timeDate", date)).optJSONArray("data")
            ?: throw SchoolException("学校未返回场地时段")
        val now = System.currentTimeMillis()
        return data.objects().filter { it.optString("timeDate").startsWith(date) }.map { court ->
            VenueCourt(court.optString("placeId"), court.optString("placeName"), court.optJSONArray("pTSLists")?.objects().orEmpty()
                .mapNotNull { parseVenueSlot(it, date, deadline, now) })
        }
    }

    fun book(selection: JSONObject, phone: String, stopAt: Long = Long.MAX_VALUE): VenueResult {
        if (school.isDemo) {
            val id = "demo-${demoOrders.size + 1}"
            val order = VenueOrder(id, selection.optString("venue"), "待核销", selection.optString("date"), id, false,
                1, formatBeijing(System.currentTimeMillis(), "yyyy-MM-dd HH:mm"))
            val slot = VenueOrderSlot(selection.optString("court"), selection.optString("date"), "${selection.optString("start")}–${selection.optString("end")}", "待核销")
            demoOrders.add(0, order to slot)
            return VenueResult("success", "演示预约成功", id, slot.court)
        }
        val date = selection.getString("date")
        val start = selection.getString("start")
        val end = selection.getString("end")
        val deadline = selection.optInt("deadline", -1)
        if (deadline < 0 || slotTime(date, end) - slotTime(date, start) != 3_600_000L) return VenueResult("failed", "请选择一个完整的一小时场次")
        val chosen = try {
            courts(selection.getString("venueId"), date, deadline).firstOrNull { it.id == selection.getString("courtId") }
                ?.slots?.firstOrNull { it.start == start && it.end == end && it.bookable && (it.id.toLongOrNull() ?: 0) > 0 }
        } catch (_: RateLimited) {
            return VenueResult("failed", "学校系统限制了请求频率，请稍后重试")
        } catch (e: Exception) {
            return VenueResult("failed", "未能读取场地状态，请检查网络后重试", retryable = e !is Expired)
        } ?: return VenueResult("failed", "所选场次暂不可预约", retryable = true)
        if (System.currentTimeMillis() >= stopAt) return VenueResult("failed", "预约执行时间已过")
        val body = JSONObject().put("bookingDay", date).put("bookingServe", "").put("payFun", 0).put("price", 0)
            .put("tel", phone).put("summary", "{\"remark\":\"\"}")
            .put("bookingList", JSONArray().put(JSONObject().put("id", chosen.id.toLong())))
        return try {
            val response = post("Order/Create", body, venueToken, "/h5/pages/order/orderCheck/orderCheck")
            val code = response.optInt("code", -1)
            val order = response.optJSONObject("data")
            when {
                code == 0 && order != null && order.optString("orderCode").isNotBlank() && order.optInt("payStatus") == 1 && order.optDouble("actualPrice", -1.0) == 0.0 ->
                    VenueResult("success", "预约成功", order.optString("orderCode"), selection.optString("court"))
                code == -1 || code == 0 -> VenueResult("uncertain", "预约结果待确认，请先核对预约记录")
                else -> VenueResult("failed", response.optString("msg").ifBlank { "学校未接受预约" }, retryable = code == 409)
            }
        } catch (_: Expired) { VenueResult("failed", "场馆会话已失效，请重新登录") }
        catch (_: RateLimited) { VenueResult("failed", "学校系统限制了请求频率，请稍后重试") }
        catch (_: Exception) { VenueResult("uncertain", "预约结果待确认，请先核对预约记录") }
    }

    fun orders(page: Int, archived: Boolean): Pair<List<VenueOrder>, Boolean> {
        if (school.isDemo) return (if (archived || page != 1) emptyList() else demoOrders.map { it.first }) to false
        val request = JSONObject().put("isPage", true).put("pageIndex", page).put("pageSize", 10).put("conditions", JSONObject().put("status", 0))
        val response = read(if (archived) "Order/GetOrderHisList" else "Order/GetOrderList", request, "/h5/pages/order/orderList/orderList")
        val data = response.optJSONObject("page") ?: throw SchoolException("无法读取预约记录")
        return data.optJSONArray("data")?.objects().orEmpty().map { order(it, archived || it.optBoolean("isStore")) } to (page < data.optInt("pageCount", page))
    }

    private fun order(item: JSONObject, archived: Boolean): VenueOrder {
        val statusCode = item.optInt("status", -1)
        val status = item.optString("statusC").ifBlank {
            when (statusCode) {
                1 -> "待核销"
                2 -> "已取消"
                else -> "状态待确认"
            }
        }
        return VenueOrder(item.optString("orderId"), item.optString("venueName"), status,
            item.optString("effectiveDate").ifBlank { item.optString("bookingDay") },
            item.optString("orderNo").ifBlank { item.optString("orderCode") }, archived, statusCode,
            item.optString("createTime").replace('T', ' ').take(16))
    }

    private fun rawOrder(id: String, archived: Boolean): JSONObject {
        val request = JSONObject().put("isPage", false).put("conditions", JSONObject().put("orderId", id))
        val data = read(if (archived) "Order/GetOrderDetailHisList" else "Order/GetOrderDetailList", request, "/h5/pages/order/orderDetail/orderDetail")
        val item = data.optJSONObject("page")?.optJSONArray("data")?.optJSONObject(0)
        if (item == null || item.optString("orderId") != id) throw SchoolException("无法读取预约详情")
        return item
    }

    private fun canCancel(item: JSONObject): Boolean {
        val slots = item.optJSONArray("bookingList")?.objects().orEmpty()
        return item.optInt("status") == 1 && venueTime(item.optString("orderCancelTimeZW")) > System.currentTimeMillis() &&
            slots.isNotEmpty() && slots.all { it.optInt("orderState", -1) == 1 }
    }

    fun orderDetail(order: VenueOrder): VenueOrderDetail {
        if (school.isDemo) {
            val slot = demoOrders.firstOrNull { it.first.id == order.id }?.second ?: throw SchoolException("未找到演示预约")
            return VenueOrderDetail(order, listOf(slot), !order.historical, !order.historical, false, "")
        }
        val item = rawOrder(order.id, order.archived)
        var started = false
        val slots = item.optJSONArray("bookingList")?.objects().orEmpty().map { slot ->
            val date = slot.optString("effectiveDate").ifBlank { item.optString("effectiveDate").ifBlank { item.optString("bookingDay") } }.take(10)
            val span = slot.optString("timeSpan")
            val begin = slotTime(date, span.split(Regex("\\s*[-–]\\s*")).firstOrNull().orEmpty())
            if (begin < 0 || begin <= System.currentTimeMillis()) started = true
            VenueOrderSlot(slot.optString("place"), date, span, slot.optString("orderStateC"))
        }
        val updated = order(item, order.archived)
        return VenueOrderDetail(updated, slots, !updated.historical && canCancel(item),
            !updated.historical, started, item.optString("orderCancelTimeZW"))
    }

    fun cancel(order: VenueOrder): VenueResult {
        if (order.historical) return VenueResult("failed", "此预约当前不可取消")
        if (school.isDemo) {
            val index = demoOrders.indexOfFirst { it.first.id == order.id && !it.first.historical }
            if (index < 0) return VenueResult("failed", "此预约当前不可取消")
            val (record, slot) = demoOrders[index]
            demoOrders[index] = record.copy(status = "个人取消", statusCode = 2) to slot.copy(status = "个人取消")
            return VenueResult("success", "演示预约已取消", order.code)
        }
        val item = rawOrder(order.id, false)
        if (!canCancel(item)) return VenueResult("failed", "此预约当前不可取消，请核对状态和最晚取消时间")
        return try {
            val response = post("Order/Cancel", JSONObject().put("orderId", item.get("orderId")), venueToken, "/h5/pages/order/orderDetail/orderDetail")
            when (response.optInt("code", -1)) {
                0 -> VenueResult("success", "预约已取消", order.code)
                -1 -> VenueResult("uncertain", "取消结果待确认，请刷新预约记录")
                else -> VenueResult("failed", response.optString("msg").ifBlank { "学校未接受取消请求" })
            }
        } catch (_: Exception) { VenueResult("uncertain", "取消结果待确认，请刷新预约记录") }
    }

    fun checkInCodes(id: String): List<VenueQr> {
        if (school.isDemo) return demoOrders.filter { it.first.id == id && !it.first.historical }.map {
            VenueQr(it.second.court, it.second.date, it.second.time.substringBefore('–'), it.second.time.substringAfter('–'), "演示入场码", System.currentTimeMillis() + 3_600_000)
        }
        val result = mutableListOf<VenueQr>()
        val seen = mutableSetOf<String>()
        var page = 1
        var pageCount = 1
        while (page <= pageCount) {
            val query = JSONObject().put("isPage", true).put("pageIndex", page).put("pageSize", 10)
                .put("conditions", JSONObject().put("beginTime", formatBeijing(System.currentTimeMillis(), "yyyy-MM-dd")))
            val data = read("Order/GetMyOrderDetailDto", query, "/h5/pages/appointment/appointment").optJSONObject("page")
                ?: throw SchoolException("无法读取入场码")
            val rows = data.optJSONArray("data")?.objects().orEmpty()
            if (rows.isEmpty()) break
            pageCount = maxOf(data.optInt("pageCount", 1), (data.optInt("count", 0) + 9) / 10)
            rows.filter { it.optString("orderId") == id }.forEach { row ->
                val date = row.optString("bookingDay").take(10)
                val window = row.optString("checkInFW").split(Regex("\\s*[-–]\\s*"), limit = 2)
                val expires = if (window.size == 2) venueTime("$date ${window[1]}") else -1
                val code = row.optString("bookingCode")
                if (date.length == 10 && expires > System.currentTimeMillis() && code.isNotBlank() && seen.add(code)) {
                    val end = slotTime(date, row.optString("spanEndTime"))
                    result += VenueQr(row.optString("place"), date, row.optString("spanBeginTime").take(5),
                        if (end >= 0) formatBeijing(end + 1000, "HH:mm") else "", code, expires)
                }
            }
            page++
        }
        return result
    }
}

private fun JSONArray.objects(): List<JSONObject> = (0 until length()).mapNotNull { optJSONObject(it) }
