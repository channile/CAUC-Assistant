package com.cauc.campus

import android.os.Build
import android.os.SystemClock
import android.widget.Toast
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.repeatOnLifecycle
import androidx.core.view.WindowCompat
import com.cauc.campus.data.MeterMode
import com.cauc.campus.data.HomeEntry
import com.cauc.campus.data.HomeItem
import com.cauc.campus.data.NetworkFlow
import com.cauc.campus.data.MeterReading
import com.cauc.campus.data.RoomSelection
import com.cauc.campus.data.SchoolOption
import com.cauc.campus.data.StudentType
import com.cauc.campus.ui.theme.CampusTheme
import com.cauc.campus.ui.theme.ThemeMode
import com.cauc.campus.ui.theme.ThemePalette
import com.cauc.campus.ui.theme.paletteColorScheme
import java.math.BigDecimal
import java.util.Calendar
import kotlinx.coroutines.delay

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val noticePreferences = getSharedPreferences("usage_notice", MODE_PRIVATE)
        setContent {
            var accepted by remember { mutableStateOf(noticePreferences.getBoolean("accepted", false)) }
            if (!accepted) {
                CampusTheme {
                    UsageNoticeScreen(
                        onAccept = {
                            noticePreferences.edit().putBoolean("accepted", true).apply()
                            accepted = true
                        },
                        onDecline = { finish() },
                    )
                }
            } else {
                val viewModel = remember { ViewModelProvider(this)[CampusViewModel::class.java] }
                val state by viewModel.state.collectAsState()
                CampusTheme(palette = state.themePalette, mode = state.themeMode) {
                    val lightSystemBars = MaterialTheme.colorScheme.background.luminance() > 0.5f
                    SideEffect {
                        WindowCompat.getInsetsController(window, window.decorView).apply {
                            isAppearanceLightStatusBars = lightSystemBars
                            isAppearanceLightNavigationBars = lightSystemBars
                        }
                    }
                    CampusApp(viewModel)
                }
            }
        }
    }
}

@Composable
private fun UsageNoticeScreen(onAccept: () -> Unit, onDecline: () -> Unit) {
    BackHandler(onBack = onDecline)
    val uriHandler = LocalUriHandler.current
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(Modifier.safeDrawingPadding().padding(horizontal = 24.dp, vertical = 16.dp)) {
            Text("航大通第三方工具使用须知", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Text("欢迎使用本工具。本工具是基于校园服务接口开发的第三方开源软件，旨在为师生提供更加便捷的校园服务体验。\n\n在使用本工具前，请您仔细阅读并充分理解以下内容。点击“同意”即表示您已阅读、理解并接受本须知的全部条款。")
                NoticeSection("一、工具性质与责任说明", "本工具为个人开发的非官方开源项目，与学校及航大通官方无关。\n\n本工具通过校园服务接口获取必要信息，不隶属于学校官方服务体系。\n\n因使用本工具产生的任何直接或间接损失，开发者在法律允许范围内不承担责任。\n\n学校或相关接口发生变更、限制或停止服务时，本工具可能无法正常使用，开发者将尽力维护但不保证服务持续可用。")
                NoticeSection("二、账号与个人信息保护", "本工具仅处理实现功能所必需的信息，包括学号、姓名等基础身份数据。\n\n您的账号密码用于向学校相关服务发起认证请求。勾选“记住密码”后，密码由 Android Keystore 保护并加密保存在设备上；未勾选时不会保存密码。预约电话按账号加密保存在设备上。\n\n本工具不会向任何第三方出售、出租或共享您的个人信息。\n\n请您妥善保管个人账号信息，因账号泄露导致的风险由您自行承担。")
                NoticeSection("三、使用规范", "您应遵守学校相关规定及航大通使用协议，不得利用本工具从事违规活动。\n\n禁止利用本工具进行恶意请求、接口刷取或干扰学校系统正常运行。\n\n请合理使用本工具，避免对相关服务器造成不必要的访问压力。\n\n若发现本工具存在安全漏洞或异常行为，请及时反馈给开发者。")
                NoticeSection("四、知识产权与开源声明", "本工具依据 GNU 通用公共许可证第 3 版（GPLv3）发布，源代码可供学习、使用、修改和分发。\n\n您对本工具的复制、修改、分发及其他使用行为，应遵守 GPLv3 许可证的规定。GPLv3 许可证全文可访问 GNU 官方网站，也可查阅本工具源代码仓库中的 LICENSE 文件。\n\n若您修改、分发本工具或基于本工具开发衍生作品，应遵守 GPLv3 的相关要求，包括保留原有版权声明、许可证信息，并按照规定提供相应源代码。\n\n本工具按“现状”提供，在法律允许的范围内，开发者不对本工具的适销性、特定用途适用性及非侵权性作出明示或默示担保，也不对因使用本工具产生的损失承担责任。\n\n使用本工具不代表获得对航大通相关数据、接口或服务的任何权利。使用相关数据、接口或服务应遵守学校规定及相关法律法规。")
                TextButton(onClick = { uriHandler.openUri("https://www.gnu.org/licenses/gpl-3.0.html") }) {
                    Text("查看 GPLv3 许可证全文")
                }
                NoticeSection("五、服务变更与终止", "开发者有权根据接口变化、技术调整或实际需要修改、暂停或终止本工具服务。\n\n本须知可能不定期更新，继续使用即视为接受更新后的条款。\n\n若您不同意本须知的任何内容，请立即停止使用本工具。")
                Text("我已阅读并理解上述内容，同意遵守本须知及 GPLv3 开源协议。")
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedButton(onClick = onDecline, modifier = Modifier.weight(1f)) { Text("不同意并退出") }
                Button(onClick = onAccept, modifier = Modifier.weight(1f)) { Text("同意") }
            }
        }
    }
}

