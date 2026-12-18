package com.cauc.campus.data

import android.util.Base64
import org.json.JSONObject
import java.io.IOException
import java.math.BigDecimal
import java.math.BigInteger
import java.net.CookieManager
import java.net.CookiePolicy
import java.net.HttpCookie
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.net.URLDecoder
import java.net.URLEncoder
import java.security.KeyFactory
import java.security.spec.RSAPublicKeySpec
import java.util.UUID
import javax.crypto.Cipher

internal data class HttpResponse(val status: Int, val body: String, val headers: Map<String, List<String>>, val bytes: ByteArray = body.toByteArray(Charsets.UTF_8)) {
    fun header(name: String): String? = headers.entries.firstOrNull { it.key.equals(name, true) }?.value?.firstOrNull()
}

internal interface SchoolTransport {
    fun request(url: String, method: String = "GET", headers: Map<String, String> = emptyMap(), body: String? = null): HttpResponse
    fun clear()
}

internal fun shareElectricitySession(cookies: CookieManager, uri: URI) {
    val session = cookies.cookieStore.get(uri).firstOrNull { it.name.equals("JSESSIONID", true) } ?: return
    val rootCookie = HttpCookie(session.name, session.value).apply {
        path = "/"
        secure = session.secure
        version = 0
    }
    cookies.cookieStore.add(uri, rootCookie)
}

internal class UrlConnectionTransport : SchoolTransport {
    private val cookies = CookieManager(null, CookiePolicy.ACCEPT_ALL)

    override fun clear() = cookies.cookieStore.removeAll().let { Unit }

    override fun request(url: String, method: String, headers: Map<String, String>, body: String?): HttpResponse {
        val uri = URI(url)
        val connection = URL(url).openConnection() as HttpURLConnection
        try {
            connection.instanceFollowRedirects = false
            connection.connectTimeout = 8000
            connection.readTimeout = 15000
            connection.requestMethod = method
            val extraCookies = headers.entries.firstOrNull { it.key.equals("Cookie", true) }?.value.orEmpty()
            val explicitNames = extraCookies.split(';').map { it.substringBefore('=').trim() }.filter { it.isNotEmpty() }.toSet()
            val savedCookies = cookies.get(uri, emptyMap())["Cookie"].orEmpty().flatMap { it.split(';') }
                .map { it.trim() }.filter { it.isNotEmpty() && it.substringBefore('=').trim() !in explicitNames }.joinToString("; ")
            val cookie = listOf(savedCookies, extraCookies).filter { it.isNotBlank() }.joinToString("; ")
            if (cookie.isNotEmpty()) connection.setRequestProperty("Cookie", cookie)
            for ((key, value) in headers) if (!key.equals("Cookie", true)) connection.setRequestProperty(key, value)
            if (body != null) {
                connection.doOutput = true
                connection.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            }
            val status = connection.responseCode
            val responseHeaders = connection.headerFields.filterKeys { it != null }.mapKeys { it.key!! }
            cookies.put(uri, responseHeaders)
            if (uri.path == "/web/common/checkEle.html") shareElectricitySession(cookies, uri)
            val stream = if (status >= 400) connection.errorStream else connection.inputStream
            val bytes = stream?.use { it.readBytes() } ?: byteArrayOf()
            return HttpResponse(status, bytes.toString(Charsets.UTF_8), responseHeaders, bytes)
        } finally {
            connection.disconnect()
        }
    }
}

