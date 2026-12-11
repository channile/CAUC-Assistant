package com.cauc.campus.data

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.IOException
import java.net.CookieManager
import java.net.CookiePolicy
import java.net.URI

@RunWith(AndroidJUnit4::class)
class SchoolSessionTest {
    @Test
    fun webVpnConnectsWhenDirectCampusNetworkIsUnavailable() {
        val transport = VpnSchool()
        SchoolClient(transport).login("test-student", "test-password")
        assertTrue(transport.encryptedPassword.isNotBlank())
        assertNotEquals("test-password", transport.encryptedPassword)
        assertTrue(transport.sawMappedLogin)
        assertTrue(transport.sawVpnCookie)
        assertTrue(transport.sawVpnSessionCookie)
    }

    @Test
    fun electricitySessionIsSharedWithQueryPaths() {
        val cookies = CookieManager(null, CookiePolicy.ACCEPT_ALL)
        val check = URI("http://ec.cauc.edu.cn:8088/web/common/checkEle.html")
        cookies.put(check, mapOf("Set-Cookie" to listOf("JSESSIONID=session-value; Path=/web/common")))
        shareElectricitySession(cookies, check)
        val query = URI("http://ec.cauc.edu.cn:8088/web/Des/des.html")
        assertTrue(cookies.get(query, emptyMap())["Cookie"].orEmpty().joinToString().contains("JSESSIONID=session-value"))
    }

    @Test
    fun savedCredentialsAreEncryptedAndRoomsAreAccountSpecific() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val store = AccountStore(context)
        val first = "test-account-one"
        val second = "test-account-two"
        val room = RoomSelection(option("area", "1", "areaname", "宁河校区"),
            option("buildingid", "1", "building", "1号楼"), option("floorid", "2", "floor", "2层"),
            option("roomid", "201", "room", "201"))
        store.saveLogin(first, StudentType.POSTGRADUATE, "test-password", true)
        val saved = store.login()
        assertEquals(first, saved.studentId)
        assertEquals("test-password", saved.password)
        assertEquals(StudentType.POSTGRADUATE, saved.identities[first])
        val stored = context.getSharedPreferences("login_secret", 0).getString("password", "").orEmpty()
        assertTrue(stored.isNotEmpty())
        assertFalse(stored.contains("test-password"))
        store.saveRoom(first, room)
        assertEquals(room, store.room(first))
        assertNull(store.room(second))
        store.clearPassword()
        assertNull(store.login().password)
    }

    private fun option(idKey: String, id: String, nameKey: String, name: String): SchoolOption =
        SchoolOption.from(JSONObject().put(idKey, id).put(nameKey, name), idKey, nameKey)

    private class VpnSchool : SchoolTransport {
        var encryptedPassword = ""
        var sawMappedLogin = false
        var sawVpnCookie = false
        var sawVpnSessionCookie = false

        override fun clear() = Unit
        override fun request(url: String, method: String, headers: Map<String, String>, body: String?): HttpResponse {
            val uri = URI(url)
            if (uri.scheme == "http") throw IOException("campus network unavailable")
            fun result(body: String = "", status: Int = 200, location: String? = null) = HttpResponse(status, body,
                if (location == null) emptyMap() else mapOf("Location" to listOf(location)))
            return when (uri.path) {
                "/api/access/authentication/list" -> result("""{"data":{"list":[{"externalId":"provider"}]}}""")
                "/api/access/auth/finish" -> {
                    encryptedPassword = JSONObject(JSONObject(requireNotNull(body)).getString("data")).getString("password")
                    result("""{"code":0,"data":{"token":"vpn-token"}}""")
                }
                "/ias/loginCas" -> {
                    sawMappedLogin = uri.host == "http-ec-cauc-edu-cn-8088.webvpn.cauc.edu.cn"
                    sawVpnCookie = headers["Cookie"] == "webvpn-token=vpn-token"
                    result(status = 302, location = "/ias/prelogin;jsessionid=test-session?loginToken=temporary")
                }
                "/ias/prelogin;jsessionid=test-session" -> result(status = 400)
                "/ias/prelogin" -> {
                    val cookie = headers["Cookie"].orEmpty()
                    sawVpnSessionCookie = cookie.contains("JSESSIONID=test-session") && cookie.contains("webvpn-token=vpn-token")
                    if (!sawVpnSessionCookie) result(status = 400)
                    else result("<input id=\"ssoticketid\" value=\"sso-ticket\">")
                }
                "/berserker-auth/cas/login/wuhan" -> result(status = 302, location = "https://ec.cauc.edu.cn/plat?ticket=cas-ticket")
                "/berserker-auth/oauth/token" -> result("""{"access_token":"portal-token"}""")
                else -> error("Unexpected request: $url")
            }
        }
    }
}
