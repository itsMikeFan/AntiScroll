package io.github.itsmikefan.antiscroll

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import io.github.itsmikefan.antiscroll.ui.SystemSettings

/**
 * Notices when Android has switched the accessibility service off (after a crash, an update or a
 * battery saver) and posts a notification that opens AntiScroll's Accessibility page in one tap.
 * The service can't report its own absence, so a 15-minute alarm, boot and app updates check for it.
 */
object ServiceWatch {
    fun schedule(context: Context) {
        val pi = PendingIntent.getBroadcast(
            context, 0, Intent(context, ServiceWatchReceiver::class.java), PendingIntent.FLAG_IMMUTABLE,
        )
        context.getSystemService(AlarmManager::class.java).setInexactRepeating(
            AlarmManager.ELAPSED_REALTIME, SystemClock.elapsedRealtime() + AlarmManager.INTERVAL_FIFTEEN_MINUTES,
            AlarmManager.INTERVAL_FIFTEEN_MINUTES, pi,
        )
    }

    fun check(context: Context) {
        if (Prefs(context).consented && !SystemSettings.serviceEnabled(context)) Notifier.showServiceOff(context)
        else Notifier.cancelServiceOff(context)
    }
}

/** The watch alarm, boot and our own update all land here. */
class ServiceWatchReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != null) ServiceWatch.schedule(context) // boot or update: alarms were cleared
        ServiceWatch.check(context)
    }
}
