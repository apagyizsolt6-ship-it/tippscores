package com.example.tippscores.data.local

import android.app.Activity
import android.content.Context
import android.view.WindowManager
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * Belépési zár: induláskor és a háttérből visszatérve (a beállított idő után) ujjlenyomatot, arcot vagy a telefon
 * PIN-kódját kéri. Az azonosítást a rendszer végzi; az app csak a „sikerült” választ kapja.
 */
object AppLock {
    private const val PREFS = "tippscores_app_lock"

    var on by mutableStateOf(false)
        private set

    /** Mennyi háttérben töltött idő után zárjon újra (ms); 0 = azonnal. */
    var relockMs by mutableLongStateOf(60_000L)
        private set

    /** Az appváltóban ne látszódjon a tartalom, és ne lehessen képernyőképet készíteni. */
    var hideRecents by mutableStateOf(true)
        private set

    /** Zárolt telefonon az értesítések csak általános szöveget mutassanak. */
    var hideAmounts by mutableStateOf(false)
        private set

    /** Most zárva van-e az app. */
    var locked by mutableStateOf(false)

    /** Az azonosítás alatt (a PIN-kód külön ablakban jön) a háttérbe kerülés nem zár újra. */
    @Volatile
    var authenticating = false

    private var loaded = false
    private var backgroundAt = 0L

    val RELOCK_OPTIONS = listOf(0L to "Azonnal", 60_000L to "1 perc", 300_000L to "5 perc", 900_000L to "15 perc")

    fun load(context: Context) {
        if (loaded) return
        loaded = true
        try {
            val p = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            on = p.getBoolean("on", false)
            relockMs = p.getLong("relock", 60_000L)
            hideRecents = p.getBoolean("recents", true)
            hideAmounts = p.getBoolean("amounts", false)
            locked = on
        } catch (e: Exception) {
            AppLog.warn("AppLock", e)
        }
    }

    private fun save(context: Context) {
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putBoolean("on", on).putLong("relock", relockMs).putBoolean("recents", hideRecents).putBoolean("amounts", hideAmounts).apply()
    }

    fun setOn(context: Context, v: Boolean) { on = v; if (!v) locked = false; save(context) }
    fun setRelock(context: Context, ms: Long) { relockMs = ms; save(context) }
    fun setHideRecents(activity: Activity?, context: Context, v: Boolean) { hideRecents = v; save(context); activity?.let { applySecure(it) } }
    fun setHideAmounts(context: Context, v: Boolean) { hideAmounts = v; save(context) }

    /** Az appváltós rejtés (FLAG_SECURE) a zár bekapcsolt állapotához igazítva. */
    fun applySecure(activity: Activity) {
        try {
            if (on && hideRecents) activity.window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
            else activity.window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        } catch (e: Exception) {
            AppLog.warn("AppLock", e)
        }
    }

    fun wentBackground() {
        if (authenticating || locked) return
        backgroundAt = System.currentTimeMillis()
    }

    fun cameBack() {
        if (!on || backgroundAt == 0L) return
        val away = System.currentTimeMillis() - backgroundAt
        // 2 másodpercnél rövidebb kilépés (pl. egy rendszerablak) nem számít
        if (away >= maxOf(relockMs, 2_000L)) locked = true
        backgroundAt = 0L
    }
}
