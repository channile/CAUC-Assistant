package com.cauc.campus

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.cauc.campus.data.NetworkDevice
import com.cauc.campus.data.beijingTime
import com.cauc.campus.data.formatBeijing
import java.math.BigDecimal
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

internal fun flowText(mb: Double): String = when {
    mb >= 1000 -> String.format(Locale.ROOT, "%.2f GB", mb / 1000)
    mb > 0 && mb < 0.1 -> "<0.1 MB"
    else -> String.format(Locale.ROOT, "%.1f MB", mb)
}

internal fun networkBalanceText(balance: BigDecimal): String = String.format(Locale.ROOT, "%.2f 元", balance)

internal fun networkDescriptionText(description: String): String {
    val rate = Regex("(\\d+(?:\\.\\d+)?)\\s*元\\s*/\\s*MB?\\s*[,，]\\s*(20|40)", RegexOption.IGNORE_CASE)
        .matchEntire(description.trim())
    return rate?.let { "套餐标称费率 ${it.groupValues[1]} 元/MB · 每月免费流量 ${it.groupValues[2]} GB" } ?: description
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun NetworkScreen(controller: NetworkController) {
    val state by controller.state.collectAsState()
    var logout by remember { mutableStateOf(false) }
    var offline by remember { mutableStateOf<NetworkDevice?>(null) }
    var chooseFrom by remember { mutableStateOf<Boolean?>(null) }
    if (logout) AlertDialog(onDismissRequest = { logout = false }, title = { Text(stringResource(R.string.network_logout_confirm)) },
        text = { Text(stringResource(R.string.network_logout_description)) }, confirmButton = {
            TextButton(onClick = { logout = false; controller.campusLogout() }) { Text(stringResource(R.string.network_logout)) }
        }, dismissButton = { TextButton(onClick = { logout = false }) { Text(stringResource(R.string.cancel)) } })
    offline?.let { device -> AlertDialog(onDismissRequest = { offline = null }, title = { Text(stringResource(R.string.network_offline_confirm)) },
        text = { Text(device.name.ifBlank { device.ip }) }, confirmButton = {
            TextButton(onClick = { offline = null; controller.offline(device) }) { Text(stringResource(R.string.network_confirm_offline)) }
        }, dismissButton = { TextButton(onClick = { offline = null }) { Text(stringResource(R.string.cancel)) } }) }
    state.captcha?.let { bytes ->
        val image = remember(bytes) { BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap() }
        AlertDialog(onDismissRequest = controller::dismissCaptcha, title = { Text(stringResource(R.string.network_captcha)) },
            text = { Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (image != null) Image(image, stringResource(R.string.network_captcha_image))
                OutlinedTextField(state.captchaText, controller::captchaText, label = { Text(stringResource(R.string.network_captcha_hint)) }, singleLine = true)
                state.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            } }, confirmButton = { TextButton(onClick = controller::submitCaptcha, enabled = !state.busy) { Text(stringResource(R.string.confirm)) } },
            dismissButton = { TextButton(onClick = controller::dismissCaptcha, enabled = !state.busy) { Text(stringResource(R.string.cancel)) } })
    }
    chooseFrom?.let { isFrom ->
        val date = if (isFrom) state.from else state.to
        val picker = rememberDatePickerState(initialSelectedDateMillis = beijingTime(date, "yyyy-MM-dd") + 28_800_000L)
        DatePickerDialog(onDismissRequest = { chooseFrom = null }, confirmButton = {
            TextButton(onClick = {
                picker.selectedDateMillis?.let { millis ->
                    val value = SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).apply { timeZone = TimeZone.getTimeZone("UTC") }.format(Date(millis))
                    if (isFrom) controller.date(from = value) else controller.date(to = value)
                }
                chooseFrom = null
            }) { Text(stringResource(R.string.confirm)) }
        }, dismissButton = { TextButton(onClick = { chooseFrom = null }) { Text(stringResource(R.string.cancel)) } }) { DatePicker(picker) }
    }
    Column(Modifier.widthIn(max = 720.dp).fillMaxWidth().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)) {
        if (controller.isDemo) Text(stringResource(R.string.demo_description), color = MaterialTheme.colorScheme.primary)
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                val status = state.status
                val label = when { status == null || !status.onCampus -> R.string.network_unavailable; status.online -> R.string.network_online; else -> R.string.network_offline }
                Text(stringResource(label), style = MaterialTheme.typography.titleMedium)
                if (!status?.ip.isNullOrBlank()) Text(stringResource(R.string.network_ip, status!!.ip), style = MaterialTheme.typography.bodySmall)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = controller::campusLogin, enabled = !state.busy) { Text(stringResource(R.string.network_login)) }
                    OutlinedButton(onClick = { logout = true }, enabled = !state.busy) { Text(stringResource(R.string.network_logout)) }
                }
            }
        }
        TextButton(onClick = controller::refresh, enabled = !state.busy) { Text(stringResource(R.string.refresh)) }
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.network_flow), style = MaterialTheme.typography.titleMedium)
                Text(stringResource(R.string.network_flow_left) + "  " + (state.flow?.leftMb?.let(::flowText) ?: "—"), fontWeight = FontWeight.Medium)
                state.flow?.usedMb?.let { Text(stringResource(R.string.network_flow_used) + "  " + flowText(it)) }
                Text(stringResource(R.string.network_balance) + "  " + (state.balance?.let(::networkBalanceText) ?: "—"), fontWeight = FontWeight.Medium)
                state.flow?.description?.takeIf { it.isNotBlank() }?.let {
                    Text(networkDescriptionText(it), style = MaterialTheme.typography.bodySmall)
                }
            }
        }
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.network_devices), style = MaterialTheme.typography.titleMedium)
                if (state.devices?.isEmpty() == true) Text(stringResource(R.string.network_no_devices))
                state.devices?.forEach { device ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Column(Modifier.weight(1f)) {
                            Text(device.name.ifBlank { stringResource(R.string.network_unknown_device) })
                            Text(listOf(device.type, device.ip, device.mac, device.loginTime).filter { it.isNotBlank() }.joinToString(" · "),
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        if (device.sessionId.isNotBlank()) TextButton(onClick = { offline = device }, enabled = !state.busy) { Text(stringResource(R.string.network_offline_action)) }
                    }
                }
            }
        }
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.network_history), style = MaterialTheme.typography.titleMedium)
                OutlinedButton(onClick = { chooseFrom = true }, enabled = !state.busy) { Text(stringResource(R.string.network_from) + "  " + state.from) }
                OutlinedButton(onClick = { chooseFrom = false }, enabled = !state.busy) { Text(stringResource(R.string.network_to) + "  " + state.to) }
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(onClick = { controller.quickRange(1) }, enabled = !state.busy) { Text(stringResource(R.string.network_today)) }
                    TextButton(onClick = { controller.quickRange(7) }, enabled = !state.busy) { Text(stringResource(R.string.network_week)) }
                    TextButton(onClick = { controller.quickRange(30) }, enabled = !state.busy) { Text(stringResource(R.string.network_month)) }
                }
                Button(onClick = { controller.history() }, enabled = !state.busy) { Text(stringResource(R.string.network_query)) }
                state.records?.let { rows ->
                    Text(stringResource(R.string.network_history_count, state.total), style = MaterialTheme.typography.bodySmall)
                    if (rows.isEmpty()) Text(stringResource(R.string.network_no_history))
                    rows.forEach { row ->
                        val start = if (row.loginTime > 0) formatBeijing(row.loginTime, "MM-dd HH:mm") else "—"
                        val end = if (row.logoutTime > 0) formatBeijing(row.logoutTime, "MM-dd HH:mm") else stringResource(R.string.network_still_online)
                        Text("$start → $end  ${row.ip}")
                        Text(stringResource(R.string.network_history_duration, row.minutes, flowText(row.flowMb)), style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (state.more) TextButton(onClick = { controller.history(true) }, enabled = !state.busy) { Text(stringResource(R.string.venue_more)) }
                }
            }
        }
        if (state.busy) Text(stringResource(R.string.loading), color = MaterialTheme.colorScheme.onSurfaceVariant)
        state.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        state.message?.let { Text(it, color = MaterialTheme.colorScheme.primary) }
        Spacer(Modifier.height(8.dp))
    }
}
