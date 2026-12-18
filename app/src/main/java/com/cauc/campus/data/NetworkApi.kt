package com.cauc.campus.data

import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.URLEncoder

internal data class NetworkStatus(val onCampus: Boolean, val online: Boolean, val ip: String)
internal data class NetworkFlow(val leftMb: Double, val usedMb: Double?, val description: String)
internal data class NetworkDevice(val sessionId: String, val name: String, val type: String, val ip: String, val mac: String, val loginTime: String, val seconds: Long)
internal data class NetworkLog(val loginTime: Long, val logoutTime: Long, val minutes: Long, val flowMb: Double, val ip: String)
internal data class NetworkLogPage(val total: Int, val records: List<NetworkLog>, val hasMore: Boolean)
internal data class NetworkAction(val ok: Boolean, val message: String)
internal class NetworkCaptcha(val image: ByteArray) : Exception("请输入验证码")

internal class NetworkApi(private val school: SchoolClient, private val sid: String, private val password: String, private val demo: Boolean = false) {
    private var selfReady = false
    private var checkcode = ""
    private var captchaPending = false
    private var demoOnline = true
    private val demoDevices = mutableListOf(NetworkDevice("demo-1", "演示手机", "手机", "10.0.0.8", "00:11:22:33:44:55", "09:30", 3600))
    private val gateway = "http://[2001:da8:a012:ff09::3]:9002"
    private fun encode(value: String) = URLEncoder.encode(value, "UTF-8")
    private fun form(vararg fields: Pair<String, String>) = fields.joinToString("&") { "${encode(it.first)}=${encode(it.second)}" }

    private fun jsonp(response: HttpResponse): JSONObject {
        if (response.status != 200) throw SchoolException("校园网服务暂不可用")
        val text = response.body.trim()
        val value = if (text.startsWith("{")) text else text.substringAfter('(', "").substringBeforeLast(')', "")
        return try { JSONObject(value) } catch (_: Exception) { throw SchoolException("校园网未返回认证状态") }
    }

    fun status(): NetworkStatus {
        if (demo) return NetworkStatus(true, demoOnline, "10.0.0.8")
        return try {
            val result = jsonp(school.campusNetworkRequest("http://192.168.100.200/drcom/chkstatus?callback=dr1002&jsVersion=4.1.3&v=${System.currentTimeMillis()}&lang=zh"))
            NetworkStatus(true, result.optString("result") == "1", result.optString("v46ip"))
        } catch (_: Exception) { NetworkStatus(false, false, "") }
    }

    private fun portalHost(): String {
        val response = runCatching { school.campusNetworkRequest("$gateway/") }.getOrNull()
        val location = response?.header("Location").orEmpty()
        return Regex("https?://([0-9.]+)").find(location)?.groupValues?.get(1) ?: "192.168.100.200"
    }

    fun loginCampus(): NetworkAction {
        if (demo) { demoOnline = true; return NetworkAction(true, "演示校园网已登录") }
        if (sid.isBlank() || password.isBlank()) throw SchoolException("请重新登录后认证校园网")
        val host = portalHost()
        val ipv6 = runCatching { Regex("iv6=([0-9a-fA-F:]{10,})").find(school.campusNetworkRequest("$gateway/iv6").body)?.groupValues?.get(1).orEmpty() }.getOrDefault("")
        val query = form("callback" to "dr1003", "DDDDD" to sid, "upass" to password, "0MKKey" to "123456", "R1" to "0",
            "R2" to "", "R3" to "0", "R6" to "1", "para" to "00", "v6ip" to ipv6,
            "terminal_type" to "2", "lang" to "zh-cn", "jsVersion" to "4.1.3", "v" to System.currentTimeMillis().toString())
        val first = runCatching { jsonp(school.campusNetworkRequest("http://$host/drcom/login?$query")) }.getOrNull()
        if (first?.optString("result") == "1") return NetworkAction(true, first.optString("msg").ifBlank { "校园网登录成功" })
        val ip = runCatching {
            val html = school.campusNetworkRequest("http://192.168.100.200/1.htm").body
            Regex("(?:v4ip|lip)='([0-9.]+)'").find(html)?.groupValues?.get(1).orEmpty()
        }.getOrDefault("")
        val alternate = form("callback" to "dr1003", "login_method" to "1", "user_account" to ",0,$sid", "user_password" to password,
            "wlan_user_ip" to ip, "wlan_user_ipv6" to "", "wlan_user_mac" to "000000000000", "wlan_ac_ip" to "", "wlan_ac_name" to "",
            "jsVersion" to "4.1.3", "terminal_type" to "1", "lang" to "zh-cn", "v" to System.currentTimeMillis().toString())
        val result = jsonp(school.campusNetworkRequest("http://$host:801/eportal/portal/login?$alternate"))
        return NetworkAction(result.optString("result") == "1", result.optString("msg").ifBlank { if (result.optString("result") == "1") "校园网登录成功" else "校园网认证失败" })
    }

