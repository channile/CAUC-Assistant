package com.cauc.campus.data

import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.URI
import java.net.URLEncoder
import java.util.Locale

internal class UndergraduateApi(private val school: SchoolClient, private val sid: String) : UndergraduateAcademicApi {
    private val base = "http://jwgl.cauc.edu.cn"
    private var signedIn = false
    private var latestProfile: StudentProfile? = null
    private fun encode(value: String) = URLEncoder.encode(value, "UTF-8")
    private fun form(vararg fields: Pair<String, String>) = fields.joinToString("&") { "${encode(it.first)}=${encode(it.second)}" }

    private fun ensureSession() {
        if (signedIn) return
        if (sid.isBlank()) throw SchoolException("请先登录")
        val target = "kbcx/xskbcxMobile_cxTimeTableIndex.html?gnmkdm=Y253511"
        val entry = "$base/mhsso/ltappiotlogin?loginName=${encode(sid)}&url=${encode(target)}"
        var url = entry
        var renewedVpn = false
        repeat(12) {
            val response = school.academicRequest(url)
            if (response.status in 300..399) {
                val location = response.header("Location") ?: throw SchoolException("本科教务未返回登录跳转")
                val next = URI(url).resolve(location)
                if (next.host == "webvpn.cauc.edu.cn") {
                    if (renewedVpn) throw SchoolException("本科教务无法通过 WebVPN 登录，请稍后重试")
                    school.renewAcademicVpn()
                    renewedVpn = true
                    url = entry
                    return@repeat
                }
                if (next.host !in undergraduateLoginHosts)
                    throw SchoolException("本科教务登录跳转异常")
                url = next.toString()
            } else {
                if (response.status != 200 || url.contains("login_slogin", true) || isLoginPage(response.body))
                    throw SchoolException("本科教务登录未完成，请检查校园网或 WebVPN")
                signedIn = true
                return
            }
        }
        throw SchoolException("本科教务登录跳转次数过多")
    }

    private fun query(path: String, body: String): JSONObject {
        repeat(2) { attempt ->
            ensureSession()
            val response = try {
                school.academicRequest(base + path, "POST", mapOf(
                    "Content-Type" to "application/x-www-form-urlencoded; charset=UTF-8",
                    "Accept" to "application/json, text/javascript, */*; q=0.01",
                    "X-Requested-With" to "XMLHttpRequest",
                ), body)
            } catch (error: IOException) {
                signedIn = false
                throw error
            }
            val data = if (response.status == 200) runCatching { JSONObject(response.body) }.getOrNull() else null
            val expired = response.status in 300..399 || response.status == 401 || response.status == 403 ||
                data?.optInt("code") in setOf(401, 403) || data?.text("type") == "sessionout" || isLoginPage(response.body)
            if (!expired) {
                if (response.status != 200) throw SchoolException("本科教务查询失败（HTTP ${response.status}）")
                return data ?: throw SchoolException("本科教务返回了无法识别的数据，请稍后重试")
            }
            signedIn = false
            if (attempt == 1) throw SchoolException("本科教务会话已失效，请刷新后重试")
        }
        throw SchoolException("本科教务暂不可用")
    }

    override fun profile(): StudentProfile = latestProfile ?: schedule(currentTerm()).profile
        ?: throw SchoolException("学校未返回本科生资料")

    override fun schedule(term: AcademicTerm): AcademicSchedule {
        val data = query("/kbcx/xskbcx_cxXsgrkb.html?gnmkdm=Y253511", form("xnm" to term.year.toString(), "xqm" to term.code,
            "kblx" to "1", "doType" to "app"))
        val rows = data.optJSONArray("kbList") ?: throw SchoolException("学校未返回课表")
        val profile = data.optJSONObject("xsxx")?.let { item ->
            val id = item.text("XH").ifBlank { item.text("xh") }
            if (id.isNotBlank() && id != sid) throw SchoolException("本科教务账号不匹配，请重新登录")
            val name = item.text("XM").ifBlank { item.text("xm") }
            if (name.isBlank() || id.isBlank()) null else StudentProfile(id, name,
                item.text("YXMC").ifBlank { item.text("JGMC").ifBlank { item.text("BMMC") } },
                item.text("ZYMC"), item.text("BJMC"))
        }
        if (profile != null) latestProfile = profile
        val courses = rows.objects().mapNotNull { row ->
            val name = row.text("kcmc")
            val day = row.optInt("xqj", 0)
            val period = coursePeriod.find(row.text("jcs").ifBlank { row.text("jcor").ifBlank { row.text("jc") } })
            val first = period?.groupValues?.get(1)?.toIntOrNull() ?: return@mapNotNull null
            val last = period.groupValues[2].toIntOrNull() ?: first
            if (name.isBlank() || day !in 1..7 || first <= 0 || last < first) return@mapNotNull null
            val weeks = row.text("zcd")
            AcademicCourse(name, row.text("xm"), row.text("cdmc"), day, first, last, parseCourseWeeks(weeks), weeks)
        }
        return AcademicSchedule(profile, courses)
    }

    override fun exams(term: AcademicTerm): List<AcademicExam> {
        val exams = mutableListOf<AcademicExam>()
        var page = 1
        val pageSize = 50
        do {
            val data = query("/kwgl/kscx_cxXsksxxIndex.html?doType=query", form(
                "xnm" to term.year.toString(), "xqm" to term.code, "ksmcdmb_id" to "", "kch" to "", "kc" to "", "ksrq" to "", "kkbm_id" to "",
                "page" to page.toString(), "rows" to pageSize.toString(), "zd_fzdm" to "N358105-xs",
            ))
            val rows = data.rows("考试安排")
            exams += rows.map(::exam)
            val hasMore = rows.isNotEmpty() && data.hasMore(page, pageSize) == true
            page++
        } while (hasMore)
        return exams.distinct().sortedWith(compareBy({ it.date.ifBlank { "9999" } }, { it.time }))
    }

