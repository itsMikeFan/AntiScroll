package io.github.itsmikefan.antiscroll.update

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.launch

sealed interface UpdateStatus {
    data object Idle : UpdateStatus
    data object Checking : UpdateStatus
    data object UpToDate : UpdateStatus
    data class Available(val release: Updater.Release) : UpdateStatus
    data class Downloading(val release: Updater.Release) : UpdateStatus
    data class Failed(val message: String) : UpdateStatus
}

/** ProFit's update flow: a quiet check on launch, a prompt when a newer release exists. */
class UpdateViewModel(app: Application) : AndroidViewModel(app) {
    private val updater = Updater(app)

    var status by mutableStateOf<UpdateStatus>(UpdateStatus.Idle)
        private set

    /** True when the launch check found an update the user has not dismissed yet. */
    var showPrompt by mutableStateOf(false)
        private set

    /** Debug builds have a different app id, so they never self-update. */
    val enabled = updater.enabled

    val canInstall get() = updater.canInstall()

    init {
        if (enabled) check(prompt = true, quiet = true)
    }

    /** [prompt]: open the update dialog when one is found. [quiet]: stay silent on errors (launch check). */
    fun check(prompt: Boolean = false, quiet: Boolean = false) {
        if (!enabled || status is UpdateStatus.Checking || status is UpdateStatus.Downloading) return
        status = UpdateStatus.Checking
        viewModelScope.launch {
            status = try {
                val latest = updater.checkForUpdate()
                if (latest != null) {
                    if (prompt) showPrompt = true
                    UpdateStatus.Available(latest)
                } else {
                    UpdateStatus.UpToDate
                }
            } catch (e: Exception) {
                // A silent launch check stays quiet offline; a manual check shows the error.
                if (quiet) UpdateStatus.Idle else UpdateStatus.Failed(e.message ?: e.javaClass.simpleName)
            }
        }
    }

    fun dismissPrompt() {
        showPrompt = false
    }

    fun update(release: Updater.Release) {
        if (!updater.canInstall()) {
            updater.openInstallPermissionSettings()
            return
        }
        if (status is UpdateStatus.Downloading) return
        status = UpdateStatus.Downloading(release)
        viewModelScope.launch {
            try {
                val apk = updater.download(release)
                status = UpdateStatus.Available(release)
                showPrompt = false
                updater.install(apk)
            } catch (e: Exception) {
                status = UpdateStatus.Failed(e.message ?: e.javaClass.simpleName)
            }
        }
    }
}
