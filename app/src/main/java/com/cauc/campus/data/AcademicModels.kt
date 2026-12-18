package com.cauc.campus.data

import java.util.Calendar

internal data class StudentProfile(val studentId: String, val name: String, val college: String, val major: String, val className: String, val role: String = "", val tutor: String = "")
internal data class AcademicTerm(val year: Int, val code: String) {
    val label: String get() = "${year}–${year + 1} 学年 · ${if (code == "3") "第一学期" else "第二学期"}"
    val key: String get() = "$year-$code"
    fun previous(): AcademicTerm = if (code == "3") AcademicTerm(year - 1, "12") else AcademicTerm(year, "3")
    fun next(): AcademicTerm = if (code == "3") AcademicTerm(year, "12") else AcademicTerm(year + 1, "3")
}
internal fun currentTerm(now: Long = System.currentTimeMillis()): AcademicTerm {
    val date = Calendar.getInstance(BEIJING).apply { timeInMillis = now }
    val year = date.get(Calendar.YEAR)
    val month = date.get(Calendar.MONTH) + 1
    return if (month >= 8) AcademicTerm(year, "3") else if (month == 1) AcademicTerm(year - 1, "3") else AcademicTerm(year - 1, "12")
}
internal fun mondayOf(date: String): String {
    val millis = beijingTime(date, "yyyy-MM-dd")
    require(millis >= 0) { "请选择有效日期" }
    val calendar = Calendar.getInstance(BEIJING).apply { timeInMillis = millis }
    val day = (calendar.get(Calendar.DAY_OF_WEEK) + 5) % 7
    calendar.add(Calendar.DATE, -day)
    return formatBeijing(calendar.timeInMillis, "yyyy-MM-dd")
}
internal fun weekOf(start: String?, now: Long = System.currentTimeMillis()): Int? {
    val first = start?.let { beijingTime(it, "yyyy-MM-dd") } ?: return null
    if (first < 0) return null
    val today = beijingTime(formatBeijing(now, "yyyy-MM-dd"), "yyyy-MM-dd")
    val week = ((today - first) / (7 * 86_400_000L)).toInt() + 1
    return week.takeIf { today >= first && it in 1..30 }
}
internal fun weekday(now: Long = System.currentTimeMillis()): Int =
    (Calendar.getInstance(BEIJING).apply { timeInMillis = now }.get(Calendar.DAY_OF_WEEK) + 5) % 7 + 1

internal fun parseCourseWeeks(value: String): List<Int> {
    val pattern = Regex("(\\d+)\\s*(?:[-–~]\\s*(\\d+))?\\s*周?\\s*(?:[（(]\\s*([单双])\\s*周?\\s*[）)]|([单双])\\s*周?)?")
    return pattern.findAll(value).flatMap { match ->
        val first = match.groupValues[1].toIntOrNull() ?: return@flatMap emptySequence()
        val last = match.groupValues[2].toIntOrNull() ?: first
        val mode = match.groupValues[3].ifBlank { match.groupValues[4] }
        (first..minOf(last, 30)).asSequence().filter { it > 0 && (mode != "单" || it % 2 == 1) && (mode != "双" || it % 2 == 0) }
    }.distinct().sorted().toList()
}

internal data class AcademicCourse(val name: String, val teacher: String, val room: String, val weekday: Int, val firstPeriod: Int,
    val lastPeriod: Int, val weeks: List<Int>, val weekLabel: String)
internal data class AcademicSchedule(val profile: StudentProfile?, val courses: List<AcademicCourse>)
internal data class GraduateTerm(val id: String, val label: String)
internal data class GraduateSchedule(
    val term: GraduateTerm,
    val terms: List<GraduateTerm>,
    val currentTermId: String,
    val dates: List<List<String>>,
    val courses: List<AcademicCourse>,
) {
    fun weekOn(date: String): Int? = dates.indexOfFirst { date in it }.takeIf { it >= 0 }?.plus(1)
}
internal data class GraduateExams(val term: GraduateTerm, val terms: List<GraduateTerm>, val currentTermId: String, val exams: List<AcademicExam>)
internal data class AcademicExam(val name: String, val date: String, val time: String, val room: String, val seat: String, val label: String,
    val courseCode: String = "", val zone: String = "") {
    fun isUpcoming(now: Long = System.currentTimeMillis()): Boolean {
        if (date.isBlank()) return false
        val end = time.substringAfterLast('–', "")
        val deadline = if (end.isBlank()) -1 else beijingTime("$date $end", "yyyy-MM-dd HH:mm")
        return if (deadline >= 0) deadline >= now else date >= currentDate(now)
    }
}
internal data class AcademicGrade(val name: String, val score: String, val credit: String, val gradePoint: String, val courseType: String,
    val courseCode: String = "", val term: String = "", val hours: String = "", val examSource: String = "",
    val examStatus: String = "", val note: String = "")
internal data class AcademicGradePage(val items: List<AcademicGrade>, val hasMore: Boolean)
internal enum class ClassroomCampus { DONGLI, NINGHE }
internal data class ClassroomQuery(val campus: ClassroomCampus, val week: Int, val weekday: Int, val firstPeriod: Int, val lastPeriod: Int)
internal data class Classroom(val name: String, val building: String, val seats: String, val type: String)

internal interface AcademicApi {
    fun profile(): StudentProfile
}
internal interface GraduateAcademicApi : AcademicApi {
    fun schedule(termId: String? = null): GraduateSchedule
    fun exams(termId: String? = null): GraduateExams
    fun grades(): List<AcademicGrade>
}
internal interface UndergraduateAcademicApi : AcademicApi {
    fun schedule(term: AcademicTerm): AcademicSchedule
    fun exams(term: AcademicTerm): List<AcademicExam>
    fun grades(term: AcademicTerm, page: Int): AcademicGradePage
    fun classrooms(term: AcademicTerm, filter: ClassroomQuery): List<Classroom>
}

internal fun periodLabel(start: Int, end: Int): String = if (start == end) "第${start}节" else "第${start}–${end}节"
internal fun currentDate(now: Long = System.currentTimeMillis()): String = formatBeijing(now, "yyyy-MM-dd")
