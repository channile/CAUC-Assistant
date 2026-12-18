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
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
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
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimeInput
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.cauc.campus.data.VenueOrder
import com.cauc.campus.data.VenuePlace
import com.cauc.campus.data.VenueQr
import com.cauc.campus.data.VenueSelection
import com.cauc.campus.data.VenueSlot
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
    var exact by remember { mutableStateOf(false) }
    var notifications by remember { mutableStateOf(true) }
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
    DisposableEffect(lifecycle, controller) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME && !controller.isDemo) {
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

    val width = Modifier.widthIn(max = 720.dp).fillMaxWidth()
    if (state.ordersPage) {
        Column(width.verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            if (state.detail != null) VenueOrderDetailContent(state, controller, onCancel = { cancelOrder = true })
            else VenueOrdersContent(state, controller)
            if (state.busy) Text(stringResource(R.string.loading), color = MaterialTheme.colorScheme.onSurfaceVariant)
            state.message?.let { Text(it, color = MaterialTheme.colorScheme.primary) }
        }
        return
    }

    Column(width.fillMaxHeight()) {
        VenueSchedule(state, controller, Modifier.weight(1f), showNotificationHint = !controller.isDemo && !notifications,
            onDate = { dateDialog = true }, onCancelTask = { cancelTask = true })
        if (state.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (state.orderCheckRequired || state.message != null || choice != null) {
            Surface(color = MaterialTheme.colorScheme.surfaceContainer, shadowElevation = 3.dp) {
                Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (state.orderCheckRequired) Text(stringResource(R.string.venue_check_orders), color = MaterialTheme.colorScheme.error)
                    else state.message?.let { Text(it, color = MaterialTheme.colorScheme.primary) }
                    if (choice != null) VenueActions(choice, enabled = !state.busy && !state.orderCheckRequired,
                        canSchedule = exact || controller.isDemo, onClear = { controller.select(choice) },
                        onBook = { confirm = false },
                        onSchedule = {
                            runTime = formatBeijing(maxOf(System.currentTimeMillis() + 60_000, choice.slot.firstTrigger), "HH:mm")
                            confirm = true
                        },
                        onPermission = { context.startActivity(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:${context.packageName}"))) })
                }
            }
        }
    }
}

@Composable
private fun VenueActions(
    choice: VenueSelection, enabled: Boolean, canSchedule: Boolean,
    onClear: () -> Unit, onBook: () -> Unit, onSchedule: () -> Unit, onPermission: () -> Unit,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(R.string.venue_selected, choice.place.name, choice.court.name, choice.date, choice.slot.start, choice.slot.end),
            Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
        TextButton(onClick = onClear) { Text(stringResource(R.string.venue_clear)) }
    }
    if (choice.slot.schedulable && !canSchedule) {
        Text(stringResource(R.string.venue_alarm_needed), style = MaterialTheme.typography.bodySmall)
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        if (choice.slot.schedulable) {
            if (!canSchedule) OutlinedButton(onClick = onPermission, modifier = Modifier.weight(1f)) {
                Text(stringResource(R.string.venue_alarm_permission))
            } else if (choice.slot.bookable) OutlinedButton(onClick = onSchedule, enabled = enabled, modifier = Modifier.weight(1f)) {
                Text(stringResource(R.string.venue_schedule))
            } else Button(onClick = onSchedule, enabled = enabled, modifier = Modifier.weight(1f)) {
                Text(stringResource(R.string.venue_schedule))
            }
        }
        if (choice.slot.bookable) Button(onClick = onBook, enabled = enabled, modifier = Modifier.weight(1f)) {
            Text(stringResource(R.string.venue_book_now))
        }
    }
}

internal fun utcDate(time: Long): String = SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).apply { timeZone = TimeZone.getTimeZone("UTC") }.format(Date(time))

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun VenueFilters(state: VenueState, controller: VenueController, onDate: () -> Unit) {
    val now = System.currentTimeMillis()
    val today = formatBeijing(now, "yyyy-MM-dd")
    val tomorrow = formatBeijing(now + 86_400_000L, "yyyy-MM-dd")
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
        VenueSport.entries.forEachIndexed { index, sport ->
            SegmentedButton(selected = sport == state.sport, onClick = { controller.sport(sport) },
                enabled = !state.busy, shape = SegmentedButtonDefaults.itemShape(index, VenueSport.entries.size)) {
                Text(sport.category)
            }
        }
    }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.weight(1f).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            state.campuses.filter { state.sport in it.categories }.forEach { campus ->
                FilterChip(selected = campus == state.campus, onClick = { controller.campus(campus) },
                    enabled = !state.busy, label = { Text(campus.name) })
            }
        }
        TextButton(onClick = controller::refresh, enabled = !state.busy) { Text(stringResource(R.string.refresh)) }
    }
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(onClick = onDate, enabled = !state.busy, contentPadding = PaddingValues(horizontal = 12.dp)) {
            Icon(painterResource(R.drawable.ic_event), stringResource(R.string.venue_choose_date), Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(state.date)
        }
        FilterChip(selected = state.date == today, onClick = { controller.date(today) }, enabled = !state.busy,
            label = { Text(stringResource(R.string.venue_today)) })
        FilterChip(selected = state.date == tomorrow, onClick = { controller.date(tomorrow) }, enabled = !state.busy,
            label = { Text(stringResource(R.string.venue_tomorrow)) })
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun VenueSchedule(
    state: VenueState, controller: VenueController, modifier: Modifier,
    showNotificationHint: Boolean, onDate: () -> Unit, onCancelTask: () -> Unit,
) {
    val list = rememberLazyListState()
    val date = state.date
    val selectedRow = remember(state.selected) {
        state.selected?.let { choice ->
            list.layoutInfo.visibleItemsInfo.firstOrNull { it.key == rowKey(choice.place, choice.slot.start, choice.slot.end) }
        }
    }
    LaunchedEffect(selectedRow) {
        if (selectedRow == null) return@LaunchedEffect
        // 操作栏出现后，保留刚选中的整行。
        withFrameNanos { }
        val overflow = selectedRow.offset + selectedRow.size - list.layoutInfo.viewportEndOffset
        if (overflow > 0) list.animateScrollBy(overflow.toFloat())
    }
    BoxWithConstraints(modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
        val timeWidth = 86.dp
        val available = maxWidth - timeWidth
        val minWidth = if (state.sport == VenueSport.GYM) 118.dp else 74.dp
        val scrolls = remember(state.places) { state.places.map { ScrollState(0) } }
        LazyColumn(Modifier.fillMaxSize(), state = list, contentPadding = PaddingValues(bottom = 12.dp)) {
            item {
                Column {
                    VenueFilters(state, controller, onDate)
                    if (showNotificationHint) Text(stringResource(R.string.venue_notification_off),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (state.task.isNotBlank()) Card(Modifier.fillMaxWidth().padding(top = 8.dp)) {
                        Column(Modifier.padding(12.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(stringResource(R.string.venue_task), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                                if (state.taskPending) TextButton(onClick = onCancelTask) { Text(stringResource(R.string.venue_cancel_task)) }
                            }
                            Text(state.task, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                    if (state.places.isEmpty() && !state.busy && state.campus != null && state.message == null)
                        Text(stringResource(R.string.venue_empty), Modifier.padding(vertical = 16.dp))
                }
            }
            state.places.forEachIndexed { index, place ->
                val cellWidth = maxOf(minWidth, available / place.courts.size.coerceAtLeast(1))
                val scroll = scrolls[index]
                item {
                    Column(Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(place.name, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                            if (cellWidth * place.courts.size > available) Text(stringResource(R.string.venue_swipe),
                                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        if (place.address.isNotBlank() && place.address != state.campus?.name)
                            Text(place.address, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        if (place.error) Text(stringResource(R.string.venue_unavailable), color = MaterialTheme.colorScheme.error)
                        else if (place.rows.isEmpty()) Text(stringResource(R.string.venue_empty))
                    }
                }
                if (place.error || place.rows.isEmpty()) return@forEachIndexed
                stickyHeader {
                    Row(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface).padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Text(stringResource(R.string.venue_time), Modifier.width(timeWidth), style = MaterialTheme.typography.labelMedium)
                        CourtColumns(place.courts.size, cellWidth, available, scroll) { column ->
                            Text(place.courts[column].name, Modifier.width(cellWidth).padding(horizontal = 3.dp),
                                textAlign = TextAlign.Center, style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }
                items(place.rows, key = { rowKey(place, it.start, it.end) }) { row ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("${row.start}–${row.end}", Modifier.width(timeWidth), style = MaterialTheme.typography.bodySmall)
                        CourtColumns(place.courts.size, cellWidth, available, scroll) { column ->
                            val court = place.courts[column]
                            val slot = row.slots[column]
                            val cell = Modifier.width(cellWidth).padding(horizontal = 3.dp)
                            if (slot == null) Text("—", cell, textAlign = TextAlign.Center)
                            else {
                                val choice = state.selected
                                val selected = choice?.place === place && choice.court === court && choice.slot === slot
                                VenueSlotCell(slot, state.sport, selected, state.busy, cell) {
                                    controller.select(VenueSelection(place, court, slot, date))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun rowKey(place: VenuePlace, start: String, end: String) = "${place.id}/$start/$end"

@Composable
private fun CourtColumns(count: Int, width: Dp, viewport: Dp, scroll: ScrollState, cell: @Composable (Int) -> Unit) {
    if (width * count <= viewport) {
        Row(verticalAlignment = Alignment.CenterVertically) { repeat(count) { cell(it) } }
        return
    }
    val pixels = with(LocalDensity.current) { width.roundToPx() }
    // 表头和各行共享滚动位置，只在跨过整列时更新可见范围。
    val first by remember(scroll, pixels) { derivedStateOf { scroll.value / pixels } }
    val start = (first - 1).coerceAtLeast(0)
    val end = minOf(count, first + (viewport / width).toInt() + 2)
    Row(Modifier.horizontalScroll(scroll).width(width * count), verticalAlignment = Alignment.CenterVertically) {
        Spacer(Modifier.width(width * start))
        for (column in start until end) cell(column)
    }
}

@Composable
private fun VenueSlotCell(slot: VenueSlot, sport: VenueSport, selected: Boolean, busy: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val selectable = slot.bookable || slot.schedulable
    val label = when {
        slot.state == "可预约" && !selectable -> stringResource(R.string.venue_unsupported)
        sport == VenueSport.GYM && slot.state == "已占用" -> stringResource(R.string.venue_full)
        sport == VenueSport.GYM && (slot.state == "可预约" || slot.state == "未开放") && slot.remaining != null ->
            stringResource(R.string.venue_remaining, slot.state, slot.remaining)
        else -> slot.state
    }
    val colors = MaterialTheme.colorScheme
    val (background, foreground) = when {
        selected -> colors.primary to colors.onPrimary
        slot.bookable -> colors.primaryContainer to colors.onPrimaryContainer
        slot.schedulable -> colors.surface to colors.primary
        else -> colors.surfaceContainer to colors.onSurfaceVariant
    }
    val shape = MaterialTheme.shapes.small
    val outline = if (!selected && !slot.bookable && slot.schedulable) Modifier.border(1.dp, colors.primary, shape) else Modifier
    val action = if (selectable) Modifier.selectable(selected, enabled = !busy, onClick = onClick) else Modifier
    Row(modifier.then(action).padding(vertical = 4.dp).background(background, shape).then(outline)
        .heightIn(min = 40.dp).padding(horizontal = 4.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
        if (selected) Icon(painterResource(R.drawable.ic_check), null, Modifier.size(14.dp), tint = foreground)
        Text(label, color = foreground, style = MaterialTheme.typography.labelMedium, textAlign = TextAlign.Center)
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
