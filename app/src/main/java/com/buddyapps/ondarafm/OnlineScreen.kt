package com.buddyapps.ondarafm

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SourcePicker(online: Boolean, change: (Boolean) -> Unit, modifier: Modifier = Modifier, car: Boolean = false) {
    val landscape = car && LocalConfiguration.current.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE
    FlowRow(modifier.fillMaxWidth(), horizontalArrangement = if (car) Arrangement.Center else Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(false to R.string.source_antenna, true to R.string.source_online).forEach { (isOnline, label) ->
            val current = online == isOnline
            val button = Modifier.heightIn(min = if (car) if (landscape) 56.dp else 64.dp else 48.dp)
                .semantics { selected = current }
            if (current) FilledTonalButton(onClick = { change(isOnline) }, modifier = button) { Text(stringResource(label)) }
            else OutlinedButton(onClick = { change(isOnline) }, modifier = button) { Text(stringResource(label)) }
        }
    }
}

@Composable
internal fun OnlineScreen(station: OnlineStation, state: OnlinePlayback, options: Options, model: RadioModel) {
    val context = LocalContext.current
    var query by rememberSaveable { mutableStateOf("") }
    val visibleStations = OnlineCatalog.search(query)
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            OnlinePanel(station, state, options, car = false)
        }
        item {
            OnlineControls(station, state, model, car = false)
        }
        item {
            OutlinedTextField(value = query, onValueChange = { query = it }, singleLine = true,
                modifier = Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.online_search)) })
        }
        if (visibleStations.isEmpty()) item {
            Text(stringResource(R.string.online_no_results), color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        items(visibleStations, key = OnlineStation::id) { entry ->
            val current = station == entry
            val label = if (current && state.active) R.string.online_pause else R.string.online_play
            Card(onClick = { if (current) model.toggleOnline(context, entry) else model.playOnline(context, entry) },
                colors = CardDefaults.cardColors(containerColor = if (current) MaterialTheme.colorScheme.primaryContainer
                else MaterialTheme.colorScheme.surfaceContainer),
                modifier = Modifier.fillMaxWidth().semantics { selected = current }) {
                Row(Modifier.fillMaxWidth().heightIn(min = 60.dp).padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(entry.name, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                    Icon(painterResource(if (label == R.string.online_pause) R.drawable.ic_pause else R.drawable.ic_play),
                        contentDescription = stringResource(label), modifier = Modifier.size(24.dp))
                }
            }
        }
    }
}

@Composable
internal fun OnlinePanel(station: OnlineStation, state: OnlinePlayback, options: Options, car: Boolean,
    modifier: Modifier = Modifier) {
    val compact = car && LocalConfiguration.current.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE
    val status = when (state.phase) {
        OnlinePhase.Idle -> R.string.online_idle
        OnlinePhase.Connecting -> R.string.online_connecting
        OnlinePhase.Playing -> R.string.online_live
        OnlinePhase.Paused -> R.string.online_paused
        OnlinePhase.Failed -> R.string.online_failed
    }
    Card(modifier.fillMaxWidth(), shape = RoundedCornerShape(28.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
        Column(Modifier.fillMaxWidth().padding(if (compact) 14.dp else 20.dp),
            verticalArrangement = Arrangement.spacedBy(if (compact) 4.dp else 8.dp)) {
            Text(localClock(options), Modifier.align(if (car) Alignment.CenterHorizontally else Alignment.End), fontWeight = FontWeight.Bold,
                fontSize = if (compact) 44.sp else if (car) 56.sp else 44.sp,
                lineHeight = if (compact) 49.sp else if (car) 62.sp else 49.sp, maxLines = 2)
            Text(localDate(), Modifier.align(if (car) Alignment.CenterHorizontally else Alignment.End),
                fontSize = if (compact) 16.sp else if (car) 20.sp else 16.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = if (car) TextAlign.Center else TextAlign.End)
            Text(station.name, Modifier.fillMaxWidth(), fontSize = if (compact) 32.sp else if (car) 43.sp else 36.sp,
                lineHeight = if (compact) 36.sp else if (car) 48.sp else 42.sp,
                fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis,
                textAlign = if (car) TextAlign.Center else TextAlign.Start)
            Text(stringResource(status), color = if (state.phase == OnlinePhase.Failed) MaterialTheme.colorScheme.error
                else MaterialTheme.colorScheme.onSurfaceVariant)
            if (!car && state.phase == OnlinePhase.Connecting) LinearProgressIndicator(Modifier.fillMaxWidth())
        }
    }
}

@Composable
internal fun OnlineControls(station: OnlineStation, state: OnlinePlayback, model: RadioModel, car: Boolean) {
    val context = LocalContext.current
    val compact = car && androidx.compose.ui.platform.LocalConfiguration.current.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE
    val height = if (car) if (compact) 56.dp else 64.dp else 52.dp
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        val previous = stringResource(R.string.previous)
        FilledTonalButton(onClick = { model.stepOnline(context, station, -1) }, Modifier.weight(1f).heightIn(min = height)) {
            Text("⏮", Modifier.semantics { contentDescription = previous }, fontSize = 22.sp)
        }
        Button(onClick = { model.toggleOnline(context, station) }, Modifier.weight(1.35f).heightIn(min = height)) {
            Icon(painterResource(if (state.active) R.drawable.ic_pause else R.drawable.ic_play),
                contentDescription = stringResource(if (state.active) R.string.online_pause else R.string.online_play),
                modifier = Modifier.size(27.dp))
        }
        val next = stringResource(R.string.next)
        FilledTonalButton(onClick = { model.stepOnline(context, station, 1) }, Modifier.weight(1f).heightIn(min = height)) {
            Text("⏭", Modifier.semantics { contentDescription = next }, fontSize = 22.sp)
        }
    }
    VolumeControl(car, compact)
}
