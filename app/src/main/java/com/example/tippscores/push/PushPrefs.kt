package com.example.tippscores.push

import android.content.Context

/** A családi szerver beállításai (cím, családi kód, kapcsoló) és a Google push-token. */
class PushPrefs(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("push_server", Context.MODE_PRIVATE)

    var enabled: Boolean
        get() = prefs.getBoolean("enabled", false)
        set(v) = prefs.edit().putBoolean("enabled", v).apply()

    /** Az adatlekérések (StatPal) a szerver közös gyorsítótárán át menjenek (kevesebb API-hívás). */
    var useProxy: Boolean
        get() = prefs.getBoolean("use_proxy", true)
        set(v) = prefs.edit().putBoolean("use_proxy", v).apply()

    /**
     * A családi szerver szünetel: semmi nem megy át rajta (adatlekérés, Tippmix-szorzó, push), minden közvetlenül
     * a StatPal-hoz megy. Alapból igaz (átmenetileg kivonva): a szerver címe és kódja szünetelésnél is megmarad,
     * a beállító ablakban egy kapcsolóval lehet ki- és bekapcsolni.
     */
    var paused: Boolean
        get() = prefs.getBoolean("paused", true)
        set(v) = prefs.edit().putBoolean("paused", v).apply()

    var serverUrl: String
        get() = prefs.getString("server_url", "") ?: ""
        set(v) = prefs.edit().putString("server_url", v.trim()).apply()

    var familyCode: String
        get() = prefs.getString("family_code", "") ?: ""
        set(v) = prefs.edit().putString("family_code", v.trim()).apply()

    var token: String
        get() = prefs.getString("fcm_token", "") ?: ""
        set(v) = prefs.edit().putString("fcm_token", v).apply()

    /** Az utolsó szinkron eredménye, emberi szöveggel (a beállító ablakban látszik). */
    var lastStatus: String
        get() = prefs.getString("last_status", "") ?: ""
        set(v) = prefs.edit().putString("last_status", v).apply()

    var lastSyncAt: Long
        get() = prefs.getLong("last_sync_at", 0L)
        set(v) = prefs.edit().putLong("last_sync_at", v).apply()

    /** A szerver alapcíme: ha nincs séma, https-t kap; a záró perjel lekerül. Szünetelő szervernél üres. */
    /** A szerver nemrég nem válaszolt: egy ideig nem próbálkozunk vele, így nem lassítja az appot. */
    val isDown: Boolean
        get() = System.currentTimeMillis() < prefs.getLong("down_until", 0L)

    /** Jelzi, hogy a szerver nem érhető el: [ms] ideig minden közvetlenül a StatPal-hoz megy. */
    fun markDown(ms: Long = DOWN_MS) {
        prefs.edit().putLong("down_until", System.currentTimeMillis() + ms).apply()
    }

    fun clearDown() {
        prefs.edit().remove("down_until").apply()
    }

    /** Be van állítva (cím + kód) és nem szünetel; az átmeneti kiesést ([isDown]) nem nézi. */
    val configured: Boolean
        get() = !paused && serverUrl.isNotBlank() && familyCode.isNotBlank()

    fun baseUrl(): String {
        if (paused || isDown) return ""
        var u = serverUrl.trim().trimEnd('/')
        if (u.isEmpty()) return ""
        if (!u.startsWith("http://") && !u.startsWith("https://")) u = "https://$u"
        return u
    }

    /** Be van kapcsolva, és megvan a cím és a családi kód. */
    val ready: Boolean
        get() = enabled && baseUrl().isNotEmpty() && familyCode.isNotBlank()

    private companion object {
        const val DOWN_MS = 5 * 60 * 1000L
    }
}
