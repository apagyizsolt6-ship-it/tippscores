package com.example.tippscores.data.local

import java.util.concurrent.ConcurrentHashMap

/**
 * A meccsek pontos kezdése (dátummal) a legutóbbi letöltésből. A listában csak „00:00” áll, abból nem derül ki,
 * hogy a tegnap éjszakai vagy a ma éjszakai meccs-e. Újraindítás után az első frissítésig üres.
 */
object KickoffClock {
    private val at = ConcurrentHashMap<String, Long>()

    fun put(matchId: String, millis: Long) {
        if (at.size > 8000) at.clear()
        at[matchId] = millis
    }

    fun get(matchId: String): Long? = at[matchId]
}
