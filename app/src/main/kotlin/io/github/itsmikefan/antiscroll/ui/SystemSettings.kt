package io.github.itsmikefan.antiscroll.ui

import android.Manifest
import android.annotation.SuppressLint
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import io.github.itsmikefan.antiscroll.AntiScrollService
import io.github.itsmikefan.antiscroll.INSTAGRAM

/** System settings the app depends on, and the screens that change them. */
object SystemSettings {
    fun serviceEnabled(context: Context): Boolean {
        val enabled = Settings.Secure.getString(context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES) ?: return false
        val me = ComponentName(context, AntiScrollService::class.java)
        return enabled.split(':').any { ComponentName.unflattenFromString(it) == me }
    }

    fun notificationsAllowed(context: Context) = Build.VERSION.SDK_INT < 33 ||
        context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    fun batteryUnrestricted(context: Context) =
        context.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(context.packageName)

    /** Android 13+ greys out Accessibility for sideloaded apps until "Allow restricted settings". */
    val needsRestrictedSettings get() = Build.VERSION.SDK_INT >= 33

    /** AntiScroll's own switch in Accessibility settings where the phone supports it, else the Accessibility list. */
    fun accessibilityIntent(context: Context): Intent {
        val details = Intent("android.settings.ACCESSIBILITY_DETAILS_SETTINGS")
            .putExtra(Intent.EXTRA_COMPONENT_NAME, ComponentName(context, AntiScrollService::class.java).flattenToString())
        val resolves = context.packageManager.resolveActivity(details, 0) != null
        return (if (resolves) details else Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    fun openAccessibility(context: Context) = context.startActivity(accessibilityIntent(context))

    fun openAppInfo(context: Context) = context.startActivity(
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}")),
    )

    @SuppressLint("BatteryLife")
    fun requestBattery(context: Context) = context.startActivity(
        Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${context.packageName}")),
    )

    fun openInstagram(context: Context) {
        context.packageManager.getLaunchIntentForPackage(INSTAGRAM)?.let { context.startActivity(it) }
    }

    fun openUrl(context: Context, url: String) = context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
}
