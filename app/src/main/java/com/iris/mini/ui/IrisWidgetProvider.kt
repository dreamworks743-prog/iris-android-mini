package com.iris.mini.ui

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import com.iris.mini.R
import com.iris.mini.voice.SessionBus
import com.iris.mini.voice.VoiceSessionService

/**
 * Home-screen widget: tap the body to start a session, tap "Stop session" to end it.
 *
 * Deliberately a plain AppWidgetProvider + RemoteViews rather than Glance — the widget has
 * two text rows and two intents, and Glance would add a dependency and a second Compose
 * runtime for that.
 */
class IrisWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray,
    ) {
        for (id in appWidgetIds) {
            appWidgetManager.updateAppWidget(id, buildViews(context))
        }
    }

    private fun buildViews(context: Context): RemoteViews {
        val views = RemoteViews(context.packageName, R.layout.widget_iris)

        val start = PendingIntent.getForegroundService(
            context,
            1,
            Intent(context, VoiceSessionService::class.java).setAction(VoiceSessionService.ACTION_START),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val stop = PendingIntent.getService(
            context,
            2,
            Intent(context, VoiceSessionService::class.java).setAction(VoiceSessionService.ACTION_STOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        views.setOnClickPendingIntent(R.id.widget_root, start)
        views.setOnClickPendingIntent(R.id.widget_stop, stop)
        views.setTextViewText(R.id.widget_status, statusLine())
        return views
    }

    private fun statusLine(): String = when (SessionBus.state.value) {
        SessionBus.State.Live -> "Listening — tap to restart"
        SessionBus.State.Connecting -> "Connecting…"
        SessionBus.State.Error -> "Tap to retry"
        SessionBus.State.Idle -> "Tap to talk"
    }
}