internal class SchoolClient(
    private val transport: SchoolTransport = UrlConnectionTransport(),
    private var vpnToken: String? = null,
    private var token: String? = null,
    val isDemo: Boolean = false,
) {
    private var studentId: String = ""
    private var loginPassword: String = ""
    private var selfVpnToken: String? = null
    private var selfViaVpn = false
    private var academicVpnToken: String? = null
    private var academicViaVpn = false
    private var account: String? = null
    private var electricitySessionAt = 0L
    private var demoCardLost = false

    fun venueApi(existingToken: String = ""): VenueApi = VenueApi(this, token ?: throw SchoolException("请重新登录"), existingToken)
    fun networkApi(): NetworkApi = NetworkApi(this, studentId, loginPassword, isDemo)
    fun academicApi(type: StudentType): AcademicApi = when {
        isDemo && type == StudentType.UNDERGRADUATE -> DemoUndergraduateApi()
        isDemo -> DemoGraduateApi()
        type == StudentType.UNDERGRADUATE -> UndergraduateApi(this, studentId)
        else -> GraduateApi(this, studentId, loginPassword)
    }

    fun venueSession(): JSONObject = JSONObject().put("portalToken", token ?: throw SchoolException("请重新登录"))
        .put("vpnToken", vpnToken.orEmpty())

    internal fun venueRequest(url: String, method: String = "GET", headers: Map<String, String> = emptyMap(), body: String? = null) =
        send(url, method, headers, body)

    internal fun shuttleLoginCode(): String = token ?: throw SchoolException("请重新登录")

    internal fun portalAppEntry(appId: Int): URI? {
        val auth = token ?: throw SchoolException("请重新登录")
        val query = form("appId" to appId.toString(), "type" to "app", "nodeId" to (-appId).toString(), "synjones-auth" to auth)
        val url = "https://ec.cauc.edu.cn/berserker-base/redirect?$query"
        val response = send(url, headers = mapOf("synjones-auth" to "bearer $auth", "synAccessSource" to "app",
            "X-Requested-With" to "com.synjones.xuepay.cauc", "Cookie" to "synjones-auth=${encode(auth)}"))
        if (response.status == 401) throw SchoolException("学校门户会话已失效，请重新登录")
        return response.header("Location")?.takeIf { response.status in 300..399 }?.let { URI(url).resolve(it) }
    }

    internal fun campusH5Request(url: String, headers: Map<String, String>, body: JSONObject): HttpResponse {
        val auth = token ?: throw SchoolException("请重新登录")
        return send(url, "POST", headers + ("Cookie" to "synjones-auth=${encode(auth)}"), body.toString())
    }

    internal fun campusNetworkRequest(url: String) = transport.request(url)

    internal fun renewAcademicVpn() {
        if (studentId.isBlank() || loginPassword.isBlank()) throw SchoolException("请重新登录后访问本科教务")
        academicVpnToken = loginWebVpn(studentId, loginPassword)
        academicViaVpn = true
    }

    internal fun academicRequest(url: String, method: String = "GET", headers: Map<String, String> = emptyMap(), body: String? = null,
        allowVpnFallback: Boolean = method == "GET"): HttpResponse {
        val uri = URI(url)
        fun request(): HttpResponse {
            val isAcademicHost = uri.host.equals("jwgl.cauc.edu.cn", true) || uri.host.equals("yjsgl.cauc.edu.cn", true)
            val mapped = if (academicViaVpn && isAcademicHost) {
                val port = if (uri.port != -1) uri.port else if (uri.scheme == "https") 443 else 80
                val host = uri.host.replace("-", "--").replace('.', '-')
                "https://${uri.scheme}-$host-$port.webvpn.cauc.edu.cn${uri.rawPath.orEmpty()}" + (uri.rawQuery?.let { "?$it" } ?: "")
            } else url
            val mappedUri = URI(mapped)
            val mappedHost = mappedUri.host.orEmpty()
            val viaVpn = mappedHost == "webvpn.cauc.edu.cn" || mappedHost.endsWith(".webvpn.cauc.edu.cn")
            if (viaVpn && academicVpnToken == null) academicVpnToken = vpnToken ?: selfVpnToken ?: loginWebVpn(studentId, loginPassword)
            val cookie = listOf(headers.entries.firstOrNull { it.key.equals("Cookie", true) }?.value.orEmpty(),
                if (viaVpn) "webvpn-token=${academicVpnToken.orEmpty()}" else "").filter { it.isNotBlank() }.joinToString("; ")
            val origin = "${mappedUri.scheme}://${mappedUri.rawAuthority}"
            val finalHeaders = headers.filterKeys { !it.equals("Cookie", true) }.mapValues { (name, value) ->
                if (viaVpn && (name.equals("Origin", true) || name.equals("Referer", true)))
                    value.replace("https://yjsgl.cauc.edu.cn", origin).replace("http://jwgl.cauc.edu.cn", origin)
                else value
            } + if (cookie.isBlank()) emptyMap() else mapOf("Cookie" to cookie)
            return transport.request(mapped, method, finalHeaders, body)
        }
        return try { request() } catch (error: IOException) {
            if (academicViaVpn || !allowVpnFallback) throw error
            academicVpnToken = vpnToken ?: selfVpnToken ?: loginWebVpn(studentId, loginPassword)
            academicViaVpn = true
            request()
        }
    }

    internal fun selfRequest(path: String, method: String = "GET", body: String? = null): HttpResponse {
        fun request(): HttpResponse {
            val base = if (selfViaVpn) "https://https-www-cauc-edu-cn-443.webvpn.cauc.edu.cn" else "https://www.cauc.edu.cn"
            val headers = mutableMapOf("Referer" to "$base/Self/login/?302=LI", "Origin" to base)
            if (body != null) headers["Content-Type"] = "application/x-www-form-urlencoded"
            if (selfViaVpn) headers["Cookie"] = "webvpn-token=${selfVpnToken.orEmpty()}"
            return transport.request(base + path, method, headers, body)
        }
        if (selfViaVpn) return request()
        val direct = try { request() } catch (_: IOException) { null }
        if (method != "GET" || direct != null && direct.status < 400 && !direct.body.contains("浏览器兼容性")) {
            return direct ?: throw IOException("自助服务暂不可用")
        }
        selfVpnToken = vpnToken ?: loginWebVpn(studentId, loginPassword)
        selfViaVpn = true
        return request()
    }

    fun login(studentId: String, password: String) {
        transport.clear()
        this.studentId = studentId
        this.loginPassword = password
        token = null
        account = null
        electricitySessionAt = 0L
        vpnToken = null
        val response = try {
            beginPortalLogin(studentId, password)
        } catch (e: IOException) {
            transport.clear()
            vpnToken = loginWebVpn(studentId, password)
            beginPortalLogin(studentId, password)
        }
        token = finishPortalLogin(response)
        selfVpnToken = vpnToken
        selfViaVpn = vpnToken != null
        academicVpnToken = vpnToken
        academicViaVpn = vpnToken != null
    }

    fun areas(): List<SchoolOption> = if (isDemo) DemoData.areas() else options(elec("query_elec_area"), "areatab", "area", "areaname")

    fun buildings(area: SchoolOption): List<SchoolOption> =
        if (isDemo) DemoData.buildings() else options(elec("query_elec_building", area, "area" to area), "buildingtab", "buildingid", "building")

    fun floors(area: SchoolOption, building: SchoolOption): List<SchoolOption> =
        if (isDemo) DemoData.floors() else options(elec("query_elec_floor", area, "area" to area, "building" to building), "floortab", "floorid", "floor")

    fun rooms(area: SchoolOption, building: SchoolOption, floor: SchoolOption): List<SchoolOption> =
        if (isDemo) DemoData.rooms() else options(elec("query_elec_room", area, "area" to area, "building" to building, "floor" to floor), "roomtab", "roomid", "room")

    fun campusCard(): CampusCard {
        if (isDemo) return CampusCard("demo-card", "演示用户", "学生卡", 12345, demoCardLost)
        val data = portalData("https://ec.cauc.edu.cn/berserker-app/ykt/tsm/queryCard?synAccessSource=app")
        val card = data.optJSONArray("card")?.optJSONObject(0) ?: throw SchoolException("未找到校园卡")
        val balance = card.optJSONArray("accinfo")?.optJSONObject(0)?.amount("balance")
        val lost = when (card.optString("lostflag")) {
            "0" -> false
            "1" -> true
            else -> null
        }
        return CampusCard(
            account = card.optString("account"),
            name = card.optString("name"),
            cardType = card.optString("card_type").ifBlank { card.optString("cardtype") },
            balanceFen = balance,
            lost = lost,
        )
    }

    fun networkBalance(): BigDecimal {
        if (isDemo) return BigDecimal("20.00")
        val result = ecardQuery("query_net_info", JSONObject().put("aid", "0030000000000301")
            .put("account", account()).put("payacc", studentId))
        return Regex("账户余额为\\s*([+-]?\\d+(?:\\.\\d+)?)\\s*元").find(result.optString("errmsg"))
            ?.groupValues?.get(1)?.toBigDecimalOrNull()
            ?: throw SchoolException("学校未返回校园网余额，请刷新后重试")
    }

    fun cardStatistics(now: Long = System.currentTimeMillis()): CardStatistics {
        if (isDemo) return CardStatistics(20000, 7655)
        val (from, to) = cardMonthRange(now)
        val data = portalData("https://ec.cauc.edu.cn/berserker-search/statistics/turnover/count?timeFrom=$from&timeTo=$to")
        return CardStatistics(incomeFen = data.amount("income"), expensesFen = data.amount("expenses"))
    }

    fun cardTransactions(page: Int): CardTransactionsPage {
        if (isDemo) return CardTransactionsPage(if (page == 1) listOf(
            CardTransaction("食堂消费", "2026-12-10 12:30", 1850, false), CardTransaction("校园卡充值", "2026-12-08 09:00", 10000, true)) else emptyList(), false)
        val size = 20
        val data = portalData("https://ec.cauc.edu.cn/berserker-search/search/personal/turnover?size=$size&current=$page")
        val records = data.optJSONArray("records") ?: throw SchoolException("学校未返回交易记录")
        val transactions = (0 until records.length()).mapNotNull { index ->
            records.optJSONObject(index)?.let { record ->
                val type = record.optString("turnoverType")
                val title = record.optString("resume").ifBlank { record.optString("payName") }.ifBlank { type }
                CardTransaction(
                    title = title.replace('-', ' '),
                    date = record.optString("effectdateStr").ifBlank { record.optString("jndatetimeStr") },
                    amountFen = record.amount("tranamt")?.let { kotlin.math.abs(it) },
                    income = Regex("充值|补助|退款|转入|收入").containsMatchIn(type),
                )
            }
        }
        val pages = data.optInt("pages", -1)
        val hasMore = if (pages >= 0) page < pages else records.length() >= size
        return CardTransactionsPage(transactions, hasMore)
    }

    fun reportCardLost(account: String) {
        if (isDemo) { demoCardLost = true; return }
        if (account.isBlank()) throw SchoolException("未获取到校园卡账号，请刷新后重试")
        val body = JSONObject().put("account", account).put("synAccessSource", "app")
        val data = portalData("http://ec.cauc.edu.cn/berserker-app/ykt/tsm/lostCard", body)
        if (data.optString("retcode") != "0") throw SchoolException(data.optString("errmsg").ifBlank { "挂失失败" })
    }

    private fun JSONObject.amount(key: String): Long? {
        val value = optString(key).trim().toBigDecimalOrNull() ?: return null
        return try { value.longValueExact() } catch (_: ArithmeticException) { null }
    }

    private fun portalData(url: String, body: JSONObject? = null): JSONObject {
        val auth = token ?: throw SchoolException("请重新登录")
        val headers = mutableMapOf("synjones-auth" to "bearer $auth", "synAccessSource" to "app")
        if (body != null) headers["Content-Type"] = "application/json; charset=UTF-8"
        val response = send(url, if (body == null) "GET" else "POST", headers, body?.toString())
        if (response.status != 200) throw SchoolException("校园卡服务暂不可用（HTTP ${response.status}）")
        val result = try { JSONObject(response.body) } catch (_: Exception) {
            throw SchoolException("校园卡服务暂时不可用，请稍后重试")
        }
        val code = result.optString("code")
        if (code.isNotEmpty() && code != "0" && code != "200") {
            throw SchoolException(result.optString("msg").ifBlank { result.optString("message") }.ifBlank { "校园卡查询失败" })
        }
        return result.optJSONObject("data") ?: throw SchoolException("学校未返回校园卡数据")
    }

    fun electricity(room: RoomSelection): ElectricityResult {
        if (isDemo) return DemoData.electricity(room)
        val names = when (room.mode) {
            MeterMode.SPLIT -> listOf("照明", "空调")
            MeterMode.SINGLE -> listOf("宿舍电量")
            MeterMode.BALANCE -> listOf("电费余额")
        }
        val values = names.associateWith { name ->
            val roomObject = if (room.mode == MeterMode.SPLIT) {
                val meterId = room.room.id.replace(Regex("(空调|照明)$"), "") + name
                JSONObject().put("roomid", meterId).put("room", meterId)
            } else room.room.objectValue().put("roomid", room.room.id).put("room", room.room.name)
            val data = elecRaw("query_elec_roominfo", room.area, mapOf(
                "area" to room.area.objectValue(), "building" to room.building.objectValue(),
                "floor" to room.floor.objectValue(), "room" to roomObject,
            ))
            MeterReading.parse(data.optString("bal"))
        }
        return ElectricityResult(room, values)
    }

    private fun options(result: JSONObject, key: String, id: String, name: String): List<SchoolOption> {
        val array = result.optJSONArray(key) ?: return emptyList()
        return (0 until array.length()).mapNotNull { array.optJSONObject(it)?.let { item -> SchoolOption.from(item, id, name) } }
    }

    private fun elec(query: String, area: SchoolOption? = null, vararg fields: Pair<String, SchoolOption>): JSONObject =
        elecRaw(query, area, fields.associate { it.first to it.second.objectValue() })

    private fun elecRaw(query: String, area: SchoolOption?, fields: Map<String, JSONObject>): JSONObject {
        val aid = if (area?.name?.contains("宁河") == true) "0030000000012101" else "0030000000000901"
        val params = JSONObject().put("aid", aid).put("account", account())
        fields.forEach { (key, value) -> params.put(key, value) }
        return ecardQuery(query, params)
    }

    @Synchronized
    private fun account(): String {
        account?.let { return it }
        val result = ecardQuery("query_card", JSONObject().put("idtype", "sno").put("id", studentId))
        val value = result.optJSONArray("card")?.optJSONObject(0)?.optString("account").orEmpty()
        if (value.isBlank()) throw SchoolException("未找到校园卡账户")
        account = value
        return value
    }

    @Synchronized
    private fun ecardQuery(query: String, params: JSONObject): JSONObject {
        ensureElectricitySession()
        val base = "http://ec.cauc.edu.cn:8088"
        val headers = mapOf(
            "Content-Type" to "application/x-www-form-urlencoded; charset=UTF-8",
            "X-Requested-With" to "XMLHttpRequest",
            "Origin" to route(base),
            "Referer" to route("$base/web/common/checkEle.html"),
        )
        val cipher = send("$base/web/Des/des.html", "POST", headers, form("data" to JSONObject().put(query, params).toString()))
        val encrypted = cipher.body.replace("\r", "").replace("\n", "").trim()
        if (cipher.status != 200 || encrypted.length < 8) throw SchoolException("电费系统会话已失效，请重新登录")
        val function = "synjones.onecard.query." + query.removePrefix("query_").replace('_', '.')
        val response = send("$base/web/Common/Tsm.html", "POST", headers,
            form("jsondata" to encrypted, "funname" to function, "json" to "true"))
        if (response.status != 200) throw SchoolException("电费查询失败，请稍后重试")
        val data = try { JSONObject(response.body).optJSONObject(query) } catch (_: Exception) { null }
            ?: throw SchoolException("电费系统暂时不可用，请稍后重试")
        if (data.has("retcode") && data.optString("retcode") != "0") {
            throw SchoolException(data.optString("errmsg").ifBlank { "电费查询失败" })
        }
        return data
    }

    private fun ensureElectricitySession() {
        if (electricitySessionAt != 0L && System.currentTimeMillis() - electricitySessionAt < 10 * 60 * 1000) return
        val auth = token ?: throw SchoolException("请重新登录")
        val url = "https://ec.cauc.edu.cn/berserker-base/redirect?appId=155&type=app&nodeId=-155&synjones-auth=${encode(auth)}"
        val response = send(url)
        var location = response.header("Location") ?: throw SchoolException("无法连接电费系统，请重新登录")
        var current = url
        repeat(10) {
            current = URI(current).resolve(location).toString()
            val next = send(current)
            if (next.status !in 300..399) {
                if (next.status != 200) throw SchoolException("无法连接电费系统，请稍后重试")
                electricitySessionAt = System.currentTimeMillis()
                return
            }
            location = next.header("Location") ?: throw SchoolException("无法连接电费系统，请稍后重试")
        }
        throw SchoolException("无法连接电费系统，请稍后重试")
    }

    private fun portalCas(): String {
        val target = "https://ec.cauc.edu.cn/plat?name=loginTransit&source=app"
        return "https://ec.cauc.edu.cn/berserker-auth/cas/login/wuhan?targetUrl=${encode(target)}"
    }

    private fun beginPortalLogin(sid: String, password: String): HttpResponse {
        val headers = mapOf("Content-Type" to "application/x-www-form-urlencoded")
        return send("http://ec.cauc.edu.cn:8088/ias/loginCas", "POST", headers,
            form("continueurl" to portalCas(), "sysid" to "HXYX", "username" to sid, "password" to password))
    }

    private fun finishPortalLogin(initial: HttpResponse): String {
        var login = initial
        var url = "http://ec.cauc.edu.cn:8088/ias/loginCas"
        var redirects = 0
        while (login.status in 300..399) {
            if (++redirects > 10) throw SchoolException("统一身份认证跳转失败，请稍后重试")
            val location = login.header("Location") ?: throw SchoolException("统一身份认证未返回登录跳转")
            val redirect = URI(url).resolve(location)
            val path = redirect.rawPath.orEmpty()
            val session = SESSION_IN_PATH.find(path)
            url = if (session == null) redirect.toString() else buildString {
                append(redirect.scheme).append("://").append(redirect.rawAuthority)
                append(path.removeRange(session.range))
                redirect.rawQuery?.let { append('?').append(it) }
            }
            val sessionCookie = session?.let { mapOf("Cookie" to "JSESSIONID=${it.groupValues[1]}") }.orEmpty()
            login = send(url, headers = sessionCookie)
        }
        if (login.status != 200) {
            val stage = if (redirects == 0) "统一身份认证" else "统一身份认证跳转"
            val endpoint = URI(url).let {
                it.host + (if (it.port == -1) "" else ":${it.port}") + it.path.replace(SESSION_IN_PATH, "")
            }
            throw SchoolException("${stage}失败（HTTP ${login.status}，$endpoint），请稍后重试")
        }
        val ticket = Regex("(?:id|name)=[\"']ssoticketid[\"'][^>]*value=[\"']([^\"']+)", RegexOption.IGNORE_CASE)
            .find(login.body)?.groupValues?.get(1)
            ?: Regex("value=[\"']([0-9a-f]{32})[\"']", RegexOption.IGNORE_CASE).find(login.body)?.groupValues?.get(1)
            ?: run {
                if (Regex("用户名或密码|密码错误|账号或密码|用户名不存在|账号不存在|认证失败").containsMatchIn(login.body)) {
                    throw SchoolException("统一身份认证未通过，请检查学号和密码")
                }
                throw SchoolException("统一身份认证未返回登录票据，请稍后重试")
            }
        val cas = portalCas()
        val headers = mapOf("Content-Type" to "application/x-www-form-urlencoded")
        val relay = send(cas, "POST", headers, form("errorcode" to "1", "continueurl" to cas, "ssoticketid" to ticket))
        val location = relay.header("Location").orEmpty()
        val casTicket = Regex("(?:\\?|&)ticket=([^&]+)").find(location)?.groupValues?.get(1)
            ?.let { URLDecoder.decode(it, "UTF-8") } ?: throw SchoolException("统一身份认证未返回登录票据")
        val oauth = send("https://ec.cauc.edu.cn/berserker-auth/oauth/token", "POST", headers + mapOf(
            "Authorization" to "Basic bW9iaWxlX3NlcnZpY2VfcGxhdGZvcm06bW9iaWxlX3NlcnZpY2VfcGxhdGZvcm1fc2VjcmV0",
            "synAccessSource" to "app",
        ), form("username" to casTicket, "password" to casTicket, "grant_type" to "password", "scope" to "all",
            "loginFrom" to "app", "logintype" to "sso", "device_token" to "", "synAccessSource" to "app"))
        val data = try { JSONObject(oauth.body) } catch (_: Exception) { JSONObject() }
        return data.optString("access_token").ifBlank { throw SchoolException("登录失败，请稍后重试") }
    }

    private fun loginWebVpn(sid: String, password: String): String {
        val base = "https://webvpn.cauc.edu.cn"
        val list = transport.request("$base/api/access/authentication/list?type=0")
        val providers = try { JSONObject(list.body) } catch (_: Exception) {
            throw SchoolException("学校 WebVPN 暂时不可用，请检查网络后重试")
        }
        val externalId = providers.optJSONObject("data")?.optJSONArray("list")?.optJSONObject(0)?.optString("externalId")
            .orEmpty().ifBlank { "31zgXGbg" }
        val rsaKey = KeyFactory.getInstance("RSA").generatePublic(RSAPublicKeySpec(BigInteger(VPN_MODULUS, 16), BigInteger("10001", 16)))
        val cipher = Cipher.getInstance("RSA/ECB/PKCS1Padding").apply { init(Cipher.ENCRYPT_MODE, rsaKey) }
        val encrypted = Base64.encodeToString(cipher.doFinal(password.toByteArray(Charsets.UTF_8)), Base64.NO_WRAP)
        val details = JSONObject().put("deviceId", UUID.randomUUID().toString().replace("-", ""))
            .put("userName", sid).put("password", encrypted).toString()
        val response = transport.request("$base/api/access/auth/finish", "POST", mapOf(
            "Content-Type" to "application/json", "Origin" to base, "Referer" to "$base/auth/login",
        ), JSONObject().put("externalId", externalId).put("data", details).toString())
        val value = try { JSONObject(response.body) } catch (_: Exception) {
            throw SchoolException("学校 WebVPN 暂时不可用，请检查网络后重试")
        }
        val auth = value.optJSONObject("data")?.optString("token").orEmpty()
        if (value.optInt("code", -1) != 0 || auth.isBlank()) {
            throw SchoolException(value.optString("message").ifBlank { "学校 WebVPN 登录失败，请稍后重试" })
        }
        return auth
    }

    private fun send(url: String, method: String = "GET", headers: Map<String, String> = emptyMap(), body: String? = null): HttpResponse {
        val mapped = route(url)
        val vpnCookie = vpnToken?.takeIf { URI(mapped).host.endsWith(".webvpn.cauc.edu.cn") }
            ?.let { "webvpn-token=$it" }
        val finalHeaders = if (vpnCookie == null) headers else {
            val existing = headers.entries.firstOrNull { it.key.equals("Cookie", true) }?.value.orEmpty()
            val cookie = listOf(existing, vpnCookie).filter { it.isNotBlank() }.joinToString("; ")
            headers.filterKeys { !it.equals("Cookie", true) } + mapOf("Cookie" to cookie)
        }
        return transport.request(mapped, method, finalHeaders, body)
    }

    private fun route(url: String): String {
        val uri = URI(url)
        if (vpnToken == null || !uri.host.equals("ec.cauc.edu.cn", true)) return url
        val scheme = uri.scheme
        val port = if (uri.port != -1) uri.port else if (scheme == "https") 443 else 80
        val host = uri.host.replace("-", "--").replace('.', '-')
        return "https://$scheme-$host-$port.webvpn.cauc.edu.cn${uri.rawPath.orEmpty()}" +
            (uri.rawQuery?.let { "?$it" } ?: "")
    }

    private fun encode(value: String): String = URLEncoder.encode(value, "UTF-8")
    private fun form(vararg fields: Pair<String, String>): String = fields.joinToString("&") { "${encode(it.first)}=${encode(it.second)}" }

    companion object {
        fun demo(): SchoolClient = SchoolClient(token = "demo", isDemo = true)
        fun fromVenueSession(session: JSONObject, transport: SchoolTransport = UrlConnectionTransport()): SchoolClient =
            SchoolClient(transport, session.optString("vpnToken").ifBlank { null }, session.getString("portalToken"))
        private val SESSION_IN_PATH = Regex(";jsessionid=([^/;]+)", RegexOption.IGNORE_CASE)
        private const val VPN_MODULUS = "beba9d5db9fab5fda469b1cb46813d20048ee5f662c4a2b922c15c04c274875b5fd1651bdc733281c0b7f8d79c49c7ad312a0f9923ab0cb480eac056c061052d379f44ce6f3ff7857645d70746291637e06a7a412afe193afcc25991a11ce5250024475626b3b196da3c7bcb621b076775d349b4bc888543620ad0087833b3650b58451abb7e3cf474c0720ec0d95d997c30f3a9a1e3e41539be8a5b7e68ec71739b3f40ddcb8216e0c73f7dc26826cd5eecce21660ea24c86fc3939e5b2c3a291c91e9cef6657e19dc5d3921bd2b69544c24beab115743fbe077b2568b47933981b676e128036bb64f76ff1b923f87c127fad386e80c74af3b69fd8b45d10cd"
    }
}