    override fun grades(term: AcademicTerm, page: Int): AcademicGradePage {
        val pageSize = 100
        val body = form("xnm" to term.year.toString(), "xqm" to term.code, "_search" to "false", "nd" to System.currentTimeMillis().toString(),
            "queryModel.showCount" to pageSize.toString(), "queryModel.currentPage" to page.toString(), "queryModel.sortName" to "", "queryModel.sortOrder" to "asc", "time" to "0")
        val data = query("/cjcx/cjcx_cxXsgrcj.html?doType=query&gnmkdm=N305005", body)
        val rows = data.rows("成绩")
        val grades = rows.map { item ->
            checkStudent(item)
            AcademicGrade(item.text("kcmc"), item.text("cj"), item.text("xf"), item.text("jd"), item.text("kcxzmc"))
        }
        return AcademicGradePage(grades, grades.isNotEmpty() && (data.hasMore(page, pageSize) ?: (grades.size == pageSize)))
    }

    override fun classrooms(term: AcademicTerm, filter: ClassroomQuery): List<Classroom> {
        val campus = when (filter.campus) {
            ClassroomCampus.DONGLI -> "1"
            ClassroomCampus.NINGHE -> "DC1013A4886D7BE4E0538D01030A5566"
        }
        val periodMask = (filter.firstPeriod..filter.lastPeriod).sumOf { 1L shl (it - 1) }
        val data = query("/cdjy/cdjy_cxKxcdlb.html?doType=query&gnmkdm=N2155", form(
            "xqh_id" to campus, "xnm" to term.year.toString(), "xqm" to term.code,
            "cdlb_id" to "", "cdejlb_id" to "", "qszws" to "", "jszws" to "", "cdmc" to "", "cd_id" to "", "lh" to "",
            "jyfs" to "0", "cdjylx" to "", "sfbhkc" to "", "zcd" to (1L shl (filter.week - 1)).toString(),
            "xqj" to filter.weekday.toString(), "jcd" to periodMask.toString(), "queryModel.showCount" to "500",
            "queryModel.currentPage" to "1", "queryModel.sortName" to "cdbh", "queryModel.sortOrder" to "asc",
        ))
        return data.rows("空教室").mapNotNull { item ->
            item.text("cdmc").takeIf { it.isNotEmpty() }?.let { name ->
                Classroom(name, item.text("jxlmc"), item.text("zws"), item.text("cdlbmc"))
            }
        }
    }

    private fun checkStudent(item: JSONObject) {
        val id = item.text("xh").ifBlank { item.text("XH") }
        if (id.isNotBlank() && id != sid) throw SchoolException("本科教务账号不匹配，请重新登录")
    }

    private fun exam(item: JSONObject): AcademicExam {
        checkStudent(item)
        val text = item.text("kssj")
        val date = (examDate.find(text) ?: examDate.find(item.text("ksrq")))?.let { match ->
            val (year, month, day) = match.destructured
            String.format(Locale.ROOT, "%04d-%02d-%02d", year.toInt(), month.toInt(), day.toInt())
        }.orEmpty()
        val time = examTime.find(text)?.let { match ->
            val (from, to) = match.destructured
            "${from.padStart(5, '0')}–${to.padStart(5, '0')}"
        }.orEmpty()
        return AcademicExam(item.text("kcmc"), date, time, item.text("cdmc"), item.text("zwh").takeUnless { it == "0" }.orEmpty(),
            item.text("ksmc").ifBlank { if (date.isBlank() || time.isBlank()) text else "" })
    }
}

private val undergraduateLoginHosts = setOf("jwgl.cauc.edu.cn", "ec.cauc.edu.cn", "http-jwgl-cauc-edu-cn-80.webvpn.cauc.edu.cn",
    "https-jwgl-cauc-edu-cn-443.webvpn.cauc.edu.cn", "https-ec-cauc-edu-cn-443.webvpn.cauc.edu.cn")
private val coursePeriod = Regex("(\\d+)(?:\\s*[-–~]\\s*(\\d+))?")
private val examDate = Regex("(\\d{4})[-/年](\\d{1,2})[-/月](\\d{1,2})")
private val examTime = Regex("(\\d{1,2}:\\d{2})\\s*[-–—~至]\\s*(\\d{1,2}:\\d{2})")
private fun isLoginPage(body: String): Boolean = body.contains("login_slogin", true) || Regex("""\bid\s*=\s*['"]yhm['"]""", RegexOption.IGNORE_CASE).containsMatchIn(body)
private fun JSONObject.text(key: String): String = optString(key).trim().takeUnless { it == "null" }.orEmpty()
private fun JSONObject.rows(label: String): List<JSONObject> = (optJSONArray("items") ?: optJSONArray("rows"))?.objects()
    ?: throw SchoolException("学校未返回$label")

private fun JSONObject.hasMore(page: Int, pageSize: Int): Boolean? {
    val metadata = optJSONObject("queryModel") ?: this
    val total = sequenceOf(metadata, this).flatMap { obj -> sequenceOf("totalResult", "totalCount", "total").map { obj.optInt(it, -1) } }
        .firstOrNull { it >= 0 }
    if (total != null) return page.toLong() * pageSize < total
    val pages = metadata.optInt("totalPage", -1)
    return if (pages >= 0) page < pages else null
}

private fun JSONArray.objects(): List<JSONObject> = (0 until length()).mapNotNull { optJSONObject(it) }
