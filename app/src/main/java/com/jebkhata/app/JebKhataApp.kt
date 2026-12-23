package com.jebkhata.app

import android.app.Application
import com.jebkhata.app.data.Repository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/** Holds the single Repository for the whole app. */
class JebKhataApp : Application() {
    lateinit var repo: Repository
        private set

    /** True while the user is looking at the app. Alerts then show inside it, not as notifications. */
    @Volatile var inFront = false

    override fun onCreate() {
        super.onCreate()
        repo = Repository(this)
        repo.onAlerts = { if (!inFront) Notifier.show(this, it) }
        // Check in the background only when there is someone to hear from.
        CoroutineScope(SupervisorJob() + Dispatchers.Default).launch {
            combine(repo.loaded, repo.data) { loaded, data -> loaded to data.people.any { it.khataId != null } }
                .filter { (loaded, _) -> loaded }
                .map { (_, connected) -> connected }
                .distinctUntilChanged()
                .collect { if (it) LiveCheckWorker.start(this@JebKhataApp) else LiveCheckWorker.stop(this@JebKhataApp) }
        }
    }
}
