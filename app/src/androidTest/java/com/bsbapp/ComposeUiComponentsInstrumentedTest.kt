package com.bsbapp

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.bsbapp.data.prefs.FontChoice
import com.bsbapp.data.prefs.ReaderBounds
import com.bsbapp.data.prefs.ReaderSettings
import com.bsbapp.ui.reader.PinchFontSizeHud
import com.bsbapp.ui.theme.BsbAppTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ComposeUiComponentsInstrumentedTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun pinchFontSizeHudDisplaysSizeLargePrintAndMinMaxTags() {
        var visible by mutableStateOf(true)
        var sizeSp by mutableFloatStateOf(17.5f)
        var effectiveSp by mutableFloatStateOf(17.5f)

        composeRule.setContent {
            BsbAppTheme(settings = ReaderSettings(eInkMode = true)) {
                PinchFontSizeHud(
                    visible = visible,
                    fontSizeSp = sizeSp,
                    effectiveSp = effectiveSp,
                    fontChoice = FontChoice.LITERATA,
                )
            }
        }

        composeRule.onNodeWithText("Aa").assertIsDisplayed()
        composeRule.onNodeWithText("17.5 sp").assertIsDisplayed()
        composeRule.onNodeWithText("· Large-Print").assertDoesNotExist()
        composeRule.onNodeWithText("· Min").assertDoesNotExist()
        composeRule.onNodeWithText("· Max").assertDoesNotExist()

        // Crossing 24sp activates Large-Print indicator
        composeRule.runOnIdle {
            sizeSp = 24f
            effectiveSp = 24f
        }
        composeRule.onNodeWithText("24 sp").assertIsDisplayed()
        composeRule.onNodeWithText("· Large-Print").assertIsDisplayed()

        // Max bound shows Max tag
        composeRule.runOnIdle {
            sizeSp = ReaderBounds.MAX_FONT_SIZE_SP
            effectiveSp = ReaderBounds.MAX_FONT_SIZE_SP
        }
        composeRule.onNodeWithText("38 sp").assertIsDisplayed()
        composeRule.onNodeWithText("· Max").assertIsDisplayed()

        // Min bound shows Min tag and hides Large-Print
        composeRule.runOnIdle {
            sizeSp = ReaderBounds.MIN_FONT_SIZE_SP
            effectiveSp = ReaderBounds.MIN_FONT_SIZE_SP
        }
        composeRule.onNodeWithText("11 sp").assertIsDisplayed()
        composeRule.onNodeWithText("· Min").assertIsDisplayed()
        composeRule.onNodeWithText("· Large-Print").assertDoesNotExist()

        // Hidden state removes HUD from composition
        composeRule.runOnIdle { visible = false }
        composeRule.onNodeWithText("Aa").assertDoesNotExist()
    }
}
