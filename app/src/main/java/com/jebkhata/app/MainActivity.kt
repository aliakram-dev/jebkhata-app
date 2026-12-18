package com.jebkhata.app

import android.os.Bundle
import android.os.SystemClock
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.jebkhata.app.ui.AppRoot

class MainActivity : ComponentActivity() {
    private val repo get() = (application as JebKhataApp).repo

    /** True while the PIN screen should show. */
    private var locked by mutableStateOf(false)
    private var stoppedAt = 0L

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) locked = repo.prefs.hasPin
        else locked = savedInstanceState.getBoolean("locked", repo.prefs.hasPin)
        setContent {
            AppRoot(repo = repo, locked = locked, onUnlocked = { locked = false })
        }
    }

    override fun onStop() {
        super.onStop()
        stoppedAt = SystemClock.elapsedRealtime()
    }

    override fun onStart() {
        super.onStart()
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
