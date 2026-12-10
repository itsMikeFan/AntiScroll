package io.github.itsmikefan.antiscroll

import android.Manifest
import android.annotation.SuppressLint
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File
import java.text.DateFormat
import java.util.Date

class MainActivity : ComponentActivity() {
    private val resumed = mutableIntStateOf(0) // bumps on resume so system-setting checks refresh

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val prefs = Prefs(this)
        setContent {
            MaterialTheme(colorScheme = if (isSystemInDarkTheme()) darkColorScheme() else lightColorScheme()) {
                Surface(Modifier.fillMaxSize()) {
                    var consented by remember { mutableStateOf(prefs.consented) }
                    if (!consented) Disclosure { prefs.consented = true; consented = true }
                    else Home(prefs, resumed.intValue)
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        resumed.intValue++
    }
}

@Composable
private fun Disclosure(onAgree: () -> Unit) {
    var declined by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().padding(24.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Spacer(Modifier.height(24.dp))
        Text("AntiScroll", style = MaterialTheme.typography.headlineLarge)
        Text("• The Reels tab sends you back to your feed.\n• Reels from Explore, Search and profiles are blocked too.\n• Reels friends send you in DMs still play.")
        Text("Before you turn it on", style = MaterialTheme.typography.titleMedium)
        Text(
            "AntiScroll uses Android's Accessibility service to see which Instagram screen is open, so it can block Reels. " +
                "It only watches Instagram. It doesn't store or send anything Instagram shows.",
        )
        Text("AntiScroll is not affiliated with Meta or Instagram.", style = MaterialTheme.typography.bodySmall)
        if (declined) Text("No problem. Nothing is turned on. Come back here any time to agree.")
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Button(onClick = onAgree) { Text("Agree") }
            OutlinedButton(onClick = { declined = true }) { Text("No thanks") }
        }
    }
}

@Composable
private fun Home(prefs: Prefs, resumed: Int) {
    val context = LocalContext.current
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("AntiScroll", style = MaterialTheme.typography.headlineMedium)
        SetupCard(context, resumed)
        ProtectionCard(prefs)
        UpdatesCard(context)
        DiagnosticsCard(context, prefs)
        Text("Not affiliated with Meta or Instagram.", style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun Section(title: String, content: @Composable ColumnScope.() -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            content()
        }
    }
}

@Composable
private fun SetupCard(context: Context, resumed: Int) {
    val enabled = remember(resumed) { serviceEnabled(context) }
    var notificationsOk by remember(resumed) {
        mutableStateOf(Build.VERSION.SDK_INT < 33 || context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED)
    }
    val askNotifications = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { notificationsOk = it }
    val batteryOk = remember(resumed) { context.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(context.packageName) }
    Section("Setup") {
        Text(if (enabled) "✓ Protection service is on" else "Protection service is off")
        if (!enabled) {
            if (Build.VERSION.SDK_INT >= 33) {
                Text(
                    "Android blocks this switch for apps installed from GitHub until you allow it: open App info, tap ⋮ (top right), " +
                        "then \"Allow restricted settings\". Then come back and turn AntiScroll on.",
                    style = MaterialTheme.typography.bodySmall,
                )
                OutlinedButton(onClick = {
                    context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}")))
                }) { Text("1. Open App info") }
            }
            Button(onClick = { context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }) {
                Text(if (Build.VERSION.SDK_INT >= 33) "2. Turn on in Accessibility" else "Turn on in Accessibility")
            }
        }
        if (!notificationsOk) {
            Text("Allow notifications to pause from the notification shade and to hear if AntiScroll pauses itself.", style = MaterialTheme.typography.bodySmall)
            OutlinedButton(onClick = { askNotifications.launch(Manifest.permission.POST_NOTIFICATIONS) }) { Text("Allow notifications") }
        }
        if (!batteryOk) {
            Text("Some phones stop background services. Let AntiScroll run without battery limits.", style = MaterialTheme.typography.bodySmall)
            OutlinedButton(onClick = {
                @SuppressLint("BatteryLife")
                val i = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${context.packageName}"))
                context.startActivity(i)
            }) { Text("Allow running in background") }
        }
        if (enabled) Text("Test it: open Instagram and tap Reels. You should land back on your feed.", style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun ProtectionCard(prefs: Prefs) {
    var reelsTab by remember { mutableStateOf(prefs.blockReelsTab) }
    var other by remember { mutableStateOf(prefs.blockOtherReels) }
    var pausedUntil by remember { mutableLongStateOf(prefs.pausedUntil) }
    var countdown by remember { mutableStateOf<Pair<Int, Int>?>(null) } // minutes, seconds left
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { delay(1000); now = System.currentTimeMillis() } }

    Section("Protection") {
        Toggle("Block the Reels tab", reelsTab) { reelsTab = it; prefs.blockReelsTab = it }
        Toggle("Block reels from Explore, Search, profiles and links from other apps", other) { other = it; prefs.blockOtherReels = it }
        Text("Off by default until detection has been checked on your phone.", style = MaterialTheme.typography.bodySmall)
        Text("Reels sent to you in DMs always play.", style = MaterialTheme.typography.bodySmall)
        Text("Reels blocked so far: ${prefs.bounces}", style = MaterialTheme.typography.bodySmall)

        val c = countdown
        when {
            pausedUntil > now -> {
                Text("Paused until ${DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(pausedUntil))}")
                OutlinedButton(onClick = { prefs.pausedUntil = 0; pausedUntil = 0 }) { Text("Resume now") }
            }
            c != null -> {
                // Friction: a 10 second wait before a pause starts.
                LaunchedEffect(c) {
                    delay(1000)
                    if (c.second <= 1) {
                        val until = System.currentTimeMillis() + c.first * 60_000L
                        prefs.pausedUntil = until; pausedUntil = until; countdown = null
                    } else countdown = c.first to c.second - 1
                }
                Text("Pausing for ${c.first} min in ${c.second} s…")
                OutlinedButton(onClick = { countdown = null }) { Text("Cancel") }
            }
            else -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Pause:")
                listOf(5, 15, 60).forEach { m -> OutlinedButton(onClick = { countdown = m to 10 }) { Text("$m min") } }
            }
        }
    }
}

@Composable
private fun Toggle(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f))
        Switch(checked, onChange)
    }
}

