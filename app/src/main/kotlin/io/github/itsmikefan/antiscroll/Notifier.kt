package io.github.itsmikefan.antiscroll

import io.github.itsmikefan.antiscroll.ui.SystemSettings
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import java.text.DateFormat
import java.util.Date

/** The ongoing status notification (Pause / Resume) and the "paused itself" alert (Save dump). */
object Notifier {
    private const val STATUS_CHANNEL = "status"
    private const val ALERT_CHANNEL = "alerts"
    private const val STATUS_ID = 1
    private const val TRIP_ID = 2
    private const val SERVICE_OFF_ID = 3
    const val ACTION_PAUSE = "io.github.itsmikefan.antiscroll.PAUSE"
    const val ACTION_RESUME = "io.github.itsmikefan.antiscroll.RESUME"
    const val ACTION_SAVE_DUMP = "io.github.itsmikefan.antiscroll.SAVE_DUMP"
    const val ACTION_DUMP = "io.github.itsmikefan.antiscroll.DUMP"
    const val QUICK_PAUSE_MS = 15 * 60_000L

    private fun manager(context: Context) = context.getSystemService(NotificationManager::class.java).apply {
        createNotificationChannel(NotificationChannel(STATUS_CHANNEL, "Protection status", NotificationManager.IMPORTANCE_LOW))
        createNotificationChannel(NotificationChannel(ALERT_CHANNEL, "Detection problems", NotificationManager.IMPORTANCE_DEFAULT))
    }

    fun showStatus(context: Context, prefs: Prefs) {
        val until = prefs.pausedUntil
        val paused = until > System.currentTimeMillis()
        val text = when {
            !prefs.consented -> return
            prefs.inspector -> "Inspector mode: blocking is off. Open an Instagram or TikTok screen, then tap Dump screen."
            paused -> "Paused until ${DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(until))}"
            else -> "Blocking Reels in Instagram"
        }
        val action = when {
            prefs.inspector -> action(context, ACTION_DUMP, "Dump screen")
            paused -> action(context, ACTION_RESUME, "Resume")
            else -> action(context, ACTION_PAUSE, "Pause 15 min")
        }
        manager(context).notify(
            STATUS_ID,
            builder(context, STATUS_CHANNEL).setContentTitle("AntiScroll").setContentText(text)
                .setStyle(Notification.BigTextStyle().bigText(text))
                .setOngoing(true).setOnlyAlertOnce(true).addAction(action).build(),
        )
    }

    fun showTripped(context: Context, saved: String? = null) {
        val b = builder(context, ALERT_CHANNEL)
            .setContentTitle("AntiScroll paused itself: detection looks wrong")
            .setContentText(saved?.let { "Saved $it in Diagnostics. Share it so the rules can be fixed." }
                ?: "Blocking is off for 10 minutes. Save the screen that caused it?")
            .setAutoCancel(true)
        if (saved == null) b.addAction(action(context, ACTION_SAVE_DUMP, "Save dump"))
        manager(context).notify(TRIP_ID, b.build())
    }

    fun cancelAll(context: Context) = manager(context).cancelAll()

    /** Tapping it opens AntiScroll's switch in Accessibility settings. */
    fun showServiceOff(context: Context) {
        val open = PendingIntent.getActivity(
            context, SERVICE_OFF_ID, SystemSettings.accessibilityIntent(context), PendingIntent.FLAG_IMMUTABLE,
        )
        val b = builder(context, ALERT_CHANNEL)
            .setContentTitle("AntiScroll is off")
            .setContentText("Its service is switched off, so Reels aren't blocked. Tap to turn it back on.")
            .setContentIntent(open)
            .setAutoCancel(true)
        manager(context).notify(SERVICE_OFF_ID, b.build())
    }

    fun cancelServiceOff(context: Context) = manager(context).cancel(SERVICE_OFF_ID)

    private fun builder(context: Context, channel: String) = Notification.Builder(context, channel)
        .setSmallIcon(R.drawable.ic_stat)
        .setContentIntent(
            PendingIntent.getActivity(context, 0, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE),
        )

    private fun action(context: Context, action: String, title: String): Notification.Action {
        val pi = PendingIntent.getBroadcast(
            context, action.hashCode(),
            Intent(context, NotificationReceiver::class.java).setAction(action),
            PendingIntent.FLAG_IMMUTABLE,
        )
        return Notification.Action.Builder(null, title, pi).build()
    }
}

class NotificationReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val prefs = Prefs(context)
        when (intent.action) {
            // The service listens for this preference and refreshes the status notification.
            Notifier.ACTION_PAUSE -> prefs.pausedUntil = System.currentTimeMillis() + Notifier.QUICK_PAUSE_MS
            Notifier.ACTION_RESUME -> prefs.pausedUntil = 0
            // Dumps Instagram's window even with the shade open: the service reads it from the window list.
            Notifier.ACTION_DUMP -> AntiScrollService.instance?.get()?.requestDump(fromNotification = true)
            Notifier.ACTION_SAVE_DUMP -> {
                val dump = Diagnostics.pendingDump ?: return
                Diagnostics.pendingDump = null
                Notifier.showTripped(context, saved = saveDump(context, dump).name)
            }
        }
    }
}