    fun logoutCampus(): NetworkAction {
        if (demo) { demoOnline = false; return NetworkAction(true, "演示校园网已注销") }
        val host = portalHost()
        val first = runCatching { jsonp(school.campusNetworkRequest("http://$host/drcom/logout?callback=dr1002&jsVersion=4.1.3&v=${System.currentTimeMillis()}&lang=zh")) }.getOrNull()
        if (first?.optString("result") == "1") return NetworkAction(true, "校园网已注销")
        val query = form("callback" to "dr1002", "user_account" to ",0,$sid", "wlan_user_ip" to "", "wlan_user_mac" to "", "jsVersion" to "4.1.3", "v" to System.currentTimeMillis().toString())
        val result = jsonp(school.campusNetworkRequest("http://$host:801/eportal/portal/logout?$query"))
        return NetworkAction(result.optString("result") == "1", result.optString("msg").ifBlank { "请刷新校园网状态" })
    }

    private fun captcha(): Nothing {
        captchaPending = true
        val response = school.selfRequest("/Self/login/randomCode?t=${System.currentTimeMillis()}")
        if (response.status != 200 || response.bytes.isEmpty()) throw SchoolException("无法读取验证码，请重试")
        throw NetworkCaptcha(response.bytes)
    }

    private fun ensureSelf(code: String? = null) {
        if (selfReady && code == null) return
        if (sid.isBlank() || password.isBlank()) throw SchoolException("请重新登录后使用校园网自助服务")
        if (!captchaPending || code == null) {
            val page = school.selfRequest("/Self/login/?302=LI")
            if (page.status != 200) throw SchoolException("校园网自助服务暂不可用")
            if (page.body.contains("getOnlineList") || page.body.contains("OnlineLis10Big")) { selfReady = true; return }
            checkcode = Regex("name=[\"']checkcode[\"']\\s+value=[\"']([^\"']*)", RegexOption.IGNORE_CASE).find(page.body)?.groupValues?.get(1).orEmpty()
            val random = Regex("<div\\s+class=[\"']([^\"']*)[\"'][^>]*id=[\"']randomDiv", RegexOption.IGNORE_CASE).find(page.body)?.groupValues?.get(1)
            if (random != null && !random.contains("hide")) captcha()
            school.selfRequest("/Self/login/randomCode?t=${System.currentTimeMillis()}")
        }
        val body = form("foo" to "", "bar" to "", "checkcode" to checkcode, "account" to sid, "password" to password,
            "code" to code.orEmpty(), "submit" to "登 录")
        val response = school.selfRequest("/Self/login/verify", "POST", body)
        if (response.status in 300..399 || response.status == 200 && (response.body.contains("getOnlineList") || response.body.contains("OnlineLis10Big"))) {
            selfReady = true; captchaPending = false; return
        }
        val random = Regex("<div\\s+class=[\"']([^\"']*)[\"'][^>]*id=[\"']randomDiv", RegexOption.IGNORE_CASE).find(response.body)?.groupValues?.get(1)
        if (response.body.contains("验证码") || random != null && !random.contains("hide")) captcha()
        throw SchoolException("校园网自助服务登录失败，请检查账号或稍后重试")
    }

    fun solveCaptcha(code: String) { ensureSelf(code.trim()) }

