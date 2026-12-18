package com.cauc.campus

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.cauc.campus.data.AccountStore
import com.cauc.campus.data.CampusCard
import com.cauc.campus.data.CampusServicesApi
import com.cauc.campus.data.DemoData
import com.cauc.campus.data.HomeEntry
import com.cauc.campus.data.HomeItem
import com.cauc.campus.data.HomeLayout
import com.cauc.campus.data.CardStatistics
import com.cauc.campus.data.CardTransaction
import com.cauc.campus.data.ElectricityResult
import com.cauc.campus.data.RoomSelection
import com.cauc.campus.data.SchoolClient
import com.cauc.campus.data.SchoolException
import com.cauc.campus.data.SchoolOption
import com.cauc.campus.data.StudentType
import com.cauc.campus.venue.VenueTasks
import com.cauc.campus.ui.theme.ThemeMode
import com.cauc.campus.ui.theme.ThemePalette
import com.cauc.campus.ui.theme.defaultThemePalette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject

enum class MainTab { HOME, SERVICES, ACCOUNT }
enum class AcademicPage { COURSES, EXAMS, GRADES, CLASSROOMS }
enum class CampusServicePage { SHUTTLE, LOST_AND_FOUND }
enum class ReservationCategory { CURRENT, HISTORY }

data class CampusState(
    val initialized: Boolean = false,
    val signedIn: Boolean = false,
    val demo: Boolean = false,
    val studentId: String = "",
    val password: String = "",
    val studentType: StudentType = StudentType.UNDERGRADUATE,
    val rememberPassword: Boolean = false,
    val busy: Boolean = false,
    val message: String? = null,
    val tab: MainTab = MainTab.HOME,
    val electricityPage: Boolean = false,
    val cardPage: Boolean = false,
    val venuePage: Boolean = false,
    val reservationsPage: ReservationCategory? = null,
    val networkPage: Boolean = false,
    val homeSettingsPage: Boolean = false,
    val academicPage: AcademicPage? = null,
    val campusServicePage: CampusServicePage? = null,
    val homeLayout: HomeLayout = HomeLayout.default(),
    val choosingRoom: Boolean = false,
    val privateBalance: Boolean = true,
    val themePalette: ThemePalette = defaultThemePalette(),
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val room: RoomSelection? = null,
    val electricity: ElectricityResult? = null,
    val campusCard: CampusCard? = null,
    val cardError: String? = null,
    val cardStatistics: CardStatistics? = null,
    val cardStatisticsError: String? = null,
    val cardTransactions: List<CardTransaction>? = null,
    val cardTransactionsError: String? = null,
    val cardPageNumber: Int = 0,
    val cardHasMore: Boolean = false,
    val cardDetailsLoaded: Boolean = false,
    val cardActionMessage: String? = null,
    val ninghe: Boolean = false,
    val area: SchoolOption? = null,
    val building: SchoolOption? = null,
    val floor: SchoolOption? = null,
    val areas: List<SchoolOption> = emptyList(),
    val buildings: List<SchoolOption> = emptyList(),
    val floors: List<SchoolOption> = emptyList(),
    val rooms: List<SchoolOption> = emptyList(),
)

class CampusViewModel(application: Application) : AndroidViewModel(application) {
    private val store = AccountStore(application)
    private var client: SchoolClient? = null
    internal var venueController: VenueController? = null
        private set
    internal var networkController: NetworkController? = null
        private set
    internal var academicController: AcademicController? = null
        private set
    internal var shuttleController: ShuttleController? = null
        private set
    internal var lostAndFoundController: LostAndFoundController? = null
        private set
    private var identities: Map<String, StudentType> = emptyMap()
    private val mutableState = MutableStateFlow(CampusState())
    val state = mutableState.asStateFlow()

    init {
        viewModelScope.launch {
            val saved = store.login()
            val layout = store.homeLayout()
            val palette = store.themePalette()
            val mode = store.themeMode()
            identities = saved.identities
            mutableState.update { it.copy(initialized = true, studentId = saved.studentId,
                studentType = identities[saved.studentId] ?: StudentType.UNDERGRADUATE,
                rememberPassword = saved.password != null, homeLayout = layout, themePalette = palette, themeMode = mode) }
            if (saved.password != null) signIn(saved.studentId, saved.password)
        }
    }

