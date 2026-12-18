package com.cauc.campus

import android.graphics.Bitmap
import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.util.Base64
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContract
import androidx.core.app.ActivityOptionsCompat
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.cauc.campus.data.AccountStore
import com.cauc.campus.data.SchoolClient
import com.cauc.campus.data.StudentType
import com.cauc.campus.ui.theme.CampusTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipFile

@RunWith(AndroidJUnit4::class)
class AcademicScreenTest {
    @get:Rule val compose = createComposeRule()

    @Test fun undergraduateDemoShowsWeeklyCoursesAndGrades() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val controller = AcademicController(SchoolClient.demo(), StudentType.UNDERGRADUATE, "academic-demo-test", AccountStore(context),
            CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate))
        var page by mutableStateOf(AcademicPage.COURSES)
        compose.setContent { CampusTheme { AcademicScreen(controller, page) } }
        compose.waitUntil(15_000) { !controller.state.value.busy && controller.state.value.courses != null }
        compose.runOnUiThread { controller.week(1) }
        compose.onNodeWithText("高等数学").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("航空概论").performScrollTo().assertIsDisplayed()
        compose.runOnUiThread { controller.week(2) }
        compose.onNodeWithText("航空概论").assertDoesNotExist()
        compose.runOnUiThread { controller.start("2026-09-02"); page = AcademicPage.GRADES }
        assertEquals("2026-08-31", controller.state.value.start)
        compose.waitUntil(15_000) { !controller.state.value.busy && controller.state.value.grades != null }
        compose.onNodeWithText("优秀").performScrollTo().assertIsDisplayed()
    }

    @Test fun graduateDemoShowsProfile() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val controller = AcademicController(SchoolClient.demo(), StudentType.POSTGRADUATE, "graduate-demo-test", AccountStore(context),
            CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate))
        compose.setContent {
            val state by controller.state.collectAsState()
            CampusTheme { AcademicProfileCard(CampusState(studentId = "演示账号", studentType = StudentType.POSTGRADUATE), state) { controller.refresh() } }
        }
        compose.waitUntil(15_000) { !controller.state.value.busy && controller.state.value.profile != null }
        compose.onNodeWithText("演示用户").assertIsDisplayed()
        compose.onNodeWithText("导师：演示导师").assertIsDisplayed()
        compose.onNodeWithTag("student_profile").assert(hasAnyDescendant(hasText("演示用户")))
            .assert(hasAnyDescendant(hasText("演示账号 · 研究生")))
            .assert(hasAnyDescendant(hasText("导师：演示导师")))
    }

    @Test fun graduateDemoShowsWeeksAndKeepsTodayWhenBrowsingPreviousTerm() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val controller = AcademicController(SchoolClient.demo(), StudentType.POSTGRADUATE, "graduate-schedule-test", AccountStore(context),
            CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate))
        compose.setContent { CampusTheme { AcademicScreen(controller, AcademicPage.COURSES) } }
        compose.waitUntil(15_000) { !controller.state.value.busy && controller.state.value.courses != null }
        val overview = controller.state.value.overview
        val terms = controller.state.value.graduateTerms
        compose.runOnUiThread { controller.week(1) }
        compose.onNodeWithText("科研实践").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("下一周").performScrollTo().performClick()
        compose.onNodeWithText("科研实践").assertDoesNotExist()
        compose.onNodeWithText(terms.last().label).performScrollTo().performClick()
        compose.onNodeWithText(terms.first().label).performClick()
        compose.waitUntil(15_000) { !controller.state.value.busy && controller.state.value.graduateTermId == terms.first().id }
        assertEquals(1, controller.state.value.week)
        assertSame(overview, controller.state.value.overview)
        compose.onNodeWithText("科研实践").performScrollTo().assertIsDisplayed()
    }

    @Test fun graduateVerificationRemainsInTheProfileCard() {
        val image = ByteArrayOutputStream().use { stream ->
            Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.PNG, 100, stream)
            Base64.encodeToString(stream.toByteArray(), Base64.NO_WRAP)
        }
        var submitted = ""
        var refreshed = false
        val campus = CampusState(studentId = "20260001", studentType = StudentType.POSTGRADUATE)
        compose.setContent {
            CampusTheme {
                AcademicProfileCard(campus, AcademicState(graduateVerification = image), onVerify = { submitted = it }) { refreshed = true }
            }
        }
        compose.onNodeWithTag("student_profile").assert(hasAnyDescendant(hasText("20260001 · 研究生")))
        compose.onNodeWithContentDescription("研究生系统验证码图片").assertIsDisplayed()
        compose.onNodeWithText("验证码").performTextInput("1234")
        compose.onNodeWithText("验证").performClick()
        compose.runOnIdle { assertEquals("1234", submitted) }
        compose.onNodeWithText("刷新").performClick()
        compose.runOnIdle { assertEquals(true, refreshed) }
    }

    @Test fun graduateExamScreenShowsRoomAndKeepsUpcomingExamsWhenBrowsingOlderTerms() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val controller = AcademicController(SchoolClient.demo(), StudentType.POSTGRADUATE, "graduate-exam-test", AccountStore(context),
            CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate))
        compose.setContent { CampusTheme { AcademicScreen(controller, AcademicPage.EXAMS) } }
        compose.waitUntil(15_000) { !controller.state.value.busy && controller.state.value.exams != null }
        val overview = controller.state.value.overview
        val terms = controller.state.value.graduateTerms
        compose.onNodeWithText("学术英语").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("教学楼 305 · 座区：A区").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText(terms.last().label).performScrollTo().performClick()
        compose.onNodeWithText(terms.first().label).performClick()
        compose.waitUntil(15_000) { !controller.state.value.busy && controller.state.value.exams != null }
        assertEquals(terms.first().id, controller.state.value.graduateTermId)
        assertSame(overview, controller.state.value.overview)
        assertEquals(false, controller.state.value.exams!!.single().isUpcoming())
    }

    @Test fun graduateGradesCanBeFilteredByTheirOwnTerm() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val controller = AcademicController(SchoolClient.demo(), StudentType.POSTGRADUATE, "graduate-grade-test", AccountStore(context),
            CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate))
        compose.setContent { CampusTheme { AcademicScreen(controller, AcademicPage.GRADES) } }
        compose.waitUntil(15_000) { !controller.state.value.busy && controller.state.value.grades != null }
        val grades = controller.state.value.grades!!
        compose.onNodeWithText("航空工程研究方法").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("学术英语").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("全部学期").performScrollTo().performClick()
        compose.onNode(hasText(grades.last().term) and hasClickAction()).performClick()
        compose.onNodeWithText("航空工程研究方法").assertDoesNotExist()
        compose.onNodeWithText("学术英语").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("获取学分：2.0 · 学时：32 · 公共必修课").performScrollTo().assertIsDisplayed()
        assertEquals("current", controller.state.value.graduateTermId)
    }

    @Test fun graduateGradeExportUsesTheSelectedTerm() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val controller = AcademicController(SchoolClient.demo(), StudentType.POSTGRADUATE, "graduate-export-test", AccountStore(context),
            CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate))
        val file = File.createTempFile("grades-", ".xlsx", context.cacheDir)
        var filename = ""
        val owner = object : ActivityResultRegistryOwner {
            override val activityResultRegistry = object : ActivityResultRegistry() {
                override fun <I, O> onLaunch(requestCode: Int, contract: ActivityResultContract<I, O>, input: I, options: ActivityOptionsCompat?) {
                    filename = contract.createIntent(context, input).getStringExtra(Intent.EXTRA_TITLE).orEmpty()
                    dispatchResult(requestCode, Activity.RESULT_OK, Intent().setData(Uri.fromFile(file)))
                }
            }
        }
        try {
            compose.setContent {
                CompositionLocalProvider(LocalActivityResultRegistryOwner provides owner) {
                    CampusTheme { AcademicScreen(controller, AcademicPage.GRADES) }
                }
            }
            compose.waitUntil(15_000) { !controller.state.value.busy && controller.state.value.grades != null }
            val term = controller.state.value.grades!!.last().term
            compose.onNodeWithText("全部学期").performScrollTo().performClick()
            compose.onNode(hasText(term) and hasClickAction()).performClick()
            compose.onNodeWithText("导出成绩信息").performScrollTo().performClick()
            compose.waitUntil(15_000) { runCatching { ZipFile(file).use { it.getEntry("xl/worksheets/sheet1.xml") != null } }.getOrDefault(false) }
            assertEquals("学生成绩信息-$term.xlsx", filename)
            val sheet = ZipFile(file).use { zip -> zip.getInputStream(zip.getEntry("xl/worksheets/sheet1.xml")).bufferedReader().use { it.readText() } }
            assertTrue(sheet.contains("学术英语"))
            assertFalse(sheet.contains("航空工程研究方法"))
        } finally {
            file.delete()
        }
    }

    @Test fun undergraduateClassroomSearchKeepsCurrentTermOverviewWhenBrowsingOlderTerms() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val controller = AcademicController(SchoolClient.demo(), StudentType.UNDERGRADUATE, "classroom-demo-test", AccountStore(context),
            CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate))
        compose.setContent { CampusTheme { AcademicScreen(controller, AcademicPage.CLASSROOMS) } }
        compose.waitUntil(15_000) { !controller.state.value.busy && controller.state.value.overview.exams != null }
        val overview = controller.state.value.overview
        compose.onNodeWithText("上一学期").performClick()
        compose.waitUntil(15_000) { !controller.state.value.busy && controller.state.value.exams != null }
        assertSame(overview, controller.state.value.overview)
        compose.onNodeWithText("查空教室").performScrollTo().performClick()
        compose.waitUntil(15_000) { controller.state.value.classrooms != null }
        compose.onNodeWithText("教室 201").performScrollTo().assertIsDisplayed()
    }
}