@Composable
private fun UpdatesCard(context: Context) {
    val updater = remember { Updater(context) }
    val scope = rememberCoroutineScope()
    var status by remember { mutableStateOf("") }
    var release by remember { mutableStateOf<Updater.Release?>(null) }
    var busy by remember { mutableStateOf(false) }

    fun check(silent: Boolean) {
        busy = true
        if (!silent) status = "Checking…"
        scope.launch {
            runCatching { updater.checkForUpdate() }
                .onSuccess { release = it; status = if (it == null) "You're up to date." else "Version ${it.versionName} is available." }
                // A silent launch check stays quiet offline; a manual check shows the error.
                .onFailure { if (!silent) status = "Couldn't check: ${it.message}" }
            busy = false
        }
    }
    LaunchedEffect(Unit) { if (updater.enabled) check(silent = true) }

    Section("Updates") {
        Text("Installed: ${BuildConfig.VERSION_NAME}", style = MaterialTheme.typography.bodySmall)
        if (!updater.enabled) {
            Text("Test builds don't update themselves. Install the release from GitHub.", style = MaterialTheme.typography.bodySmall)
            return@Section
        }
        if (status.isNotEmpty()) Text(status)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(enabled = !busy, onClick = { check(silent = false) }) { Text("Check now") }
            release?.let { r ->
                Button(enabled = !busy, onClick = {
                    if (!updater.canInstall()) { updater.openInstallPermissionSettings(); return@Button }
                    busy = true
                    status = "Downloading ${r.versionName}…"
                    scope.launch {
                        runCatching { updater.download(r) }
                            .onSuccess { status = "Downloaded. Confirm the install."; updater.install(it) }
                            .onFailure { status = "Update failed: ${it.message}" }
                        busy = false
                    }
                }) { Text("Install update") }
            }
        }
    }
}

@Composable
private fun DiagnosticsCard(context: Context, prefs: Prefs) {
    val d by Diagnostics.state.collectAsState()
    var inspector by remember { mutableStateOf(prefs.inspector) }
    val dumpsDir = File(context.filesDir, "dumps")
    val dumps = remember(d.lastDump) { dumpsDir.listFiles()?.sortedBy { it.name } ?: emptyList() }

    Section("Diagnostics") {
        Text(
            "Service: ${if (d.running) "running" else "not running"}\n" +
                "Instagram version code: ${d.instagramVersion.takeIf { it > 0 } ?: "—"}\n" +
                "Rules version: ${d.rulesVersion}\n" +
                "Current screen: ${d.screen} (score ${"%.1f".format(d.score)})\n" +
                "Recent: ${d.recent.takeLast(6).joinToString(" → ")}",
            style = MaterialTheme.typography.bodySmall,
        )
        Toggle("Inspector mode (pauses blocking, shows a \"Dump screen\" button in Instagram)", inspector) {
            inspector = it; prefs.inspector = it
        }
        Text(
            "Dumps hold view IDs, class names, descriptions and positions, no message text. " +
                "Descriptions can include usernames. They stay on this phone until you share them.",
            style = MaterialTheme.typography.bodySmall,
        )
        Text("${dumps.size} saved dumps", style = MaterialTheme.typography.bodySmall)
        if (dumps.isNotEmpty()) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = {
                val uris = ArrayList(dumps.map { FileProvider.getUriForFile(context, "${context.packageName}.files", it) })
                context.startActivity(
                    Intent.createChooser(
                        Intent(Intent.ACTION_SEND_MULTIPLE).setType("application/json")
                            .putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
                            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION),
                        "Share screen dumps",
                    ),
                )
            }) { Text("Share dumps") }
            OutlinedButton(onClick = {
                dumps.forEach { it.delete() }
                Diagnostics.state.value = d.copy(lastDump = "deleted-${System.currentTimeMillis()}")
            }) { Text("Delete all") }
        }
    }
}

private fun serviceEnabled(context: Context): Boolean {
    val enabled = Settings.Secure.getString(context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES) ?: return false
    val me = ComponentName(context, AntiScrollService::class.java)
    return enabled.split(':').any { ComponentName.unflattenFromString(it) == me }
}
