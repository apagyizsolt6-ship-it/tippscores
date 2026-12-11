package com.example.tippscores.notifications

import android.content.Context
import com.example.tippscores.data.local.AppLog
import com.example.tippscores.data.local.SavedSlipStore
import com.example.tippscores.data.local.SlipStore
import com.example.tippscores.data.model.Match
import com.example.tippscores.data.repository.ListOdds
import com.example.tippscores.data.repository.ListOddsService
import com.example.tippscores.data.repository.TippmixOdds
import com.example.tippscores.data.repository.TippmixOddsService
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Tippmix szorzófigyelő (a 15 percenkénti háttérmunkából, legfeljebb félóránként):
 *  1. a kedvenc / követett meccsek Tippmix 1X2 szorzóját a legutóbbi értesített (vagy első) értékhez méri;
 *  2. a készülő és a mentett (még nem feladott) szelvények lábait a felvett szorzójukhoz méri.
 * A szerver 3 órán át gyorsítótáraz, ezért a figyelés nem terheli a szolgáltatói keretet.
 */
object TippmixWatcher {

    private const val PREFS = "tippscores_tm_watch"
    private const val KEY_WATCH = "watch"
    private const val MIN_GAP_MS = 30 * 60 * 1000L
    private const val MAX_WATCH = 40
    private const val MAX_AGE_MS = 3 * 24 * 60 * 60 * 1000L
    private const val CHANGE = 0.08
    private const val LEG_CHANGE = 0.06
    private const val MIN_ABS = 0.10
    private const val NOTIF_FAV = 9830
    private const val NOTIF_SLIP = 9831

    data class Watch(
        val id: String,
        val home: String,
        val away: String,
        val src: String,
        val h: Double,
        val d: Double,
        val a: Double,
        val at: Long
    )

    private val gson = Gson()

    private fun read(app: Context): MutableList<Watch> {
        val raw = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_WATCH, null) ?: return mutableListOf()
        return try {
            val list: List<Watch?>? = gson.fromJson(raw, object : TypeToken<List<Watch>>() {}.type)
            list.orEmpty().filterNotNull().toMutableList()
        } catch (_: Exception) {
            mutableListOf()
        }
    }

    private fun write(app: Context, list: List<Watch>) {
        app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY_WATCH, gson.toJson(list)).apply()
    }

    /** A listabetöltés után: a kedvenc / követett meccsek (és Tippmix szorzójuk) bekerülnek a figyelőlistára. */
    @Synchronized
    fun register(context: Context, items: List<Pair<Match, ListOdds>>) {
        if (items.isEmpty()) return
        val app = context.applicationContext
        val now = System.currentTimeMillis()
        val list = read(app).filter { now - it.at < MAX_AGE_MS }.toMutableList()
        items.forEach { (m, o) ->
            if (list.none { it.id == m.id }) list += Watch(m.id, m.homeTeam, m.awayTeam, o.src, o.home, o.draw, o.away, now)
        }
        write(app, list.sortedByDescending { it.at }.take(MAX_WATCH))
    }

    private fun pct(from: Double, to: Double) = Math.round((to / from - 1.0) * 100).toInt()

    fun run(context: Context) {
        val app = context.applicationContext
        if (!TippmixOddsService.available(app)) return
        val state = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val nowMs = System.currentTimeMillis()
        if (nowMs - state.getLong("last_run", 0L) < MIN_GAP_MS) return

        val watches = read(app).filter { nowMs - it.at < MAX_AGE_MS }
        val slipLegs = try {
            val draft = SlipStore(app).draft().map { it to "Készülő szelvény" }
            val saved = SavedSlipStore(app).all().flatMap { s -> s.legs.map { it to s.name } }
            (draft + saved).filter { !it.first.voided && it.first.won == null }
        } catch (e: Exception) {
            AppLog.warn("TippmixWatcher", e)
            emptyList()
        }
        if (watches.isEmpty() && slipLegs.isEmpty()) return
        state.edit().putLong("last_run", nowMs).apply()

        val names = LinkedHashMap<String, Triple<String, String, String>>()
        watches.forEach { names[it.id] = Triple(it.id, it.home, it.away) }
        slipLegs.forEach { (l, _) -> names.putIfAbsent(l.matchId, Triple(l.matchId, l.homeTeam, l.awayTeam)) }
        val results = HashMap<String, TippmixOdds>()
        for (chunk in names.values.chunked(40)) {
            val r = TippmixOddsService.getManyRaw(app, chunk)
            if (r.values.any { it.status == "error" || it.status == "budget" }) break
            results.putAll(r)
        }
        if (results.isEmpty()) return

        // 1) kedvencek
        val favLines = mutableListOf<String>()
        val updated = watches.map { w ->
            val res = results[w.id]
            val now = res?.let { ListOddsService.pickTippmix(it) }
            if (now == null || now.src != w.src) return@map w
            val old = doubleArrayOf(w.h, w.d, w.a)
            val cur = doubleArrayOf(now.home, now.draw, now.away)
            val labels = arrayOf("1", "X", "2")
            var hit = -1
            var hitAbs = 0.0
            for (i in 0..2) {
                val ch = cur[i] / old[i] - 1.0
                if (Math.abs(ch) >= CHANGE && Math.abs(cur[i] - old[i]) >= MIN_ABS && Math.abs(ch) > hitAbs) {
                    hit = i
                    hitAbs = Math.abs(ch)
                }
            }
            if (hit < 0) return@map w
            favLines += "• ${w.home} – ${w.away}: ${labels[hit]} " +
                String.format(Locale.US, "%.2f → %.2f", old[hit], cur[hit]) + " (${pct(old[hit], cur[hit])}%)"
            w.copy(h = now.home, d = now.draw, a = now.away)
        }
        if (updated != watches) write(app, updated)
        if (favLines.isNotEmpty()) {
            NotificationHelper.showReminderNotification(
                app, NOTIF_FAV,
                if (favLines.size == 1) "🎫 Tippmix szorzóváltozás" else "🎫 ${favLines.size} Tippmix szorzó változott",
                favLines.take(5).joinToString("\n")
            )
        }

        // 2) szelvénylábak (naponta egyszer jelez ugyanarról az értékről)
        val today = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
        val sent: MutableSet<String> =
            if (state.getString("day", "") == today) HashSet(state.getStringSet("sent", emptySet()).orEmpty()) else HashSet()
        val legLines = mutableListOf<String>()
        slipLegs.forEach { (leg, slipName) ->
            val r = results[leg.matchId] ?: return@forEach
            val cur = r.tippmix?.valueFor(leg.market, leg.outcome) ?: r.pro?.valueFor(leg.market, leg.outcome) ?: return@forEach
            val ch = cur / leg.odd - 1.0
            if (Math.abs(ch) < LEG_CHANGE || Math.abs(cur - leg.odd) < MIN_ABS) return@forEach
            val key = leg.matchId + "|" + leg.market + "|" + leg.outcome + "|" + String.format(Locale.US, "%.1f", cur)
            if (!sent.add(key)) return@forEach
            legLines += "• $slipName – ${leg.homeTeam} – ${leg.awayTeam}: ${leg.label} " +
                String.format(Locale.US, "%.2f → %.2f", leg.odd, cur) + " (${pct(leg.odd, cur)}%)"
        }
        state.edit().putString("day", today).putStringSet("sent", sent).apply()
        if (legLines.isNotEmpty()) {
            NotificationHelper.showReminderNotification(
                app, NOTIF_SLIP,
                "🧾 A szelvényed szorzói változtak",
                legLines.take(5).joinToString("\n")
            )
        }
    }
}
