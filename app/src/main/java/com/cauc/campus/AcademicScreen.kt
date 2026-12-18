package com.cauc.campus

import android.graphics.BitmapFactory
import android.util.Base64
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.cauc.campus.data.AcademicCourse
import com.cauc.campus.data.AcademicExam
import com.cauc.campus.data.AcademicGrade
import com.cauc.campus.data.ClassroomCampus
import com.cauc.campus.data.ClassroomQuery
import com.cauc.campus.data.GRADE_WORKBOOK_MIME
import com.cauc.campus.data.StudentType
import com.cauc.campus.data.beijingTime
import com.cauc.campus.data.currentDate
import com.cauc.campus.data.periodLabel
import com.cauc.campus.data.weekOf
import com.cauc.campus.data.weekday
import com.cauc.campus.data.writeGraduateGradeWorkbook
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

internal fun academicTitle(page: AcademicPage): Int = when (page) {
    AcademicPage.COURSES -> R.string.academic_courses
    AcademicPage.EXAMS -> R.string.academic_exams
    AcademicPage.GRADES -> R.string.academic_grades
    AcademicPage.CLASSROOMS -> R.string.academic_classrooms
}

private fun dayTitle(day: Int): Int = when (day) {
    1 -> R.string.academic_day_1; 2 -> R.string.academic_day_2; 3 -> R.string.academic_day_3
    4 -> R.string.academic_day_4; 5 -> R.string.academic_day_5; 6 -> R.string.academic_day_6; else -> R.string.academic_day_7
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AcademicScreen(controller: AcademicController, page: AcademicPage) {
    val state by controller.state.collectAsState()
    var dateDialog by remember { mutableStateOf(false) }
    LaunchedEffect(page, state.busy, state.grades, state.gradesError, state.term, state.graduateVerification) {
        if (page == AcademicPage.GRADES && !state.busy && state.grades == null && state.gradesError == null &&
            state.graduateVerification == null) controller.grades()
    }
    if (dateDialog) {
        val initial = state.start ?: currentDate()
        val picker = rememberDatePickerState(initialSelectedDateMillis = beijingTime(initial, "yyyy-MM-dd") + 28_800_000L)
        DatePickerDialog(onDismissRequest = { dateDialog = false }, confirmButton = {
            TextButton(onClick = {
                picker.selectedDateMillis?.let { millis ->
                    val date = SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).apply { timeZone = TimeZone.getTimeZone("UTC") }.format(Date(millis))
                    controller.start(date)
                }
                dateDialog = false
            }) { Text(stringResource(R.string.confirm)) }
        }, dismissButton = { TextButton(onClick = { dateDialog = false }) { Text(stringResource(R.string.cancel)) } }) {
            Column { Text(stringResource(R.string.academic_date_help), modifier = Modifier.padding(horizontal = 24.dp)); DatePicker(picker) }
        }
    }
    Column(Modifier.widthIn(max = 720.dp).fillMaxWidth().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)) {
        if (controller.type == StudentType.POSTGRADUATE) {
            if (page != AcademicPage.GRADES) {
                OptionField(stringResource(R.string.academic_term), state.graduateTerms.firstOrNull { it.id == state.graduateTermId },
                    state.graduateTerms, !state.busy, { it.label }, controller::graduateTerm)
            }
            state.graduateVerification?.let { GraduateVerification(it, controller::verifyGraduate, !state.busy) }
        } else {
            Text(state.term.label, style = MaterialTheme.typography.titleMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { controller.term(state.term.previous()) }, enabled = !state.busy) { Text(stringResource(R.string.academic_previous_term)) }
                OutlinedButton(onClick = { controller.term(state.term.next()) }, enabled = !state.busy) { Text(stringResource(R.string.academic_next_term)) }
            }
        }
        when (page) {
            AcademicPage.COURSES -> {
                if (controller.type == StudentType.UNDERGRADUATE) {
                    OutlinedButton(onClick = { dateDialog = true }, enabled = !state.busy) { Text(stringResource(R.string.academic_set_start)) }
                    Text(if (state.start == null) stringResource(R.string.academic_start_hint) else stringResource(R.string.academic_start_label, state.start!!),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = { controller.week(state.week - 1) }, enabled = state.week > 1) { Text(stringResource(R.string.academic_previous_week)) }
                    Text(stringResource(R.string.academic_week, state.week), modifier = Modifier.padding(top = 12.dp), fontWeight = FontWeight.Medium)
                    val maxWeek = if (controller.type == StudentType.POSTGRADUATE) state.graduateDates.size else 30
                    TextButton(onClick = { controller.week(state.week + 1) }, enabled = state.week < maxWeek) { Text(stringResource(R.string.academic_next_week)) }
                }
                state.graduateDates.getOrNull(state.week - 1)?.let { dates ->
                    Text(stringResource(R.string.academic_week_dates, dates.first(), dates.last()),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                val courses = state.courses?.filter { it.weeks.isEmpty() || state.week in it.weeks }.orEmpty()
                if (state.courses != null && courses.isEmpty()) Text(stringResource(R.string.academic_no_courses))
                courses.sortedWith(compareBy({ it.weekday }, { it.firstPeriod })).forEach { CourseCard(it, showDay = true) }
                state.coursesError?.let { AcademicError(it) }
                TextButton(onClick = controller::refresh, enabled = !state.busy) { Text(stringResource(R.string.refresh)) }
            }
            AcademicPage.EXAMS -> {
                if (state.exams?.isEmpty() == true) Text(stringResource(R.string.academic_no_exams))
                val now = System.currentTimeMillis()
                val (upcoming, past) = state.exams.orEmpty().partition { it.isUpcoming(now) }
                (upcoming + past.sortedWith(compareByDescending<AcademicExam> { it.date }.thenByDescending { it.time }))
                    .forEach { ExamCard(it) }
                state.examsError?.let { AcademicError(it) }
                TextButton(onClick = controller::refresh, enabled = !state.busy) { Text(stringResource(R.string.refresh)) }
            }
            AcademicPage.GRADES -> {
                if (controller.type == StudentType.POSTGRADUATE) {
                    GraduateGrades(state)
                } else {
                    if (state.grades?.isEmpty() == true) Text(stringResource(R.string.academic_no_grades))
                    state.grades?.forEach { GradeCard(it, graduate = false) }
                }
                state.gradesError?.let { AcademicError(it) }
                if (state.gradeMore) OutlinedButton(onClick = { controller.grades(true) }, enabled = !state.busy) { Text(stringResource(R.string.venue_more)) }
                TextButton(onClick = { controller.grades() }, enabled = !state.busy && state.graduateVerification == null) { Text(stringResource(R.string.refresh)) }
            }
            AcademicPage.CLASSROOMS -> ClassroomSection(state, controller::classrooms)
        }
        if (state.busy) Text(stringResource(R.string.loading), color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun GraduateGrades(state: AcademicState) {
    val grades = state.grades ?: return
    var selectedTerm by rememberSaveable { mutableStateOf("") }
    val terms = grades.map { it.term }.filter { it.isNotBlank() }.distinct()
    val term = selectedTerm.takeIf { it in terms }.orEmpty()
    val allTerms = stringResource(R.string.academic_all_terms)
    if (terms.isNotEmpty()) {
        OptionField(stringResource(R.string.academic_term), term, listOf("") + terms, !state.busy,
            { it.ifBlank { allTerms } }) { selectedTerm = it }
    }
    val visibleGrades = grades.filter { term.isBlank() || it.term == term }
    GradeExportButton(visibleGrades, term.ifBlank { allTerms }, !state.busy)
    if (grades.isEmpty()) Text(stringResource(R.string.academic_no_personal_grades))
    visibleGrades.groupBy { it.term }.forEach { (label, items) ->
        if (term.isBlank() && label.isNotBlank()) Text(label, style = MaterialTheme.typography.titleMedium)
        items.forEach { GradeCard(it, graduate = true) }
    }
}

@Composable
private fun GradeExportButton(grades: List<AcademicGrade>, term: String, enabled: Boolean) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var exporting by remember { mutableStateOf(false) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(GRADE_WORKBOOK_MIME)) { uri ->
        if (uri != null) {
            exporting = true
            scope.launch {
                val result = withContext(Dispatchers.IO) {
                    runCatching {
                        val output = context.contentResolver.openOutputStream(uri) ?: throw IOException("无法打开导出文件")
                        output.use { writeGraduateGradeWorkbook(grades, it) }
                    }
                }
                exporting = false
                Toast.makeText(context, if (result.isSuccess) R.string.academic_export_success else R.string.academic_export_failed,
                    Toast.LENGTH_SHORT).show()
            }
        }
    }
    val filename = stringResource(R.string.academic_export_filename, term)
    OutlinedButton(onClick = { launcher.launch(filename) }, enabled = enabled && !exporting && grades.isNotEmpty()) {
        Text(stringResource(R.string.academic_export_grades))
    }
}

@Composable
private fun GradeCard(grade: AcademicGrade, graduate: Boolean) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(grade.name, style = MaterialTheme.typography.titleMedium)
            if (grade.courseCode.isNotBlank()) Text(grade.courseCode, style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(grade.score.ifBlank { "—" }, style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.primary)
            val details = listOf(
                grade.credit.takeIf { it.isNotBlank() }?.let {
                    stringResource(if (graduate) R.string.academic_earned_credit else R.string.academic_credit, it)
                },
                grade.gradePoint.takeIf { it.isNotBlank() }?.let { stringResource(R.string.academic_point, it) },
                grade.hours.takeIf { it.isNotBlank() }?.let { stringResource(R.string.academic_hours, it) },
                grade.courseType.takeIf { it.isNotBlank() },
            ).filterNotNull().joinToString(" · ")
            if (details.isNotEmpty()) Text(details, style = MaterialTheme.typography.bodySmall)
            val examDetails = listOf(
                grade.examSource.takeIf { it.isNotBlank() }?.let { stringResource(R.string.academic_exam_source, it) },
                grade.examStatus.takeIf { it.isNotBlank() }?.let { stringResource(R.string.academic_exam_status, it) },
            ).filterNotNull().joinToString(" · ")
            if (examDetails.isNotEmpty()) Text(examDetails, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (grade.note.isNotBlank()) Text(stringResource(R.string.academic_grade_note, grade.note), style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun ClassroomSection(state: AcademicState, search: (ClassroomQuery) -> Unit) {
    val termKey = state.term.key
    val previous = state.classroomQuery
    var campus by rememberSaveable(termKey) { mutableStateOf(previous?.campus ?: ClassroomCampus.DONGLI) }
    var week by rememberSaveable(termKey) { mutableStateOf(previous?.week ?: state.week) }
    var day by rememberSaveable(termKey) { mutableStateOf(previous?.weekday ?: weekday()) }
    var first by rememberSaveable(termKey) { mutableStateOf(previous?.firstPeriod ?: 1) }
    var last by rememberSaveable(termKey) { mutableStateOf(previous?.lastPeriod ?: 2) }
    val labels = (1..7).map { stringResource(dayTitle(it)) }
    val east = stringResource(R.string.dongli)
    val ninghe = stringResource(R.string.ninghe)
    val weekLabels = (1..30).map { stringResource(R.string.academic_week, it) }
    val select = ClassroomQuery(campus, week, day, first, last)
    OptionField(stringResource(R.string.academic_classroom_campus), campus, ClassroomCampus.entries, !state.busy,
        { if (it == ClassroomCampus.DONGLI) east else ninghe }) { campus = it }
    OptionField(stringResource(R.string.academic_classroom_week), week, (1..30).toList(), !state.busy, { weekLabels[it - 1] }) { week = it }
    OptionField(stringResource(R.string.academic_classroom_day), day, (1..7).toList(), !state.busy, { labels[it - 1] }) { day = it }
    OptionField(stringResource(R.string.academic_classroom_first), first, (1..12).toList(), !state.busy, { periodLabel(it, it) }) {
        first = it
        last = maxOf(first, last)
    }
    OptionField(stringResource(R.string.academic_classroom_last), last, (first..12).toList(), !state.busy, { periodLabel(it, it) }) { last = it }
    OutlinedButton(onClick = { search(select) }, enabled = !state.busy) { Text(stringResource(R.string.academic_classroom_search)) }
    if (state.classroomQuery == select) {
        if (state.classrooms?.isEmpty() == true) Text(stringResource(R.string.academic_no_classrooms))
        state.classrooms?.forEach { room ->
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(room.name, style = MaterialTheme.typography.titleMedium)
                    val seats = room.seats.takeIf { it.isNotBlank() }?.let { stringResource(R.string.academic_classroom_seats, it) }.orEmpty()
                    val details = listOf(room.building, room.type, seats).filter { it.isNotBlank() }.joinToString(" · ")
                    if (details.isNotBlank()) Text(details, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        state.classroomsError?.let { AcademicError(it) }
    }
}

@Composable
private fun CourseCard(course: AcademicCourse, showDay: Boolean) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(course.name, style = MaterialTheme.typography.titleMedium)
            val day = if (showDay) stringResource(dayTitle(course.weekday)) + " · " else ""
            Text(day + periodLabel(course.firstPeriod, course.lastPeriod))
            val details = listOf(course.room, course.teacher, course.weekLabel).filter { it.isNotBlank() }.joinToString(" · ")
            if (details.isNotEmpty()) Text(details, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun ExamCard(exam: AcademicExam) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(exam.name, style = MaterialTheme.typography.titleMedium)
            if (exam.courseCode.isNotBlank()) Text(exam.courseCode, style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            val dateTime = listOf(exam.date, exam.time).filter { it.isNotBlank() }.joinToString("  ")
            if (dateTime.isNotBlank()) Text(dateTime)
            val seat = exam.seat.takeIf { it.isNotBlank() }?.let { stringResource(R.string.academic_seat, it) }.orEmpty()
            val zone = exam.zone.takeIf { it.isNotBlank() }?.let { stringResource(R.string.academic_zone, it) }.orEmpty()
            val details = listOf(exam.room, seat, zone, exam.label).filter { it.isNotBlank() }.joinToString(" · ")
            if (details.isNotEmpty()) Text(details, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun AcademicError(error: String) { Text(error, color = MaterialTheme.colorScheme.error) }

@Composable
internal fun AcademicProfileCard(campus: CampusState, state: AcademicState?, onVerify: (String) -> Unit = {}, onRefresh: () -> Unit) {
    Card(Modifier.fillMaxWidth().testTag("student_profile")) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(studentDisplayName(campus, state) ?: stringResource(R.string.academic_profile), style = MaterialTheme.typography.titleLarge)
                    val type = stringResource(if (campus.studentType == StudentType.UNDERGRADUATE) R.string.undergraduate else R.string.postgraduate)
                    Text(listOf(campus.studentId, type).filter { it.isNotBlank() }.joinToString(" · "),
                        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                TextButton(onClick = onRefresh, enabled = state?.busy != true) { Text(stringResource(R.string.refresh)) }
            }
            state?.profile?.let { profile ->
                if (profile.college.isNotBlank()) Text(stringResource(R.string.academic_college, profile.college))
                if (profile.major.isNotBlank()) Text(stringResource(R.string.academic_major, profile.major))
                if (profile.className.isNotBlank()) Text(stringResource(R.string.academic_class, profile.className))
                if (profile.tutor.isNotBlank()) Text(stringResource(R.string.academic_tutor, profile.tutor))
                if (profile.role.isNotBlank()) Text(stringResource(R.string.academic_role, profile.role))
            }
            state?.graduateVerification?.let { GraduateVerification(it, onVerify, state.busy.not()) }
            state?.profileError?.let { AcademicError(it) }
            if (state?.busy == true) Text(stringResource(R.string.loading), color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun GraduateVerification(image: String, onVerify: (String) -> Unit, enabled: Boolean) {
    var code by remember(image) { mutableStateOf("") }
    val bitmap = remember(image) {
        runCatching {
            val bytes = Base64.decode(image, Base64.DEFAULT)
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
        }.getOrNull()
    }
    if (bitmap != null) {
        Image(bitmap, stringResource(R.string.academic_verification_image), Modifier.height(48.dp))
        OutlinedTextField(code, { code = it }, modifier = Modifier.fillMaxWidth(), singleLine = true,
            label = { Text(stringResource(R.string.academic_verification_code)) })
        OutlinedButton(onClick = { onVerify(code) }, enabled = enabled && code.isNotBlank()) {
            Text(stringResource(R.string.academic_verify))
        }
    }
}

@Composable
internal fun HomeTodayCourses(state: AcademicState?, onOpen: () -> Unit) {
    val overview = state?.overview
    Card(onClick = onOpen, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.academic_today), style = MaterialTheme.typography.titleMedium)
            when {
                overview == null -> Text(stringResource(R.string.loading))
                overview.coursesError != null -> AcademicError(overview.coursesError)
                overview.courses == null -> Text(stringResource(R.string.loading))
                overview.start == null && overview.dates == null -> Text(stringResource(R.string.academic_start_hint))
                else -> {
                    val week = if (overview.dates != null) overview.dates.indexOfFirst { currentDate() in it }.takeIf { it >= 0 }?.plus(1)
                        else weekOf(overview.start)
                    val courses = overview.courses.filter { week != null && it.weekday == weekday() && (it.weeks.isEmpty() || week in it.weeks) }
                        .sortedBy { it.firstPeriod }
                    if (courses.isEmpty()) Text(stringResource(R.string.academic_no_today))
                    courses.forEach { Text("${periodLabel(it.firstPeriod, it.lastPeriod)}  ${it.name}  ${it.room}") }
                }
            }
        }
    }
}

@Composable
internal fun HomeUpcomingExams(state: AcademicState?, onOpen: () -> Unit) {
    val overview = state?.overview
    Card(onClick = onOpen, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.academic_upcoming), style = MaterialTheme.typography.titleMedium)
            when {
                overview == null -> Text(stringResource(R.string.loading))
                overview.examsError != null -> AcademicError(overview.examsError)
                overview.exams == null -> Text(stringResource(R.string.loading))
                else -> {
                    val now = System.currentTimeMillis()
                    val upcoming = overview.exams.filter { it.isUpcoming(now) }.take(3)
                    if (upcoming.isEmpty()) Text(stringResource(R.string.academic_no_upcoming))
                    upcoming.forEach { Text(listOf(it.date, it.time, it.name, it.room).filter { value -> value.isNotBlank() }.joinToString("  ")) }
                }
            }
        }
    }
}
