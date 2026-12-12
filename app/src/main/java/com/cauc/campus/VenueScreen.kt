package com.cauc.campus

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimeInput
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.cauc.campus.data.VenueOrder
import com.cauc.campus.data.VenuePlace
import com.cauc.campus.data.VenueQr
import com.cauc.campus.data.VenueSelection
import com.cauc.campus.data.VenueSport
import com.cauc.campus.data.beijingTime
import com.cauc.campus.data.formatBeijing
import com.cauc.campus.venue.VenueTasks
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlinx.coroutines.delay

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun VenueScreen(controller: VenueController) {
    val state by controller.state.collectAsState()
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var exact by remember { mutableStateOf(VenueTasks.canSchedule(context)) }
    var notifications by remember { mutableStateOf(Build.VERSION.SDK_INT < 33 || context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) }
    var calendar by rememberSaveable { mutableStateOf(false) }
    var calendarDenied by remember { mutableStateOf(false) }
    var dateDialog by remember { mutableStateOf(false) }
    var confirm by remember { mutableStateOf<Boolean?>(null) }
    var timeDialog by remember { mutableStateOf(false) }
    var runTime by remember { mutableStateOf("07:00") }
    var cancelTask by remember { mutableStateOf(false) }
    var cancelOrder by remember { mutableStateOf(false) }
    val calendarRequest = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { permissions ->
        calendar = permissions.values.all { it }
        calendarDenied = !calendar
    }
    val notificationRequest = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { notifications = it }
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                exact = VenueTasks.canSchedule(context)
                notifications = Build.VERSION.SDK_INT < 33 || context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
                controller.refreshTask()
            }
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    LaunchedEffect(state.taskPending, state.taskRunning) {
        if (!controller.isDemo && (state.taskPending || state.taskRunning)) while (true) {
            delay(1000)
            controller.refreshTask()
        }
    }

    if (dateDialog) {
        val today = formatBeijing(System.currentTimeMillis(), "yyyy-MM-dd")
        val dateState = rememberDatePickerState(initialSelectedDateMillis = beijingTime(state.date, "yyyy-MM-dd") + 28_800_000L,
            selectableDates = object : SelectableDates {
                override fun isSelectableDate(utcTimeMillis: Long): Boolean = utcDate(utcTimeMillis) >= today
            })
        DatePickerDialog(onDismissRequest = { dateDialog = false }, confirmButton = {
            TextButton(onClick = { dateState.selectedDateMillis?.let { controller.date(utcDate(it)) }; dateDialog = false }) { Text(stringResource(R.string.confirm)) }
        }, dismissButton = { TextButton(onClick = { dateDialog = false }) { Text(stringResource(R.string.cancel)) } }) { DatePicker(state = dateState) }
    }
    if (timeDialog) {
        val picker = rememberTimePickerState(initialHour = runTime.substringBefore(':').toIntOrNull() ?: 7,
            initialMinute = runTime.substringAfter(':').toIntOrNull() ?: 0, is24Hour = true)
        AlertDialog(onDismissRequest = { timeDialog = false }, title = { Text(stringResource(R.string.venue_choose_time)) },
            text = { TimeInput(state = picker) }, confirmButton = {
                TextButton(onClick = { runTime = "%02d:%02d".format(Locale.ROOT, picker.hour, picker.minute); timeDialog = false }) { Text(stringResource(R.string.confirm)) }
            }, dismissButton = { TextButton(onClick = { timeDialog = false }) { Text(stringResource(R.string.cancel)) } })
    }
    val choice = state.selected
    if (confirm != null && choice != null) {
        val scheduled = confirm == true
        AlertDialog(onDismissRequest = { confirm = null }, title = { Text(stringResource(if (scheduled) R.string.venue_schedule else R.string.venue_book_now)) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.venue_selected, choice.place.name, choice.court.name, choice.date, choice.slot.start, choice.slot.end))
                    OutlinedTextField(state.phone, controller::phone, label = { Text(stringResource(R.string.venue_phone)) },
                        singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone), modifier = Modifier.fillMaxWidth())
                    if (scheduled) {
                        Text(stringResource(R.string.venue_schedule_explain), style = MaterialTheme.typography.bodySmall)
                        OutlinedButton(onClick = { timeDialog = true }) { Text(stringResource(R.string.venue_execution_time) + "  " + runTime) }
                        if (!controller.isDemo && !notifications) TextButton(onClick = { if (Build.VERSION.SDK_INT >= 33) notificationRequest.launch(Manifest.permission.POST_NOTIFICATIONS) }) {
                            Text(stringResource(R.string.venue_notification))
                        }
                    }
                    if (!controller.isDemo) Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = calendar, onCheckedChange = { checked ->
                            if (!checked) calendar = false
                            else if (context.checkSelfPermission(Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED &&
                                context.checkSelfPermission(Manifest.permission.WRITE_CALENDAR) == PackageManager.PERMISSION_GRANTED) calendar = true
                            else calendarRequest.launch(arrayOf(Manifest.permission.READ_CALENDAR, Manifest.permission.WRITE_CALENDAR))
                        })
                        Text(stringResource(R.string.venue_calendar))
                    }
                    if (calendarDenied) Text(stringResource(R.string.venue_calendar_permission_denied), color = MaterialTheme.colorScheme.error)
                }
            }, confirmButton = {
                TextButton(onClick = { controller.submit(scheduled, runTime, calendar); confirm = null }) {
                    Text(stringResource(if (scheduled) R.string.venue_confirm_schedule else R.string.venue_submit))
                }
            }, dismissButton = { TextButton(onClick = { confirm = null }) { Text(stringResource(R.string.cancel)) } })
    }
    if (cancelTask) AlertDialog(onDismissRequest = { cancelTask = false }, title = { Text(stringResource(R.string.venue_confirm_task_cancel)) },
        text = { Text(stringResource(R.string.venue_confirm_task_cancel_text)) }, confirmButton = {
            TextButton(onClick = { controller.cancelTask(); cancelTask = false }) { Text(stringResource(R.string.confirm)) }
        }, dismissButton = { TextButton(onClick = { cancelTask = false }) { Text(stringResource(R.string.cancel)) } })
    if (cancelOrder) AlertDialog(onDismissRequest = { cancelOrder = false }, title = { Text(stringResource(R.string.venue_cancel_order_question)) },
        text = { if (state.detail?.started == true) Text(stringResource(R.string.venue_cancel_started)) }, confirmButton = {
            TextButton(onClick = { controller.cancelOrder(); cancelOrder = false }) { Text(stringResource(R.string.venue_cancel_order)) }
        }, dismissButton = { TextButton(onClick = { cancelOrder = false }) { Text(stringResource(R.string.cancel)) } })

    Column(Modifier.widthIn(max = 720.dp).fillMaxWidth().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)) {
        if (state.ordersPage) {
            if (state.detail != null) VenueOrderDetailContent(state, controller, onCancel = { cancelOrder = true })
            else VenueOrdersContent(state, controller)
        } else {
            if (state.orderCheckRequired) Text(stringResource(R.string.venue_check_orders), color = MaterialTheme.colorScheme.error)
            if (state.task.isNotBlank()) Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.venue_task), style = MaterialTheme.typography.titleMedium)
                    Text(state.task)
                    if (state.taskPending) TextButton(onClick = { cancelTask = true }) { Text(stringResource(R.string.venue_cancel_task)) }
                }
            }
            if (!controller.isDemo && !notifications) Text(stringResource(R.string.venue_notification_off), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(stringResource(R.string.venue_sport), style = MaterialTheme.typography.titleMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                VenueSport.entries.forEach { sport ->
                    FilterChip(selected = sport == state.sport, onClick = { controller.sport(sport) },
                        enabled = !state.busy, label = { Text(sport.category) })
                }
            }
            Text(stringResource(R.string.venue_campus), style = MaterialTheme.typography.titleMedium)
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                state.campuses.filter { state.sport in it.categories }.forEach { campus -> FilterChip(selected = campus == state.campus, onClick = { controller.campus(campus) },
                    enabled = !state.busy, label = { Text(campus.name) }) }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedButton(onClick = { dateDialog = true }, enabled = !state.busy) { Text(stringResource(R.string.venue_date) + "  " + state.date) }
                TextButton(onClick = controller::refresh, enabled = !state.busy) { Text(stringResource(R.string.refresh)) }
            }
            if (state.places.isEmpty() && !state.busy && state.campus != null) Text(stringResource(R.string.venue_empty))
            state.places.forEach { place -> VenueMatrix(place, state, controller) }
            if (choice != null) Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.venue_selected, choice.place.name, choice.court.name, choice.date, choice.slot.start, choice.slot.end), fontWeight = FontWeight.Medium)
                    if (choice.slot.bookable) Button(onClick = { confirm = false }, enabled = !state.busy && !state.orderCheckRequired) { Text(stringResource(R.string.venue_book_now)) }
                    if (choice.slot.schedulable) {
                        if (exact || controller.isDemo) OutlinedButton(onClick = {
                            runTime = formatBeijing(maxOf(System.currentTimeMillis() + 60_000, choice.slot.firstTrigger), "HH:mm")
                            confirm = true
                        }, enabled = !state.busy && !state.orderCheckRequired) { Text(stringResource(R.string.venue_schedule)) }
                        else {
                            Text(stringResource(R.string.venue_alarm_needed), style = MaterialTheme.typography.bodySmall)
                            OutlinedButton(onClick = { context.startActivity(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:${context.packageName}"))) }) {
                                Text(stringResource(R.string.venue_alarm_permission))
                            }
                        }
                    }
                }
            }
        }
        if (state.busy) Text(stringResource(R.string.loading), color = MaterialTheme.colorScheme.onSurfaceVariant)
        state.message?.let { Text(it, color = MaterialTheme.colorScheme.primary) }
        Spacer(Modifier.height(8.dp))
    }
}

