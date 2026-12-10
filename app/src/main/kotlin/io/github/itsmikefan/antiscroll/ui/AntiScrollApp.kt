package io.github.itsmikefan.antiscroll.ui

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.itsmikefan.antiscroll.Prefs
import io.github.itsmikefan.antiscroll.R
import io.github.itsmikefan.antiscroll.update.UpdateDialog
import io.github.itsmikefan.antiscroll.update.UpdateViewModel

enum class Tab(@StringRes val label: Int, val icon: ImageVector) {
    Status(R.string.tab_status, Icons.Rounded.CheckCircle),
    Protection(R.string.tab_protection, Icons.Rounded.Lock),
    Settings(R.string.tab_settings, Icons.Rounded.Settings),
}

/** ProFit's layout: top app bar, bottom navigation, onboarding before the tabs, the update prompt on launch. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AntiScrollApp() {
    val context = LocalContext.current
    val prefs = remember { Prefs(context) }
    var onboarding by remember { mutableStateOf(!(prefs.onboarded && prefs.consented)) }
    if (onboarding) {
        OnboardingScreen(prefs) {
            prefs.onboarded = true
            onboarding = false
        }
        return
    }
    val updates: UpdateViewModel = viewModel()
    UpdateDialog(updates)
    var tab by rememberSaveable { mutableStateOf(Tab.Status) }

    Scaffold(
        topBar = { TopAppBar(title = { Text(stringResource(if (tab == Tab.Status) R.string.app_name else tab.label)) }) },
        bottomBar = {
            NavigationBar {
                Tab.entries.forEach {
                    NavigationBarItem(
                        selected = it == tab,
                        onClick = { tab = it },
                        icon = { Icon(it.icon, contentDescription = null) },
                        label = { Text(stringResource(it.label)) },
                    )
                }
            }
        },
    ) { padding ->
        Column(
            Modifier.padding(padding).fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            TabContent(tab, prefs, updates) { onboarding = true }
        }
    }
}

@Composable
fun TabContent(tab: Tab, prefs: Prefs, updates: UpdateViewModel, onSetup: () -> Unit) {
    when (tab) {
        Tab.Status -> StatusScreen(prefs, onSetup)
        Tab.Protection -> ProtectionScreen(prefs)
        Tab.Settings -> SettingsScreen(prefs, updates, onSetup)
    }
}
