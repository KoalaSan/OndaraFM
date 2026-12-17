package com.buddyapps.ondarafm

import android.content.Context
import android.widget.RemoteViews
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.glance.*
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionParametersOf
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.*
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.components.FilledButton
import androidx.glance.layout.*
import androidx.glance.semantics.semantics
import androidx.glance.semantics.contentDescription
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import kotlinx.coroutines.flow.first

class OndaraWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val prefs = context.ondaraSettings.data.first()
        val options = Settings.options(prefs)
        val station = prefs[Settings.station].orEmpty()
        val active = (context.applicationContext as OndaraApplication).model.usb.state.value.active
        provideContent { WidgetBody(context, station, options.frequency, active) }
    }

    suspend fun updateAllWidgets(context: Context) { updateAll(context) }
}

class OndaraWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget = OndaraWidget()
}

@Composable
private fun WidgetBody(context: Context, station: String, frequency: Int, active: Boolean) {
    val ink = ColorProvider(Color(0xFFFFF0F6))
    Column(GlanceModifier.fillMaxSize().background(Color(0xFF10090E)).padding(12.dp)
        .clickable(actionStartActivity<MainActivity>())) {
        AndroidRemoteViews(RemoteViews(context.packageName, R.layout.widget_clock))
        Text(station.ifBlank { context.getString(R.string.app_name) }, style = TextStyle(color = ink), maxLines = 1)
        Text(frequencyLabel(frequency), style = TextStyle(color = ink))
        if (active) Row(verticalAlignment = Alignment.Vertical.CenterVertically) {
            for ((label, command) in listOf(R.string.previous to RadioService.PREVIOUS,
                R.string.mute to RadioService.MUTE, R.string.next to RadioService.NEXT)) {
                val glyph = when (command) {
                    RadioService.PREVIOUS -> "⏮"
                    RadioService.NEXT -> "⏭"
                    else -> "♪"
                }
                FilledButton(glyph, actionRunCallback<WidgetControl>(
                    actionParametersOf(widgetCommand to command)),
                    modifier = GlanceModifier.semantics { contentDescription = context.getString(label) })
            }
        }
    }
}

private val widgetCommand = ActionParameters.Key<String>("control")

class WidgetControl : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val model = (context.applicationContext as OndaraApplication).model
        if (!model.usb.state.value.active) return
        when (parameters[widgetCommand]) {
            RadioService.PREVIOUS -> model.seek(-1)
            RadioService.NEXT -> model.seek(1)
            RadioService.MUTE -> model.mute()
        }
    }
}
