package io.github.itsmikefan.antiscroll.ui

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.itsmikefan.antiscroll.Prefs
import io.github.itsmikefan.antiscroll.R

private enum class Step { Intro, Consent, Restricted, Accessibility, KeepRunning, Test }

/** One step per screen with a progress bar, like ProFit's onboarding. */
@Composable
fun OnboardingScreen(prefs: Prefs, onDone: () -> Unit) {
    val steps = remember { Step.entries.filter { it != Step.Restricted || SystemSettings.needsRestrictedSettings } }
    var index by rememberSaveable { mutableStateOf(if (prefs.consented) 2.coerceAtMost(steps.size - 1) else 0) }
    val step = steps[index]
    val next: () -> Unit = { if (index < steps.size - 1) index++ else onDone() }

    Column(
        Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        LinearProgressIndicator(progress = { (index + 1f) / steps.size }, modifier = Modifier.fillMaxWidth())
        Text(stringResource(R.string.step_of, index + 1, steps.size), style = MaterialTheme.typography.labelLarge)
        when (step) {
            Step.Intro -> Intro(next)
            Step.Consent -> Consent(onAgree = { prefs.consented = true; next() })
            Step.Restricted -> Restricted(next)
            Step.Accessibility -> Accessibility(next)
            Step.KeepRunning -> KeepRunning(next)
            Step.Test -> Test(onDone)
        }
    }
}

@Composable
private fun Title(text: String) {
    Spacer(Modifier.height(8.dp))
    Text(text, style = MaterialTheme.typography.headlineSmall)
}

@Composable
private fun Intro(next: () -> Unit) {
    Title(stringResource(R.string.app_name))
    Text(stringResource(R.string.intro_body))
    SectionCard { Text(stringResource(R.string.intro_point_reels)) }
    SectionCard { Text(stringResource(R.string.intro_point_dms)) }
    SectionCard { Text(stringResource(R.string.intro_point_pause)) }
    WideButton(stringResource(R.string.next), onClick = next)
}

@Composable
private fun Consent(onAgree: () -> Unit) {
    var declined by remember { mutableStateOf(false) }
    Title(stringResource(R.string.consent_title))
    Text(stringResource(R.string.consent_body))
    Hint(stringResource(R.string.not_affiliated))
    if (declined) Text(stringResource(R.string.consent_declined))
    WideButton(stringResource(R.string.agree), onClick = onAgree)
    WideButton(stringResource(R.string.no_thanks), primary = false) { declined = true }
}

@Composable
private fun Restricted(next: () -> Unit) {
    val context = LocalContext.current
    Title(stringResource(R.string.restricted_title))
    Text(stringResource(R.string.restricted_body))
    WideButton(stringResource(R.string.open_app_info)) { SystemSettings.openAppInfo(context) }
    WideButton(stringResource(R.string.next), primary = false, onClick = next)
}

@Composable
private fun Accessibility(next: () -> Unit) {
    val context = LocalContext.current
    val tick = rememberResumeTick()
    val on = remember(tick) { SystemSettings.serviceEnabled(context) }
    Title(stringResource(R.string.accessibility_title))
    Text(stringResource(R.string.accessibility_body))
    Text(stringResource(if (on) R.string.check_ok else R.string.check_missing, stringResource(R.string.perm_accessibility)))
    if (!on) WideButton(stringResource(R.string.open_accessibility)) { SystemSettings.openAccessibility(context) }
    WideButton(stringResource(if (on) R.string.next else R.string.skip_for_now), primary = on, onClick = next)
}

@Composable
private fun KeepRunning(next: () -> Unit) {
    val context = LocalContext.current
    val tick = rememberResumeTick()
    val battery = remember(tick) { SystemSettings.batteryUnrestricted(context) }
    var notifications by remember(tick) { mutableStateOf(SystemSettings.notificationsAllowed(context)) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { notifications = it }
    Title(stringResource(R.string.keep_running_title))
    Text(stringResource(R.string.keep_running_body))
    Text(stringResource(if (battery) R.string.check_ok else R.string.check_missing, stringResource(R.string.perm_battery)))
    if (!battery) WideButton(stringResource(R.string.allow_background), primary = false) { SystemSettings.requestBattery(context) }
    Text(stringResource(if (notifications) R.string.check_ok else R.string.check_missing, stringResource(R.string.perm_notifications)))
    if (!notifications) WideButton(stringResource(R.string.allow_notifications), primary = false) { ask.launch(Manifest.permission.POST_NOTIFICATIONS) }
    WideButton(stringResource(R.string.next), onClick = next)
}

@Composable
private fun Test(done: () -> Unit) {
    val context = LocalContext.current
    Title(stringResource(R.string.test_title))
    Text(stringResource(R.string.test_body))
    WideButton(stringResource(R.string.open_instagram), primary = false) { SystemSettings.openInstagram(context) }
    WideButton(stringResource(R.string.finish), onClick = done)
}
