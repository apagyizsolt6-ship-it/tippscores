package com.example.tippscores

import android.app.Application
import com.example.tippscores.data.local.CrashLog

/** Az alkalmazás belépési pontja: elindítja az összeomlás- és ANR-naplót. */
class TippScoresApp : Application() {
    override fun onCreate() {
        super.onCreate()
        CrashLog.install(this)
    }
}
