package com.example.tippscores.data.repository

import android.content.Context
import com.example.tippscores.data.local.ApiCallBreakdown
import com.example.tippscores.data.local.ApiPreferences
import com.example.tippscores.data.local.ApiUsageStats
import com.example.tippscores.data.local.AppDatabase
import com.example.tippscores.data.local.AppLog
import com.example.tippscores.data.local.KickoffClock
import com.example.tippscores.data.local.SlipStatus
import com.example.tippscores.data.local.SlipStore
import com.example.tippscores.domain.CloseDays
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext

/**
 * A nyitva maradt tippek lezárása bármelyik, legfeljebb egy hetes napról, a háttérben is. Csak azokat a napokat kéri le,
 * amelyeken nyitott tipp meccse lehetett, a mait tízpercenként, a régebbieket ritkábban.
 */
object SlipCloser {
    private const val PREFS = "tippscores_slip_closer"
    private val one = Mutex()
    private var repository: MatchRepository? = null

    /** Megjegyzi a nyitott tippek meccseinek kezdését, hogy másnap tudja, melyik napot kell kérni. */
    fun remember(context: Context) {
        val open = wanted(context).map { it.first }.toSet()
        if (open.isEmpty()) return
        val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val known = prefs.all.keys
        val e = prefs.edit()
        var changed = false
        open.forEach { id ->
            val at = KickoffClock.get(id) ?: return@forEach
            if (prefs.getLong("m:$id", 0L) != at) { e.putLong("m:$id", at); changed = true }
        }
        known.filter { it.startsWith("m:") && it.drop(2) !in open }.forEach { e.remove(it); changed = true }
        if (changed) e.apply()
    }

    /** (meccs azonosítója, a szelvény feladása) minden nyitott tipphez. */
    private fun wanted(context: Context): List<Pair<String, Long>> =
        SlipStore(context).slips().filter { it.status == SlipStatus.OPEN }.flatMap { s -> s.legs.filter { it.won == null && !it.matchId.startsWith("scan-") }.map { it.matchId to s.createdAt } }

    /** Igaz, ha legalább egy tipp lezárult. */
    suspend fun run(context: Context): Boolean {
        val app = context.applicationContext
        if (!one.tryLock()) return false
        try {
            val open = wanted(app)
            if (open.isEmpty() || ApiPreferences(app).statpalApiKey.isBlank() || ApiUsageStats.overBudget(app)) return false
            remember(app)
            val prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            val now = System.currentTimeMillis()
            val days = CloseDays.due(open.map { (id, placed) -> CloseDays.Leg(KickoffClock.get(id) ?: prefs.getLong("m:$id", 0L).takeIf { it > 0 }, placed) }, now) { prefs.getLong("d:$it", 0L) }
            var closed = false
            for (day in days) {
                if (ApiUsageStats.overBudget(app)) break
                prefs.edit().putLong("d:" + CloseDays.dateOf(now, day), now).apply()
                try {
                    val list = withContext(Dispatchers.IO) {
                        val r = repository ?: MatchRepository(AppDatabase.getDatabase(app).matchDao(), ApiPreferences(app)).also { repository = it }
                        ApiCallBreakdown.tag("Szelvény lezárása") { r.fetchMatchesForDay(day, forceRefresh = true) }
                    }
                    remember(app)
                    val store = SlipStore(app)
                    if (store.settleFrom(list)) closed = true
                    if (SlipFacts.collect(app, store, list) && store.settleFrom(list)) closed = true
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    AppLog.warn("SlipCloser", e)
                }
            }
            // A régi napok időbélyegei ne gyűljenek
            val old = prefs.all.filter { it.key.startsWith("d:") && now - ((it.value as? Long) ?: 0L) > 9 * 86_400_000L }.keys
            if (old.isNotEmpty()) prefs.edit().apply { old.forEach { remove(it) } }.apply()
            return closed
        } finally {
            one.unlock()
        }
    }
}
