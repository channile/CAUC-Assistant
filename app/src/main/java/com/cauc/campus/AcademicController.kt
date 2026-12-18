package com.cauc.campus

import com.cauc.campus.data.AccountStore
import com.cauc.campus.data.AcademicApi
import com.cauc.campus.data.AcademicCourse
import com.cauc.campus.data.AcademicExam
import com.cauc.campus.data.AcademicGrade
import com.cauc.campus.data.AcademicGradePage
import com.cauc.campus.data.AcademicTerm
import com.cauc.campus.data.Classroom
import com.cauc.campus.data.ClassroomQuery
import com.cauc.campus.data.GraduateApi
import com.cauc.campus.data.GraduateAcademicApi
import com.cauc.campus.data.GraduateTerm
import com.cauc.campus.data.GraduateVerificationRequired
import com.cauc.campus.data.SchoolClient
import com.cauc.campus.data.SchoolException
import com.cauc.campus.data.StudentProfile
import com.cauc.campus.data.StudentType
import com.cauc.campus.data.UndergraduateAcademicApi
import com.cauc.campus.data.currentTerm
import com.cauc.campus.data.currentDate
import com.cauc.campus.data.mondayOf
import com.cauc.campus.data.weekOf
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal data class AcademicOverview(
    val start: String? = null,
    val courses: List<AcademicCourse>? = null,
    val coursesError: String? = null,
    val exams: List<AcademicExam>? = null,
    val examsError: String? = null,
    val dates: List<List<String>>? = null,
)

internal data class AcademicState(
    val term: AcademicTerm = currentTerm(), val start: String? = null, val week: Int = 1,
    val busy: Boolean = false, val profile: StudentProfile? = null, val profileError: String? = null,
    val graduateVerification: String? = null,
    val graduateTerms: List<GraduateTerm> = emptyList(), val graduateTermId: String? = null,
    val graduateCurrentTermId: String? = null, val graduateDates: List<List<String>> = emptyList(),
    val courses: List<AcademicCourse>? = null, val coursesError: String? = null,
    val exams: List<AcademicExam>? = null, val examsError: String? = null,
    val grades: List<AcademicGrade>? = null, val gradesError: String? = null, val gradePage: Int = 0, val gradeMore: Boolean = false,
    val classroomQuery: ClassroomQuery? = null, val classrooms: List<Classroom>? = null, val classroomsError: String? = null,
    val overview: AcademicOverview = AcademicOverview(),
)

