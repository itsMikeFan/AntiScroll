package io.github.itsmikefan.antiscroll.ui

import android.Manifest
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import io.github.itsmikefan.antiscroll.BuildConfig
import io.github.itsmikefan.antiscroll.Diagnostics
import io.github.itsmikefan.antiscroll.Prefs
import io.github.itsmikefan.antiscroll.R
import io.github.itsmikefan.antiscroll.update.UpdateSettingsSection
import io.github.itsmikefan.antiscroll.update.UpdateStatus
import io.github.itsmikefan.antiscroll.update.UpdateViewModel
import java.io.File

@Composable
fun SettingsScreen(prefs: Prefs, updates: UpdateViewModel, onSetup: () -> Unit) {
    SectionCard(stringResource(R.string.appearance)) { AppearanceSection() }
    SectionCard(stringResource(R.string.updates)) { UpdateSettingsSection(updates) }
    PermissionsCard(onSetup)
    DiagnosticsCard(prefs)
    AboutCard(updates)
}

@Composable
private fun PermissionsCard(onSetup: () -> Unit) {
    val context = LocalContext.current
    val tick = rememberResumeTick()
    val serviceOn = remember(tick) { SystemSettings.serviceEnabled(context) }
    var notifications by remember(tick) { mutableStateOf(SystemSettings.notificationsAllowed(context)) }
    val battery = remember(tick) { SystemSettings.batteryUnrestricted(context) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { notifications = it }

    SectionCard(stringResource(R.string.permissions)) {
        Check(serviceOn, R.string.perm_accessibility)
        if (!serviceOn) WideButton(stringResource(R.string.open_accessibility), primary = false) { SystemSettings.openAccessibility(context) }
        Check(notifications, R.string.perm_notifications)
        if (!notifications) WideButton(stringResource(R.string.allow_notifications), primary = false) { ask.launch(Manifest.permission.POST_NOTIFICATIONS) }
        Check(battery, R.string.perm_battery)
        if (!battery) WideButton(stringResource(R.string.allow_background), primary = false) { SystemSettings.requestBattery(context) }
        WideButton(stringResource(R.string.run_setup_again), primary = false, onClick = onSetup)
    }
}

@Composable
private fun Check(ok: Boolean, label: Int) {
    Text(stringResource(if (ok) R.string.check_ok else R.string.check_missing, stringResource(label)))
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DiagnosticsCard(prefs: Prefs) {
    val context = LocalContext.current
    val d by Diagnostics.state.collectAsState()
    val inspector by prefs.observe { inspector }
    val dumpsDir = File(context.filesDir, "dumps")
    val dumps = remember(d.lastDump) { dumpsDir.listFiles()?.sortedBy { it.name } ?: emptyList() }

    SectionCard(stringResource(R.string.diagnostics), padded = false) {
        Column16 {
            Text(
                stringResource(
                    R.string.diag_state,
                    stringResource(if (d.running) R.string.diag_running else R.string.diag_not_running),
                    if (d.instagramVersion > 0) d.instagramVersion.toString() else "—",
                    d.rulesVersion,
                    d.screen,
                    d.recent.takeLast(6).joinToString(" → "),
                ),
                style = MaterialTheme.typography.bodySmall,
            )
        }
        SwitchRow(stringResource(R.string.inspector), stringResource(R.string.inspector_body), inspector) { prefs.inspector = it }
        Column16 {
            Hint(stringResource(R.string.dumps_privacy))
            Text(stringResource(R.string.dumps_count, dumps.size), style = MaterialTheme.typography.bodyMedium)
            if (dumps.isNotEmpty()) {
                // FlowRow: the buttons move to a new line instead of squeezing their text.
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = {
                        val uris = ArrayList(dumps.map { FileProvider.getUriForFile(context, "${context.packageName}.files", it) })
                        context.startActivity(
                            Intent.createChooser(
                                Intent(Intent.ACTION_SEND_MULTIPLE).setType("application/json")
                                    .putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
                                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION),
                                null,
                            ),
                        )
                    }) { Text(stringResource(R.string.share_dumps)) }
                    OutlinedButton(onClick = {
                        dumps.forEach { it.delete() }
                        Diagnostics.state.value = d.copy(lastDump = "deleted-${System.currentTimeMillis()}")
                    }) { Text(stringResource(R.string.delete_dumps)) }
                }
            }
        }
    }
}

@Composable
private fun Column16(content: @Composable () -> Unit) {
    androidx.compose.foundation.layout.Column(
        Modifier.padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) { content() }
}

@Composable
private fun AboutCard(updates: UpdateViewModel) {
    val context = LocalContext.current
    SectionCard(stringResource(R.string.about)) {
        Text(stringResource(R.string.about_version, BuildConfig.VERSION_NAME))
        Hint(stringResource(R.string.not_affiliated))
        WideButton(stringResource(R.string.source_code), primary = false) {
            SystemSettings.openUrl(context, "https://github.com/${BuildConfig.UPDATE_REPO}")
        }
        if (updates.enabled) {
            // prompt = true: a found update opens the update dialog right here.
            WideButton(stringResource(R.string.update_check), primary = false, enabled = updates.status != UpdateStatus.Checking) {
                updates.check(prompt = true)
            }
            when (val s = updates.status) {
                UpdateStatus.Checking -> Hint(stringResource(R.string.update_checking))
                UpdateStatus.UpToDate -> Hint(stringResource(R.string.update_up_to_date))
                is UpdateStatus.Failed -> Hint(stringResource(R.string.update_failed, s.message))
                else -> Unit
            }
        }
    }
}