    fun overview(): Pair<Result<NetworkFlow>, Result<List<NetworkDevice>>> {
        if (!demo) ensureSelf()
        val devices = runCatching { devices() }
        val error = devices.exceptionOrNull()
        val flow = if (error is NetworkCaptcha) Result.failure(error) else runCatching { flow() }
        return flow to devices
    }

    fun flow(): NetworkFlow {
        if (demo) return NetworkFlow(12500.0, 2500.0, "演示套餐")
        ensureSelf()
        val response = school.selfRequest("/Self/dashboard")
        val html = response.body
        fun number(key: String): Double? = Regex("[\"']?$key[\"']?\\s*[:=]\\s*['\"]?(-?[\\d.]+)").find(html)?.groupValues?.get(1)?.toDoubleOrNull()
        val left = number("leftFlow") ?: run {
            if (!html.contains("getOnlineList") && !html.contains("OnlineLis10Big")) selfReady = false
            throw SchoolException("学校未返回剩余流量，请重试")
        }
        val description = Regex("userGroupDescription[\"']?\\s*[:=]\\s*(['\"])(.*?)\\1", RegexOption.DOT_MATCHES_ALL)
            .find(html)?.groupValues?.get(2).orEmpty().trim()
        return NetworkFlow(left, number("useFlow"), description)
    }

    fun devices(): List<NetworkDevice> {
        if (demo) return demoDevices.toList()
        ensureSelf()
        val response = school.selfRequest("/Self/dashboard/getOnlineList")
        val data = try { JSONArray(response.body) } catch (_: Exception) { selfReady = false; throw SchoolException("无法读取在线设备，请重试") }
        return (0 until data.length()).mapNotNull { index -> data.optJSONObject(index)?.let { item ->
            NetworkDevice(item.optString("sessionId").ifBlank { item.optString("sessionid").ifBlank { item.optString("session_id") } },
                item.optString("hostName"), item.optString("terminalType").removePrefix("#"), item.optString("ip"), item.optString("mac"),
                item.optString("loginTime"), item.optLong("useTime"))
        } }
    }

    fun offline(device: NetworkDevice): NetworkAction {
        if (demo) { demoDevices.removeAll { it.sessionId == device.sessionId }; return NetworkAction(true, "演示设备已下线") }
        ensureSelf()
        if (device.sessionId.isBlank()) throw SchoolException("该设备不支持下线")
        return try {
            val response = school.selfRequest("/Self/dashboard/tooffline?sessionid=${encode(device.sessionId)}")
            val data = JSONObject(response.body)
            NetworkAction(data.optBoolean("success"), data.optString("message").ifBlank { data.optString("msg") }.ifBlank {
                if (data.optBoolean("success")) "设备已下线" else "学校未确认设备下线，请刷新后查看"
            })
        } catch (_: Exception) { NetworkAction(false, "下线结果待确认，请刷新设备列表") }
    }

    fun history(from: String, to: String, offset: Int): NetworkLogPage {
        if (demo) {
            val now = System.currentTimeMillis()
            return NetworkLogPage(1, if (offset == 0) listOf(NetworkLog(now - 7_200_000, now - 3_600_000, 60, 320.0, "10.0.0.8")) else emptyList(), false)
        }
        ensureSelf()
        val query = form("limit" to "20", "offset" to offset.toString(), "startTime" to from, "endTime" to to, "search" to "", "sort" to "", "order" to "")
        val response = school.selfRequest("/Self/bill/getUserOnlineLog?$query")
        val data = try { JSONObject(response.body) } catch (_: Exception) { selfReady = false; throw SchoolException("无法读取上网记录，请重试") }
        val rows = data.optJSONArray("rows") ?: throw SchoolException("学校未返回上网记录")
        val records = (0 until rows.length()).mapNotNull { index -> rows.optJSONObject(index)?.let { item ->
            val user = item.optString("userName")
            if (user.isNotBlank() && user != sid) throw SchoolException("学校返回的账号不匹配，请重新登录")
            NetworkLog(item.optLong("loginTime"), item.optLong("logoutTime"), item.optLong("time"), item.optDouble("flow", 0.0), item.optString("userIp"))
        } }
        val total = data.optInt("total", records.size)
        return NetworkLogPage(total, records, offset + records.size < total)
    }
}
