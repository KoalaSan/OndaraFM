package com.buddyapps.ondarafm

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.util.Locale

/** No credentials or local file paths enter the UI model. Each stage has an explicit action. */
internal sealed interface UpdatePanelState {
    data object Idle : UpdatePanelState
    data object Checking : UpdatePanelState
    data object Current : UpdatePanelState
    data object CheckFailed : UpdatePanelState
    data class Available(val update: UpdatePolicy.Update) : UpdatePanelState
    data class Downloading(val update: UpdatePolicy.Update, val received: Long) : UpdatePanelState
    data class Verifying(val update: UpdatePolicy.Update) : UpdatePanelState
    data class Ready(val update: UpdatePolicy.Update) : UpdatePanelState
    data class DownloadFailed(val update: UpdatePolicy.Update) : UpdatePanelState
    data class Cancelled(val update: UpdatePolicy.Update) : UpdatePanelState
}

internal fun UpdatePanelState.release(): UpdatePolicy.Update? = when (this) {
    is UpdatePanelState.Available -> update
    is UpdatePanelState.Downloading -> update
    is UpdatePanelState.Verifying -> update
    is UpdatePanelState.Ready -> update
    is UpdatePanelState.DownloadFailed -> update
    is UpdatePanelState.Cancelled -> update
    else -> null
}

private fun sizeLabel(bytes: Long): String = when {
    bytes < 1024 -> "$bytes B"
    bytes < 1024 * 1024 -> String.format(Locale.getDefault(), "%.1f KiB", bytes / 1024.0)
    else -> String.format(Locale.getDefault(), "%.2f MiB", bytes / (1024.0 * 1024))
}

/** Material 3 card content, deliberately kept independent of transport for real UI regression tests. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun UpdatePanel(
    state: UpdatePanelState, installed: String, allowed: Boolean,
    check: () -> Unit, download: (UpdatePolicy.Update) -> Unit, cancel: () -> Unit,
    install: (UpdatePolicy.Update) -> Unit, notifications: () -> Unit,
) {
    val update = state.release()
    Column(Modifier.fillMaxWidth().testTag("ota-panel"), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Image(painterResource(R.drawable.ondarafm_nocturne_art), null, Modifier.size(52.dp))
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.updates), style = MaterialTheme.typography.titleLarge)
                Text(stringResource(R.string.updates_source, UpdatePolicy.REPOSITORY),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Surface(color = MaterialTheme.colorScheme.secondaryContainer, shape = RoundedCornerShape(20.dp)) {
            Row(Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.ota_installed_label), style = MaterialTheme.typography.labelMedium)
                    Text(installed, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                }
                if (update != null) {
                    Text("→", style = MaterialTheme.typography.titleLarge)
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(R.string.ota_available_label), style = MaterialTheme.typography.labelMedium)
                        Text(update.name, style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold, modifier = Modifier.testTag("ota-next"))
                    }
                }
            }
        }
        if (!allowed) Text(stringResource(R.string.update_guard), color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (update != null) {
            Text(stringResource(R.string.ota_release_notes), style = MaterialTheme.typography.titleMedium)
            Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                Text(update.notes.ifBlank { "" }.takeIf { it.isNotBlank() } ?: stringResource(R.string.ota_no_notes),
                    Modifier.fillMaxWidth().heightIn(max = 180.dp).verticalScroll(rememberScrollState()).padding(12.dp)
                        .testTag("ota-notes"), style = MaterialTheme.typography.bodyMedium)
            }
            Text(stringResource(R.string.ota_asset_size, sizeLabel(update.size)), style = MaterialTheme.typography.labelMedium)
        }
        when (state) {
            UpdatePanelState.Idle -> Text(stringResource(R.string.ota_manual_body))
            UpdatePanelState.Checking -> {
                LinearProgressIndicator(Modifier.fillMaxWidth().testTag("ota-checking"))
                Text(stringResource(R.string.update_wait_title))
            }
            UpdatePanelState.Current -> Text(stringResource(R.string.update_none_body))
            UpdatePanelState.CheckFailed -> {
                Text(stringResource(R.string.update_check_failed_title), color = MaterialTheme.colorScheme.error)
                Text(stringResource(R.string.update_check_failed_body))
                FilledTonalButton(onClick = check, enabled = allowed, modifier = Modifier.testTag("ota-retry")) {
                    Text(stringResource(R.string.ota_retry))
                }
            }
            is UpdatePanelState.Available -> {
                Text(stringResource(R.string.update_download_prompt, state.update.name))
                Button(onClick = { download(state.update) }, enabled = allowed, modifier = Modifier.fillMaxWidth().testTag("ota-download")) {
                    Text(stringResource(R.string.update_download))
                }
            }
            is UpdatePanelState.Downloading -> {
                val percent = UpdatePolicy.percent(state.received, state.update.size)
                val animated by animateFloatAsState(percent / 100f, label = "ota-bytes-progress")
                Text(stringResource(R.string.update_downloading_title), style = MaterialTheme.typography.titleMedium)
                Text(stringResource(R.string.ota_download_bytes, percent, sizeLabel(state.received), sizeLabel(state.update.size)),
                    modifier = Modifier.testTag("ota-progress"))
                LinearProgressIndicator(progress = { animated }, modifier = Modifier.fillMaxWidth())
                TextButton(onClick = cancel, modifier = Modifier.testTag("ota-cancel")) { Text(stringResource(R.string.cancel)) }
            }
            is UpdatePanelState.Verifying -> {
                LinearProgressIndicator(Modifier.fillMaxWidth().testTag("ota-verifying"))
                Text(stringResource(R.string.update_downloading_body))
            }
            is UpdatePanelState.Ready -> {
                Text(stringResource(R.string.update_verified_title), style = MaterialTheme.typography.titleMedium)
                Text(stringResource(R.string.update_verified_body))
                Button(onClick = { install(state.update) }, enabled = allowed, modifier = Modifier.fillMaxWidth().testTag("ota-install")) {
                    Text(stringResource(R.string.update_install))
                }
            }
            is UpdatePanelState.DownloadFailed -> {
                Text(stringResource(R.string.update_rejected_title), color = MaterialTheme.colorScheme.error)
                Text(stringResource(R.string.update_rejected_body))
                Button(onClick = { download(state.update) }, enabled = allowed, modifier = Modifier.testTag("ota-retry")) {
                    Text(stringResource(R.string.ota_retry))
                }
            }
            is UpdatePanelState.Cancelled -> {
                Text(stringResource(R.string.ota_cancelled))
                Button(onClick = { download(state.update) }, enabled = allowed, modifier = Modifier.testTag("ota-retry")) {
                    Text(stringResource(R.string.ota_retry))
                }
            }
        }
        val working = state is UpdatePanelState.Checking || state is UpdatePanelState.Downloading || state is UpdatePanelState.Verifying
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = check, enabled = allowed && !working, modifier = Modifier.testTag("ota-check")) {
                Text(stringResource(R.string.check_updates))
            }
            TextButton(onClick = notifications, enabled = allowed && !working) {
                Text(stringResource(R.string.enable_update_notifications))
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun UpdateAvailableBanner(version: String, open: () -> Unit, later: () -> Unit) {
    Card(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(stringResource(R.string.update_notification_text, version), style = MaterialTheme.typography.titleSmall)
            Text(stringResource(R.string.ota_manual_body), style = MaterialTheme.typography.bodySmall)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                TextButton(onClick = open) { Text(stringResource(R.string.ota_view_update)) }
                TextButton(onClick = later) { Text(stringResource(R.string.crash_later)) }
            }
        }
    }
}
