package com.cauc.campus.data

import com.cauc.campus.networkDescriptionText
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.URI
import java.net.URLDecoder

class NetworkApiTest {
    @Test fun `portal login falls back to eportal and uses the school ip`() {
        val server = NetworkSchool()
        val api = NetworkApi(SchoolClient(server), "20250001", "example-password")
        assertTrue(api.status().online)
        assertTrue(api.loginCampus().ok)
        assertEquals("10.1.2.3", server.portalParams["wlan_user_ip"])
        assertEquals(",0,20250001", server.portalParams["user_account"])
        assertEquals("example-password", server.portalParams["user_password"])
        assertTrue(api.logoutCampus().ok)
    }

    @Test fun `self service authenticates and reads flow devices and paged history`() {
        val server = NetworkSchool()
        val api = NetworkApi(SchoolClient(server), "20250001", "example-password")
        val flow = api.flow()
        assertEquals(12500.0, flow.leftMb, 0.01)
        assertEquals(2500.0, flow.usedMb!!, 0.01)
        assertEquals("check-value", server.selfParams["checkcode"])
        assertEquals("20250001", server.selfParams["account"])
        val device = api.devices().single()
        assertEquals("sid-1", device.sessionId)
        assertEquals("手机", device.type)
        val history = api.history("2026-12-01", "2026-12-10", 0)
        assertEquals(40, history.total)
        assertTrue(history.hasMore)
        assertEquals(320.0, history.records.single().flowMb, 0.01)
        assertTrue(api.offline(device).ok)
        assertEquals("sid-1", server.offlineSession)
    }

    @Test fun `self service captcha is supplied using the existing login session`() {
        val server = NetworkSchool(captcha = true)
        val api = NetworkApi(SchoolClient(server), "20250001", "example-password")
        val required = assertThrows(NetworkCaptcha::class.java) { api.flow() }
        assertTrue(required.image.isNotEmpty())
        api.solveCaptcha("2468")
        assertEquals("2468", server.selfParams["code"])
        assertEquals(12500.0, api.flow().leftMb, 0.01)
    }

    @Test fun `history for another account is rejected`() {
        val server = NetworkSchool(historyUser = "different")
        val api = NetworkApi(SchoolClient(server), "20250001", "example-password")
        val error = assertThrows(SchoolException::class.java) { api.history("2026-12-01", "2026-12-10", 0) }
        assertTrue(error.message!!.contains("账号不匹配"))
    }

    @Test fun `missing flow does not hide available devices`() {
        val server = NetworkSchool(missingFlow = true)
        val api = NetworkApi(SchoolClient(server), "20250001", "example-password")
        val (flow, devices) = api.overview()
        assertTrue(flow.isFailure)
        assertEquals("sid-1", devices.getOrThrow().single().sessionId)
    }

    @Test fun `plan description identifies the monthly allowance and preserves complete descriptions`() {
        val server = NetworkSchool(description = "0.001元/M，20")
        val flow = NetworkApi(SchoolClient(server), "20250001", "example-password").flow()
        assertEquals("0.001元/M，20", flow.description)
        assertEquals("套餐标称费率 0.001 元/MB · 每月免费流量 20 GB", networkDescriptionText(flow.description))
        assertEquals("套餐标称费率 0.001 元/MB · 每月免费流量 40 GB", networkDescriptionText("0.001元/M, 40"))
        assertEquals("0.001元/M，20GB", networkDescriptionText("0.001元/M，20GB"))
    }

    @Test fun `demo actions and home layout remain local`() {
        val school = SchoolClient.demo()
        val api = school.networkApi()
        assertTrue(api.status().online)
        assertTrue(api.logoutCampus().ok)
        assertFalse(api.status().online)
        assertTrue(api.offline(api.devices().single()).ok)
        assertTrue(api.devices().isEmpty())
        assertEquals(12345L, school.campusCard().balanceFen)
        school.reportCardLost("demo-card")
        assertEquals(true, school.campusCard().lost)
        val layout = HomeLayout.default()
        val changed = layout.copy(cards = layout.cards.reversed().map { if (it.item == HomeItem.NETWORK) it.copy(visible = false) else it })
        assertEquals(changed, HomeLayout.fromJson(changed.toJson()))
        assertEquals(layout, HomeLayout.fromJson("invalid"))
    }
}

private class NetworkSchool(private val captcha: Boolean = false, private val historyUser: String = "20250001", private val missingFlow: Boolean = false,
    private val description: String = "套餐") : SchoolTransport {
    var selfParams = emptyMap<String, String>()
    var portalParams = emptyMap<String, String>()
    var offlineSession = ""
    override fun clear() = Unit
    override fun request(url: String, method: String, headers: Map<String, String>, body: String?): HttpResponse {
        val uri = URI(url)
        val params = (if (method == "POST") body else uri.rawQuery).orEmpty().split('&').mapNotNull { pair ->
            val parts = pair.split('=', limit = 2)
            if (parts.size == 2) URLDecoder.decode(parts[0], "UTF-8") to URLDecoder.decode(parts[1], "UTF-8") else null
        }.toMap()
        return when (uri.path) {
            "/" -> HttpResponse(302, "", mapOf("Location" to listOf("http://192.168.100.200/")))
            "/iv6" -> response("iv6=2001:da8:a012:1234::1")
            "/drcom/chkstatus" -> response("dr1002({\"result\":1,\"v46ip\":\"10.1.2.3\"})")
            "/drcom/login" -> response("dr1003({\"result\":0})")
            "/1.htm" -> response("var v4ip='10.1.2.3';")
            "/eportal/portal/login" -> { portalParams = params; response("dr1003({\"result\":1})") }
            "/drcom/logout" -> response("dr1002({\"result\":1})")
            "/Self/login/" -> response("<input name=\"checkcode\" value=\"check-value\"><div class=\"${if (captcha) "show" else "hide"}\" id=\"randomDiv\">")
            "/Self/login/randomCode" -> response("captcha-image")
            "/Self/login/verify" -> { selfParams = params; HttpResponse(302, "", mapOf("Location" to listOf("/Self/dashboard"))) }
            "/Self/dashboard" -> response(if (missingFlow) "getOnlineList" else "var leftFlow=12500; var useFlow=2500; var userGroupDescription='$description'; getOnlineList")
            "/Self/dashboard/getOnlineList" -> response("[{\"sessionId\":\"sid-1\",\"hostName\":\"phone\",\"terminalType\":\"#手机\",\"ip\":\"10.1.2.3\"}]")
            "/Self/dashboard/tooffline" -> { offlineSession = params["sessionid"].orEmpty(); response("{\"success\":true}") }
            "/Self/bill/getUserOnlineLog" -> response(JSONObject().put("total", 40).put("rows", org.json.JSONArray().put(
                JSONObject().put("userName", historyUser).put("loginTime", 1796918400000L).put("time", 60).put("flow", 320).put("userIp", "10.1.2.3"))).toString())
            else -> error("Unexpected request: ${uri.path}")
        }
    }
    private fun response(body: String) = HttpResponse(200, body, emptyMap())
}