    fun studentId(value: String) {
        mutableState.update { it.copy(studentId = value, studentType = identities[value] ?: it.studentType, message = null) }
    }
    fun password(value: String) = mutableState.update { it.copy(password = value, message = null) }
    fun studentType(value: StudentType) = mutableState.update { it.copy(studentType = value) }
    fun rememberPassword(value: Boolean) = mutableState.update { it.copy(rememberPassword = value) }
    fun login() {
        val current = state.value
        if (current.studentId.isBlank() || current.password.isBlank()) {
            mutableState.update { it.copy(message = getApplication<Application>().getString(R.string.login_required)) }
            return
        }
        signIn(current.studentId.trim(), current.password)
    }

    private fun signIn(sid: String, password: String) {
        if (state.value.busy) return
        val type = state.value.studentType
        val remember = state.value.rememberPassword
        mutableState.update { it.copy(busy = true, message = null) }
        viewModelScope.launch {
            try {
                val newClient = withContext(Dispatchers.IO) { SchoolClient().apply { login(sid, password) } }
                store.saveLogin(sid, type, password, remember)
                identities = identities + (sid to type)
                val room = store.room(sid)
                client = newClient
                networkController = NetworkController(newClient, viewModelScope)
                academicController = AcademicController(newClient, type, sid, store, viewModelScope)
                mutableState.update { it.copy(signedIn = true, studentId = sid, password = "", busy = false,
                    privateBalance = true, room = room, electricity = null, tab = MainTab.HOME, message = null) }
                loadHome(newClient, room)
                networkController?.refresh()
            } catch (e: Exception) {
                mutableState.update { it.copy(busy = false, message = errorMessage(e)) }
            }
        }
    }

    fun signOut() {
        if (state.value.busy || venueController?.state?.value?.busy == true || networkController?.state?.value?.busy == true ||
            shuttleController?.state?.value?.submitting == true) return
        if (state.value.demo) { exitDemo(); return }
        VenueTasks.cancel(getApplication(), state.value.studentId)
        store.clearPassword()
        client = null
        venueController = null
        networkController = null
        academicController = null
        shuttleController = null
        lostAndFoundController = null
        mutableState.update { CampusState(initialized = true, studentId = it.studentId, studentType = it.studentType,
            homeLayout = it.homeLayout, themePalette = it.themePalette, themeMode = it.themeMode) }
    }

    fun enterDemo() {
        if (state.value.busy || venueController?.state?.value?.busy == true || networkController?.state?.value?.busy == true) return
        val school = SchoolClient.demo()
        client = school
        venueController = null
        shuttleController = null
        lostAndFoundController = null
        networkController = NetworkController(school, viewModelScope)
        academicController = AcademicController(school, state.value.studentType, "演示账号", store, viewModelScope)
        val room = DemoData.room()
        mutableState.update { CampusState(initialized = true, signedIn = true, demo = true, studentId = "演示账号",
            studentType = it.studentType, room = room, homeLayout = it.homeLayout, themePalette = it.themePalette, themeMode = it.themeMode) }
        loadHome(school, room)
        networkController?.refresh()
    }

    private fun exitDemo() {
        client = null
        venueController = null
        networkController = null
        academicController = null
        shuttleController = null
        lostAndFoundController = null
        viewModelScope.launch {
            val saved = store.login()
            mutableState.update { CampusState(initialized = true, studentId = saved.studentId,
                studentType = identities[saved.studentId] ?: StudentType.UNDERGRADUATE,
                rememberPassword = saved.password != null, homeLayout = it.homeLayout, themePalette = it.themePalette, themeMode = it.themeMode) }
            if (saved.password != null) signIn(saved.studentId, saved.password)
        }
    }

