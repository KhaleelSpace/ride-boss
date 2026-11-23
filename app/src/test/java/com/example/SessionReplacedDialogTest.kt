package com.example

import androidx.compose.ui.test.assertExists
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.example.ui.components.SessionReplacedDialog
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class SessionReplacedDialogTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun sessionReplacementDialogDisplaysMessageAndOffersLoginAgain() {
        var continued = false
        val message = "Your Ride Boss account was signed in on another device. Please log in again."
        composeRule.setContent {
            SessionReplacedDialog(message = message, onContinue = { continued = true })
        }
        composeRule.onNodeWithText("Signed in on another device").assertExists()
        composeRule.onNodeWithText(message).assertExists()
        composeRule.onNodeWithText("Log in again").performClick()
        composeRule.runOnIdle { assertTrue(continued) }
    }
}
