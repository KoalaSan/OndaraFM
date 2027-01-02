/* SPDX-License-Identifier: Apache-2.0 — KoalaSan Android suite diagnostic reports. */
package com.buddyapps.ondarafm

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp

/** Non-modal recovery notice. The parent only renders this when not listening or driving. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun CrashRecoveryBanner(review: () -> Unit, later: () -> Unit, discard: () -> Unit) {
    Card(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh)) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(stringResource(R.string.crash_recovery_title), style = MaterialTheme.typography.titleSmall)
            Text(stringResource(R.string.crash_recovery_body), style = MaterialTheme.typography.bodySmall)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                TextButton(onClick = review) { Text(stringResource(R.string.crash_review)) }
                TextButton(onClick = later) { Text(stringResource(R.string.crash_later)) }
                TextButton(onClick = discard) { Text(stringResource(R.string.crash_discard)) }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun CrashReviewDialog(body: String, hasCrash: Boolean, close: () -> Unit,
                               github: () -> Unit, share: () -> Unit, discard: () -> Unit) {
    AlertDialog(
        onDismissRequest = close,
        title = { Text(stringResource(R.string.crash_report_title)) },
        text = {
            Column(Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stringResource(R.string.crash_report_privacy))
                SelectionContainer { Text(body, style = MaterialTheme.typography.bodySmall) }
                if (hasCrash) TextButton(onClick = discard) { Text(stringResource(R.string.crash_discard)) }
            }
        },
        confirmButton = {
            FlowRow {
                TextButton(onClick = share) { Text(stringResource(R.string.crash_share)) }
                TextButton(onClick = github) { Text(stringResource(R.string.crash_github)) }
            }
        },
        dismissButton = { TextButton(onClick = close) { Text(stringResource(R.string.cancel)) } },
    )
}
