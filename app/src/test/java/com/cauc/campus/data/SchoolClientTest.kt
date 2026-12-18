package com.cauc.campus.data

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.math.BigDecimal
import java.net.CookieManager
import java.net.CookiePolicy
import java.net.URI
import java.net.URLDecoder
import java.util.Calendar
import java.util.GregorianCalendar
import java.util.TimeZone

class SchoolClientTest {
    @Test
    fun `campus card loads balance monthly totals transactions and confirms loss response`() {
        val server = FakeSchool()
        val client = SchoolClient(server).apply { login("student", "password") }
        val card = client.campusCard()
        assertEquals("card-account", card.account)
        assertEquals(0L, card.balanceFen)
        assertEquals(false, card.lost)
        val time = GregorianCalendar(TimeZone.getTimeZone("UTC")).apply {
            clear(); set(2024, Calendar.JANUARY, 31, 16, 30)
        }.timeInMillis
        val stats = client.cardStatistics(time)
        assertEquals(12345L, stats.incomeFen)
        assertEquals(0L, stats.expensesFen)
        assertEquals("2024-02-01", server.statsFrom)
        assertEquals("2024-02-29", server.statsTo)
        val first = client.cardTransactions(1)
        assertEquals(2, first.records.size)
        assertEquals("食堂 午餐", first.records[0].title)
        assertEquals(1250L, first.records[0].amountFen)
        assertFalse(first.records[0].income)
        assertTrue(first.records[1].income)
        assertTrue(first.hasMore)
        val second = client.cardTransactions(2)
        assertTrue(second.records.isEmpty())
        assertFalse(second.hasMore)
        client.reportCardLost(card.account)
        assertEquals(1, server.lossRequests)
        assertEquals("card-account", server.lossAccount)
        assertTrue(server.portalAuthorized)
    }

    @Test
    fun `missing campus card balance is not displayed as zero`() {
        val server = FakeSchool(missingBalance = true)
        val client = SchoolClient(server).apply { login("student", "password") }
        assertNull(client.campusCard().balanceFen)
    }

    @Test
    fun `network balance queries the internet account through the onecard session`() {
        val server = FakeSchool()
        val client = SchoolClient(server).apply { login("student", "password") }
        assertEquals(BigDecimal("-4.25"), client.networkBalance())
        val params = requireNotNull(server.networkParams)
        assertEquals("0030000000000301", params.getString("aid"))
        assertEquals("card-account", params.getString("account"))
        assertEquals("student", params.getString("payacc"))
        server.networkStatus = "账户余额为 0.00 元"
        assertEquals(BigDecimal("0.00"), client.networkBalance())
        server.networkStatus = "暂时无数据"
        assertThrows(SchoolException::class.java) { client.networkBalance() }
        assertEquals(1, server.redirectCount)
    }

    @Test
    fun `school rejection is not reported as successful card loss`() {
        val server = FakeSchool(lossRetcode = "1")
        val client = SchoolClient(server).apply { login("student", "password") }
        val error = assertThrows(SchoolException::class.java) { client.reportCardLost("card-account") }
        assertEquals("学校拒绝挂失", error.message)
        assertEquals(1, server.lossRequests)
    }

    @Test
    fun `login and electricity queries use school session and campus meter rules`() {
        val server = FakeSchool()
        val client = SchoolClient(server)
        client.login("student", "password")
        val area = client.areas().single()
        val building = client.buildings(area).single()
        val floor = client.floors(area, building).single()
        val room = client.rooms(area, building, floor).first()

        val split = client.electricity(RoomSelection(area, building, floor, room))
        assertEquals(listOf("照明", "空调"), split.readings.keys.toList())
        assertEquals(28.58, split.readings.getValue("照明").remain, 0.001)
        assertEquals(0.0, split.readings.getValue("照明").free!!, 0.001)
        assertEquals(757.85, split.readings.getValue("空调").total!!, 0.001)
        assertEquals(listOf("202照明", "202空调"), server.rooms.takeLast(2).map { it.getJSONObject("room").getString("roomid") })
        assertEquals(1, server.redirectCount)
        assertEquals("student", server.loginAccount)
        assertTrue(server.preloginUsedSessionCookie)

        val north = option("area", "北苑", "areaname", "北苑")
        val northBuilding = option("buildingid", "28", "building", "28栋")
        val singleRoom = option("roomid", "r201", "room", "201")
        client.electricity(RoomSelection(north, northBuilding, floor, singleRoom))
        assertEquals("r201", server.rooms.last().getJSONObject("room").getString("roomid"))

        val ninghe = option("area", "1", "areaname", "宁河校区")
        val balance = client.electricity(RoomSelection(ninghe, building, floor, singleRoom))
        assertEquals(-4.25, balance.readings.getValue("电费余额").remain, 0.001)
        assertEquals("元", balance.readings.getValue("电费余额").unit)
        assertEquals("0030000000012101", server.rooms.last().getString("aid"))
    }

