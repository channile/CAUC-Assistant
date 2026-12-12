package com.cauc.campus

import android.graphics.Bitmap
import android.util.Base64
import androidx.compose.runtime.getValue
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.hasAnyDescendant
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
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayOutputStream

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
