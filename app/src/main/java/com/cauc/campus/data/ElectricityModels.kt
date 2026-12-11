package com.cauc.campus.data

import org.json.JSONObject

enum class StudentType { UNDERGRADUATE, POSTGRADUATE }
enum class MeterMode { SPLIT, SINGLE, BALANCE }

data class SchoolOption(val id: String, val name: String, val json: String) {
    fun objectValue(): JSONObject = JSONObject(json)

    companion object {
        fun from(value: JSONObject, idKey: String, nameKey: String): SchoolOption {
            val id = value.optString(idKey).ifBlank { value.optString(nameKey) }
            return SchoolOption(id, value.optString(nameKey).ifBlank { id }, value.toString())
        }
    }
}

data class RoomSelection(
    val area: SchoolOption,
    val building: SchoolOption,
    val floor: SchoolOption,
    val room: SchoolOption,
) {
    val mode: MeterMode
        get() = when {
            area.name.contains("宁河") -> MeterMode.BALANCE
            Regex("北[区苑]").containsMatchIn(area.name + building.name) &&
                Regex("(?:^|\\D)28(?:号?[楼栋幢]|号)?$").containsMatchIn(building.name.replace(" ", "")) -> MeterMode.SINGLE
            else -> MeterMode.SPLIT
        }

    val displayRoom: String
        get() = if (mode == MeterMode.SPLIT) room.name.replace(Regex("(空调|照明)$"), "") else room.name

    fun toJson(): String = JSONObject()
        .put("area", area.objectValue())
        .put("building", building.objectValue())
        .put("floor", floor.objectValue())
        .put("room", room.objectValue()).toString()

    companion object {
        fun fromJson(json: String): RoomSelection {
            val value = JSONObject(json)
            return RoomSelection(
                SchoolOption.from(value.getJSONObject("area"), "area", "areaname"),
                SchoolOption.from(value.getJSONObject("building"), "buildingid", "building"),
                SchoolOption.from(value.getJSONObject("floor"), "floorid", "floor"),
                SchoolOption.from(value.getJSONObject("room"), "roomid", "room"),
            )
        }
    }
}

data class MeterReading(val remain: Double, val free: Double?, val total: Double?, val unit: String) {
    companion object {
        fun parse(balance: String): MeterReading {
            fun value(label: String): Double? = Regex("$label\\s*[:：]?\\s*([+-]?\\d+(?:\\.\\d+)?)")
                .find(balance)?.groupValues?.get(1)?.toDoubleOrNull()
            value("剩余金额")?.let { return MeterReading(it, null, null, "元") }
            val remain = value("收费电量") ?: throw SchoolException("学校未返回宿舍剩余电量")
            return MeterReading(remain, value("免费电量"), value("累计电量"), "度")
        }
    }
}

data class ElectricityResult(val room: RoomSelection, val readings: Map<String, MeterReading>)
class SchoolException(message: String) : Exception(message)