    @Test
    fun `authentication requires an actual school ticket`() {
        val server = FakeSchool(invalidLogin = true)
        val client = SchoolClient(server)
        assertThrows(SchoolException::class.java) { client.login("student", "incorrect") }
        assertTrue(server.rooms.isEmpty())
        assertEquals(0, server.redirectCount)
    }

    @Test
    fun `failure after the campus login response does not switch to webvpn`() {
        val server = FakeSchool(failAtPrelogin = true)
        assertThrows(IOException::class.java) { SchoolClient(server).login("student", "password") }
        assertEquals(0, server.vpnAttempts)
    }

    @Test
    fun `failed authentication redirects include the school response status`() {
        val server = FakeSchool(preloginStatus = 403)
        val error = assertThrows(SchoolException::class.java) { SchoolClient(server).login("student", "password") }
        assertEquals("统一身份认证跳转失败（HTTP 403，ec.cauc.edu.cn:8088/ias/prelogin），请稍后重试", error.message)
        assertEquals(0, server.vpnAttempts)
    }

    @Test
    fun `webvpn access page is reported as a service failure`() {
        val transport = object : SchoolTransport {
            override fun clear() = Unit
            override fun request(url: String, method: String, headers: Map<String, String>, body: String?): HttpResponse =
                when (URI(url).path) {
                    "/ias/loginCas" -> throw IOException("unreachable")
                    "/api/access/authentication/list" -> HttpResponse(200, "<html>该系统仅限用户在校外使用</html>", emptyMap())
                    else -> error("Unexpected request")
                }
        }
        val error = assertThrows(SchoolException::class.java) { SchoolClient(transport).login("student", "password") }
        assertEquals("学校 WebVPN 暂时不可用，请检查网络后重试", error.message)
    }

    @Test
    fun `room selection round trips school identifiers`() {
        val original = RoomSelection(option("area", "A1", "areaname", "北区"),
            option("buildingid", "B2", "building", "2号楼"), option("floorid", "F3", "floor", "3层"),
            option("roomid", "R302照明", "room", "302照明"))
        assertEquals(original, RoomSelection.fromJson(original.toJson()))
        assertEquals("302", original.displayRoom)
        assertEquals(MeterMode.SPLIT, original.mode)
        assertEquals(MeterMode.SINGLE, original.copy(building = option("buildingid", "28", "building", "28号楼")).mode)
        assertEquals(MeterMode.SPLIT, original.copy(building = option("buildingid", "128", "building", "128号楼")).mode)
    }

    @Test
    fun `missing meter reading is reported instead of zero`() {
        assertThrows(SchoolException::class.java) { MeterReading.parse("暂时无数据") }
    }

    @Test
    fun `electricity session cookie reaches encryption and query paths`() {
        val cookies = CookieManager(null, CookiePolicy.ACCEPT_ALL)
        val check = URI("http://ec.cauc.edu.cn:8088/web/common/checkEle.html")
        cookies.put(check, mapOf("Set-Cookie" to listOf("JSESSIONID=session-value; Path=/web/common")))
        shareElectricitySession(cookies, check)
        val encryption = URI("http://ec.cauc.edu.cn:8088/web/Des/des.html")
        val query = URI("http://ec.cauc.edu.cn:8088/web/Common/Tsm.html")
        assertTrue(cookies.get(encryption, emptyMap())["Cookie"].orEmpty().joinToString().contains("JSESSIONID=session-value"))
        assertTrue(cookies.get(query, emptyMap())["Cookie"].orEmpty().joinToString().contains("JSESSIONID=session-value"))
    }

    private fun option(idKey: String, id: String, nameKey: String, name: String): SchoolOption =
        SchoolOption.from(JSONObject().put(idKey, id).put(nameKey, name), idKey, nameKey)