@Composable
private fun NoticeSection(title: String, content: String) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Text(content, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun MainActivity.CampusApp(viewModel: CampusViewModel) {
    val state by viewModel.state.collectAsState()
    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        when {
            !state.initialized -> Box(contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            !state.signedIn -> LoginScreen(state, viewModel)
            else -> MainScreen(state, viewModel)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LoginScreen(state: CampusState, viewModel: CampusViewModel) {
    var passwordVisible by rememberSaveable { mutableStateOf(false) }
    Box(Modifier.fillMaxSize().safeDrawingPadding().imePadding().verticalScroll(rememberScrollState()).padding(24.dp), contentAlignment = Alignment.Center) {
        Column(Modifier.widthIn(max = 460.dp).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(18.dp)) {
            Spacer(Modifier.size(16.dp))
            Surface(color = MaterialTheme.colorScheme.primaryContainer, shape = MaterialTheme.shapes.large) {
                Icon(painterResource(R.drawable.ic_bolt), null, Modifier.padding(16.dp).size(32.dp), tint = MaterialTheme.colorScheme.onPrimaryContainer)
            }
            Text(stringResource(R.string.app_name), style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Bold)
            Text(stringResource(R.string.login_subtitle), color = MaterialTheme.colorScheme.onSurfaceVariant)
            val types = listOf(StudentType.UNDERGRADUATE, StudentType.POSTGRADUATE)
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                types.forEachIndexed { index, type ->
                    SegmentedButton(selected = state.studentType == type, onClick = { viewModel.studentType(type) },
                        enabled = !state.busy, shape = SegmentedButtonDefaults.itemShape(index, types.size)) {
                        Text(stringResource(if (type == StudentType.UNDERGRADUATE) R.string.undergraduate else R.string.postgraduate))
                    }
                }
            }
            OutlinedTextField(value = state.studentId, onValueChange = viewModel::studentId, enabled = !state.busy,
                label = { Text(stringResource(R.string.student_id)) }, singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next), modifier = Modifier.fillMaxWidth())
            OutlinedTextField(value = state.password, onValueChange = viewModel::password, enabled = !state.busy,
                label = { Text(stringResource(R.string.password)) }, singleLine = true,
                visualTransformation = if (passwordVisible) VisualTransformation.None else PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
                trailingIcon = { IconButton(onClick = { passwordVisible = !passwordVisible }) {
                    Icon(painterResource(if (passwordVisible) R.drawable.ic_visibility_off else R.drawable.ic_visibility),
                        stringResource(if (passwordVisible) R.string.hide_password else R.string.show_password))
                } }, modifier = Modifier.fillMaxWidth())
            Row(Modifier.toggleable(value = state.rememberPassword, enabled = !state.busy, role = Role.Checkbox,
                onValueChange = viewModel::rememberPassword), verticalAlignment = Alignment.CenterVertically) {
                Checkbox(checked = state.rememberPassword, onCheckedChange = null, enabled = !state.busy)
                Text(stringResource(R.string.remember_password))
            }
            Text(stringResource(R.string.network_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            state.message?.let { ErrorText(it) }
            Button(onClick = viewModel::login, enabled = !state.busy, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(if (state.busy) R.string.logging_in else R.string.login), modifier = Modifier.padding(4.dp))
            }
            OutlinedButton(onClick = viewModel::enterDemo, enabled = !state.busy, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.demo_enter))
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MainActivity.MainScreen(state: CampusState, viewModel: CampusViewModel) {
    val venueState = viewModel.venueController?.state?.collectAsState()
    val venueBusy by remember(venueState) { derivedStateOf { venueState?.value?.busy == true } }
    val networkState = viewModel.networkController?.state?.collectAsState()?.value
    val academicState = viewModel.academicController?.state?.collectAsState()?.value
    val shuttleState = viewModel.shuttleController?.state?.collectAsState()?.value
    val navigationState = if (venueBusy || state.networkPage && networkState?.busy == true ||
        shuttleState?.submitting == true) state.copy(busy = true) else state
    val nested = state.electricityPage || state.cardPage || state.venuePage || state.reservationsPage != null || state.networkPage ||
        state.homeSettingsPage || state.academicPage != null || state.campusServicePage != null
    var backDeadline by remember { mutableStateOf(0L) }
    val prompt = remember {
        Toast.makeText(this, R.string.back_again_to_home, Toast.LENGTH_SHORT)
    }
    LifecycleResumeEffect(nested, state.tab) {
        onPauseOrDispose {
            backDeadline = 0L
            prompt.cancel()
        }
    }
    BackHandler {
        if (nested) {
            viewModel.back()
        } else {
            val now = SystemClock.elapsedRealtime()
            if (now < backDeadline) {
                backDeadline = 0L
                prompt.cancel()
                moveTaskToBack(true)
            } else {
                backDeadline = now + 2_000L
                prompt.show()
            }
        }
    }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val wide = maxWidth >= 600.dp
        Row(Modifier.fillMaxSize()) {
            if (wide) NavigationRail { RailItems(navigationState, viewModel) }
            Scaffold(
                modifier = Modifier.weight(1f),
                topBar = {
                    if (nested || state.demo) TopAppBar(
                        title = { Text(if (!nested) stringResource(R.string.demo_label) else stringResource(when {
                            state.choosingRoom -> R.string.select_room
                            state.cardPage -> R.string.campus_card
                            state.reservationsPage != null -> R.string.venue_orders
                            state.venuePage -> R.string.venue_title
                            state.networkPage -> R.string.network_title
                            state.campusServicePage == CampusServicePage.SHUTTLE -> R.string.shuttle_title
                            state.campusServicePage == CampusServicePage.LOST_AND_FOUND -> R.string.lost_title
                            state.homeSettingsPage -> R.string.home_customize
                            state.academicPage != null -> academicTitle(state.academicPage)
                            else -> R.string.electricity
                        }) + if (state.demo) " · " + stringResource(R.string.demo_label) else "") },
                        navigationIcon = { if (nested) IconButton(onClick = viewModel::back, enabled = !navigationState.busy) {
                            Icon(painterResource(R.drawable.ic_back), stringResource(R.string.back))
                        } },
                    )
                },
                bottomBar = { if (!wide) NavigationBar { BarItems(navigationState, viewModel) } },
            ) { padding ->
                Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.TopCenter) {
                    when {
                        state.choosingRoom -> RoomScreen(state, viewModel)
                        state.electricityPage -> ElectricityScreen(state, viewModel)
                        state.cardPage -> CampusCardScreen(state, viewModel::refreshCard, viewModel::loadMoreCardTransactions, viewModel::reportCardLost)
                        state.reservationsPage != null -> ReservationsScreen(state.reservationsPage, viewModel.venueController, viewModel.shuttleController,
                            viewModel::openReservations)
                        state.venuePage -> viewModel.venueController?.let { VenueScreen(it) { viewModel.openReservations() } }
                        state.networkPage -> viewModel.networkController?.let { NetworkScreen(it) }
                        state.campusServicePage == CampusServicePage.SHUTTLE -> viewModel.shuttleController?.let {
                            ShuttleScreen(it, state.demo) { viewModel.openReservations() }
                        }
                        state.campusServicePage == CampusServicePage.LOST_AND_FOUND -> viewModel.lostAndFoundController?.let { LostAndFoundScreen(it) }
                        state.homeSettingsPage -> HomeSettingsScreen(state, viewModel)
                        state.academicPage != null -> viewModel.academicController?.let { AcademicScreen(it, state.academicPage) }
                        state.tab == MainTab.HOME -> HomeScreen(state, viewModel::openElectricity, viewModel::openCard, viewModel::togglePrivacy,
                            viewModel::openNetwork, viewModel::openVenue, viewModel::openHomeSettings, networkState?.flow, academicState, viewModel::openAcademic,
                            networkBalance = networkState?.balance)
                        state.tab == MainTab.SERVICES -> ServicesScreen(state, viewModel)
                        else -> AccountScreen(if (networkState?.busy == true || shuttleState?.busy == true || venueBusy) state.copy(busy = true) else state,
                            viewModel, academicState)
                    }
                }
            }
        }
    }
}

@Composable
private fun androidx.compose.foundation.layout.RowScope.BarItems(state: CampusState, viewModel: CampusViewModel) {
    val items = listOf(Triple(MainTab.HOME, R.string.home, R.drawable.ic_home),
        Triple(MainTab.SERVICES, R.string.services, R.drawable.ic_services), Triple(MainTab.ACCOUNT, R.string.account, R.drawable.ic_person))
    items.forEach { (tab, title, icon) ->
        NavigationBarItem(selected = state.tab == tab, onClick = { viewModel.tab(tab) }, enabled = !state.busy,
            icon = { Icon(painterResource(icon), null) }, label = { Text(stringResource(title)) })
    }
}

@Composable
private fun androidx.compose.foundation.layout.ColumnScope.RailItems(state: CampusState, viewModel: CampusViewModel) {
    val items = listOf(Triple(MainTab.HOME, R.string.home, R.drawable.ic_home),
        Triple(MainTab.SERVICES, R.string.services, R.drawable.ic_services), Triple(MainTab.ACCOUNT, R.string.account, R.drawable.ic_person))
    items.forEach { (tab, title, icon) ->
        NavigationRailItem(selected = state.tab == tab, onClick = { viewModel.tab(tab) }, enabled = !state.busy,
            icon = { Icon(painterResource(icon), null) }, label = { Text(stringResource(title)) })
    }
}

@Composable
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
internal fun RefreshBox(busy: Boolean, onRefresh: () -> Unit, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    androidx.compose.material3.pulltorefresh.PullToRefreshBox(
        isRefreshing = busy,
        onRefresh = { if (!busy) onRefresh() },
        modifier = modifier.fillMaxSize().testTag("pullRefresh"),
        contentAlignment = Alignment.TopCenter
    ) { content() }
}

@Composable
internal fun Page(busy: Boolean = false, onRefresh: (() -> Unit)? = null, content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit) {
    val body = @Composable {
        Column(Modifier.widthIn(max = 720.dp).fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp), content = content)
    }
    if (onRefresh == null) body() else RefreshBox(busy, onRefresh, content = body)
}

internal fun greetingForHour(hour: Int): Int = when (hour) {
    in 5..10 -> R.string.greeting_morning
    in 11..13 -> R.string.greeting_noon
    in 14..17 -> R.string.greeting_afternoon
    in 18..23 -> R.string.greeting_evening
    else -> R.string.greeting_night
}

internal fun studentDisplayName(state: CampusState, academic: AcademicState?): String? =
    academic?.profile?.name?.trim()?.takeIf { it.isNotEmpty() }
        ?: state.campusCard?.name?.trim()?.takeIf { it.isNotEmpty() }

@Composable
private fun currentGreeting(): Int {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var hour by remember { mutableIntStateOf(Calendar.getInstance().get(Calendar.HOUR_OF_DAY)) }
    LaunchedEffect(lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (true) {
                val now = System.currentTimeMillis()
                hour = Calendar.getInstance().apply { timeInMillis = now }.get(Calendar.HOUR_OF_DAY)
                delay(60_000 - now % 60_000)
            }
        }
    }
    return greetingForHour(hour)
}

@Composable
internal fun HomeScreen(state: CampusState, openElectricity: () -> Unit, openCard: () -> Unit, togglePrivacy: () -> Unit,
    openNetwork: () -> Unit = {}, openVenue: () -> Unit = {}, openSettings: () -> Unit = {}, networkFlow: NetworkFlow? = null,
    academic: AcademicState? = null, openAcademic: (AcademicPage) -> Unit = {},
    networkBalance: BigDecimal? = null) = Page {
    Spacer(Modifier.size(8.dp))
    Text(stringResource(currentGreeting()), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
    Text(studentDisplayName(state, academic) ?: stringResource(R.string.student_name_fallback), color = MaterialTheme.colorScheme.onSurfaceVariant)
    if (state.demo) Text(stringResource(R.string.demo_description), color = MaterialTheme.colorScheme.primary)
    TextButton(onClick = openSettings) { Text(stringResource(R.string.home_customize)) }
    state.homeLayout.cards.filter { it.visible }.forEach { entry -> when (entry.item) {
    HomeItem.CARD -> {
    Card(onClick = openCard, enabled = !state.busy, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Icon(painterResource(R.drawable.ic_card), null, tint = MaterialTheme.colorScheme.primary)
                Text(stringResource(R.string.campus_card), modifier = Modifier.padding(start = 8.dp).weight(1f), style = MaterialTheme.typography.titleMedium)
                IconButton(onClick = togglePrivacy) {
                    Icon(painterResource(if (state.privateBalance) R.drawable.ic_visibility else R.drawable.ic_visibility_off),
                        stringResource(if (state.privateBalance) R.string.show_balance else R.string.hide_balance))
                }
            }
            Text(if (state.privateBalance) "****" else state.campusCard?.balanceFen?.let(::money) ?: "—",
                style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
            state.cardError?.let { ErrorText(it) }
        }
    }
    }
    HomeItem.ELECTRICITY -> {
    Card(onClick = openElectricity, enabled = !state.busy, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Icon(painterResource(R.drawable.ic_bolt), null, tint = MaterialTheme.colorScheme.primary)
                Text(stringResource(R.string.electricity), modifier = Modifier.padding(start = 8.dp), style = MaterialTheme.typography.titleMedium)
            }
            if (state.room == null) Text(stringResource(R.string.no_room), color = MaterialTheme.colorScheme.onSurfaceVariant)
            else {
                Text(roomLabel(state.room), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                val readings = state.electricity?.readings
                if (readings == null) Text("—", style = MaterialTheme.typography.headlineSmall)
                else readings.forEach { (name, reading) ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(name)
                        Text(formatReading(reading), fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
    }
    HomeItem.NETWORK -> Card(onClick = openNetwork, enabled = !state.busy, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            val showBalance = networkFlow?.let { it.leftMb <= 0 } ?: (networkBalance != null)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(painterResource(R.drawable.ic_services), null, tint = MaterialTheme.colorScheme.primary)
                Text(stringResource(if (showBalance) R.string.network_balance else R.string.network_flow_left),
                    modifier = Modifier.padding(start = 8.dp), style = MaterialTheme.typography.titleMedium)
            }
            val reading = if (showBalance) networkBalance?.let(::networkBalanceText) else networkFlow?.leftMb?.let(::flowText)
            Text(reading ?: "—", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
        }
    }
    HomeItem.COURSES -> HomeTodayCourses(academic) { openAcademic(AcademicPage.COURSES) }
    HomeItem.EXAMS -> HomeUpcomingExams(academic) { openAcademic(AcademicPage.EXAMS) }
    HomeItem.GRADES -> Unit
    HomeItem.QUICK -> Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.home_shortcuts), style = MaterialTheme.typography.titleMedium)
            val shown = state.homeLayout.shortcuts.filter { it.visible }
            if (shown.isEmpty()) Text(stringResource(R.string.home_empty_shortcuts))
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val fontScale = LocalDensity.current.fontScale.coerceAtLeast(1f)
                val columns = (maxWidth / (88 * fontScale).dp).toInt().coerceAtLeast(1)
                Column {
                    shown.chunked(columns).forEach { row ->
                        Row(Modifier.fillMaxWidth()) {
                            row.forEach { shortcut ->
                                Column(Modifier.weight(1f).heightIn(min = 96.dp).clip(MaterialTheme.shapes.medium).testTag("shortcut_${shortcut.item.name}")
                                    .clickable(enabled = !state.busy, onClick = when (shortcut.item) {
                                        HomeItem.CARD -> openCard; HomeItem.ELECTRICITY -> openElectricity; HomeItem.NETWORK -> openNetwork
                                        HomeItem.VENUE -> openVenue; HomeItem.QUICK -> openSettings
                                        HomeItem.COURSES -> { { openAcademic(AcademicPage.COURSES) } }
                                        HomeItem.EXAMS -> { { openAcademic(AcademicPage.EXAMS) } }
                                        HomeItem.GRADES -> { { openAcademic(AcademicPage.GRADES) } }
                                    }).padding(horizontal = 2.dp, vertical = 8.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Surface(shape = CircleShape, color = MaterialTheme.colorScheme.secondaryContainer, modifier = Modifier.size(44.dp)) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Icon(painterResource(homeIcon(shortcut.item)), null, Modifier.size(24.dp), tint = MaterialTheme.colorScheme.onSecondaryContainer)
                                        }
                                    }
                                    Text(stringResource(homeLabel(shortcut.item)), style = MaterialTheme.typography.labelMedium,
                                        textAlign = TextAlign.Center, maxLines = 2)
                                }
                            }
                            repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                }
            }
        }
    }
    HomeItem.VENUE -> Unit
    } }
    if (state.busy) Text(stringResource(R.string.loading), color = MaterialTheme.colorScheme.onSurfaceVariant)
    state.message?.let { ErrorText(it) }
}

