package com.cauc.campus

import android.content.Context
import com.cauc.campus.data.SchoolClient
import com.cauc.campus.data.SchoolException
import com.cauc.campus.data.VenueApi
import com.cauc.campus.data.VenueCampus
import com.cauc.campus.data.VenueOrder
import com.cauc.campus.data.VenueOrderDetail
import com.cauc.campus.data.VenuePlace
import com.cauc.campus.data.VenueQr
import com.cauc.campus.data.VenueSelection
import com.cauc.campus.data.VenueSport
import com.cauc.campus.data.formatBeijing
import com.cauc.campus.venue.VenueCalendar
import com.cauc.campus.venue.VenueTasks
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject

internal data class VenueState(
    val date: String = formatBeijing(System.currentTimeMillis(), "yyyy-MM-dd"),
    val sport: VenueSport = VenueSport.BADMINTON,
    val campuses: List<VenueCampus> = emptyList(), val campus: VenueCampus? = null,
    val places: List<VenuePlace> = emptyList(), val selected: VenueSelection? = null,
    val phone: String = "", val busy: Boolean = false, val message: String? = null,
    val bookingSuccess: String? = null,
    val task: String = "", val taskPending: Boolean = false, val taskRunning: Boolean = false,
    val orderCheckRequired: Boolean = false,
    val orders: List<VenueOrder> = emptyList(),
    val liveOrderPage: Int = 0, val liveOrdersHaveMore: Boolean = true,
    val archiveOrderPage: Int = 0, val archiveOrdersHaveMore: Boolean = true,
    val detail: VenueOrderDetail? = null,
    val codes: List<VenueQr>? = null,
) {
    fun hasMoreOrders(history: Boolean): Boolean = liveOrdersHaveMore || (history && archiveOrdersHaveMore)
}