internal class AcademicController(private val school: SchoolClient, val type: StudentType, private val sid: String,
    private val store: AccountStore, private val scope: CoroutineScope) {
    private val api: AcademicApi = school.academicApi(type)
    private val undergraduate = api as? UndergraduateAcademicApi
    private val graduate = api as? GraduateAcademicApi
    private val mutable = MutableStateFlow(AcademicState())
    val state = mutable.asStateFlow()
    val isDemo = school.isDemo

    init {
        scope.launch {
            val term = state.value.term
            val start = if (type == StudentType.UNDERGRADUATE) store.academicStart(sid, term) else null
            mutable.update { it.copy(start = start, week = weekOf(start) ?: 1) }
            refresh()
        }
    }

    private fun message(error: Throwable): String = if (error is SchoolException) error.message ?: "教务查询失败" else "无法连接教务系统，请检查网络后重试"

    fun refresh() = load("")

    fun verifyGraduate(code: String) = load(code.trim())

    private fun load(verificationCode: String) {
        if (state.value.busy) return
        val current = state.value
        mutable.update { it.copy(busy = true, profileError = null, graduateVerification = null, coursesError = null, examsError = null) }
        scope.launch {
            try {
                if (graduate != null) {
                    val (profile, schedule, exams) = withContext(Dispatchers.IO) {
                        val result = runCatching { if (api is GraduateApi) api.profile(verificationCode) else api.profile() }
                        val timetable = result.fold(
                            onSuccess = { runCatching { graduate.schedule(current.graduateTermId) } },
                            onFailure = { Result.failure(it) },
                        )
                        val verification = timetable.exceptionOrNull() as? GraduateVerificationRequired
                        val examSchedule = if (verification != null) Result.failure(verification) else result.fold(
                            onSuccess = { runCatching { graduate.exams(current.graduateTermId) } },
                            onFailure = { Result.failure(it) },
                        )
                        Triple(result, timetable, examSchedule)
                    }
                    val verification = listOfNotNull(profile.exceptionOrNull(), schedule.exceptionOrNull(), exams.exceptionOrNull())
                        .filterIsInstance<GraduateVerificationRequired>().firstOrNull()
                    val courseError = schedule.exceptionOrNull()?.let { if (it is GraduateVerificationRequired) "请完成研究生系统验证" else message(it) }
                    val examsError = exams.exceptionOrNull()?.let { if (it is GraduateVerificationRequired) "请完成研究生系统验证" else message(it) }
                    val timetable = schedule.getOrNull()
                    val examSchedule = exams.getOrNull()
                    val selectedTerm = timetable?.term?.id ?: examSchedule?.term?.id
                    val currentTerm = timetable?.currentTermId ?: examSchedule?.currentTermId
                    mutable.update { previous ->
                        val isCurrent = selectedTerm?.let { it == currentTerm }
                            ?: (current.graduateTermId == null || current.graduateTermId == current.graduateCurrentTermId)
                        val start = timetable?.dates?.firstOrNull()?.firstOrNull()
                        val overview = if (isCurrent) AcademicOverview(start, timetable?.courses, courseError,
                            examSchedule?.exams, examsError, timetable?.dates)
                            else previous.overview
                        previous.copy(profile = profile.getOrNull() ?: previous.profile,
                            profileError = profile.exceptionOrNull()?.takeUnless { verification != null }?.let(::message),
                            graduateVerification = verification?.imageBase64,
                            graduateTerms = timetable?.terms ?: examSchedule?.terms ?: previous.graduateTerms,
                            graduateTermId = selectedTerm ?: previous.graduateTermId,
                            graduateCurrentTermId = currentTerm ?: previous.graduateCurrentTermId,
                            graduateDates = timetable?.dates ?: previous.graduateDates,
                            start = start ?: previous.start,
                            week = if (timetable != null && current.courses == null) timetable.weekOn(currentDate()) ?: 1 else previous.week,
                            courses = timetable?.courses, coursesError = courseError,
                            exams = examSchedule?.exams, examsError = examsError, overview = overview,
                            gradesError = if (current.graduateVerification != null && profile.isSuccess) null else previous.gradesError)
                    }
                } else if (undergraduate != null) {
                    val (schedule, exams) = withContext(Dispatchers.IO) {
                        runCatching { undergraduate.schedule(current.term) } to runCatching { undergraduate.exams(current.term) }
                    }
                    val timetable = schedule.getOrNull()
                    val coursesError = schedule.exceptionOrNull()?.let(::message)
                    val examsError = exams.exceptionOrNull()?.let(::message)
                    mutable.update { previous ->
                        val results = AcademicOverview(previous.start, timetable?.courses, coursesError, exams.getOrNull(), examsError)
                        previous.copy(profile = timetable?.profile ?: previous.profile,
                            profileError = if (timetable != null && timetable.profile == null && previous.profile == null) "学校未返回学生资料" else coursesError,
                            courses = results.courses, coursesError = results.coursesError, exams = results.exams, examsError = results.examsError,
                            overview = if (current.term == currentTerm()) results else previous.overview)
                    }
                }
            } finally { mutable.update { it.copy(busy = false) } }
        }
    }

    fun term(value: AcademicTerm) {
        if (state.value.busy || value == state.value.term || undergraduate == null) return
        mutable.update { it.copy(term = value, start = null, week = 1, courses = null, exams = null, grades = null,
            coursesError = null, examsError = null, gradesError = null, gradePage = 0, gradeMore = false,
            classroomQuery = null, classrooms = null, classroomsError = null, busy = true) }
        scope.launch {
            val start = store.academicStart(sid, value)
            mutable.update { it.copy(start = start, week = weekOf(start) ?: 1, busy = false) }
            refresh()
        }
    }

    fun graduateTerm(value: GraduateTerm) {
        if (graduate == null || state.value.busy || value.id == state.value.graduateTermId) return
        mutable.update { it.copy(graduateTermId = value.id, graduateDates = emptyList(), start = null, week = 1,
            courses = null, coursesError = null, exams = null, examsError = null) }
        refresh()
    }

    fun week(value: Int) = mutable.update {
        val max = if (graduate != null) it.graduateDates.size.coerceAtLeast(1) else 30
        it.copy(week = value.coerceIn(1, max))
    }
    fun start(value: String) {
        val monday = mondayOf(value)
        val term = state.value.term
        mutable.update { it.copy(start = monday, week = weekOf(monday) ?: 1,
            overview = if (term == currentTerm()) it.overview.copy(start = monday) else it.overview) }
        scope.launch { store.saveAcademicStart(sid, term, monday) }
    }

    fun grades(more: Boolean = false) {
        val current = state.value
        if (current.busy || more && !current.gradeMore) return
        val page = if (more) current.gradePage + 1 else 1
        mutable.update { it.copy(busy = true, gradesError = null) }
        scope.launch {
            try {
                val result = withContext(Dispatchers.IO) {
                    if (graduate != null) AcademicGradePage(graduate.grades(), false)
                    else requireNotNull(undergraduate).grades(current.term, page)
                }
                mutable.update { it.copy(grades = (if (more) it.grades.orEmpty() else emptyList()) + result.items,
                    gradePage = page, gradeMore = result.hasMore) }
            } catch (verification: GraduateVerificationRequired) {
                mutable.update { it.copy(grades = null, gradesError = "请完成研究生系统验证", graduateVerification = verification.imageBase64) }
            } catch (error: Exception) { mutable.update { it.copy(gradesError = message(error)) } }
            finally { mutable.update { it.copy(busy = false) } }
        }
    }

    fun classrooms(filter: ClassroomQuery) {
        val service = undergraduate ?: return
        val current = state.value
        if (current.busy) return
        mutable.update { it.copy(busy = true, classroomQuery = filter, classrooms = null, classroomsError = null) }
        scope.launch {
            try {
                val rooms = withContext(Dispatchers.IO) { service.classrooms(current.term, filter) }
                mutable.update { it.copy(classrooms = rooms) }
            } catch (error: Exception) {
                mutable.update { it.copy(classroomsError = message(error)) }
            } finally {
                mutable.update { it.copy(busy = false) }
            }
        }
    }
}
