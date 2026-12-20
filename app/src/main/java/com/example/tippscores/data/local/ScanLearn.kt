package com.example.tippscores.data.local

import android.content.Context
import com.example.tippscores.data.localization.TeamNames
import com.example.tippscores.data.model.Match
import com.example.tippscores.domain.ReadLeg
import com.example.tippscores.domain.ReadSlip
import com.example.tippscores.domain.ReadTip
import com.example.tippscores.domain.SlipReader

/** Amit a felhasználó a beolvasott szelvényeken kijavított: csapatnevek és piacnevek. Legközelebb ezekre nem kérdez rá. */
object ScanLearn {
    private const val NAME = "n:"
    private const val TIP = "t:"
    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences("tippscores_scan_learn", Context.MODE_PRIVATE)

    /** Egy megtanult dolog: ahogy a szelvényen áll, és amit jelent. */
    class Item(val key: String, val read: String, val means: String)

    fun all(context: Context): List<Item> = prefs(context).all.mapNotNull { (k, v) ->
        val p = (v as? String)?.split("\n") ?: return@mapNotNull null
        if (p.size == 2) Item(k, p[0], if (k.startsWith(NAME)) TeamNames.display(p[1]) else p[1]) else null
    }.sortedBy { it.read.lowercase() }

    fun forget(context: Context, key: String) = prefs(context).edit().remove(key).apply()

    private fun get(context: Context, key: String): String? = prefs(context).getString(key, null)?.split("\n")?.getOrNull(1)

    /** A meccs keresésénél a megtanult nevek is számítanak. */
    fun names(context: Context, leg: ReadLeg): ReadLeg {
        val h = get(context, NAME + SlipReader.squash(leg.home))
        val a = get(context, NAME + SlipReader.squash(leg.away))
        return if (h == null && a == null) leg else leg.copy(splits = leg.splits + ((h ?: leg.home) to (a ?: leg.away)))
    }

    fun tips(context: Context, slip: ReadSlip): ReadSlip = slip.copy(legs = slip.legs.map { l ->
        l.copy(tips = l.tips.map { t -> if (t.part != null) t else get(context, TIP + SlipReader.squash(t.raw))?.let { t.copy(part = it) } ?: t })
    })

    /** A felhasználó mondta meg, melyik meccs ez: amelyik név nagyon eltér, azt megjegyzi. */
    fun team(context: Context, leg: ReadLeg, match: Match) {
        // Több lehetséges kettéosztásnál nem biztos, hol a csapatnév vége
        if (leg.splits.isNotEmpty()) return
        val e = prefs(context).edit()
        listOf(leg.home to match.homeTeam, leg.away to match.awayTeam).forEach { (read, real) ->
            if (read.length >= 2 && real.isNotBlank() && maxOf(SlipReader.likeness(read, real), SlipReader.likeness(read, TeamNames.display(real))) < 0.9) e.putString(NAME + SlipReader.squash(read), read + "\n" + real)
        }
        e.apply()
    }

    /** Csak számot és csapatnevet nem tartalmazó szöveget jegyez meg: ott a következő szelvényen mást jelentene. */
    fun tip(context: Context, leg: ReadLeg, read: ReadTip, part: String) {
        val key = SlipReader.squash(read.raw)
        if (read.part != null || key.length < 6 || read.raw.any { it.isDigit() } || listOf(leg.home, leg.away).any { key.contains(SlipReader.squash(it)) }) return
        prefs(context).edit().putString(TIP + key, read.raw.replace("\n", " ") + "\n" + part).apply()
    }
}
