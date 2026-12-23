package com.jebkhata.app

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.os.SystemClock
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import com.jebkhata.app.domain.Live
import com.jebkhata.app.ui.AppRoot
import com.jebkhata.app.ui.IntroOverlay

class MainActivity : ComponentActivity() {
    private val repo get() = (application as JebKhataApp).repo

    /** True while the PIN screen should show. */
    private var locked by mutableStateOf(false)
    private var stoppedAt = 0L

    /** True while the opening logo animation plays. */
    private var showIntro by mutableStateOf(false)

    /** True after tapping a notification, until the alert list is open. */
    private var showAlerts by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        // Android's own start screen (plain brand green), then the logo animation on the same colour.
        installSplashScreen()
        super.onCreate(savedInstanceState)
        // Only on a fresh start, and not when the phone's animations are turned off.
        showIntro = savedInstanceState == null && animationsOn()
        setBars()
        if (savedInstanceState == null) locked = repo.prefs.hasPin
        else locked = savedInstanceState.getBoolean("locked", repo.prefs.hasPin)
        // Not when Android rebuilds the screen: the same link would open twice.
        if (savedInstanceState == null) handle(intent)
        setContent {
            Box(Modifier.fillMaxSize()) {
                AppRoot(
                    repo = repo, locked = locked, onUnlocked = { locked = false },
                    showAlerts = showAlerts, onAlertsShown = { showAlerts = false },
                )
                if (showIntro) {
                    IntroOverlay(onFinished = {
                        showIntro = false
                        setBars()
                    })
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handle(intent)
    }

    /** Opened from an invite link or a notification. */
    private fun handle(intent: Intent) {
        // Reopening from the recent apps list repeats the old intent. It was handled already.
        if (intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0) return
        if (intent.action == Intent.ACTION_VIEW) {
            intent.dataString?.let(Live::readCode)?.let(repo::setPendingInvite)
        }
        if (intent.getBooleanExtra(Notifier.EXTRA_ALERTS, false)) showAlerts = true
    }

    /** White status bar icons over the green intro, dark ones over the cream app. */
    private fun setBars() {
        if (showIntro) {
            enableEdgeToEdge(SystemBarStyle.dark(Color.TRANSPARENT), SystemBarStyle.dark(Color.TRANSPARENT))
        } else {
            enableEdgeToEdge(SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT), SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT))
        }
    }

    private fun animationsOn(): Boolean =
        Settings.Global.getFloat(contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) > 0f

    override fun onStop() {
        super.onStop()
        (application as JebKhataApp).inFront = false
        stoppedAt = SystemClock.elapsedRealtime()
    }

    override fun onStart() {
        super.onStart()
        (application as JebKhataApp).inFront = true
        // Lock again after one minute away, so sharing to WhatsApp and coming back doesn't ask for the PIN.
        if (stoppedAt != 0L && repo.prefs.hasPin && SystemClock.elapsedRealtime() - stoppedAt > 60_000) {
            locked = true
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean("locked", locked)
    }
}
