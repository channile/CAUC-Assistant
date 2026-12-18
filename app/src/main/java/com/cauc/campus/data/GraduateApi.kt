package com.cauc.campus.data

import org.json.JSONArray
import org.json.JSONObject
import java.math.RoundingMode
import java.net.URLEncoder

internal class GraduateVerificationRequired(val imageBase64: String) : Exception()

internal class GraduateApi(
    private val school: SchoolClient,
    private val sid: String,
    private val password: String,
) : GraduateAcademicApi {
    private var token = ""
    private var verificationId = ""
    private var userId = ""

    private fun request(
        path: String,
        method: String = "GET",
        contentType: String? = null,
        body: String? = null,
        allowVpnFallback: Boolean = false,
        extraHeaders: Map<String, String> = mapOf("Accept" to "application/json, text/plain, */*", "NewWeb" to "true", "noApiResult" to "true"),
    ): HttpResponse {
        val headers = buildMap {
            putAll(extraHeaders)
            put("X-KL-kfa-Ajax-Request", "Ajax_Request")
            put("X-Requested-With", "XMLHttpRequest")
            put("Referer", "$GRAD_BASE/")
            if (contentType != null) put("Content-Type", contentType)
            if (method == "POST") put("Origin", GRAD_BASE)
            if (token.isNotEmpty()) {
                put("Authorization", "Bearer $token")
                put("Cookie", "Admin-Token=$token")
            }
        }
        return school.academicRequest(GRAD_BASE + path, method, headers, body, allowVpnFallback)
    }

    private fun login(verificationCode: String) {
        if (sid.isBlank() || password.isBlank()) throw SchoolException("请重新登录后查看研究生资料")
        if (verificationCode.isBlank() || verificationId.isBlank()) {
            val uuid = URLEncoder.encode(verificationId, "UTF-8")
            val challenge = request("/getVerifyCodeBase64?uuid=$uuid&time=${System.currentTimeMillis()}", allowVpnFallback = true)
            val data = challenge.json()
            verificationId = data?.text("uuid").orEmpty()
            if (challenge.status != 200 || data == null || verificationId.isBlank()) {
                throw SchoolException("无法建立研究生登录会话，请刷新重试")
            }
            if (data.optBoolean("needVerifyCode")) {
                val image = data.text("img").ifBlank { throw SchoolException("学校未返回验证码，请刷新重试") }
                throw GraduateVerificationRequired(image)
            }
        }

        val form = JSONObject().put("username", sid.trim()).put("mm", password)
            .put("rememberMe", false).put("uuid", verificationId)
        if (verificationCode.isNotBlank()) form.put("code", verificationCode)
        verificationId = ""
        val response = request("/login", "POST", "application/json;charset=UTF-8", form.toString())
        val data = response.json()
        if (response.sessionExpired(data)) throw SchoolException("研究生登录会话已过期，请刷新重试")
        if (response.status != 200) throw SchoolException("研究生系统登录失败（HTTP ${response.status}）")
        token = data?.text("token").orEmpty()
        if (token.isBlank()) {
            val message = data?.text("msg").orEmpty().ifBlank { "学校未返回登录结果" }
                .replace(sid, "[学号]").replace(password, "[密码]").take(120)
            throw SchoolException(message)
        }
    }

    override fun profile(): StudentProfile = profile("")

    fun profile(verificationCode: String): StudentProfile {
        repeat(2) { attempt ->
            if (token.isBlank()) login(if (attempt == 0) verificationCode else "")
            val response = request("/getInfo")
            val json = response.json()
            if (response.sessionExpired(json)) {
                token = ""
                if (attempt == 0) return@repeat
                throw SchoolException("研究生系统会话已过期，请重试")
            }
            if (response.status != 200 || json == null) throw SchoolException("研究生资料暂不可用（HTTP ${response.status}）")
            val user = json.optJSONObject("user") ?: throw SchoolException("学校未返回研究生资料")
            val id = user.text("loginId")
            if (id != sid) throw SchoolException("研究生系统账号不匹配，请重新登录")
            val name = user.text("username").ifBlank { throw SchoolException("学校未返回研究生姓名") }
            userId = user.text("userId")
            val roles = user.optJSONArray("roles")
            val role = (0 until (roles?.length() ?: 0)).asSequence()
                .mapNotNull { roles?.optJSONObject(it)?.text("roleName") }
                .firstOrNull { it.isNotBlank() }.orEmpty()
            return StudentProfile(id, name, user.text("organName"), user.text("majorName"), user.text("className"), role, tutor())
        }
        throw SchoolException("研究生资料暂不可用")
    }

    override fun schedule(termId: String?): GraduateSchedule {
        repeat(2) { attempt ->
            if (token.isBlank() || userId.isBlank()) profile()
            if (userId.isBlank()) throw SchoolException("学校未返回研究生用户标识")
            try {
                val termsResponse = scheduleRequest("/py/badge/pyBadge/queryXq4Pk", "")
                val values = runCatching { JSONArray(termsResponse.body) }.getOrNull()
                    ?: throw SchoolException("学校未返回课表学期")
                val terms = graduateTerms(values)
                val page = scheduleRequest("/py/kbgl/enterQueryXskb4GlyMs").body
                val select = GRAD_TERM_ELEMENT.find(page)?.value
                val currentTerm = select?.let { GRAD_TERM_VALUE.find(it)?.groupValues?.get(1) }
                    ?: throw SchoolException("学校未返回当前课表学期")
                if (terms.none { it.id == currentTerm }) throw SchoolException("学校未返回当前课表学期")
                val term = terms.firstOrNull { it.id == (termId ?: currentTerm) }
                    ?: throw SchoolException("课表学期不可用，请重新选择")
                val params = "userId=${encode(userId)}&xqbh=${encode(term.id)}"
                val info = scheduleRequest("/py/kbgl/getZkbJbxx4Xs", params).json()
                    ?: throw SchoolException("学校未返回课表信息")
                val total = info.text("zdzc").ifBlank { throw SchoolException("学校未返回课表周数") }
                val response = scheduleRequest("/py/kbgl/getZkb4Xs", "zdzc=${encode(total)}&$params")
                val grid = runCatching { JSONArray(response.body) }.getOrNull()
                    ?: throw SchoolException("学校未返回课表")
                return parseGraduateSchedule(grid, term, terms, currentTerm)
            } catch (_: GraduateSessionExpired) {
                token = ""
                userId = ""
                if (attempt == 1) throw SchoolException("研究生系统会话已过期，请刷新重试")
            }
        }
        throw SchoolException("研究生课表暂不可用")
    }

    override fun exams(termId: String?): GraduateExams {
        repeat(2) { attempt ->
            if (token.isBlank()) profile()
            try {
                val page = examRequest("/py/kwgl/enterQueryKsXx4Xs", html = true).body
                val terms = graduateTerms(examArray("/badge/queryXq4Pk"))
                val currentTerm = GRAD_TERM_ELEMENT.find(page)?.value?.let { GRAD_TERM_VALUE.find(it)?.groupValues?.get(1) }
                    ?: throw SchoolException("学校未返回当前考试学期")
                if (terms.none { it.id == currentTerm }) throw SchoolException("学校未返回当前考试学期")
                val term = terms.firstOrNull { it.id == (termId ?: currentTerm) }
                    ?: throw SchoolException("考试学期不可用，请重新选择")
                val roomValues = examArray("/badge/queryAllJs")
                val rooms = (0 until roomValues.length()).mapNotNull { index ->
                    roomValues.optJSONObject(index)?.let { it.text("jsId") to it.text("jsmc") }
                }.toMap()
                val condition = JSONObject().put("xqbh", term.id).put("kc", JSONObject.NULL)
                    .put("jsId", JSONObject.NULL).put("kssj", JSONObject.NULL)
                val exams = mutableListOf<AcademicExam>()
                var pageNum = 1
                var total = 0
                do {
                    val gridInfo = JSONObject().put("page", JSONObject().put("pageNum", pageNum)
                        .put("pageSize", 100).put("total", total))
                    val response = examRequest("/py/kwgl/queryXsKwxx", "condition=${encode(condition.toString())}&_gridInfo=${encode(gridInfo.toString())}")
                    val data = response.json() ?: throw SchoolException("学校未返回考试安排")
                    val rows = data.optJSONArray("rows") ?: throw SchoolException("学校未返回考试安排")
                    total = data.optInt("total", rows.length())
                    for (index in 0 until rows.length()) {
                        val row = rows.optJSONObject(index) ?: continue
                        exams += graduateExam(row, rooms)
                    }
                    val hasMore = rows.length() > 0 && pageNum * 100 < total
                    pageNum++
                } while (hasMore)
                return GraduateExams(term, terms, currentTerm, exams.distinct().sortedWith(compareBy({ it.date.ifBlank { "9999" } }, { it.time })))
            } catch (_: GraduateSessionExpired) {
                token = ""
                userId = ""
                if (attempt == 1) throw SchoolException("研究生系统会话已过期，请刷新重试")
            }
        }
        throw SchoolException("研究生考试安排暂不可用")
    }

    private fun examArray(path: String): JSONArray {
        val response = examRequest(path)
        return runCatching { JSONArray(response.body) }.getOrNull() ?: throw SchoolException("学校未返回考务查询数据")
    }

    private fun examRequest(path: String, body: String? = null, html: Boolean = false): HttpResponse {
        val headers = if (html) mapOf("Accept" to "*/*", "rtnType" to "html")
            else mapOf("Accept" to if (body == null) "*/*" else "application/json, text/javascript, */*; q=0.01")
        val response = request(path, "POST", body?.let { "application/x-www-form-urlencoded" }, body.orEmpty(), extraHeaders = headers)
        return checkedResponse(response, "研究生考务查询")
    }

    override fun grades(): List<AcademicGrade> {
        repeat(2) { attempt ->
            if (token.isBlank()) profile()
            try {
                val page = request("/py/cjgl/enterCxXscj4Xs", "POST", body = "",
                    extraHeaders = mapOf("Accept" to "*/*", "rtnType" to "html"))
                checkedResponse(page, "研究生成绩查询")
                val courseTypes = gradeDictionary("select_dict_KCFL")
                val examSources = gradeDictionary("select_dict_KSLY")
                val examStatuses = gradeDictionary("select_dict_KSQK")
                val rows = gradeContext("kccjList")
                return (0 until rows.length()).mapNotNull { index ->
                    val row = rows.optJSONObject(index) ?: return@mapNotNull null
                    val courseCode = row.text("kch")
                    val name = row.text("kcmc").ifBlank { courseCode }
                    val term = row.text("xqmc").ifBlank {
                        row.text("xqxh").takeIf { it.isNotBlank() }?.let { "第${it}学期" }.orEmpty()
                    }
                    val credit = row.text("hqxf").let { value ->
                        value.toBigDecimalOrNull()?.setScale(1, RoundingMode.HALF_UP)?.toPlainString() ?: value
                    }
                    AcademicGrade(name = name, score = row.text("kscj"), credit = credit, gradePoint = "",
                        courseType = courseTypes[row.text("kcfl")].orEmpty(), courseCode = courseCode, term = term,
                        hours = row.text("xs"), examSource = examSources[row.text("ksly")].orEmpty(),
                        examStatus = examStatuses[row.text("ksqk")].orEmpty(), note = row.text("cjsm"))
                }
            } catch (_: GraduateSessionExpired) {
                token = ""
                userId = ""
                if (attempt == 1) throw SchoolException("研究生系统会话已过期，请刷新重试")
            }
        }
        throw SchoolException("研究生成绩暂不可用")
    }

    private fun gradeContext(key: String): JSONArray {
        val response = request("/sysCommon/getContextData", "POST", "application/x-www-form-urlencoded; charset=UTF-8",
            "key=${encode(key)}", extraHeaders = mapOf("Accept" to "*/*"))
        checkedResponse(response, "研究生成绩查询")
        return runCatching { JSONArray(response.body) }.getOrNull() ?: throw SchoolException("学校未返回成绩查询数据")
    }

    private fun gradeDictionary(key: String): Map<String, String> {
        val values = gradeContext(key)
        return (0 until values.length()).mapNotNull { index ->
            values.optJSONObject(index)?.let { it.text("value") to it.text("text") }
        }.toMap()
    }

    private fun scheduleRequest(path: String, body: String? = null): HttpResponse {
        val response = if (body == null) request(path) else
            request(path, "POST", "application/x-www-form-urlencoded; charset=UTF-8", body)
        return checkedResponse(response, "研究生课表查询")
    }

    private fun checkedResponse(response: HttpResponse, operation: String): HttpResponse {
        val data = response.json()
        if (response.sessionExpired(data)) throw GraduateSessionExpired()
        if (response.status != 200 || data?.optBoolean("success", true) == false) {
            val message = data?.text("msg").orEmpty().ifBlank { "${operation}失败（HTTP ${response.status}）" }
            throw SchoolException(message)
        }
        return response
    }

    private fun tutor(): String = runCatching {
        val result = request("/grzxgl/getXyjd4Xs", "POST", "application/x-www-form-urlencoded; charset=UTF-8", "a=1")
        val rows = JSONArray(result.body)
        (0 until rows.length()).asSequence().mapNotNull { rows.optJSONObject(it) }
            .map { it.text("hjmc") + it.text("hjms") }
            .mapNotNull { GRAD_TUTOR.find(it)?.groupValues?.get(1) }.firstOrNull().orEmpty()
    }.getOrDefault("")
}