    fun tab(tab: MainTab) {
        if (state.value.busy || venueController?.state?.value?.busy == true || (state.value.networkPage && networkController?.state?.value?.busy == true) ||
            shuttleController?.state?.value?.submitting == true) return
        if (state.value.reservationsPage != null) venueController?.closeOrders()
        mutableState.update { it.copy(tab = tab, electricityPage = false, cardPage = false, venuePage = false, reservationsPage = null, networkPage = false, homeSettingsPage = false, academicPage = null,
            campusServicePage = null, choosingRoom = false, message = null, cardActionMessage = null) }
    }
    fun openNetwork() {
        if (state.value.busy) return
        mutableState.update { it.copy(networkPage = true, homeSettingsPage = false, academicPage = null, electricityPage = false, cardPage = false, venuePage = false, choosingRoom = false, message = null) }
        if (networkController?.state?.value?.status == null) networkController?.refresh()
    }
    fun openShuttle() {
        if (state.value.busy) return
        val school = client ?: return
        if (shuttleController == null) shuttleController = ShuttleController(CampusServicesApi(school), viewModelScope)
        mutableState.update { it.copy(campusServicePage = CampusServicePage.SHUTTLE) }
        shuttleController?.refresh()
    }

    fun openLostAndFound() {
        if (state.value.busy) return
        val school = client ?: return
        if (lostAndFoundController == null) lostAndFoundController = LostAndFoundController(CampusServicesApi(school), viewModelScope)
        mutableState.update { it.copy(campusServicePage = CampusServicePage.LOST_AND_FOUND) }
        lostAndFoundController?.refresh()
    }
    fun openHomeSettings() = mutableState.update { it.copy(homeSettingsPage = true, networkPage = false, academicPage = null, electricityPage = false, cardPage = false, venuePage = false, choosingRoom = false) }
    fun openAcademic(page: AcademicPage) {
        if (state.value.busy || state.value.studentType == StudentType.POSTGRADUATE && page == AcademicPage.CLASSROOMS) return
        mutableState.update { it.copy(academicPage = page, homeSettingsPage = false, networkPage = false,
            electricityPage = false, cardPage = false, venuePage = false, choosingRoom = false, message = null) }
    }
    fun homeToggle(shortcut: Boolean, item: HomeItem) = editHome(shortcut) { list -> list.map { if (it.item == item) it.copy(visible = !it.visible) else it } }
    fun homeMove(shortcut: Boolean, item: HomeItem, direction: Int) = editHome(shortcut) { list ->
        val old = list.indexOfFirst { it.item == item }
        val next = old + direction
        if (old < 0 || next !in list.indices) list else list.toMutableList().apply { val value = this[old]; this[old] = this[next]; this[next] = value }
    }
    fun homeReset() { val layout = HomeLayout.default(); mutableState.update { it.copy(homeLayout = layout) }; viewModelScope.launch { store.saveHomeLayout(layout) } }
    private fun editHome(shortcut: Boolean, update: (List<HomeEntry>) -> List<HomeEntry>) {
        val old = state.value.homeLayout
        val layout = if (shortcut) old.copy(shortcuts = update(old.shortcuts)) else old.copy(cards = update(old.cards))
        mutableState.update { it.copy(homeLayout = layout) }
        viewModelScope.launch { store.saveHomeLayout(layout) }
    }
    fun openVenue() {
        if (state.value.busy) return
        val school = client ?: return
        if (venueController == null) venueController = VenueController(getApplication(), school, state.value.studentId, viewModelScope)
        else if (venueController?.state?.value?.campuses?.isEmpty() == true) venueController?.loadCampuses()
        mutableState.update { it.copy(venuePage = true, reservationsPage = null, electricityPage = false, cardPage = false, networkPage = false, homeSettingsPage = false, academicPage = null, choosingRoom = false, message = null) }
    }
    fun openReservations(category: ReservationCategory = ReservationCategory.CURRENT) {
        val current = state.value
        if (current.reservationsPage == category || current.busy || venueController?.state?.value?.busy == true ||
            shuttleController?.state?.value?.busy == true) return
        val school = client ?: return
        if (venueController == null) venueController = VenueController(getApplication(), school, current.studentId, viewModelScope,
            loadCampusesInitially = false)
        if (shuttleController == null) shuttleController = ShuttleController(CampusServicesApi(school), viewModelScope)
        val history = category == ReservationCategory.HISTORY
        if (current.reservationsPage == null) {
            venueController?.refreshOrders(history)
            shuttleController?.refreshOrders(history)
        } else {
            venueController?.showOrders(history)
            shuttleController?.showOrders(history)
        }
        mutableState.update { it.copy(tab = MainTab.ACCOUNT, reservationsPage = category, venuePage = false, electricityPage = false, cardPage = false,
            networkPage = false, homeSettingsPage = false, academicPage = null, campusServicePage = null, choosingRoom = false, message = null) }
    }
    fun openElectricity() = mutableState.update { it.copy(electricityPage = true, cardPage = false, networkPage = false, homeSettingsPage = false, academicPage = null, venuePage = false, choosingRoom = false, message = null) }
    fun openCard() {
        if (state.value.busy) return
        mutableState.update { it.copy(cardPage = true, electricityPage = false, networkPage = false, homeSettingsPage = false, academicPage = null, venuePage = false, choosingRoom = false, message = null, cardActionMessage = null) }
        if (!state.value.cardDetailsLoaded) refreshCard()
    }
    fun togglePrivacy() = mutableState.update { it.copy(privateBalance = !it.privateBalance) }
    fun themePalette(value: ThemePalette) {
        mutableState.update { it.copy(themePalette = value) }
        viewModelScope.launch { store.saveThemePalette(value) }
    }
    fun themeMode(value: ThemeMode) {
        mutableState.update { it.copy(themeMode = value) }
        viewModelScope.launch { store.saveThemeMode(value) }
    }
    fun back() {
        if (state.value.busy || venueController?.state?.value?.busy == true || (state.value.networkPage && networkController?.state?.value?.busy == true) ||
            shuttleController?.state?.value?.submitting == true) return
        if (state.value.reservationsPage != null) {
            if (venueController?.state?.value?.detail != null) { venueController?.closeDetail(); return }
            venueController?.closeOrders()
        }
        mutableState.update {
            if (it.choosingRoom) it.copy(choosingRoom = false, message = null)
            else it.copy(electricityPage = false, cardPage = false, venuePage = false, reservationsPage = null, networkPage = false, homeSettingsPage = false,
                academicPage = null, campusServicePage = null, message = null, cardActionMessage = null)
        }
    }