private fun homeLabel(item: HomeItem): Int = when (item) {
    HomeItem.CARD -> R.string.campus_card; HomeItem.ELECTRICITY -> R.string.electricity
    HomeItem.NETWORK -> R.string.network_title; HomeItem.VENUE -> R.string.venue_title; HomeItem.QUICK -> R.string.home_shortcuts
    HomeItem.COURSES -> R.string.academic_today; HomeItem.EXAMS -> R.string.academic_upcoming; HomeItem.GRADES -> R.string.academic_grades
}

private fun homeIcon(item: HomeItem): Int = when (item) {
    HomeItem.CARD -> R.drawable.ic_card
    HomeItem.ELECTRICITY -> R.drawable.ic_bolt
    HomeItem.NETWORK -> R.drawable.ic_wifi
    HomeItem.VENUE -> R.drawable.ic_badminton
    HomeItem.COURSES -> R.drawable.ic_book
    HomeItem.EXAMS -> R.drawable.ic_event
    HomeItem.GRADES -> R.drawable.ic_grades
    HomeItem.QUICK -> R.drawable.ic_services
}

@Composable
private fun HomeSettingsScreen(state: CampusState, viewModel: CampusViewModel) = Page {
    Text(stringResource(R.string.home_settings_description), color = MaterialTheme.colorScheme.onSurfaceVariant)
    listOf(false to state.homeLayout.cards, true to state.homeLayout.shortcuts).forEach { (shortcuts, entries) ->
        Text(stringResource(if (shortcuts) R.string.home_shortcuts else R.string.home_cards), style = MaterialTheme.typography.titleMedium)
        entries.forEachIndexed { index, entry ->
            val label = stringResource(homeLabel(entry.item))
            val up = stringResource(R.string.home_move_up)
            val down = stringResource(R.string.home_move_down)
            Column {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(label, modifier = Modifier.weight(1f))
                    Switch(checked = entry.visible, onCheckedChange = { viewModel.homeToggle(shortcuts, entry.item) }, modifier = Modifier.semantics { contentDescription = label })
                }
                Row {
                    TextButton(onClick = { viewModel.homeMove(shortcuts, entry.item, -1) }, enabled = index > 0, modifier = Modifier.semantics { contentDescription = "$up$label" }) { Text(up) }
                    TextButton(onClick = { viewModel.homeMove(shortcuts, entry.item, 1) }, enabled = index < entries.lastIndex, modifier = Modifier.semantics { contentDescription = "$down$label" }) { Text(down) }
                }
            }
        }
    }
    OutlinedButton(onClick = viewModel::homeReset) { Text(stringResource(R.string.home_restore)) }
}

