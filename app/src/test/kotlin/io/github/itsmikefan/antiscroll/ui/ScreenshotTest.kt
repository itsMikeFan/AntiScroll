package io.github.itsmikefan.antiscroll.ui

import android.content.ComponentName
import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.test.core.app.ApplicationProvider
import io.github.itsmikefan.antiscroll.AntiScrollService
import io.github.itsmikefan.antiscroll.Prefs
import io.github.itsmikefan.antiscroll.R
import io.github.itsmikefan.antiscroll.ui.theme.AntiScrollTheme
import io.github.itsmikefan.antiscroll.ui.theme.Palettes
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * Renders every screen at 320 dp wide, at font scales 1.0, 1.3 and 2.0 and in every theme, into
 * app/build/screenshots (uploaded by CI) so clipped or squeezed text can be seen. Rendering also
 * fails the test if a screen crashes.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w320dp-h2200dp-xhdpi")
class ScreenshotTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private val context = ApplicationProvider.getApplicationContext<android.app.Application>()
    private val out = File("build/screenshots").apply { mkdirs() }

    private fun capture(name: String) {
        compose.waitForIdle()
        // Software draw of the window: captureToImage's PixelCopy never completes under Robolectric.
        val view = compose.activity.window.decorView
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(bitmap))
        File(out, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun serviceOn() {
        val me = ComponentName(context, AntiScrollService::class.java).flattenToString()
        Settings.Secure.putString(context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES, me)
    }

    @Test
    fun tabsAtEveryFontScale() {
        serviceOn()
        val prefs = Prefs(context).apply { consented = true; onboarded = true }
        var tab by mutableStateOf(Tab.Status)
        var scale by mutableFloatStateOf(1f)
        compose.setContent {
            val updates: io.github.itsmikefan.antiscroll.update.UpdateViewModel = viewModel()
            AntiScrollTheme("midnight") {
                CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, scale)) {
                    Surface {
                        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            TabContent(tab, prefs, updates) {}
                        }
                    }
                }
            }
        }
        for (s in listOf(1f, 1.3f, 2f)) for (t in Tab.entries) {
            scale = s
            tab = t
            capture("tab-${t.name.lowercase()}-font$s")
        }
    }

    @Test
    fun statusInEveryTheme() {
        serviceOn()
        val prefs = Prefs(context).apply { consented = true; onboarded = true }
        var theme by mutableStateOf("midnight")
        compose.setContent {
            val updates: io.github.itsmikefan.antiscroll.update.UpdateViewModel = viewModel()
            AntiScrollTheme(theme) {
                Surface {
                    Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        TabContent(Tab.Status, prefs, updates) {}
                    }
                }
            }
        }
        Palettes.forEach {
            theme = it.id
            capture("theme-${it.id}")
        }
    }

    @Test
    fun onboardingStepsAtLargeFont() {
        val prefs = Prefs(context)
        compose.setContent {
            AntiScrollTheme("daylight") {
                CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, 2f)) {
                    Surface { OnboardingScreen(prefs) {} }
                }
            }
        }
        val next = context.getString(R.string.next)
        capture("onboarding-1-intro")
        compose.onNodeWithText(next).performScrollTo().performClick()
        capture("onboarding-2-consent")
        compose.onNodeWithText(context.getString(R.string.agree)).performScrollTo().performClick()
        capture("onboarding-3-restricted")
        compose.onNodeWithText(next).performScrollTo().performClick()
        capture("onboarding-4-accessibility")
        compose.onNodeWithText(context.getString(R.string.skip_for_now)).performScrollTo().performClick()
        capture("onboarding-5-keep-running")
        compose.onNodeWithText(next).performScrollTo().performClick()
        capture("onboarding-6-test")
    }
}
