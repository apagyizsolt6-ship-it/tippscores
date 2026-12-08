package com.example.tippscores

import android.app.Application
import android.content.ComponentCallbacks2
import com.example.tippscores.data.local.CrashLog
import com.example.tippscores.data.local.JsonMemo

/** Az alkalmazás belépési pontja: elindítja az összeomlás- és ANR-naplót, és szűk memóriánál eldobja a gyorsítótárat. */
class TippScoresApp : Application() {
    override fun onCreate() {
        super.onCreate()
        CrashLog.install(this)
        com.example.tippscores.data.local.AppLog.attach(this)
        com.example.tippscores.data.localization.TeamNames.attach(this)
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        // A feldolgozott naplók újra előállíthatók a tárolóból: szűk memóriánál eldobjuk őket
        if (level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW) JsonMemo.clear()
    }

    override fun onLowMemory() {
        super.onLowMemory()
        JsonMemo.clear()
    }
}
