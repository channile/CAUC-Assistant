package com.cauc.campus.data

import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder

internal class GraduateVerificationRequired(val imageBase64: String) : Exception()

internal class GraduateApi(
    private val school: SchoolClient,
    private val sid: String,
    private val password: String,
) : AcademicApi {
    private var token = ""
    private var verificationId = ""

    private fun request(
        path: String,
        method: String = "GET",
        contentType: String? = null,
        body: String? = null,
        allowVpnFallback: Boolean = false,
    ): HttpResponse {
        val headers = buildMap {
            put("Accept", "application/json, text/plain, */*")
            put("NewWeb", "true")
            put("X-KL-kfa-Ajax-Request", "Ajax_Request")
            put("noApiResult", "true")
            put("Referer", "$GRAD_BASE/")
            if (contentType != null) {
                put("Content-Type", contentType)
                put("Origin", GRAD_BASE)
            }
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
            val roles = user.optJSONArray("roles")
            val role = (0 until (roles?.length() ?: 0)).asSequence()
                .mapNotNull { roles?.optJSONObject(it)?.text("roleName") }
                .firstOrNull { it.isNotBlank() }.orEmpty()
            return StudentProfile(id, name, user.text("organName"), user.text("majorName"), user.text("className"), role, tutor())
        }
        throw SchoolException("研究生资料暂不可用")
    }

    private fun tutor(): String = runCatching {
        val result = request("/grzxgl/getXyjd4Xs", "POST", "application/x-www-form-urlencoded; charset=UTF-8", "a=1")
        val rows = JSONArray(result.body)
        (0 until rows.length()).asSequence().mapNotNull { rows.optJSONObject(it) }
            .map { it.text("hjmc") + it.text("hjms") }
            .mapNotNull { GRAD_TUTOR.find(it)?.groupValues?.get(1) }.firstOrNull().orEmpty()
    }.getOrDefault("")
}

private fun HttpResponse.json(): JSONObject? = runCatching { JSONObject(body) }.getOrNull()
private fun HttpResponse.sessionExpired(json: JSONObject?): Boolean =
    status == 401 || status in 300..399 || json?.text("code") == "401" || json?.text("type") == "sessionout"
private fun JSONObject.text(key: String): String = optString(key).trim().takeUnless { it == "null" }.orEmpty()

private const val GRAD_BASE = "https://yjsgl.cauc.edu.cn"
private val GRAD_TUTOR = Regex("导师[:：]\\s*([^\\s，,、；;|]+(?:[，,、][^\\s，,、；;|]+)*)")