@Composable
private fun ServicesScreen(state: CampusState, viewModel: CampusViewModel) = Page {
    Spacer(Modifier.size(8.dp))
    Text(stringResource(R.string.services), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
    Text(stringResource(R.string.academic_title), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    val academicPages = if (state.studentType == StudentType.UNDERGRADUATE)
        listOf(AcademicPage.COURSES to R.string.academic_course_intro, AcademicPage.EXAMS to R.string.academic_exam_intro,
            AcademicPage.GRADES to R.string.academic_grade_intro, AcademicPage.CLASSROOMS to R.string.academic_classroom_intro)
    else listOf(AcademicPage.COURSES to R.string.academic_course_intro, AcademicPage.EXAMS to R.string.academic_exam_intro,
        AcademicPage.GRADES to R.string.academic_graduate_grade_intro)
    academicPages.forEach { (page, description) ->
        val icon = when (page) {
            AcademicPage.COURSES -> R.drawable.ic_book
            AcademicPage.EXAMS -> R.drawable.ic_event
            AcademicPage.GRADES -> R.drawable.ic_grades
            AcademicPage.CLASSROOMS -> R.drawable.ic_home
        }
        ServiceCard(icon, academicTitle(page), description) { viewModel.openAcademic(page) }
    }
    if (state.studentType == StudentType.UNDERGRADUATE) {
        val browser = LocalUriHandler.current
        ServiceCard(R.drawable.ic_event, R.string.academic_calendar, R.string.academic_external) {
            browser.openUri("https://www.cauc.edu.cn/jwc/xl.htm")
        }
        ServiceCard(R.drawable.ic_check, R.string.academic_evaluation, R.string.academic_external) {
            browser.openUri("https://www.cauc.edu.cn/jxpj/xtgl/login_loginpage.html")
        }
    }
    Text(stringResource(R.string.school_service), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    ServiceCard(R.drawable.ic_card, R.string.campus_card, R.string.campus_card_intro, viewModel::openCard)
    ServiceCard(R.drawable.ic_bolt, R.string.electricity, R.string.electricity_intro, viewModel::openElectricity)
    ServiceCard(R.drawable.ic_services, R.string.venue_title, R.string.venue_intro, viewModel::openVenue)
    ServiceCard(R.drawable.ic_wifi, R.string.network_title, R.string.network_intro, viewModel::openNetwork)
    ServiceCard(R.drawable.ic_event, R.string.shuttle_title, R.string.shuttle_intro, viewModel::openShuttle)
    ServiceCard(R.drawable.ic_card, R.string.lost_title, R.string.lost_intro, viewModel::openLostAndFound)
}

@Composable
private fun ServiceCard(icon: Int, title: Int, description: Int, onClick: () -> Unit) {
    Card(onClick = onClick, modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(20.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(painterResource(icon), null, tint = MaterialTheme.colorScheme.primary)
            Column(Modifier.padding(start = 16.dp)) {
                Text(stringResource(title), style = MaterialTheme.typography.titleMedium)
                Text(stringResource(description), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
internal fun CampusCardScreen(state: CampusState, refresh: () -> Unit, loadMore: () -> Unit, reportLost: () -> Unit) {
    var confirmLoss by remember { mutableStateOf(false) }
    if (confirmLoss) {
        AlertDialog(
            onDismissRequest = { confirmLoss = false },
            title = { Text(stringResource(R.string.card_loss_confirm_title)) },
            text = { Text(stringResource(R.string.card_loss_confirm_message)) },
            confirmButton = { TextButton(onClick = { confirmLoss = false; reportLost() }) { Text(stringResource(R.string.card_loss_confirm)) } },
            dismissButton = { TextButton(onClick = { confirmLoss = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
    Page(state.busy, refresh) {
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.card_balance), style = MaterialTheme.typography.titleMedium)
                Text(state.campusCard?.balanceFen?.let(::money) ?: "—", style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.primary)
                state.campusCard?.let { card ->
                    val status = stringResource(when (card.lost) {
                        true -> R.string.card_status_lost
                        false -> R.string.card_status_normal
                        null -> R.string.card_status_unknown
                    })
                    Text(listOf(card.name, card.cardType, status).filter { it.isNotBlank() }.joinToString(" · "),
                        color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
                }
                state.cardError?.let { ErrorText(it) }
            }
        }
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stringResource(R.string.card_monthly), style = MaterialTheme.typography.titleMedium)
                state.cardStatistics?.let { statistics ->
                    DetailRow(stringResource(R.string.card_income), statistics.incomeFen?.let(::money) ?: "—")
                    DetailRow(stringResource(R.string.card_expenses), statistics.expensesFen?.let(::money) ?: "—")
                }
                state.cardStatisticsError?.let { ErrorText(it) }
            }
        }
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stringResource(R.string.card_transactions), style = MaterialTheme.typography.titleMedium)
                val records = state.cardTransactions
                if (records != null && records.isEmpty()) Text(stringResource(R.string.card_no_transactions), color = MaterialTheme.colorScheme.onSurfaceVariant)
                records?.forEach { transaction ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f).padding(end = 12.dp)) {
                            Text(transaction.title.ifBlank { stringResource(R.string.card_transaction) })
                            if (transaction.date.isNotBlank()) Text(transaction.date, style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Text(transaction.amountFen?.let { (if (transaction.income) "+" else "−") + money(it) } ?: "—",
                            fontWeight = FontWeight.Medium)
                    }
                }
                state.cardTransactionsError?.let { ErrorText(it) }
                if (state.cardHasMore) TextButton(onClick = loadMore, enabled = !state.busy) { Text(stringResource(R.string.card_load_more)) }
            }
        }
        if (state.busy) Text(stringResource(R.string.loading), color = MaterialTheme.colorScheme.onSurfaceVariant)
        state.message?.let { ErrorText(it) }
        state.cardActionMessage?.let { Text(it, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        OutlinedButton(onClick = { confirmLoss = true },
            enabled = !state.busy && state.campusCard?.let { it.account.isNotBlank() && it.lost != true } == true,
            modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(if (state.campusCard?.lost == true) R.string.card_status_lost else R.string.card_report_lost))
        }
    }
}

@Composable
private fun AccountScreen(state: CampusState, viewModel: CampusViewModel, academic: AcademicState?) {
    var showAppearance by rememberSaveable { mutableStateOf(false) }
    if (showAppearance) AppearanceSheet(state.themePalette, state.themeMode, viewModel::themePalette, viewModel::themeMode) { showAppearance = false }
    Page(academic?.busy == true, { viewModel.academicController?.refresh() }) {
        Spacer(Modifier.size(8.dp))
        Text(stringResource(R.string.account), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
        AcademicProfileCard(state, academic, onVerify = { viewModel.academicController?.verifyGraduate(it) })
        Card(onClick = { viewModel.openReservations() }, enabled = !state.busy, modifier = Modifier.fillMaxWidth()) {
            Row(Modifier.padding(20.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(painterResource(R.drawable.ic_event), null, tint = MaterialTheme.colorScheme.primary)
                Text(stringResource(R.string.venue_orders), Modifier.padding(start = 16.dp), style = MaterialTheme.typography.titleMedium)
            }
        }
        Card(onClick = { showAppearance = true }, enabled = !state.busy, modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(stringResource(R.string.appearance), style = MaterialTheme.typography.titleMedium)
                Text(stringResource(paletteLabel(state.themePalette)) + " · " + stringResource(modeLabel(state.themeMode)),
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        OutlinedButton(onClick = viewModel::signOut, enabled = !state.busy, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(if (state.demo) R.string.demo_exit else R.string.switch_account))
        }
        if (state.busy) Text(stringResource(R.string.loading), color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

private fun paletteLabel(palette: ThemePalette): Int = when (palette) {
    ThemePalette.DYNAMIC -> R.string.theme_dynamic
    ThemePalette.BRAND -> R.string.theme_brand
    ThemePalette.TEAL -> R.string.theme_teal
    ThemePalette.PURPLE -> R.string.theme_purple
    ThemePalette.ROSE -> R.string.theme_rose
    ThemePalette.CYAN -> R.string.theme_cyan
    ThemePalette.BLUE -> R.string.theme_blue
    ThemePalette.GREEN -> R.string.theme_green
    ThemePalette.RED -> R.string.theme_red
    ThemePalette.PINK -> R.string.theme_pink
    ThemePalette.AMBER -> R.string.theme_amber
}

private fun paletteDescription(palette: ThemePalette): Int = when (palette) {
    ThemePalette.DYNAMIC -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) R.string.theme_dynamic_description else R.string.theme_dynamic_unavailable
    ThemePalette.BRAND -> R.string.theme_brand_description
    ThemePalette.TEAL -> R.string.theme_teal_description
    ThemePalette.PURPLE -> R.string.theme_purple_description
    ThemePalette.ROSE -> R.string.theme_rose_description
    ThemePalette.CYAN -> R.string.theme_cyan_description
    ThemePalette.BLUE -> R.string.theme_blue_description
    ThemePalette.GREEN -> R.string.theme_green_description
    ThemePalette.RED -> R.string.theme_red_description
    ThemePalette.PINK -> R.string.theme_pink_description
    ThemePalette.AMBER -> R.string.theme_amber_description
}

private fun modeLabel(mode: ThemeMode): Int = when (mode) {
    ThemeMode.SYSTEM -> R.string.theme_system
    ThemeMode.LIGHT -> R.string.theme_light
    ThemeMode.DARK -> R.string.theme_dark
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AppearanceSheet(palette: ThemePalette, mode: ThemeMode, onPalette: (ThemePalette) -> Unit,
    onMode: (ThemeMode) -> Unit, onDismiss: () -> Unit) {
    val dark = when (mode) {
        ThemeMode.SYSTEM -> androidx.compose.foundation.isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(start = 20.dp, end = 20.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.appearance), Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.done)) }
            }
            Text(stringResource(R.string.theme_mode), style = MaterialTheme.typography.titleSmall)
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                ThemeMode.entries.forEachIndexed { index, option ->
                    SegmentedButton(selected = option == mode, onClick = { onMode(option) },
                        shape = SegmentedButtonDefaults.itemShape(index, ThemeMode.entries.size)) {
                        Text(stringResource(modeLabel(option)), maxLines = 1)
                    }
                }
            }
            Text(stringResource(R.string.theme_palette), style = MaterialTheme.typography.titleMedium)
            Text(stringResource(R.string.theme_palette_hint), style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val fontScale = LocalDensity.current.fontScale.coerceAtLeast(1f)
                val columns = (maxWidth / (110 * fontScale).dp).toInt().coerceIn(1, 3)
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    ThemePalette.entries.chunked(columns).forEach { row ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            row.forEach { option ->
                                val enabled = option != ThemePalette.DYNAMIC || Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
                                val preview = paletteColorScheme(option, dark)
                                Surface(modifier = Modifier.weight(1f).alpha(if (enabled) 1f else 0.5f)
                                    .selectable(selected = option == palette, enabled = enabled, role = Role.RadioButton,
                                        onClick = { onPalette(option) }),
                                    shape = MaterialTheme.shapes.medium,
                                    color = if (option == palette) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
                                    border = if (option == palette) BorderStroke(1.dp, MaterialTheme.colorScheme.primary) else null) {
                                    Column(Modifier.heightIn(min = 132.dp).padding(10.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                                        Box(Modifier.fillMaxWidth().height(44.dp).clip(MaterialTheme.shapes.small).testTag("palette_swatch_${option.name}")) {
                                            Row(Modifier.fillMaxSize()) {
                                                Box(Modifier.weight(1f).fillMaxHeight().background(preview.primary))
                                                Box(Modifier.weight(1f).fillMaxHeight().background(preview.primaryContainer))
                                            }
                                            if (option == palette) Surface(Modifier.align(Alignment.TopEnd).padding(4.dp).size(22.dp),
                                                shape = CircleShape, color = preview.surface) {
                                                Icon(painterResource(R.drawable.ic_check), null, Modifier.padding(4.dp), tint = preview.primary)
                                            }
                                        }
                                        Text(stringResource(paletteLabel(option)), style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text(stringResource(paletteDescription(option)), style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                    }
                                }
                            }
                            repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ElectricityScreen(state: CampusState, viewModel: CampusViewModel) {
    Page(state.busy, viewModel::refresh) {
        val room = state.room
        if (room == null) {
            Text(stringResource(R.string.no_room), style = MaterialTheme.typography.bodyLarge)
            Button(onClick = viewModel::chooseRoom, enabled = !state.busy) { Text(stringResource(R.string.select_room)) }
        } else {
            Text(roomLabel(room), style = MaterialTheme.typography.titleMedium)
            state.electricity?.readings?.forEach { (name, reading) ->
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(name, style = MaterialTheme.typography.titleMedium)
                        Text(formatReading(reading), style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.primary)
                        reading.free?.let { DetailRow(stringResource(R.string.free_electricity), "${number(it)} ${reading.unit}") }
                        reading.total?.let { DetailRow(stringResource(R.string.total_electricity), "${number(it)} ${reading.unit}") }
                    }
                }
            }
            if (state.busy) Text(stringResource(R.string.loading), color = MaterialTheme.colorScheme.onSurfaceVariant)
            state.message?.let { ErrorText(it) }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = viewModel::chooseRoom, enabled = !state.busy) { Text(stringResource(R.string.change_room)) }
            }
        }
    }
}

@Composable
private fun DetailRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RoomScreen(state: CampusState, viewModel: CampusViewModel) = Page {
    Text(stringResource(R.string.campus), style = MaterialTheme.typography.titleMedium)
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
        listOf(R.string.dongli, R.string.ninghe).forEachIndexed { index, label ->
            SegmentedButton(selected = state.ninghe == (index == 1), onClick = { viewModel.campus(index == 1) },
                enabled = !state.busy, shape = SegmentedButtonDefaults.itemShape(index, 2)) { Text(stringResource(label)) }
        }
    }
    if (!state.ninghe) OptionField(stringResource(R.string.area), state.area, state.areas, !state.busy, SchoolOption::name, viewModel::area)
    if (state.area != null) OptionField(stringResource(R.string.building), state.building, state.buildings, !state.busy, SchoolOption::name, viewModel::building)
    if (state.building != null) OptionField(stringResource(R.string.floor), state.floor, state.floors, !state.busy, SchoolOption::name, viewModel::floor)
    if (state.floor != null) {
        val split = state.area != null && state.building != null && RoomSelection(state.area, state.building, state.floor,
            SchoolOption("", "", "{}")).mode == MeterMode.SPLIT
        val rooms = if (split) state.rooms.distinctBy { it.id.replace(Regex("(空调|照明)$"), "") } else state.rooms
        OptionField(stringResource(R.string.room), null, rooms, !state.busy,
            display = { if (split) it.name.replace(Regex("(空调|照明)$"), "") else it.name }, onSelect = viewModel::room)
    }
    if (state.busy) Text(stringResource(R.string.loading), color = MaterialTheme.colorScheme.onSurfaceVariant)
    state.message?.let {
        ErrorText(it)
        TextButton(onClick = viewModel::retryRoom, enabled = !state.busy) { Text(stringResource(R.string.retry)) }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun <T : Any> OptionField(label: String, selected: T?, items: List<T>, enabled: Boolean,
    display: (T) -> String, onSelect: (T) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = { if (enabled && items.isNotEmpty()) expanded = !expanded }) {
        OutlinedTextField(value = selected?.let(display) ?: "", onValueChange = {}, readOnly = true,
            enabled = enabled && items.isNotEmpty(), label = { Text(label) },
            placeholder = { Text(stringResource(if (items.isEmpty() && enabled) R.string.no_options else R.string.please_select)) },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded) },
            modifier = Modifier.fillMaxWidth().menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable))
        ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            items.forEach { item -> DropdownMenuItem(text = { Text(display(item)) }, onClick = { expanded = false; onSelect(item) }) }
        }
    }
}

@Composable
private fun ErrorText(message: String) {
    Text(message, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
}

private fun roomLabel(room: RoomSelection): String = listOf(room.area.name, room.building.name, room.floor.name, room.displayRoom)
    .filter { it.isNotBlank() }.joinToString(" · ")

private fun number(value: Double): String = java.text.DecimalFormat("0.##").format(value)
private fun formatReading(reading: MeterReading): String = "${number(reading.remain)} ${reading.unit}"
private fun money(fen: Long): String = "¥" + java.math.BigDecimal.valueOf(fen, 2).toPlainString()
