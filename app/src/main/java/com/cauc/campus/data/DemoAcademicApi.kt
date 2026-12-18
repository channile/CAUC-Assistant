package com.cauc.campus.data

import java.util.Calendar

internal class DemoGraduateApi : GraduateAcademicApi {
    override fun profile() = StudentProfile("演示账号", "演示用户", "航空学院", "", "", "学生-在校", "演示导师")
    override fun grades(): List<AcademicGrade> {
        val current = currentTerm()
        return listOf(
            AcademicGrade("航空工程研究方法", "92", "2.0", "", "学科基础课", "S001", current.label, "32", "普通", "正常"),
            AcademicGrade("学术英语", "优秀", "2.0", "", "公共必修课", "S002", current.previous().label, "32", "普通", "正常"),
        )
    }
    override fun exams(termId: String?): GraduateExams {
        val current = currentTerm()
        val terms = listOf(GraduateTerm("previous", current.previous().label), GraduateTerm("current", current.label))
        val term = terms.firstOrNull { it.id == (termId ?: "current") } ?: throw SchoolException("考试学期不可用，请重新选择")
        val days = if (term.id == "current") 7 else -180
        val date = formatBeijing(System.currentTimeMillis() + days * 86_400_000L, "yyyy-MM-dd")
        return GraduateExams(term, terms, "current", listOf(AcademicExam("学术英语", date, "09:00–11:00",
            "教学楼 305", "", "", courseCode = "S995100502", zone = "A区")))
    }
    override fun schedule(termId: String?): GraduateSchedule {
        val current = currentTerm()
        val terms = listOf(GraduateTerm("previous", current.previous().label), GraduateTerm("current", current.label))
        val term = terms.firstOrNull { it.id == (termId ?: "current") } ?: throw SchoolException("课表学期不可用，请重新选择")
        val calendar = Calendar.getInstance(BEIJING).apply {
            timeInMillis = beijingTime(mondayOf(currentDate()), "yyyy-MM-dd")
            if (term.id == "previous") add(Calendar.DATE, -18 * 7)
        }
        val dates = (1..18).map {
            (1..7).map { formatBeijing(calendar.timeInMillis, "yyyy-MM-dd").also { calendar.add(Calendar.DATE, 1) } }
        }
        return GraduateSchedule(term, terms, "current", dates, listOf(
            AcademicCourse("航空工程研究方法", "李老师", "教学楼 201", 1, 1, 2, (1..18).toList(), "1–18周"),
            AcademicCourse("学术英语", "王老师", "教学楼 305", 3, 3, 4, (1..16).toList(), "1–16周"),
            AcademicCourse("科研实践", "张老师", "实验楼 102", 5, 5, 6, (1..17 step 2).toList(), "1–17周（单）")))
    }
}

internal class DemoUndergraduateApi : UndergraduateAcademicApi {
    override fun profile() = StudentProfile("演示账号", "演示用户", "航空学院", "飞行器设计与工程", "示例班级")
    override fun schedule(term: AcademicTerm) = AcademicSchedule(profile(), listOf(
        AcademicCourse("高等数学", "李老师", "教学楼 201", 1, 1, 2, (1..18).toList(), "1–18周"),
        AcademicCourse("大学英语", "王老师", "教学楼 305", 3, 3, 4, (1..16).toList(), "1–16周"),
        AcademicCourse("航空概论", "张老师", "教学楼 102", 5, 5, 6, (1..16 step 2).toList(), "1–16周（单）")))
    override fun exams(term: AcademicTerm): List<AcademicExam> {
        val date = formatBeijing(System.currentTimeMillis() + 7 * 86_400_000L, "yyyy-MM-dd")
        return listOf(AcademicExam("高等数学", date, "09:00–11:00", "教学楼 201", "12", "期末考试"))
    }
    override fun grades(term: AcademicTerm, page: Int): AcademicGradePage = AcademicGradePage(if (page == 1) listOf(
        AcademicGrade("高等数学", "92", "4", "4.0", "必修"), AcademicGrade("大学英语", "优秀", "3", "3.8", "必修")) else emptyList(), false)

    override fun classrooms(term: AcademicTerm, filter: ClassroomQuery): List<Classroom> = when (filter.campus) {
        ClassroomCampus.DONGLI -> listOf(Classroom("教室 201", "第一教学楼", "80", "普通教室"))
        ClassroomCampus.NINGHE -> listOf(Classroom("教室 305", "教学楼", "120", "多媒体教室"))
    }
}