    private fun loadHome(school: SchoolClient, room: RoomSelection?) {
        runRequest({
            val card = runCatching { school.campusCard() }
            val electricity = room?.let { runCatching { school.electricity(it) } }
            card to electricity
        }) { (card, electricity) ->
            mutableState.update { it.copy(
                campusCard = card.getOrNull(),
                cardError = card.exceptionOrNull()?.let(::errorMessage),
                electricity = electricity?.getOrNull(),
                message = electricity?.exceptionOrNull()?.let(::errorMessage),
            ) }
        }
    }

    fun refreshCard() {
        val school = client ?: return
        mutableState.update { it.copy(cardActionMessage = null) }
        runRequest({
            Triple(runCatching { school.campusCard() }, runCatching { school.cardStatistics() },
                runCatching { school.cardTransactions(1) })
        }) { (card, statistics, transactions) ->
            val page = transactions.getOrNull()
            mutableState.update { it.copy(
                campusCard = card.getOrNull(), cardError = card.exceptionOrNull()?.let(::errorMessage),
                cardStatistics = statistics.getOrNull(), cardStatisticsError = statistics.exceptionOrNull()?.let(::errorMessage),
                cardTransactions = page?.records, cardTransactionsError = transactions.exceptionOrNull()?.let(::errorMessage),
                cardPageNumber = if (page == null) 0 else 1, cardHasMore = page?.hasMore == true, cardDetailsLoaded = true,
            ) }
        }
    }

    fun loadMoreCardTransactions() {
        val school = client ?: return
        val current = state.value
        if (!current.cardHasMore) return
        val next = current.cardPageNumber + 1
        runRequest({ school.cardTransactions(next) }) { page ->
            mutableState.update { it.copy(cardTransactions = it.cardTransactions.orEmpty() + page.records,
                cardPageNumber = next, cardHasMore = page.hasMore) }
        }
    }

