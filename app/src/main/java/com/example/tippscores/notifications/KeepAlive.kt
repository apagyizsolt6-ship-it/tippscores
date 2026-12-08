package com.example.tippscores.notifications

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.net.wifi.WifiManager
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import com.example.tippscores.data.local.AppLog

/**
 * Kikapcsolt kijelzőnél a telefon alvó (Doze) módba kerül, és a háttérfolyamat órája, hálózata lelassul,
 * ezért a gólértesítés késik. Élő meccs alatt a szolgáltatás ébren tartja a processzort és a Wi-Fit,
 * az akku-optimalizálás kikapcsolása pedig engedi, hogy ez Doze alatt is érvényesüljön.
 */
object KeepAlive {

    private const val TAG = "tippscores:goalwatch"
    private var cpuLock: PowerManager.WakeLock? = null
    private var wifiLock: WifiManager.WifiLock? = null

    fun isIgnoringBatteryOptimizations(context: Context): Boolean = try {
        val pm = context.applicationContext.getSystemService(Context.POWER_SERVICE) as PowerManager
        pm.isIgnoringBatteryOptimizations(context.packageName)
    } catch (e: Exception) {
        AppLog.warn("KeepAlive", e)
        false
    }

    /** A rendszer ablaka, ahol az app kivehető az akku-optimalizálásból (nincs ilyen ablak: a beállítások listája). */
    fun requestIntent(context: Context): Intent {
        val direct = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS)
            .setData(Uri.parse("package:" + context.packageName))
        return if (direct.resolveActivity(context.packageManager) != null) {
            direct.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        } else {
            Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    /** Élő meccs alatt hívható minden ciklusban: a zárak időkorláttal járnak le, ha a szolgáltatás elakad. */
    @Synchronized
    fun hold(context: Context, timeoutMs: Long = 90_000L) {
        try {
            val app = context.applicationContext
            val pm = app.getSystemService(Context.POWER_SERVICE) as PowerManager
            val cpu = cpuLock ?: pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, TAG).also {
                it.setReferenceCounted(false)
                cpuLock = it
            }
            cpu.acquire(timeoutMs)

            val wm = app.getSystemService(Context.WIFI_SERVICE) as? WifiManager
            if (wm != null) {
                val mode = if (Build.VERSION.SDK_INT >= 29) WifiManager.WIFI_MODE_FULL_LOW_LATENCY
                else @Suppress("DEPRECATION") WifiManager.WIFI_MODE_FULL_HIGH_PERF
                val wifi = wifiLock ?: wm.createWifiLock(mode, TAG).also {
                    it.setReferenceCounted(false)
                    wifiLock = it
                }
                if (!wifi.isHeld) wifi.acquire()
            }
        } catch (e: Exception) {
            AppLog.warn("KeepAlive", e)
        }
    }

    @Synchronized
    fun release() {
        try {
            cpuLock?.let { if (it.isHeld) it.release() }
            wifiLock?.let { if (it.isHeld) it.release() }
        } catch (e: Exception) {
            AppLog.warn("KeepAlive", e)
        }
    }
}
