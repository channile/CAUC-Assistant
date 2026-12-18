package com.cauc.campus.data

import org.json.JSONObject
import java.text.ParsePosition
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

internal const val VENUE_WINDOW_MS = 5000L
internal val BEIJING: TimeZone = TimeZone.getTimeZone("Asia/Shanghai")

internal fun beijingTime(value: String, pattern: String): Long {
    val format = SimpleDateFormat(pattern, Locale.ROOT).apply { timeZone = BEIJING; isLenient = false }
    val position = ParsePosition(0)
    val parsed = format.parse(value, position)
    return if (parsed != null && position.index == value.length) parsed.time else -1
}

internal fun formatBeijing(time: Long, pattern: String): String =
    SimpleDateFormat(pattern, Locale.ROOT).apply { timeZone = BEIJING }.format(Date(time))

internal fun venueTime(value: String): Long {
    var text = value.trim().replace(' ', 'T').replace(Regex("\\.\\d+"), "")
    if (text.matches(Regex(".*[+-]\\d{4}$"))) text = text.dropLast(2) + ":" + text.takeLast(2)
    val zone = text.matches(Regex(".*(?:Z|[+-]\\d{2}:\\d{2})$"))
    val suffix = if (zone) "XXX" else ""
    return beijingTime(text, "yyyy-MM-dd'T'HH:mm:ss$suffix").takeIf { it >= 0 }
        ?: beijingTime(text, "yyyy-MM-dd'T'HH:mm$suffix")
}

internal fun slotTime(date: String, value: String): Long =
    if (value == "24:00" || value == "24:00:00") beijingTime(date, "yyyy-MM-dd").let { if (it < 0) -1 else it + 86_400_000 }
    else venueTime("$date $value")

internal fun venueTrigger(job: JSONObject, now: Long): Long {
    val date = job.getString("date")
    val trigger = beijingTime("$date ${job.getString("runTime")}", "yyyy-MM-dd HH:mm")
    val start = slotTime(date, job.getString("start"))
    val end = slotTime(date, job.getString("end"))
    val deadline = job.optInt("deadline", -1)
    val opens = job.optLong("opensAt", -1)
    require(deadline >= 0 && opens >= 0 && start >= 0 && end - start == 3_600_000L) { "无法确认场次预约规则" }
    require(trigger > now) { "执行时间已过，请重新选择" }
    require(trigger < start - deadline * 60_000L) { "执行时间须早于预约截止时间" }
    require(opens < trigger + VENUE_WINDOW_MS) { "执行时间过早，场次尚未开放" }
    return trigger
}

internal enum class VenueSport(val category: String) { BADMINTON("羽毛球"), GYM("健身房") }
internal data class VenueCampus(val id: String, val name: String, val categories: Map<VenueSport, List<String>>)
internal data class VenueSlot(
    val id: String, val start: String, val end: String, val state: String,
    val opensAt: Long, val firstTrigger: Long, val lastTrigger: Long,
    val bookable: Boolean, val schedulable: Boolean, val remaining: Int?,
)
internal data class VenueCourt(val id: String, val name: String, val slots: List<VenueSlot>)
internal data class VenueTimeRow(val start: String, val end: String, val slots: List<VenueSlot?>)
internal data class VenuePlace(val id: String, val name: String, val address: String, val deadline: Int, val courts: List<VenueCourt>, val error: Boolean = false) {
    // 读取场馆时按时间对齐各列，缺少时段的场地保留空位。
    val rows: List<VenueTimeRow> = run {
        val columns = courts.map { court -> court.slots.associateBy { it.start to it.end } }
        columns.flatMap { it.keys }.distinct().sortedBy { it.first }.map { time ->
            VenueTimeRow(time.first, time.second, columns.map { it[time] })
        }
    }
}
internal data class VenueSelection(val place: VenuePlace, val court: VenueCourt, val slot: VenueSlot, val date: String) {
    fun json(): JSONObject = JSONObject().put("venueId", place.id).put("venue", place.name)
        .put("courtId", court.id).put("court", court.name).put("date", date)
        .put("start", slot.start).put("end", slot.end).put("deadline", place.deadline).put("opensAt", slot.opensAt)
}
internal data class VenueOrder(
    val id: String, val venue: String, val status: String, val date: String, val code: String, val archived: Boolean,
    val statusCode: Int, val createdAt: String,
) {
    val historical: Boolean get() = archived || statusCode != 1 || status.contains("取消")
}
internal data class VenueOrderSlot(val court: String, val date: String, val time: String, val status: String)
internal data class VenueOrderDetail(val order: VenueOrder, val slots: List<VenueOrderSlot>, val canCancel: Boolean, val canShowQr: Boolean, val started: Boolean, val cancelUntil: String)
internal data class VenueQr(val court: String, val date: String, val start: String, val end: String, val code: String, val expiresAt: Long)
internal data class VenueResult(val status: String, val message: String, val code: String = "", val court: String = "", val retryable: Boolean = false)

internal fun parseVenueSlot(slot: JSONObject, date: String, deadline: Int, now: Long): VenueSlot? {
    val startAt = slotTime(date, slot.optString("spanBeginTime"))
    var endAt = slotTime(date, slot.optString("spanEndTime"))
    if (startAt < 0 || endAt <= startAt) return null
    if (endAt % 60_000 == 59_000L) endAt += 1000
    val start = formatBeijing(startAt, "HH:mm")
    val dayStart = beijingTime(date, "yyyy-MM-dd")
    val end = if (endAt == dayStart + 86_400_000) "24:00" else formatBeijing(endAt, "HH:mm")
    val opens = venueTime(slot.optString("YYTime"))
    val orderType = slot.optInt("orderType", -1)
    val cutoff = startAt - maxOf(deadline, 0) * 60_000L
    val state = when {
        slot.optInt("isDisabled") != 1 -> "停用"
        orderType == 2 -> "管理员占用"
        orderType == 3 -> "教学占用"
        endAt <= now -> "已结束"
        cutoff <= now -> "已截止"
        "1" !in slot.optString("bookingType").split(',') -> "手机不可约"
        orderType < 0 || opens < 0 -> "状态待确认"
        now < opens -> "未开放"
        slot.optInt("placeApacityNO") <= 0 -> "已占用"
        slot.optInt("syCount") <= 0 -> "暂无预约资格"
        deadline < 0 -> "规则待确认"
        else -> "可预约"
    }
    val singleFree = endAt - startAt == 3_600_000L && startAt % 60_000 == 0L &&
        slot.has("price") && slot.optDouble("price", -1.0) == 0.0 && slot.optInt("paymentMode", -1) == 0 && slot.optInt("isSelSeat", -1) == 0
    val first = ((maxOf(dayStart, opens - VENUE_WINDOW_MS + 1) + 59_999) / 60_000) * 60_000
    val last = ((cutoff - 1) / 60_000) * 60_000
    return VenueSlot(slot.optString("id"), start, end, state, opens, first, last,
        state == "可预约" && singleFree,
        singleFree && deadline >= 0 && state in listOf("可预约", "未开放") && last > now && first <= last && slot.optInt("syCount") > 0,
        if (slot.has("placeApacityNO")) slot.optInt("placeApacityNO") else null)
}
