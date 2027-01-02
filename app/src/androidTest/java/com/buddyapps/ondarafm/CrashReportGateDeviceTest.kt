package com.buddyapps.ondarafm

import androidx.compose.foundation.layout.Box
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertDoesNotExist
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.util.concurrent.atomic.AtomicBoolean
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CrashReportGateDeviceTest {
    @get:Rule val compose = createComposeRule()

    @Test fun carExitAndOperationCompletionRevealReportWithoutIncidentalRecomposition() {
        val car = mutableStateOf(true)
        val radio = mutableStateOf(false)
        val onlineIdle = mutableStateOf(true)
        val ready = mutableStateOf(true)
        val ordinaryOperationSafe = AtomicBoolean(false)
        compose.setContent {
            MaterialTheme {
                val allowed = rememberCrashReportAllowed(
                    monitor = true, ready = ready.value, car = car.value,
                    radioActive = radio.value, scanning = false, recording = false,
                    opening = false, onlineIdle = onlineIdle.value,
                    checkNow = { ordinaryOperationSafe.get() },
                )
                if (allowed) Box(Modifier.testTag("recovery")) {
                    CrashRecoveryBanner(review = {}, later = {}, discard = {})
                }
            }
        }
        fun absent() = compose.onNodeWithTag("recovery").assertDoesNotExist()
        fun present() {
            compose.waitUntil(5_000) { compose.onAllNodesWithTag("recovery").fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithTag("recovery").assertIsDisplayed()
        }
        fun eventuallyAbsent() {
            compose.waitUntil(5_000) { compose.onAllNodesWithTag("recovery").fetchSemanticsNodes().isEmpty() }
            absent()
        }
        absent()
        // Exit car while an ordinary, non-observable Job/atomic interlock remains busy.
        compose.runOnIdle { car.value = false }
        absent()
        // No Compose state change: the report must become visible solely because the guard rechecks.
        ordinaryOperationSafe.set(true)
        present()
        // Non-observable operation start must also close the banner.
        ordinaryOperationSafe.set(false)
        eventuallyAbsent()
        ordinaryOperationSafe.set(true)
        present()
        // Observable radio, online and car states suppress the report immediately.
        compose.runOnIdle { radio.value = true }; absent()
        compose.runOnIdle { radio.value = false }; present()
        compose.runOnIdle { onlineIdle.value = false }; absent()
        compose.runOnIdle { onlineIdle.value = true }; present()
        compose.runOnIdle { car.value = true }; absent()
        compose.runOnIdle { car.value = false }; present()
        compose.runOnIdle { ready.value = false }; absent()
    }
}
