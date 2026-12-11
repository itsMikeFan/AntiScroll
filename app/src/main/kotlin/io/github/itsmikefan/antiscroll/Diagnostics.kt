package io.github.itsmikefan.antiscroll

import kotlinx.coroutines.flow.MutableStateFlow

/** Live service state for the Diagnostics card. In memory only, never sent anywhere. */
object Diagnostics {
    data class State(
        val running: Boolean = false,
        /** The watched app last seen in front: Instagram or TikTok. */
        val app: String = "—",
        val screen: String = "—",
        val score: Double = 0.0,
        val appVersion: Long = 0,
        val recent: List<String> = emptyList(),
        val rulesVersion: Int = 0,
        val lastDump: String? = null,
    )

    val state = MutableStateFlow(State())

    /** The screen that tripped the circuit breaker, kept until the user saves it from the notification. */
    @Volatile var pendingDump: io.github.itsmikefan.antiscroll.core.ScreenDump? = null
}