private class GraduateSessionExpired : Exception()

private fun graduateTerms(values: JSONArray): List<GraduateTerm> = (0 until values.length()).mapNotNull { index ->
    values.optJSONObject(index)?.let { item ->
        val id = item.text("xqbh")
        val label = item.text("pkxq")
        if (id.isBlank() || label.isBlank()) null else GraduateTerm(id, label)
    }
}

private fun graduateExam(row: JSONObject, rooms: Map<String, String>): AcademicExam {
    val start = beijingTime(row.text("kssj"), "yyyyMMddHHmmss")
    val end = beijingTime(row.text("jzsj"), "yyyyMMddHHmmss")
    val date = start.takeIf { it >= 0 }?.let { formatBeijing(it, "yyyy-MM-dd") }.orEmpty()
    val time = listOf(start, end).filter { it >= 0 }.joinToString("–") { formatBeijing(it, "HH:mm") }
    val room = row.text("jsId").split(',').mapNotNull { rooms[it.trim()] }.filter { it.isNotBlank() }.joinToString("、")
    val courseCode = row.text("kch")
    return AcademicExam(row.text("kcmc").ifBlank { courseCode }, date, time, room, "", "", courseCode, row.text("zqmc"))
}

private data class GraduateCourseGroup(val id: String, val name: String, val teacher: String, val room: String, val day: Int)
private data class GraduateCourseSlot(val group: GraduateCourseGroup, val first: Int, var last: Int)
private data class GraduateCourseKey(val group: GraduateCourseGroup, val first: Int, val last: Int)

