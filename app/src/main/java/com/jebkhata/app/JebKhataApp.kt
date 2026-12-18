package com.jebkhata.app

import android.app.Application
import com.jebkhata.app.data.Repository

/** Holds the single Repository for the whole app. */
class JebKhataApp : Application() {
    lateinit var repo: Repository
        private set

    override fun onCreate() {
        super.onCreate()
        repo = Repository(this)
    }
}
