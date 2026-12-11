package com.cauc.campus.data

import com.sun.net.httpserver.HttpServer
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.net.InetSocketAddress
import java.net.URI
import java.net.URLDecoder

class AcademicApiTest {
    @Test fun `undergraduate schedule exams and grades use the selected term`() {
        val server = AcademicSchool()
        val api = UndergraduateApi(SchoolClient(server), "student-a")
        val term = AcademicTerm(2026, "3")
        val timetable = api.schedule(term)
        assertEquals("测试学生", timetable.profile!!.name)
        assertEquals(listOf(1, 3, 5, 7, 9, 11, 13, 15), timetable.courses.single().weeks)
        assertEquals(2, timetable.courses.single().weekday)
        assertEquals("2026-12-21", api.exams(term).single().date)
        val grades = api.grades(term, 1)
        assertEquals("优秀", grades.items.single().score)
        assertFalse(grades.hasMore)
        assertEquals("2026", server.scheduleFields["xnm"])
        assertEquals("3", server.scheduleFields["xqm"])
        assertEquals("1", server.gradeFields["queryModel.currentPage"])
        assertEquals(1, server.undergradLogins)
    }

    @Test fun `undergraduate results belonging to a different student are rejected`() {
        val api = UndergraduateApi(SchoolClient(AcademicSchool(profileId = "different")), "student-a")
        assertThrows(SchoolException::class.java) { api.schedule(AcademicTerm(2026, "3")) }
    }

    @Test fun `undergraduate renews an expired session and follows the exam pagination`() {
        val server = AcademicSchool(expireUndergraduate = true, pagedUndergraduate = true)
        val api = UndergraduateApi(SchoolClient(server), "student-a")
        val term = AcademicTerm(2026, "3")
        val exams = api.exams(term)
        assertEquals(51, exams.size)
        assertEquals("09:00–11:00", exams.first().time)
        assertEquals(listOf("1", "2"), server.examPages)
        assertEquals(2, server.undergradLogins)
        assertTrue(api.grades(term, 1).hasMore)
        assertFalse(api.grades(term, 2).hasMore)
    }

    @Test fun `classroom search sends the campus term and masks for the chosen time`() {
        val server = AcademicSchool()
        val api = UndergraduateApi(SchoolClient(server), "student-a")
        val term = AcademicTerm(2026, "12")
        val filter = ClassroomQuery(ClassroomCampus.NINGHE, week = 4, weekday = 3, firstPeriod = 2, lastPeriod = 4)
        assertEquals(Classroom("教室 101", "教学楼", "80", "普通教室"), api.classrooms(term, filter).single())
        assertEquals("DC1013A4886D7BE4E0538D01030A5566", server.classroomFields["xqh_id"])
        assertEquals("2026", server.classroomFields["xnm"])
        assertEquals("12", server.classroomFields["xqm"])
        assertEquals("8", server.classroomFields["zcd"])
        assertEquals("3", server.classroomFields["xqj"])
        assertEquals("14", server.classroomFields["jcd"])
        api.classrooms(term, filter.copy(campus = ClassroomCampus.DONGLI))
        assertEquals("1", server.classroomFields["xqh_id"])
    }

    @Test fun `exams that already ended today are removed from the upcoming summary`() {
        val exam = AcademicExam("数学", "2026-12-21", "09:00–11:00", "101", "", "")
        assertTrue(exam.isUpcoming(beijingTime("2026-12-21 10:59", "yyyy-MM-dd HH:mm")))
        assertFalse(exam.isUpcoming(beijingTime("2026-12-21 11:01", "yyyy-MM-dd HH:mm")))
    }

    @Test fun `graduate profile uses the current JSON login contract`() {
        val server = AcademicSchool()
        val api = GraduateApi(SchoolClient(server), "student-a", "example")
        val profile = api.profile()
        assertEquals("研究生甲", profile.name)
        assertEquals("测试学院", profile.college)
        assertEquals("导师甲", profile.tutor)
        assertEquals(setOf("username", "mm", "rememberMe", "uuid"), server.gradFields.keys().asSequence().toSet())
        assertEquals("student-a", server.gradFields.getString("username"))
        assertEquals("example", server.gradFields.getString("mm"))
        assertEquals("validation-id", server.gradFields.getString("uuid"))
        assertFalse(server.gradFields.getBoolean("rememberMe"))
        assertEquals("Bearer sample-token", server.profileAuthorization)
        assertTrue(server.profileCookie.contains("Admin-Token=sample-token"))
        assertEquals("https://yjsgl.cauc.edu.cn/", server.signinHeaders["Referer"])
        assertEquals("application/json;charset=UTF-8", server.signinHeaders["Content-Type"])
        assertEquals("true", server.signinHeaders["NewWeb"])
        assertEquals("Ajax_Request", server.signinHeaders["X-KL-kfa-Ajax-Request"])
        assertFalse(server.signinHeaders.containsKey("Authorization"))
        assertEquals("true", server.profileHeaders["NewWeb"])
        assertEquals("Ajax_Request", server.profileHeaders["X-KL-kfa-Ajax-Request"])
        assertTrue(server.paths.none { it.startsWith("/kbcx/") || it.startsWith("/kwgl/") || it.startsWith("/cjcx/") })
    }

