package com.cauc.campus

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.cauc.campus.data.CampusCard
import com.cauc.campus.data.CardStatistics
import com.cauc.campus.ui.theme.CampusTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CampusCardScreenTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun lossRequiresConfirmation() {
        var submitted = 0
        val state = CampusState(initialized = true, signedIn = true, cardPage = true,
            campusCard = CampusCard("account", "", "学生卡", 1250, false),
            cardStatistics = CardStatistics(1000, 500), cardTransactions = emptyList())
        compose.setContent {
            CampusTheme { CampusCardScreen(state, refresh = {}, loadMore = {}, reportLost = { submitted++ }) }
        }
        compose.onNodeWithText("挂失校园卡").performScrollTo().performClick()
        compose.onNodeWithText("确认挂失？").assertIsDisplayed()
        compose.onNodeWithText("取消").performClick()
        assertEquals(0, submitted)
        compose.onNodeWithText("挂失校园卡").performScrollTo().performClick()
        compose.onNodeWithText("确认挂失").performClick()
        assertEquals(1, submitted)
    }
}
