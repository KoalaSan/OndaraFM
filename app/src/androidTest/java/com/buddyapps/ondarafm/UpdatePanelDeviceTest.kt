package com.buddyapps.ondarafm

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.atomic.AtomicInteger

@RunWith(AndroidJUnit4::class)
class UpdatePanelDeviceTest {
    @get:Rule val compose = createComposeRule()

    @Test fun visibleNotesProgressExplicitActionsAndUnsafeInterlock() {
        val release = UpdatePolicy.Update(32, "0.4.23", "https://github.com/KoalaSan/OndaraFM/releases/download/v0.4.23/test.apk",
            4000, "a".repeat(64), "Notas verificadas de prueba")
        val state = mutableStateOf<UpdatePanelState>(UpdatePanelState.Available(release))
        val allowed = mutableStateOf(true)
        val downloads = AtomicInteger()
        val installs = AtomicInteger()
        val cancels = AtomicInteger()
        compose.setContent {
            MaterialTheme {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    UpdatePanel(state.value, "0.4.22", allowed.value, check = {},
                        download = { downloads.incrementAndGet() }, cancel = { cancels.incrementAndGet() },
                        install = { installs.incrementAndGet() }, notifications = {})
                }
            }
        }
        compose.onNodeWithTag("ota-next").assertTextContains("0.4.23")
        compose.onNodeWithTag("ota-notes").assertTextContains("Notas verificadas de prueba")
        assertEquals(0, downloads.get())
        compose.onNodeWithTag("ota-download").performScrollTo().performClick()
        assertEquals(1, downloads.get())
        compose.runOnIdle { state.value = UpdatePanelState.Downloading(release, 1000) }
        compose.onNodeWithTag("ota-progress").performScrollTo().assertTextContains("25%", substring = true)
        compose.onNodeWithTag("ota-cancel").performScrollTo().performClick()
        assertEquals(1, cancels.get())
        compose.runOnIdle { state.value = UpdatePanelState.DownloadFailed(release); allowed.value = false }
        compose.onNodeWithTag("ota-retry").assertIsNotEnabled()
        compose.runOnIdle { allowed.value = true }
        compose.onNodeWithTag("ota-retry").performScrollTo().performClick()
        assertEquals(2, downloads.get())
        compose.runOnIdle { state.value = UpdatePanelState.Ready(release); allowed.value = false }
        compose.onNodeWithTag("ota-install").assertIsNotEnabled()
        assertEquals(0, installs.get())
        compose.runOnIdle { allowed.value = true }
        compose.onNodeWithTag("ota-install").performScrollTo().performClick()
        assertEquals(1, installs.get())
    }
}

/** Real entry point: a fresh app may boot in car mode; leave it deliberately before opening Settings. */
@RunWith(AndroidJUnit4::class)
class UpdateSettingsEntryDeviceTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    @Test fun normalSettingsShowsNewPanelAfterLeavingCar() {
        val exit = compose.activity.getString(R.string.exit_car)
        val settings = compose.activity.getString(R.string.settings)
        compose.waitUntil(10_000) {
            compose.onAllNodesWithText(exit).fetchSemanticsNodes().isNotEmpty() ||
                compose.onAllNodesWithText(settings).fetchSemanticsNodes().isNotEmpty()
        }
        if (compose.onAllNodesWithText(exit).fetchSemanticsNodes().isNotEmpty()) {
            compose.onAllNodesWithText(exit).onFirst().performClick()
        }
        compose.waitUntil(10_000) { compose.onAllNodesWithText(settings).fetchSemanticsNodes().isNotEmpty() }
        compose.onAllNodesWithText(settings).onFirst().performClick()
        compose.waitUntil(10_000) { compose.onAllNodesWithTag("ota-panel").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("ota-panel").assertExists()
        compose.onNodeWithTag("ota-check").assertExists()
        compose.onNodeWithTag("ota-install").assertDoesNotExist()
    }
}