    @Test fun `graduate login carries the guest session cookie into the JSON request`() {
        val requests = mutableListOf<String>()
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/") { exchange ->
            val path = exchange.requestURI.path
            requests += path
            val headers = exchange.requestHeaders
            val cookies = headers.getFirst("Cookie").orEmpty()
            val payload = exchange.requestBody.use { it.readBytes().toString(Charsets.UTF_8) }
            val (status, body) = when (path) {
                "/getVerifyCodeBase64" -> {
                    exchange.responseHeaders.add("Set-Cookie", "JSESSIONID=guest-session; Path=/; HttpOnly")
                    200 to """{"code":200,"uuid":"validation-id"}"""
                }
                "/login" -> if (exchange.requestMethod == "POST" && "JSESSIONID=guest-session" in cookies &&
                    headers.getFirst("NewWeb") == "true" && JSONObject(payload).getString("uuid") == "validation-id")
                    200 to """{"code":200,"token":"student-token"}""" else 401 to "{}"
                "/getInfo" -> if ("JSESSIONID=guest-session" in cookies && "Admin-Token=student-token" in cookies)
                    200 to """{"user":{"loginId":"student-a","username":"学生甲","organName":"学院"}}""" else 401 to "{}"
                "/grzxgl/getXyjd4Xs" -> 503 to ""
                else -> 404 to ""
            }
            val bytes = body.toByteArray(Charsets.UTF_8)
            exchange.sendResponseHeaders(status, if (bytes.isEmpty()) -1 else bytes.size.toLong())
            exchange.responseBody.use { it.write(bytes) }
        }
        server.start()
        try {
            val connection = UrlConnectionTransport()
            val localTransport = object : SchoolTransport {
                override fun clear() = connection.clear()
                override fun request(url: String, method: String, headers: Map<String, String>, body: String?) =
                    connection.request("http://127.0.0.1:${server.address.port}${URI(url).rawPath}", method, headers, body)
            }
            val api = GraduateApi(SchoolClient(localTransport), "student-a", "example")
            assertEquals(StudentProfile("student-a", "学生甲", "学院", "", ""), api.profile())
            assertEquals(listOf("/getVerifyCodeBase64", "/login", "/getInfo", "/grzxgl/getXyjd4Xs"), requests)
        } finally {
            server.stop(0)
        }
    }

    @Test fun `graduate login keeps the WebVPN route after opening the guest session`() {
        val school = AcademicSchool()
        val vpnHost = "https-yjsgl-cauc-edu-cn-443.webvpn.cauc.edu.cn"
        val transport = object : SchoolTransport {
            override fun clear() = school.clear()
            override fun request(url: String, method: String, headers: Map<String, String>, body: String?): HttpResponse {
                val target = URI(url)
                if (target.host == "yjsgl.cauc.edu.cn") throw IOException("校园网不可达")
                assertEquals(vpnHost, target.host)
                assertTrue(headers["Cookie"].orEmpty().contains("webvpn-token=sample-vpn"))
                return school.request(url, method, headers, body)
            }
        }
        val api = GraduateApi(SchoolClient(transport, vpnToken = "sample-vpn"), "student-a", "example")
        assertEquals("研究生甲", api.profile().name)
        assertEquals("https://$vpnHost/", school.signinHeaders["Referer"])
    }

    @Test fun `graduate verification uses the same challenge when the user enters a code`() {
        val school = AcademicSchool()
        val transport = object : SchoolTransport {
            override fun clear() = school.clear()
            override fun request(url: String, method: String, headers: Map<String, String>, body: String?): HttpResponse =
                if (URI(url).path == "/getVerifyCodeBase64") {
                    HttpResponse(200, """{"needVerifyCode":true,"uuid":"puzzle-id","img":"image-value"}""", emptyMap())
                } else school.request(url, method, headers, body)
        }
        val api = GraduateApi(SchoolClient(transport), "student-a", "example")
        val challenge = assertThrows(GraduateVerificationRequired::class.java) { api.profile() }
        assertEquals("image-value", challenge.imageBase64)
        assertEquals(0, school.gradLogins)
        assertEquals("研究生甲", api.profile("1234").name)
        assertEquals("puzzle-id", school.gradFields.getString("uuid"))
        assertEquals("1234", school.gradFields.getString("code"))
    }

    @Test fun `graduate session refreshes once and rejects other accounts`() {
        val server = AcademicSchool(expireProfile = true)
        val api = GraduateApi(SchoolClient(server), "student-a", "example")
        assertEquals("student-a", api.profile().studentId)
        assertEquals(2, server.gradLogins)
        val wrong = GraduateApi(SchoolClient(AcademicSchool(profileId = "other")), "student-a", "example")
        assertThrows(SchoolException::class.java) { wrong.profile() }
    }

    @Test fun `graduate login shows school error and hides credentials`() {
        val school = AcademicSchool()
        val transport = object : SchoolTransport {
            override fun clear() = school.clear()
            override fun request(url: String, method: String, headers: Map<String, String>, body: String?): HttpResponse =
                if (URI(url).path == "/login") HttpResponse(200,
                    JSONObject().put("code", 2).put("msg", "账号 student-a 登录失败").toString(), emptyMap())
                else school.request(url, method, headers, body)
        }
        val api = GraduateApi(SchoolClient(transport), "student-a", "example")
        val error = assertThrows(SchoolException::class.java) { api.profile() }
        assertEquals("账号 [学号] 登录失败", error.message)
    }

    @Test fun `graduate login rejects an HTML response`() {
        val school = AcademicSchool()
        val transport = object : SchoolTransport {
            override fun clear() = school.clear()
            override fun request(url: String, method: String, headers: Map<String, String>, body: String?): HttpResponse =
                if (URI(url).path == "/login") HttpResponse(200, "<html>登录</html>", emptyMap())
                else school.request(url, method, headers, body)
        }
        val api = GraduateApi(SchoolClient(transport), "student-a", "example")
        val error = assertThrows(SchoolException::class.java) { api.profile() }
        assertEquals("学校未返回登录结果", error.message)
    }

    @Test fun `graduate login requires the guest verification id`() {
        val school = AcademicSchool()
        val transport = object : SchoolTransport {
            override fun clear() = school.clear()
            override fun request(url: String, method: String, headers: Map<String, String>, body: String?): HttpResponse =
                if (URI(url).path == "/getVerifyCodeBase64") HttpResponse(200,
                    JSONObject().put("code", 401).put("msg", "登录已过期").toString(), emptyMap())
                else school.request(url, method, headers, body)
        }
        val api = GraduateApi(SchoolClient(transport), "student-a", "example")
        val error = assertThrows(SchoolException::class.java) { api.profile() }
        assertEquals("无法建立研究生登录会话，请刷新重试", error.message)
        assertEquals(0, school.gradLogins)
    }

    @Test fun `week labels and beijing term dates preserve odd and even weeks`() {
        assertEquals(listOf(1, 3, 5, 8, 10), parseCourseWeeks("1-5周(单),8-10周(双)"))
        assertEquals("2026-08-31", mondayOf("2026-09-02"))
        val now = beijingTime("2026-09-07 08:00", "yyyy-MM-dd HH:mm")
        assertEquals(2, weekOf("2026-08-31", now))
        assertEquals(1, weekday(now))
        assertEquals(AcademicTerm(2026, "3"), currentTerm(now))
    }

    @Test fun `demo academics stays in memory for each identity`() {
        val school = SchoolClient.demo()
        assertEquals("演示用户", school.academicApi(StudentType.POSTGRADUATE).profile().name)
        val undergraduate = school.academicApi(StudentType.UNDERGRADUATE) as UndergraduateAcademicApi
        assertTrue(undergraduate.schedule(AcademicTerm(2026, "3")).courses.isNotEmpty())
        assertTrue(undergraduate.exams(AcademicTerm(2026, "3")).isNotEmpty())
        assertTrue(undergraduate.grades(AcademicTerm(2026, "3"), 1).items.isNotEmpty())
    }
}

