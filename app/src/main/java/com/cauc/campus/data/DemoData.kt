package com.cauc.campus.data

import org.json.JSONObject

internal object DemoData {
    private fun option(id: String, name: String, idKey: String, nameKey: String) =
        SchoolOption.from(JSONObject().put(idKey, id).put(nameKey, name), idKey, nameKey)

    fun areas() = listOf(option("demo-area", "东丽校区", "area", "areaname"))
    fun buildings() = listOf(option("demo-building", "1号楼", "buildingid", "building"))
    fun floors() = listOf(option("demo-floor", "3层", "floorid", "floor"))
    fun rooms() = listOf(option("demo-room", "301", "roomid", "room"))
    fun room() = RoomSelection(areas().first(), buildings().first(), floors().first(), rooms().first())
    fun electricity(room: RoomSelection): ElectricityResult {
        val readings = when (room.mode) {
            MeterMode.SPLIT -> mapOf("照明" to MeterReading(23.6, 5.0, 128.0, "度"), "空调" to MeterReading(18.4, 0.0, 85.0, "度"))
            MeterMode.SINGLE -> mapOf("宿舍电量" to MeterReading(23.6, 5.0, 128.0, "度"))
            MeterMode.BALANCE -> mapOf("电费余额" to MeterReading(38.5, null, null, "元"))
        }
        return ElectricityResult(room, readings)
    }
}