private fun utcDate(time: Long): String = SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).apply { timeZone = TimeZone.getTimeZone("UTC") }.format(Date(time))

@Composable
private fun VenueMatrix(place: VenuePlace, state: VenueState, controller: VenueController) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(place.name, style = MaterialTheme.typography.titleMedium)
        if (place.address.isNotBlank()) Text(place.address, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (place.error) Text(stringResource(R.string.venue_unavailable), color = MaterialTheme.colorScheme.error)
        else if (place.courts.isEmpty()) Text(stringResource(R.string.venue_empty))
        else {
            val times = place.courts.flatMap { it.slots }.map { it.start to it.end }.distinct().sortedBy { it.first }
            Column(Modifier.horizontalScroll(rememberScrollState())) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.venue_time), Modifier.width(105.dp), style = MaterialTheme.typography.labelMedium)
                    place.courts.forEach { Text(it.name, Modifier.width(130.dp).padding(4.dp), style = MaterialTheme.typography.labelMedium) }
                }
                times.forEach { (start, end) -> Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("$start–$end", Modifier.width(105.dp), style = MaterialTheme.typography.bodySmall)
                    place.courts.forEach { court ->
                        val slot = court.slots.firstOrNull { it.start == start && it.end == end }
                        if (slot == null) Text("—", Modifier.width(130.dp).padding(8.dp))
                        else {
                            val value = VenueSelection(place, court, slot, state.date)
                            val label = when {
                                slot.state == "可预约" && !slot.bookable && !slot.schedulable -> stringResource(R.string.venue_unsupported)
                                state.sport == VenueSport.GYM && slot.state == "已占用" -> stringResource(R.string.venue_full)
                                state.sport == VenueSport.GYM && slot.state in listOf("可预约", "未开放") && slot.remaining != null ->
                                    stringResource(R.string.venue_remaining, slot.state, slot.remaining)
                                else -> slot.state
                            }
                            FilterChip(selected = state.selected == value, onClick = { controller.select(value) },
                                enabled = !state.busy && (slot.bookable || slot.schedulable), modifier = Modifier.width(126.dp).padding(end = 4.dp),
                                label = { Text(label, style = MaterialTheme.typography.labelSmall) })
                        }
                    }
                } }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun VenueOrdersContent(state: VenueState, controller: VenueController) {
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
        listOf(R.string.venue_current_orders, R.string.venue_history_orders).forEachIndexed { index, label ->
            SegmentedButton(selected = state.archived == (index == 1), onClick = { controller.openOrders(index == 1) },
                enabled = !state.busy, shape = SegmentedButtonDefaults.itemShape(index, 2)) { Text(stringResource(label)) }
        }
    }
    TextButton(onClick = { controller.openOrders(state.archived) }, enabled = !state.busy) { Text(stringResource(R.string.refresh)) }
    if (state.orders.isEmpty() && !state.busy) Text(stringResource(R.string.venue_no_orders))
    state.orders.forEach { order -> VenueOrderCard(order) { controller.detail(order) } }
    if (state.hasMore) OutlinedButton(onClick = controller::loadOrders, enabled = !state.busy) { Text(stringResource(R.string.venue_more)) }
}