private class AcademicSchool(
    private val profileId: String = "student-a",
    private var expireProfile: Boolean = false,
    private var expireUndergraduate: Boolean = false,
    private val pagedUndergraduate: Boolean = false,
) : SchoolTransport {
    val paths = mutableListOf<String>()
    var undergradLogins = 0
    var gradLogins = 0
    var scheduleFields = emptyMap<String, String>()
    var gradeFields = emptyMap<String, String>()
    val examPages = mutableListOf<String>()
    var classroomFields = emptyMap<String, String>()
    var gradFields = JSONObject()
    var signinHeaders = emptyMap<String, String>()
    var profileHeaders = emptyMap<String, String>()
    var profileAuthorization = ""
    var profileCookie = ""
    override fun clear() = Unit
    override fun request(url: String, method: String, headers: Map<String, String>, body: String?): HttpResponse {
        val path = URI(url).path
        paths += path
        val fields = body.orEmpty().split('&').mapNotNull { entry ->
            val bits = entry.split('=', limit = 2)
            if (bits.size == 2) URLDecoder.decode(bits[0], "UTF-8") to URLDecoder.decode(bits[1], "UTF-8") else null
        }.toMap()
        fun json(data: JSONObject) = HttpResponse(200, data.toString(), emptyMap())
        return when (path) {
            "/mhsso/ltappiotlogin" -> { undergradLogins++; HttpResponse(302, "", mapOf("Location" to listOf("/kbcx/index"))) }
            "/kbcx/index" -> HttpResponse(200, "课表", emptyMap())
            "/kbcx/xskbcx_cxXsgrkb.html" -> {
                scheduleFields = fields
                json(JSONObject().put("xsxx", JSONObject().put("XH", profileId).put("XM", "测试学生").put("YXMC", "学院"))
                    .put("kbList", JSONArray().put(JSONObject().put("kcmc", "数学").put("xqj", "2").put("jcs", "1-2节")
                        .put("zcd", "1-16周(单)").put("xm", "张老师").put("cdmc", "101"))))
            }
            "/kwgl/kscx_cxXsksxxIndex.html" -> {
                if (expireUndergraduate) {
                    expireUndergraduate = false
                    return HttpResponse(200, "<form><input id='yhm'></form>", emptyMap())
                }
                val page = fields.getValue("page")
                examPages += page
                val count = if (pagedUndergraduate && page == "1") 50 else 1
                val data = JSONArray(List(count) { index -> JSONObject().put("kcmc", "数学 $page-$index")
                    .put("xh", "student-a").put("kssj", "第17周,星期一,(2026-12-21),9:00-11:00").put("cdmc", "101") })
                json(JSONObject().put("items", data).put("totalResult", if (pagedUndergraduate) 51 else 1))
            }
            "/cjcx/cjcx_cxXsgrcj.html" -> {
                gradeFields = fields
                val data = JSONArray().put(JSONObject().put("xh", "student-a").put("kcmc", "数学").put("cj", "优秀").put("xf", "4"))
                json(JSONObject().put("items", data).put("totalResult", if (pagedUndergraduate) 101 else 1))
            }
            "/cdjy/cdjy_cxKxcdlb.html" -> {
                classroomFields = fields
                json(JSONObject().put("items", JSONArray().put(JSONObject().put("cdmc", "教室 101").put("jxlmc", "教学楼")
                    .put("zws", "80").put("cdlbmc", "普通教室"))))
            }
            "/getVerifyCodeBase64" -> json(JSONObject().put("code", 200).put("uuid", "validation-id"))
            "/login" -> {
                gradLogins++
                gradFields = JSONObject(body.orEmpty())
                signinHeaders = headers
                json(JSONObject().put("code", 200).put("token", "sample-token"))
            }
            "/getInfo" -> {
                profileHeaders = headers
                profileAuthorization = headers["Authorization"].orEmpty(); profileCookie = headers["Cookie"].orEmpty()
                if (expireProfile) { expireProfile = false; json(JSONObject().put("code", 401)) }
                else json(JSONObject().put("code", 200).put("user", JSONObject().put("loginId", profileId).put("username", "研究生甲")
                    .put("organName", "测试学院").put("roles", JSONArray().put(JSONObject().put("roleName", "学生-在校")))))
            }
            "/grzxgl/getXyjd4Xs" -> HttpResponse(200, JSONArray().put(JSONObject().put("hjmc", "师生双选").put("hjms", "导师:导师甲")).toString(), emptyMap())
            else -> error("Unexpected request $path")
        }
    }
}