    private class FakeSchool(
        private val invalidLogin: Boolean = false,
        private val failAtPrelogin: Boolean = false,
        private val preloginStatus: Int = 200,
        private val missingBalance: Boolean = false,
        private val lossRetcode: String = "0",
    ) : SchoolTransport {
        var redirectCount = 0
        var loginAccount = ""
        var vpnAttempts = 0
        var preloginUsedSessionCookie = false
        var portalAuthorized = true
        var statsFrom = ""
        var statsTo = ""
        var lossRequests = 0
        var lossAccount = ""
        var networkParams: JSONObject? = null
        var networkStatus = "账户余额为 -4.25 元"
        val rooms = mutableListOf<JSONObject>()

        override fun clear() = Unit
        override fun request(url: String, method: String, headers: Map<String, String>, body: String?): HttpResponse {
            val uri = URI(url)
            val path = uri.path
            fun result(body: String = "", status: Int = 200, location: String? = null) = HttpResponse(status, body,
                if (location == null) emptyMap() else mapOf("Location" to listOf(location)))
            return when (path) {
                "/ias/loginCas" -> {
                    loginAccount = fields(body).getValue("username")
                    if (invalidLogin) result("账号或密码错误")
                    else result(status = 302, location = "/ias/prelogin;jsessionid=test-session?loginToken=temporary")
                }
                "/ias/prelogin;jsessionid=test-session" -> result(status = 400)
                "/ias/prelogin" -> {
                    if (failAtPrelogin) throw IOException("prelogin unavailable")
                    preloginUsedSessionCookie = headers["Cookie"]?.contains("JSESSIONID=test-session") == true
                    if (!preloginUsedSessionCookie) return result(status = 400)
                    result("<input type=\"hidden\" name=\"ssoticketid\" id=\"ssoticketid\" value=\"sso-ticket\">", status = preloginStatus)
                }
                "/api/access/authentication/list" -> { vpnAttempts++; result("{}") }
                "/berserker-auth/cas/login/wuhan" -> result(status = 302, location = "https://ec.cauc.edu.cn/plat?ticket=cas-ticket")
                "/berserker-auth/oauth/token" -> result("""{"access_token":"test-token"}""")
                "/berserker-app/ykt/tsm/queryCard" -> {
                    portalAuthorized = portalAuthorized && headers["synjones-auth"] == "bearer test-token"
                    val account = if (missingBalance) "{}" else """{"balance":"0.00"}"""
                    result("""{"code":200,"data":{"card":[{"account":"card-account","name":"student","card_type":"学生卡","lostflag":"0","accinfo":[$account]}]}}""")
                }
                "/berserker-search/statistics/turnover/count" -> {
                    portalAuthorized = portalAuthorized && headers["synjones-auth"] == "bearer test-token"
                    val query = fields(uri.rawQuery)
                    statsFrom = query.getValue("timeFrom")
                    statsTo = query.getValue("timeTo")
                    result("""{"code":200,"data":{"income":12345.0,"expenses":0.0}}""")
                }
                "/berserker-search/search/personal/turnover" -> {
                    portalAuthorized = portalAuthorized && headers["synjones-auth"] == "bearer test-token"
                    val page = fields(uri.rawQuery).getValue("current")
                    val records = if (page == "1") """[{"turnoverType":"消费","resume":"食堂-午餐","tranamt":"1250","effectdateStr":"2026-12-10"},{"turnoverType":"充值","payName":"充值","tranamt":"10000"}]""" else "[]"
                    result("""{"code":200,"data":{"records":$records,"pages":2}}""")
                }
                "/berserker-app/ykt/tsm/lostCard" -> {
                    portalAuthorized = portalAuthorized && headers["synjones-auth"] == "bearer test-token" && method == "POST"
                    lossRequests++
                    lossAccount = JSONObject(requireNotNull(body)).getString("account")
                    result(JSONObject().put("code", 200).put("data", JSONObject().put("retcode", lossRetcode).put("errmsg", "学校拒绝挂失")).toString())
                }
                "/berserker-base/redirect" -> {
                    redirectCount++
                    result(status = 302, location = "http://ec.cauc.edu.cn:8088/web/common/checkEle.html?ticket=elec-ticket")
                }
                "/web/common/checkEle.html" -> result()
                "/web/Des/des.html" -> result(fields(body).getValue("data"))
                "/web/Common/Tsm.html" -> {
                    val payload = JSONObject(fields(body).getValue("jsondata"))
                    val query = payload.keys().next()
                    val params = payload.getJSONObject(query)
                    val data = when (query) {
                        "query_card" -> JSONObject("""{"retcode":"0","card":[{"account":"card-account"}]}""")
                        "query_net_info" -> {
                            assertEquals("synjones.onecard.query.net.info", fields(body).getValue("funname"))
                            networkParams = params
                            JSONObject().put("retcode", "0").put("errmsg", networkStatus)
                        }
                        "query_elec_area" -> JSONObject("""{"retcode":"0","areatab":[{"area":"A1","areaname":"南区"}]}""")
                        "query_elec_building" -> JSONObject("""{"retcode":"0","buildingtab":[{"buildingid":"B1","building":"1号楼"}]}""")
                        "query_elec_floor" -> JSONObject("""{"retcode":"0","floortab":[{"floorid":"F2","floor":"2层"}]}""")
                        "query_elec_room" -> JSONObject("""{"retcode":"0","roomtab":[{"roomid":"202照明","room":"202照明"}]}""")
                        "query_elec_roominfo" -> {
                            rooms += params
                            val balance = if (params.getJSONObject("area").optString("areaname") == "宁河校区") "剩余金额：-4.25 元"
                            else "免费电量:0.00度, 收费电量:28.58度, 累计电量:757.85度"
                            JSONObject().put("retcode", "0").put("bal", balance)
                        }
                        else -> error("Unexpected query: $query")
                    }
                    result(JSONObject().put(query, data).toString())
                }
                else -> error("Unexpected request: $url")
            }
        }

        private fun fields(body: String?): Map<String, String> = body.orEmpty().split("&").associate { item ->
            val parts = item.split("=", limit = 2)
            URLDecoder.decode(parts[0], "UTF-8") to URLDecoder.decode(parts.getOrElse(1) { "" }, "UTF-8")
        }
    }
}