@Composable
private fun VenueOrderCard(order: VenueOrder, onClick: () -> Unit) {
    Card(onClick = onClick, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(order.venue, style = MaterialTheme.typography.titleMedium)
            Text(order.date.take(10) + "  " + order.status)
        }
    }
}

@Composable
private fun VenueOrderDetailContent(state: VenueState, controller: VenueController, onCancel: () -> Unit) {
    val detail = state.detail ?: return
    Text(stringResource(R.string.venue_detail), style = MaterialTheme.typography.titleLarge)
    Text(detail.order.venue + " · " + detail.order.status)
    if (detail.order.code.isNotBlank()) Text(stringResource(R.string.venue_order_code, detail.order.code))
    detail.slots.forEach { Text("${it.date.take(10)}  ${it.time}  ${it.court}  ${it.status}") }
    if (detail.cancelUntil.isNotBlank()) Text(stringResource(R.string.venue_cancel_until, detail.cancelUntil), style = MaterialTheme.typography.bodySmall)
    if (detail.canShowQr) OutlinedButton(onClick = controller::codes, enabled = !state.busy) { Text(stringResource(R.string.venue_show_qr)) }
    state.codes?.let { codes -> if (codes.isEmpty()) Text(stringResource(R.string.venue_no_qr)) else codes.forEach { VenueQrContent(it) } }
    if (detail.canCancel) OutlinedButton(onClick = onCancel, enabled = !state.busy) { Text(stringResource(R.string.venue_cancel_order)) }
}

@Composable
private fun VenueQrContent(qr: VenueQr) {
    val bitmap = remember(qr.code) {
        val matrix = QRCodeWriter().encode(qr.code, BarcodeFormat.QR_CODE, 320, 320)
        val pixels = IntArray(320 * 320) { index -> if (matrix[index % 320, index / 320]) Color.BLACK else Color.WHITE }
        Bitmap.createBitmap(pixels, 320, 320, Bitmap.Config.ARGB_8888).asImageBitmap()
    }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text("${qr.date} ${qr.start}–${qr.end} · ${qr.court}")
        Image(bitmap, contentDescription = stringResource(R.string.venue_qr_description), modifier = Modifier.size(220.dp))
        Text(stringResource(R.string.venue_qr_expiry, formatBeijing(qr.expiresAt, "HH:mm")), style = MaterialTheme.typography.bodySmall)
    }
}
