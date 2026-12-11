package io.github.itsmikefan.antiscroll.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.itsmikefan.antiscroll.Diagnostics
import io.github.itsmikefan.antiscroll.Prefs
import io.github.itsmikefan.antiscroll.R
import io.github.itsmikefan.antiscroll.ui.theme.LocalPalette
import kotlinx.coroutines.delay
import java.text.DateFormat
import java.util.Date

private val PAUSE_MINUTES = listOf(5, 15, 60)
private const val PAUSE_DELAY_S = 10

@Composable
fun StatusScreen(prefs: Prefs, onSetup: () -> Unit) {
    val context = LocalContext.current
    val tick = rememberResumeTick()
    val serviceOn = remember(tick) { SystemSettings.serviceEnabled(context) }
    val pausedUntil by prefs.observe { pausedUntil }
    val inspector by prefs.observe { inspector }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(pausedUntil) {
        // Tick only while a pause runs, so the card flips back to "on" when it ends.
        now = System.currentTimeMillis()
        while (now < pausedUntil) { delay(1000); now = System.currentTimeMillis() }
    }
    val paused = pausedUntil > now
    val palette = LocalPalette.current
    val time = { t: Long -> DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(t)) }

    val (color, title, body) = when {
        !serviceOn -> Triple(palette.danger, stringResource(R.string.status_off), stringResource(R.string.status_off_body))
        inspector -> Triple(palette.caution, stringResource(R.string.status_inspector), stringResource(R.string.status_inspector_body))
        paused -> Triple(palette.caution, stringResource(R.string.status_paused, time(pausedUntil)), stringResource(R.string.status_paused_body))
        else -> Triple(palette.confirmed, stringResource(R.string.status_on), stringResource(R.string.status_on_body))
    }
    SectionCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(14.dp).background(color, CircleShape))
            Text(title, style = MaterialTheme.typography.headlineSmall, modifier = Modifier.padding(start = 12.dp))
        }
        Text(body, style = MaterialTheme.typography.bodyMedium)
        // Set up before: straight to the switch. Never set up: the guided setup.
        if (!serviceOn) {
            if (prefs.onboarded) WideButton(stringResource(R.string.turn_back_on)) { SystemSettings.openAccessibility(context) }
            else WideButton(stringResource(R.string.finish_setup), onClick = onSetup)
        }
    }

    if (serviceOn && !inspector) PauseCard(prefs, paused, time(pausedUntil))
    TodayCard(prefs)
    DetectionCard()
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PauseCard(prefs: Prefs, paused: Boolean, until: String) {
    var countdown by remember { mutableStateOf<Pair<Int, Int>?>(null) } // minutes, seconds left
    SectionCard(stringResource(R.string.pause_title)) {
        val c = countdown
        when {
            paused -> {
                Text(stringResource(R.string.pause_until, until))
                WideButton(stringResource(R.string.resume_now), primary = false) { prefs.pausedUntil = 0 }
            }
            c != null -> {
                // Friction: a short wait before a pause starts.
                LaunchedEffect(c) {
                    delay(1000)
                    if (c.second <= 1) {
                        prefs.pausedUntil = System.currentTimeMillis() + c.first * 60_000L
                        countdown = null
                    } else {
                        countdown = c.first to c.second - 1
                    }
                }
                Text(stringResource(R.string.pause_countdown, c.first, c.second))
                WideButton(stringResource(R.string.cancel), primary = false) { countdown = null }
            }
            else -> {
                Hint(stringResource(R.string.pause_hint, PAUSE_DELAY_S))
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    PAUSE_MINUTES.forEachIndexed { i, m ->
                        SegmentedButton(
                            selected = false,
                            onClick = { countdown = m to PAUSE_DELAY_S },
                            shape = SegmentedButtonDefaults.itemShape(i, PAUSE_MINUTES.size),
                            icon = {},
                        ) { Text(stringResource(R.string.minutes_short, m)) }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TodayCard(prefs: Prefs) {
    val today by prefs.observe { bouncesToday }
    val total by prefs.observe { bounces }
    SectionCard(stringResource(R.string.today_title)) {
        // FlowRow: at large font sizes the second figure moves under the first instead of squeezing.
        FlowRow(horizontalArrangement = Arrangement.spacedBy(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Stat(today.toString(), stringResource(R.string.stat_blocked_today))
            Stat(total.toString(), stringResource(R.string.stat_blocked_total))
        }
    }
}

@Composable
private fun Stat(value: String, label: String) {
    Column(Modifier.widthIn(min = 120.dp)) {
        Text(value, style = MaterialTheme.typography.displaySmall, color = MaterialTheme.colorScheme.primary)
        Text(label, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun DetectionCard() {
    val d by Diagnostics.state.collectAsState()
    SectionCard(stringResource(R.string.detection_title)) {
        Text(stringResource(R.string.detection_unverified, d.rulesVersion))
        if (d.instagramVersion > 0) Hint(stringResource(R.string.detection_instagram_version, d.instagramVersion))
        Hint(stringResource(R.string.detection_hint))
    }
}
