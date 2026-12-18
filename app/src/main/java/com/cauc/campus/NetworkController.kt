package com.cauc.campus

import com.cauc.campus.data.NetworkAction
import com.cauc.campus.data.NetworkApi
import com.cauc.campus.data.NetworkCaptcha
import com.cauc.campus.data.NetworkDevice
import com.cauc.campus.data.NetworkFlow
import com.cauc.campus.data.NetworkLog
import com.cauc.campus.data.NetworkStatus
import com.cauc.campus.data.SchoolClient
import com.cauc.campus.data.SchoolException
import com.cauc.campus.data.beijingTime
import com.cauc.campus.data.formatBeijing
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.yield
import java.math.BigDecimal

internal data class NetworkState(
    val busy: Boolean = false, val status: NetworkStatus? = null, val flow: NetworkFlow? = null,
    val balance: BigDecimal? = null,
    val devices: List<NetworkDevice>? = null, val error: String? = null, val message: String? = null,
    val captcha: ByteArray? = null, val captchaText: String = "",
    val from: String = formatBeijing(System.currentTimeMillis() - 6 * 86_400_000L, "yyyy-MM-dd"),
    val to: String = formatBeijing(System.currentTimeMillis(), "yyyy-MM-dd"),
    val records: List<NetworkLog>? = null, val total: Int = 0, val more: Boolean = false,
)

internal class NetworkController(private val school: SchoolClient, private val scope: CoroutineScope) {
    val isDemo = school.isDemo
    private val api: NetworkApi = school.networkApi()
    private val mutable = MutableStateFlow(NetworkState())
    val state = mutable.asStateFlow()

    private fun <T> request(block: () -> T, done: (T) -> Unit) {
        if (state.value.busy) return
        mutable.update { it.copy(busy = true, error = null, message = null) }
        scope.launch {
            try { done(withContext(Dispatchers.IO) { block() }) }
            catch (e: NetworkCaptcha) { mutable.update { it.copy(captcha = e.image, captchaText = "", error = "请输入学校验证码") } }
            catch (e: Exception) { mutable.update { it.copy(error = if (e is SchoolException) e.message else "无法连接校园网服务，请检查网络后重试") } }
            finally { mutable.update { it.copy(busy = false) } }
        }
    }

    fun refresh() = request({
        val status = api.status()
        Triple(status, runCatching { api.overview() }, runCatching { school.networkBalance() })
    }) { (status, result, balance) ->
        val data = result.getOrNull()
        val errors = listOfNotNull(result.exceptionOrNull(), data?.first?.exceptionOrNull(), data?.second?.exceptionOrNull())
        val error = errors.firstOrNull { it is NetworkCaptcha } ?: errors.firstOrNull()
        mutable.update { it.copy(status = status, flow = data?.first?.getOrNull() ?: it.flow,
            balance = balance.getOrNull(),
            devices = data?.second?.getOrNull() ?: it.devices,
            captcha = (error as? NetworkCaptcha)?.image ?: it.captcha,
            error = when (error) {
                is NetworkCaptcha -> "请输入学校验证码"
                is SchoolException -> error.message
                null -> if (balance.isFailure) "无法读取校园网余额，请刷新后重试" else null
                else -> "无法读取校园网信息，请重试"
            }) }
    }

    fun captchaText(value: String) = mutable.update { it.copy(captchaText = value) }
    fun dismissCaptcha() = mutable.update { it.copy(captcha = null, captchaText = "", error = null) }
    fun submitCaptcha() {
        val code = state.value.captchaText.trim()
        if (code.isEmpty()) return
        request({ api.solveCaptcha(code) }) {
            mutable.update { it.copy(captcha = null, captchaText = "", message = "验证成功") }
            scope.launch { yield(); refresh() }
        }
    }
    fun campusLogin() = action { api.loginCampus() }
    fun campusLogout() = action { api.logoutCampus() }
    fun offline(device: NetworkDevice) = action(refreshDevices = true) { api.offline(device) }
    private fun action(refreshDevices: Boolean = false, block: () -> NetworkAction) = request({
        val result = block()
        val status = api.status()
        val devices = if (result.ok && refreshDevices) runCatching { api.devices() }.getOrNull() else null
        Triple(result, status, devices)
    }) { (result, status, devices) ->
        mutable.update { it.copy(message = result.message, status = status, devices = devices ?: it.devices) }
    }
    fun date(from: String? = null, to: String? = null) = mutable.update {
        it.copy(from = from ?: it.from, to = to ?: it.to, records = null, more = false)
    }
    fun quickRange(days: Int) {
        val now = System.currentTimeMillis()
        date(formatBeijing(now - (days - 1) * 86_400_000L, "yyyy-MM-dd"), formatBeijing(now, "yyyy-MM-dd"))
    }
    fun history(more: Boolean = false) {
        val current = state.value
        val from = beijingTime(current.from, "yyyy-MM-dd")
        val to = beijingTime(current.to, "yyyy-MM-dd")
        if (from < 0 || to < from) { mutable.update { it.copy(error = "请选择有效的日期范围") }; return }
        val offset = if (more) current.records?.size ?: 0 else 0
        request({ api.history(current.from, current.to, offset) }) { page ->
            mutable.update { it.copy(records = (if (more) it.records.orEmpty() else emptyList()) + page.records,
                total = page.total, more = page.hasMore) }
        }
    }
}