internal fun parseGraduateSchedule(grid: JSONArray, term: GraduateTerm, terms: List<GraduateTerm>, currentTermId: String): GraduateSchedule {
    if (grid.length() == 0) throw SchoolException("学校未返回课表日期")
    val dates = mutableListOf<List<String>>()
    val combined = linkedMapOf<GraduateCourseKey, MutableList<Int>>()
    for (week in 0 until grid.length()) {
        val rows = grid.optJSONArray(week) ?: throw SchoolException("学校返回的课表格式不完整")
        val header = rows.optJSONObject(0) ?: throw SchoolException("学校未返回课表日期")
        val days = (1..7).map { day -> GRAD_DATE.find(header.text("z$day"))?.value.orEmpty() }
        if (days.first().isBlank()) throw SchoolException("学校未返回课表日期")
        dates += days
        val active = mutableMapOf<GraduateCourseGroup, GraduateCourseSlot>()
        val slots = mutableListOf<GraduateCourseSlot>()
        for (index in 1 until rows.length()) {
            val row = rows.optJSONObject(index) ?: continue
            val period = GRAD_PERIOD.find(row.text("jc"))?.groupValues?.get(1)?.toIntOrNull() ?: continue
            for (day in 1..7) {
                val lessons = row.optJSONArray("z$day") ?: continue
                for (lesson in 0 until lessons.length()) {
                    val item = lessons.optJSONObject(lesson) ?: continue
                    val rawName = item.text("kcmc").ifBlank { item.text("kch") }
                    val name = GRAD_COURSE_NAME.find(rawName)?.groupValues?.get(1) ?: rawName
                    if (name.isBlank()) continue
                    val group = GraduateCourseGroup(item.text("jxrwId").ifBlank { item.text("kch").ifBlank { name } },
                        name, item.text("rkjs"), item.text("js"), day)
                    val previous = active[group]
                    if (previous != null && previous.last == period - 1) previous.last = period
                    else GraduateCourseSlot(group, period, period).also { active[group] = it; slots += it }
                }
            }
        }
        slots.forEach { slot -> combined.getOrPut(GraduateCourseKey(slot.group, slot.first, slot.last)) { mutableListOf() } += week + 1 }
    }
    val courses = combined.map { (key, weeks) ->
        val group = key.group
        AcademicCourse(group.name, group.teacher, group.room, group.day, key.first, key.last, weeks, graduateWeekLabel(weeks))
    }
    return GraduateSchedule(term, terms, currentTermId, dates, courses)
}