internal class VenueController(private val context: Context, private val school: SchoolClient, private val sid: String,
    private val scope: CoroutineScope, loadCampusesInitially: Boolean = true) {
    val isDemo = school.isDemo
    private val api: VenueApi = school.venueApi()
    private val mutable = MutableStateFlow(VenueState(phone = if (isDemo) "13800000000" else ""))
    val state = mutable.asStateFlow()

    init {
        if (!isDemo) scope.launch(Dispatchers.IO) {
            val saved = VenueTasks.phone(context, sid)
            if (saved.isNotEmpty()) mutable.update { if (it.phone.isEmpty()) it.copy(phone = saved) else it }
        }
        if (loadCampusesInitially) loadCampuses()
    }

    private fun <T> request(block: () -> T, onSuccess: (T) -> Unit) {
        if (state.value.busy) return
        mutable.update { it.copy(busy = true, message = null, bookingSuccess = null) }
        scope.launch {
            try { onSuccess(withContext(Dispatchers.IO) { block() }) }
            catch (e: Exception) { mutable.update { it.copy(message = when (e) {
                is SchoolException, is IllegalArgumentException, is IllegalStateException -> e.message ?: "操作失败，请重试"
                else -> "无法连接场馆系统，请检查网络后重试"
            }) } }
            finally { mutable.update { it.copy(busy = false) } }
        }
    }

    fun loadCampuses() = request({
        val current = state.value
        val campuses = api.campuses()
        val available = campuses.filter { current.sport in it.categories }
        val campus = available.firstOrNull { it.id == current.campus?.id } ?: available.firstOrNull()
        val places = runCatching { if (campus == null) emptyList() else api.availability(campus, current.sport, current.date) }
        Triple(campuses, campus, places)
    }) { (campuses, campus, places) ->
        // 首屏一次更新校区和场次，场次读取失败时仍可切换校区。
        mutable.update { it.copy(campuses = campuses, campus = campus, places = places.getOrDefault(emptyList()), selected = null,
            message = if (campus == null) "暂无${it.sport.category}场馆" else null) }
        places.getOrThrow()
    }
    fun sport(value: VenueSport) {
        val current = state.value
        if (current.busy || current.sport == value) return
        val campuses = current.campuses.filter { value in it.categories }
        val campus = campuses.firstOrNull { it.id == current.campus?.id } ?: campuses.firstOrNull()
        mutable.update { it.copy(sport = value, campus = campus, places = emptyList(), selected = null,
            message = if (campus == null && current.campuses.isNotEmpty()) "暂无${value.category}场馆" else null) }
        if (campus != null) refresh() else if (current.campuses.isEmpty()) loadCampuses()
    }
    fun campus(value: VenueCampus) {
        if (state.value.busy) return
        mutable.update { it.copy(campus = value, places = emptyList(), selected = null) }
        refresh()
    }
    fun date(value: String) {
        if (state.value.busy) return
        mutable.update { it.copy(date = value, places = emptyList(), selected = null) }
        refresh()
    }
    fun refresh() {
        val current = state.value
        val campus = current.campus ?: run { loadCampuses(); return }
        request({ api.availability(campus, current.sport, current.date) }) { places -> mutable.update { it.copy(places = places, selected = null) } }
    }
    fun select(value: VenueSelection) {
        if (state.value.busy || (!value.slot.bookable && !value.slot.schedulable)) return
        mutable.update { it.copy(selected = if (it.selected == value) null else value, message = null, bookingSuccess = null) }
    }
    fun phone(value: String) = mutable.update { it.copy(phone = value) }
    fun submit(scheduled: Boolean, runTime: String, calendar: Boolean) {
        val current = state.value
        val selection = current.selected ?: return
        if (!isDemo && VenueTasks.orderCheckRequired(context, sid)) { mutable.update { it.copy(orderCheckRequired = true, message = "预约结果待确认，请先查看我的预约") }; return }
        val phone = current.phone.trim()
        if (!phone.matches(Regex("1[0-9]{10}"))) { mutable.update { it.copy(message = "请输入有效的联系电话") }; return }
        if (scheduled && !selection.slot.schedulable || !scheduled && !selection.slot.bookable) return
        val booking = selection.json().put("sid", sid).put("calendar", calendar)
        if (isDemo && scheduled) {
            val job = booking.put("runTime", runTime)
            val validation = runCatching { com.cauc.campus.data.venueTrigger(job, System.currentTimeMillis()) }
            mutable.update { it.copy(message = validation.exceptionOrNull()?.message ?: "演示定时预约已设置，不会实际执行",
                task = if (validation.isSuccess) "演示任务 · ${selection.date} $runTime · ${selection.court.name}" else it.task,
                taskPending = validation.isSuccess || it.taskPending, selected = if (validation.isSuccess) null else it.selected) }
            return
        }
        request({
            if (!isDemo) VenueTasks.rememberPhone(context, sid, phone)
            if (scheduled) {
                booking.put("runTime", runTime)
                VenueTasks.schedule(context, booking, JSONObject().put("phone", phone).put("session", school.venueSession()).put("venueToken", api.savedToken()))
                "定时预约已设置" to false
            } else {
                val result = api.book(booking, phone)
                if (!isDemo && result.status == "uncertain") VenueTasks.requireOrderCheck(context, sid)
                val message = if (!isDemo && result.status == "success" && calendar && !VenueCalendar.add(context, booking, result))
                    "预约成功，未能添加到日历" else result.message
                message to (result.status == "success")
            }
        }) { (message, success) ->
            mutable.update {
                if (success) it.copy(bookingSuccess = message, selected = null)
                else it.copy(message = message, selected = null)
            }
            refreshTask()
        }
    }

    fun refreshTask() {
        if (isDemo) return
        scope.launch(Dispatchers.IO) { readTask() }
    }

    private fun readTask() {
        val task = runCatching { VenueTasks.status(context, sid) }.getOrNull() ?: return
        val status = task.optString("status")
        val result = task.optString("message")
        val description = if (status.isBlank()) "" else "${task.optString("venue")} · ${task.optString("court")}\n${task.optString("date")} ${task.optString("start")}–${task.optString("end")}\n北京时间 ${task.optString("runTime")} · $result"
        mutable.update { it.copy(task = description, taskPending = status == "pending", taskRunning = status == "running",
            bookingSuccess = if (status == "success" && (it.taskPending || it.taskRunning)) result else it.bookingSuccess,
            orderCheckRequired = VenueTasks.orderCheckRequired(context, sid)) }
    }
    fun cancelTask() {
        if (isDemo) { mutable.update { it.copy(task = "", taskPending = false, message = "演示定时预约已取消") }; return }
        runCatching { VenueTasks.cancel(context, sid) }.onFailure { mutable.update { state -> state.copy(message = "无法取消定时预约") } }
        refreshTask()
    }
    fun refreshOrders(history: Boolean) {
        if (state.value.busy) return
        mutable.update { it.copy(orders = emptyList(), liveOrderPage = 0, liveOrdersHaveMore = true,
            archiveOrderPage = 0, archiveOrdersHaveMore = true, detail = null, codes = null, message = null) }
        loadOrders(history)
    }

    fun showOrders(history: Boolean) {
        val current = state.value
        if ((history && current.archiveOrderPage == 0) ||
            (current.orders.none { it.historical == history } && current.hasMoreOrders(history))) loadOrders(history)
    }

    fun loadOrders(history: Boolean) {
        val current = state.value
        if (current.busy || !current.hasMoreOrders(history)) return
        val visibleCount = current.orders.count { it.historical == history }
        request({
            do {
                if (state.value.liveOrdersHaveMore) loadOrderPage(archived = false)
                if (history && state.value.archiveOrdersHaveMore) loadOrderPage(archived = true)
            } while (state.value.hasMoreOrders(history) &&
                state.value.orders.count { it.historical == history } <= visibleCount)
        }) { }
    }

    private fun loadOrderPage(archived: Boolean) {
        val current = state.value
        val page = (if (archived) current.archiveOrderPage else current.liveOrderPage) + 1
        val (orders, more) = api.orders(page, archived)
        if (!isDemo && !archived && page == 1) VenueTasks.clearOrderCheck(context, sid)
        mutable.update {
            val combined = (it.orders + orders).associateBy(VenueOrder::id).values.toList()
            if (archived) it.copy(orders = combined, archiveOrderPage = page, archiveOrdersHaveMore = more)
            else it.copy(orders = combined, liveOrderPage = page, liveOrdersHaveMore = more,
                orderCheckRequired = !isDemo && VenueTasks.orderCheckRequired(context, sid))
        }
    }

    fun detail(order: VenueOrder) = request({ api.orderDetail(order) }) { detail ->
        mutable.update { it.copy(detail = detail, codes = null) }
    }
    fun closeDetail() = mutable.update { it.copy(detail = null, codes = null, message = null) }
    fun closeOrders() {
        mutable.update { it.copy(detail = null, codes = null, message = null) }
        refreshTask()
    }
    fun codes() {
        val detail = state.value.detail ?: return
        request({ api.checkInCodes(detail.order.id) }) { codes -> mutable.update { it.copy(codes = codes) } }
    }
    fun cancelOrder() {
        val detail = state.value.detail?.takeIf { it.canCancel } ?: return
        val order = detail.order
        request({
            val result = api.cancel(order)
            if (!isDemo && result.status == "success") VenueCalendar.remove(context, result.code)
            result
        }) { result ->
            mutable.update { current ->
                if (result.status == "success") current.copy(message = result.message, detail = null, codes = null,
                    orders = current.orders.map { if (it.id == order.id) it.copy(status = "个人取消", statusCode = 2) else it })
                else current.copy(message = result.message)
            }
        }
    }
}
