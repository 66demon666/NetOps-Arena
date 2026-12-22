package com.warfarellen.netops.arena.ui.components

import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import com.warfarellen.netops.arena.model.EngineerLevel
import com.warfarellen.netops.arena.ui.coach.LevelPracticeOffer
import com.warfarellen.netops.arena.ui.theme.NetOpsArenaTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class LevelDialogsTest {
    @get:Rule
    val rule = createComposeRule()

    @Test
    fun taskLevelCanBeChosenOrLeftAutomatic() {
        val picked = mutableListOf<EngineerLevel?>()
        rule.setContent { NetOpsArenaTheme(darkTheme = true, dynamicColor = false) { TaskLevelDialog(EngineerLevel.MIDDLE, { picked += it }, {}) } }
        rule.onNodeWithTag("task_level_SENIOR").performClick()
        rule.onNodeWithTag("task_level_auto").performClick()
        assertEquals(listOf(EngineerLevel.SENIOR, null), picked)
    }

    @Test
    fun creatingTasksIsOfferedOnlyWithAi() {
        rule.setContent {
            NetOpsArenaTheme(darkTheme = true, dynamicColor = false) {
                LevelOfferDialog(LevelPracticeOffer("t", EngineerLevel.SENIOR, 1, canCreate = false), {}, {})
            }
        }
        rule.onAllNodesWithTag("level_offer_create").assertCountEquals(0)
        rule.onNodeWithTag("level_offer_existing").assertExists()
    }
}
