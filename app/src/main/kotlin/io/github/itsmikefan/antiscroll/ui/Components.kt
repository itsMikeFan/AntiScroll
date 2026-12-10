package io.github.itsmikefan.antiscroll.ui

import android.content.SharedPreferences
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Button
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import io.github.itsmikefan.antiscroll.Prefs
import io.github.itsmikefan.antiscroll.ui.theme.AppCard

/** A titled flat card. List rows bring their own padding, so [padded] = false for them. */
@Composable
fun SectionCard(title: String? = null, padded: Boolean = true, content: @Composable ColumnScope.() -> Unit) {
    AppCard(Modifier.fillMaxWidth()) {
        Column(
            Modifier.padding(vertical = 16.dp, horizontal = if (padded) 16.dp else 0.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (title != null) {
                Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(horizontal = if (padded) 0.dp else 16.dp))
            }
            content()
        }
    }
}

/** A setting: the label wraps freely, the switch stays at the end, the whole row toggles. */
@Composable
fun SwitchRow(title: String, supporting: String?, checked: Boolean, onChange: (Boolean) -> Unit) {
    ListItem(
        headlineContent = { Text(title) },
        supportingContent = supporting?.let { { Text(it) } },
        trailingContent = { Switch(checked = checked, onCheckedChange = null) },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        modifier = Modifier.toggleable(value = checked, role = Role.Switch, onValueChange = onChange),
    )
}

/** Primary actions: full width, one per line, so their text never squeezes. */
@Composable
fun WideButton(text: String, primary: Boolean = true, enabled: Boolean = true, onClick: () -> Unit) {
    val m = Modifier.fillMaxWidth().heightIn(min = 48.dp)
    if (primary) Button(onClick = onClick, enabled = enabled, modifier = m) { Text(text, textAlign = TextAlign.Center) }
    else OutlinedButton(onClick = onClick, enabled = enabled, modifier = m) { Text(text, textAlign = TextAlign.Center) }
}

@Composable
fun Hint(text: String, modifier: Modifier = Modifier) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = modifier)
}

/** A value from [Prefs] that updates when anything (the service, a notification action) changes it. */
@Composable
fun <T> Prefs.observe(read: Prefs.() -> T): State<T> {
    val state = remember(this) { mutableStateOf(read()) }
    DisposableEffect(this) {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> state.value = read() }
        sp.registerOnSharedPreferenceChangeListener(listener)
        onDispose { sp.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    return state
}

/** Increases each time the screen resumes, so checks of system settings (Accessibility, battery) refresh. */
@Composable
fun rememberResumeTick(): Int {
    var tick by remember { mutableIntStateOf(0) }
    LifecycleResumeEffect(Unit) {
        tick++
        onPauseOrDispose { }
    }
    return tick
}
