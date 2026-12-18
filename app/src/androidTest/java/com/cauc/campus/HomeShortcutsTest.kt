package com.cauc.campus

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.cauc.campus.data.HomeEntry
import com.cauc.campus.data.HomeItem
import com.cauc.campus.data.HomeLayout
import com.cauc.campus.data.AcademicCourse
import com.cauc.campus.data.AcademicExam
import com.cauc.campus.data.StudentType
import com.cauc.campus.data.currentDate
import com.cauc.campus.data.weekday
import com.cauc.campus.ui.theme.CampusTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class HomeShortcutsTest {
    @get:Rule val compose = createComposeRule()

    @Test fun shortcutsWrapToAvailableWidthAndOpenTheirService() {
        var width by mutableStateOf(300.dp)
        var opened = false
        val state = CampusState(initialized = true, signedIn = true, homeLayout = HomeLayout(
            cards = listOf(HomeEntry(HomeItem.QUICK)),
            shortcuts = listOf(HomeItem.CARD, HomeItem.ELECTRICITY, HomeItem.NETWORK, HomeItem.VENUE).map(::HomeEntry),
        ))
        compose.setContent {
            CampusTheme {
                Box(Modifier.requiredWidth(width)) {
                    HomeScreen(state, openElectricity = {}, openCard = {}, togglePrivacy = {}, openVenue = { opened = true })
                }
            }
        }
        fun position(item: HomeItem) = compose.onNodeWithTag("shortcut_${item.name}").fetchSemanticsNode().positionInRoot

        assertEquals(position(HomeItem.CARD).y, position(HomeItem.ELECTRICITY).y, 1f)
        assertTrue(position(HomeItem.NETWORK).y > position(HomeItem.CARD).y)
        compose.runOnUiThread { width = 600.dp }
        assertEquals(position(HomeItem.CARD).y, position(HomeItem.VENUE).y, 1f)
        compose.onNodeWithTag("shortcut_VENUE").performScrollTo().performClick()
        compose.runOnIdle { assertTrue(opened) }
    }

    @Test fun graduateHomeShowsTodayAndUpcomingExams() {
        var opened: AcademicPage? = null
        val state = CampusState(initialized = true, signedIn = true, studentType = StudentType.POSTGRADUATE,
            homeLayout = HomeLayout(cards = listOf(HomeEntry(HomeItem.COURSES), HomeEntry(HomeItem.EXAMS), HomeEntry(HomeItem.QUICK)),
                shortcuts = listOf(HomeEntry(HomeItem.COURSES), HomeEntry(HomeItem.EXAMS), HomeEntry(HomeItem.GRADES))))
        val course = AcademicCourse("测试课程", "教师甲", "教室甲", weekday(), 1, 2, listOf(1), "1周")
        val exam = AcademicExam("测试考试", "2099-01-01", "09:00–11:00", "教室甲", "", "")
        val academic = AcademicState(overview = AcademicOverview(start = currentDate(), courses = listOf(course),
            exams = listOf(exam), dates = listOf(listOf(currentDate()))))
        compose.setContent {
            CampusTheme { HomeScreen(state, openElectricity = {}, openCard = {}, togglePrivacy = {},
                academic = academic, openAcademic = { opened = it }) }
        }
        compose.onNodeWithText("测试课程", substring = true).performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("测试考试", substring = true).performScrollTo().assertIsDisplayed()
        compose.onNodeWithTag("shortcut_EXAMS").performScrollTo().performClick()
        compose.runOnIdle { assertEquals(AcademicPage.EXAMS, opened) }
        compose.onNodeWithTag("shortcut_GRADES").performScrollTo().performClick()
        compose.runOnIdle { assertEquals(AcademicPage.GRADES, opened) }
        compose.onNodeWithTag("shortcut_COURSES").performScrollTo().performClick()
        compose.runOnIdle { assertEquals(AcademicPage.COURSES, opened) }
    }
}
