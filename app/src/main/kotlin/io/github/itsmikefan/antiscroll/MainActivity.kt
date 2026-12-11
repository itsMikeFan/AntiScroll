package io.github.itsmikefan.antiscroll

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import io.github.itsmikefan.antiscroll.ui.AntiScrollApp
import io.github.itsmikefan.antiscroll.ui.theme.AntiScrollTheme
import io.github.itsmikefan.antiscroll.ui.theme.ThemeStore

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        ServiceWatch.schedule(this)
        setContent {
            val theme by ThemeStore.state(this)
            AntiScrollTheme(theme) {
                Surface(Modifier.fillMaxSize()) { AntiScrollApp() }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        ServiceWatch.check(this)
    }
}
