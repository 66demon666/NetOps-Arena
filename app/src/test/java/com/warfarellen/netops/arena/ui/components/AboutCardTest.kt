package com.warfarellen.netops.arena.ui.components

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.warfarellen.netops.arena.ui.theme.NetOpsArenaTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AboutCardTest {
    @get:Rule
    val rule = createComposeRule()

    private fun open(button: String) {
        rule.setContent { NetOpsArenaTheme(darkTheme = true, dynamicColor = false) { AboutCard() } }
        rule.onNodeWithTag("profile_about_app_collapsible").performClick()
        rule.onNodeWithTag(button).performClick()
    }

    @Test
    fun privacyPolicyCanBeReadInTheApp() {
        open("about_privacy")
        rule.onNodeWithText("Что отправляется в сервис ИИ").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun allLicencesAreIncluded() {
        open("about_licenses")
        rule.onNodeWithText("Apache License", substring = true).assertExists()
        rule.onNodeWithText("GNU GENERAL PUBLIC LICENSE", substring = true).assertExists()
        rule.onNodeWithText("Space Grotesk Project Authors", substring = true).assertExists()
    }
}
