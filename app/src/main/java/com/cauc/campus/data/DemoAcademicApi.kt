package com.cauc.campus.data

internal class DemoGraduateApi : AcademicApi {
    override fun profile() = StudentProfile("演示账号", "演示用户", "航空学院", "", "", "学生-在校", "演示导师")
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
