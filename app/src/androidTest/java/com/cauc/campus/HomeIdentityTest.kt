package com.cauc.campus

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.cauc.campus.data.CampusCard
import com.cauc.campus.data.StudentProfile
import com.cauc.campus.ui.theme.CampusTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class HomeIdentityTest {
    @get:Rule val compose = createComposeRule()

    @Test fun homeShowsAvailableStudentNameAndUpdatesWhenProfileArrives() {
        var campus by mutableStateOf(CampusState(initialized = true, signedIn = true, studentId = "20260001"))
        var academic by mutableStateOf<AcademicState?>(null)
        compose.setContent {
            CampusTheme { HomeScreen(campus, openElectricity = {}, openCard = {}, togglePrivacy = {}, academic = academic) }
        }
        compose.onNodeWithText("同学").assertIsDisplayed()
        compose.onNodeWithText("中国民航大学").assertDoesNotExist()

        compose.runOnUiThread { campus = campus.copy(campusCard = CampusCard("card", "校园卡姓名", "", null, false)) }
        compose.onNodeWithText("校园卡姓名").assertIsDisplayed()
        compose.runOnUiThread {
            academic = AcademicState(profile = StudentProfile("20260001", "教务姓名", "学院", "专业", "班级"))
        }
        compose.onNodeWithText("教务姓名").assertIsDisplayed()
        compose.onNodeWithText("校园卡姓名").assertDoesNotExist()
    }
}