    fun reportCardLost() {
        val school = client ?: return
        val card = state.value.campusCard ?: return
        if (state.value.busy) return
        mutableState.update { it.copy(busy = true, message = null, cardActionMessage = null) }
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) { school.reportCardLost(card.account) }
                mutableState.update { it.copy(campusCard = it.campusCard?.copy(lost = true),
                    cardActionMessage = getApplication<Application>().getString(R.string.card_loss_success)) }
            } catch (e: SchoolException) {
                mutableState.update { it.copy(cardActionMessage = getApplication<Application>().getString(R.string.card_loss_check, errorMessage(e))) }
            } catch (e: Exception) {
                mutableState.update { it.copy(cardActionMessage = getApplication<Application>().getString(R.string.card_loss_uncertain)) }
            } finally {
                mutableState.update { it.copy(busy = false) }
            }
        }
    }

    fun refresh() {
        val room = state.value.room ?: return
        val school = client ?: return
        runRequest({ school.electricity(room) }) { result ->
            mutableState.update { it.copy(electricity = result) }
        }
    }

    fun chooseRoom() {
        if (state.value.busy) return
        mutableState.update { it.copy(electricityPage = true, choosingRoom = true, message = null) }
        campus(false)
    }

    fun campus(ninghe: Boolean) {
        if (state.value.busy) return
        val school = client ?: return
        val area = if (ninghe) SchoolOption.from(JSONObject().put("area", "1").put("areaname", "宁河校区"), "area", "areaname") else null
        mutableState.update { it.copy(ninghe = ninghe, area = area, building = null, floor = null,
            areas = emptyList(), buildings = emptyList(), floors = emptyList(), rooms = emptyList(), message = null) }
        if (area != null) runRequest({ school.buildings(area) }) { list -> mutableState.update { it.copy(buildings = list) } }
        else runRequest({ school.areas() }) { list -> mutableState.update { it.copy(areas = list) } }
    }

    fun area(area: SchoolOption) {
        val school = client ?: return
        mutableState.update { it.copy(area = area, building = null, floor = null, buildings = emptyList(), floors = emptyList(), rooms = emptyList(), message = null) }
        runRequest({ school.buildings(area) }) { list -> mutableState.update { it.copy(buildings = list) } }
    }

    fun building(building: SchoolOption) {
        val school = client ?: return
        val area = state.value.area ?: return
        mutableState.update { it.copy(building = building, floor = null, floors = emptyList(), rooms = emptyList(), message = null) }
        runRequest({ school.floors(area, building) }) { list -> mutableState.update { it.copy(floors = list) } }
    }

    fun floor(floor: SchoolOption) {
        val school = client ?: return
        val area = state.value.area ?: return
        val building = state.value.building ?: return
        mutableState.update { it.copy(floor = floor, rooms = emptyList(), message = null) }
        runRequest({ school.rooms(area, building, floor) }) { list -> mutableState.update { it.copy(rooms = list) } }
    }

    fun room(room: SchoolOption) {
        val current = state.value
        val selection = RoomSelection(current.area ?: return, current.building ?: return, current.floor ?: return, room)
        mutableState.update { it.copy(room = selection, electricity = null, choosingRoom = false, message = null) }
        viewModelScope.launch {
            if (!current.demo) store.saveRoom(current.studentId, selection)
            refresh()
        }
    }

    fun retryRoom() {
        val current = state.value
        when {
            current.floor != null -> floor(current.floor)
            current.building != null -> building(current.building)
            current.area != null && !current.ninghe -> area(current.area)
            else -> campus(current.ninghe)
        }
    }

    private fun <T> runRequest(request: () -> T, done: (T) -> Unit) {
        if (state.value.busy) return
        mutableState.update { it.copy(busy = true, message = null) }
        viewModelScope.launch {
            try {
                done(withContext(Dispatchers.IO) { request() })
                mutableState.update { it.copy(busy = false) }
            } catch (e: Exception) {
                mutableState.update { it.copy(busy = false, message = errorMessage(e)) }
            }
        }
    }

    private fun errorMessage(error: Throwable): String = when (error) {
        is SchoolException -> error.message ?: getApplication<Application>().getString(R.string.request_failed)
        else -> getApplication<Application>().getString(R.string.network_error)
    }
}