private fun graduateWeekLabel(weeks: List<Int>): String {
    val ranges = mutableListOf<String>()
    var start = weeks.first()
    var end = start
    for (week in weeks.drop(1)) {
        if (week == end + 1) end = week else {
            ranges += if (start == end) "$start" else "$start–$end"
            start = week
            end = week
        }
    }
    ranges += if (start == end) "$start" else "$start–$end"
    return ranges.joinToString(",") + "周"
}

private fun encode(value: String): String = URLEncoder.encode(value, "UTF-8")

private fun HttpResponse.json(): JSONObject? = runCatching { JSONObject(body) }.getOrNull()
private fun HttpResponse.sessionExpired(json: JSONObject?): Boolean =
    status == 401 || status in 300..399 || json?.text("code") == "401" || json?.text("type") == "sessionout"
private fun JSONObject.text(key: String): String = optString(key).trim().takeUnless { it == "null" }.orEmpty()

private const val GRAD_BASE = "https://yjsgl.cauc.edu.cn"
private val GRAD_TUTOR = Regex("导师[:：]\\s*([^\\s，,、；;|]+(?:[，,、][^\\s，,、；;|]+)*)")
private val GRAD_TERM_ELEMENT = Regex("""<[^>]*\bid\s*=\s*['"]xqbh['"][^>]*>""", RegexOption.IGNORE_CASE)
private val GRAD_TERM_VALUE = Regex("""\bdata-value\s*=\s*['"]([^'"]+)['"]""", RegexOption.IGNORE_CASE)
private val GRAD_DATE = Regex("\\d{4}-\\d{2}-\\d{2}")
private val GRAD_PERIOD = Regex("^(\\d+)\\s*\\(")
private val GRAD_COURSE_NAME = Regex("【(.+)】$")
