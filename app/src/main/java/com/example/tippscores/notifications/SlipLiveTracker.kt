package com.example.tippscores.notifications

import com.example.tippscores.data.local.AppLog
import android.content.Context
import com.example.tippscores.data.local.ApiPreferences
import com.example.tippscores.data.local.ApiUsageStats
import com.example.tippscores.data.local.SlipStatus
import com.example.tippscores.data.local.SlipStore
import com.example.tippscores.data.model.Match
import com.example.tippscores.data.remote.NetworkModule
import com.example.tippscores.data.remote.StatpalMatchItem
import com.example.tippscores.domain.LegLive
import com.example.tippscores.domain.SlipLive
import java.util.Locale

/**
 * Élő szelvénykövető (a 15 percenkénti GoalCheckWorkerből): a nyitott szelvények meccseit
 * követi, és egyszer értesít, ha egy láb véglegesen bejött / elbukott, illetve ha a szelvény lezárult.
 */
object SlipLiveTracker {

    private const val STATE_PREFS = "tippscores_slip_live"
    private const val DAILY_GAP_MS = 60 * 60 * 1000L
    private val FINISHED = setOf("FT", "AET", "PEN", "AP", "FINISHED")

    private data class Score(val home: Int, val away: Int, val finished: Boolean, val status: String = "")

    suspend fun run(context: Context) {
        val appContext = context.applicationContext
        val prefs = ApiPreferences(appContext)
        val store = SlipStore(appContext)

        val open = store.slips().filter { it.status == SlipStatus.OPEN }
        if (open.isEmpty()) return

        val key = prefs.statpalApiKey.trim()
        if (key.isEmpty()) return
        if (ApiUsageStats.overBudget(appContext)) return

        val state = appContext.getSharedPreferences(STATE_PREFS, Context.MODE_PRIVATE)
        val notified = HashSet(state.getStringSet("notified", emptySet()).orEmpty())

        val wanted = open.flatMap { slip -> slip.legs.filter { it.won == null }.map { it.matchId } }.toSet()
        if (wanted.isEmpty()) return

        val scores = HashMap<String, Score>()
        val names = HashMap<String, Pair<String, String>>()
        val postponed = HashSet<String>()

        // StatPal-azonosító → a rá hivatkozó lábak (saját azonosító, csapatok). Ugyanazt az azonosítót a hírfolyam
        // más meccsnek is kiadhatja, ezért a csapatneveknek is egyezniük kell.
        val byFeed = open.flatMap { slip -> slip.legs.filter { it.won == null } }
            .groupBy { com.example.tippscores.domain.MatchIds.feedId(it.matchId) }

        fun absorb(items: List<StatpalMatchItem>) {
            items.forEach { m ->
                val feed = m.mainId?.takeIf { it.isNotBlank() } ?: return@forEach
                val hn = m.home?.name.orEmpty()
                val an = m.away?.name.orEmpty()
                val ids = byFeed[feed].orEmpty()
                    .filter { NotifyScope.sameTeams(it.homeTeam, it.awayTeam, hn, an) }
                    .map { it.matchId }.distinct()
                ids.forEach { id ->
                    if (SlipStore.isCalledOff(m.status)) {
                        postponed += id
                        names[id] = hn to an
                    } else {
                        val h = m.home?.goals?.toIntOrNull()
                        val a = m.away?.goals?.toIntOrNull()
                        if (h != null && a != null) {
                            val status = m.status?.trim()?.uppercase().orEmpty()
                            scores[id] = Score(h, a, status in FINISHED, status)
                            names[id] = hn to an
                        }
                    }
                }
            }
        }

        val live = NetworkModule.statpalApi.getLiveMatches(key)
        absorb(live.data?.leagues.orEmpty().flatMap { it.matches.orEmpty() })

        // A lezárult meccsek a napi listából derülnek ki (óránként legfeljebb egyszer kérjük le)
        val missing = wanted.filter { it !in scores || scores[it]?.finished == false }
        val lastDaily = state.getLong("last_daily", 0L)
        if (missing.any { it !in scores } && System.currentTimeMillis() - lastDaily >= DAILY_GAP_MS) {
            state.edit().putLong("last_daily", System.currentTimeMillis()).apply()
            for (offset in intArrayOf(0, -1)) {
                try {
                    val daily = NetworkModule.statpalApi.getDailyMatches(offset, key)
                    absorb(daily.data?.leagues.orEmpty().flatMap { it.matches.orEmpty() })
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (e: Exception) {
                    AppLog.warn("SlipLiveTracker", e)
                }
                if (wanted.all { it in scores }) break
            }
        }

        val notifyOn = prefs.slipNotify

        // Elhalasztott vagy törölt meccs: a láb érvénytelen (1,00 szorzó, nyertnek számít), egyszer értesít
        if (postponed.isNotEmpty()) {
            open.forEach { slip ->
                slip.legs.filter { it.won == null && it.matchId in postponed }.forEach { leg ->
                    store.setLegVoid(slip.id, leg.matchId, true)
                    val k = "void:${slip.id}:${leg.matchId}"
                    if (notifyOn && k !in notified) {
                        notified.add(k)
                        val n = names[leg.matchId]
                        NotificationHelper.showReminderNotification(
                            appContext, 9600 + (k.hashCode() and 0xFFFF),
                            "↩ Elhalasztott meccs a szelvényeden",
                            "${n?.first ?: leg.homeTeam} – ${n?.second ?: leg.awayTeam}\n" +
                                "A láb 1,00 szorzóval nyertnek számít. A szelvényen visszavonható."
                        )
                    }
                }
            }
        }

        // Végleges láb-állapotok értesítése
        if (notifyOn) {
            open.forEach { slip ->
                slip.legs.filter { it.won == null }.forEach { leg ->
                    val sc = scores[leg.matchId] ?: return@forEach
                    val st = SlipLive.state(leg.market, leg.outcome, sc.home, sc.away, sc.finished) ?: return@forEach
                    if (!st.definitive) return@forEach
                    // Ha egy meccsre több tipp is van a szelvényen, mindegyik külön szól
                    val k = "leg:${slip.id}:${leg.matchId}:${st.name}" + (if (slip.legs.count { it.matchId == leg.matchId } > 1) ":${leg.outcome}" else "")
                    if (k in notified) return@forEach
                    notified.add(k)

                    val n = names[leg.matchId]
                    val title = if (st == LegLive.WON) "✅ Bejött egy tipp a szelvényeden" else "❌ Elbukott egy tipp a szelvényeden"
                    val text = "${n?.first ?: leg.homeTeam} ${sc.home}–${sc.away} ${n?.second ?: leg.awayTeam}\n" +
                        "${leg.label} @ ${String.format(Locale.US, "%.2f", leg.odd)}" +
                        (if (st == LegLive.LOST && leg.market == com.example.tippscores.domain.BetMarkets.BUILDER) {
                            com.example.tippscores.domain.BetMarkets
                                .impossibleParts(leg.outcome, sc.home, sc.away, leg.homeTeam, leg.awayTeam)
                                .takeIf { it.isNotEmpty() }
                                ?.let { "\nElbukott rész: " + it.joinToString("; ") } ?: ""
                        } else "") +
                        if (st == LegLive.LOST) "\nA szelvény így már nem nyerhet." else ""
                    NotificationHelper.showReminderNotification(
                        appContext, 9600 + (k.hashCode() and 0xFFFF), title, text
                    )
                }
            }
        }

        // Esélyváltozás-értesítés: ha egy élő szelvény esélye legalább 20 százalékponttal változik
        if (notifyOn) {
            try {
                chanceAlerts(appContext, open, scores, names, state)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }

        // Lezárt meccsek beírása a szelvényekbe
        val finishedMatches = scores.filter { it.value.finished }.map { (id, sc) ->
            val n = names[id]
            Match(
                id = id,
                leagueName = "",
                leagueCountry = "",
                homeTeam = n?.first.orEmpty(),
                homeTeamLogo = "",
                awayTeam = n?.second.orEmpty(),
                awayTeamLogo = "",
                homeScore = sc.home,
                awayScore = sc.away,
                status = "Vége",
                isLive = false,
                tipPrediction = null,
                tipConfidence = null
            )
        }
        val before = open.map { it.id }.toSet()
        val settledNow = finishedMatches.isNotEmpty() && store.settleFrom(finishedMatches)
        // Ami a végeredményből nem dönthető el (les, szabálytalanság), vagy napok óta nyitva maradt
        val caughtUp = com.example.tippscores.data.repository.SlipCloser.run(appContext)
        if ((settledNow || caughtUp) && notifyOn) {
            store.slips().filter { it.id in before && it.status != SlipStatus.OPEN && !it.isCashedOut }.forEach { slip ->
                val k = "slip:${slip.id}:${slip.status.name}"
                if (k in notified) return@forEach
                notified.add(k)
                fibNotice(appContext, slip, store.slips(), k)
                val money = String.format(Locale.US, "%,d", (slip.profit ?: -slip.stake.toDouble()).toInt())
                    .replace(',', ' ')
                if (slip.status == SlipStatus.WON) {
                    NotificationHelper.showReminderNotification(
                        appContext, 9600 + (k.hashCode() and 0xFFFF),
                        "🎉 Nyertes szelvény!",
                        "${slip.legs.size} tipp, szorzó ${String.format(Locale.US, "%.2f", slip.combinedOdd)}: +$money Ft"
                    )
                } else {
                    NotificationHelper.showReminderNotification(
                        appContext, 9600 + (k.hashCode() and 0xFFFF),
                        "Lezárult a szelvényed",
                        "${slip.legs.size} tipp: a szelvény nem jött be ($money Ft)"
                    )
                }
            }
        }

        // Az értesítés-memória ne nőjön a végtelenségig
        val trimmed = if (notified.size > 300) notified.toList().takeLast(200).toSet() else notified
        state.edit().putStringSet("notified", trimmed).apply()
    }

    /** Fibonacci-sorozathoz tartozó szelvény lezárult: jelzi az új szintet és a következő tétet. */
    private fun fibNotice(
        app: Context,
        slip: com.example.tippscores.data.local.Slip,
        all: List<com.example.tippscores.data.local.Slip>,
        key: String
    ) {
        try {
            val cfg = com.example.tippscores.data.local.FibStore(app).all()
                .firstOrNull { com.example.tippscores.domain.FibSeries.matches(slip, it.label) } ?: return
            val st = com.example.tippscores.domain.FibSeries.replay(all, cfg)
            val adv = com.example.tippscores.domain.FibSeries.advice(st, cfg, null)
            val won = slip.status == SlipStatus.WON
            val next = (if (adv.recovery) "legalább " else "") +
                com.example.tippscores.domain.FibSeries.money(adv.stake.toDouble())
            NotificationHelper.showReminderNotification(
                app, 9700 + (key.hashCode() and 0xFFF),
                "🔢 #${cfg.label}: " + (if (won) "nyert" else "vesztett"),
                (if (won) "Vissza az 1. szintre" else "${st.level}. szint") + ", következő tét: $next" +
                    (adv.warning?.let { "\n$it" } ?: "")
            )
        } catch (_: Exception) {
        }
    }

    private val MINUTE_RE = Regex("^\\d{1,3}(\\+\\d{1,2})?'?$")

    private fun isLiveStatus(status: String): Boolean =
        MINUTE_RE.matches(status.trim()) || status.trim() == "HT"

    /**
     * Élő szelvény esélyváltozása: az élő állásból számolt esély (SlipLiveInsights) alapján értesít, ha az
     * utolsó értesített (vagy első látott) értékhez képest legalább 20 százalékpont az eltérés, szelvényenként
     * legfeljebb 30 percenként. Magas esélynél a becsült cash-out is szerepel.
     */
    private fun chanceAlerts(
        app: Context,
        open: List<com.example.tippscores.data.local.Slip>,
        scores: Map<String, Score>,
        names: Map<String, Pair<String, String>>,
        state: android.content.SharedPreferences
    ) {
        val liveMatches = scores.filter { !it.value.finished && isLiveStatus(it.value.status) }.map { (id, sc) ->
            val n = names[id]
            Match(
                id = id,
                leagueName = "",
                leagueCountry = "",
                homeTeam = n?.first.orEmpty(),
                homeTeamLogo = "",
                awayTeam = n?.second.orEmpty(),
                awayTeamLogo = "",
                homeScore = sc.home,
                awayScore = sc.away,
                status = if (sc.status == "HT") "HT" else sc.status,
                isLive = true,
                tipPrediction = null,
                tipConfidence = null
            )
        }
        if (liveMatches.isEmpty()) return

        val now = System.currentTimeMillis()
        val editor = state.edit()
        open.filter { !it.isSystem && !it.isCashedOut }.forEach { slip ->
            if (slip.legs.none { leg -> leg.won == null && liveMatches.any { it.id == leg.matchId } }) return@forEach
            val insight = com.example.tippscores.domain.SlipLiveInsights.compute(slip, liveMatches)
            val chance = insight.chance ?: return@forEach
            val keyChance = "chance:${slip.id}"
            val keyAt = "chance_at:${slip.id}"
            val last = state.getFloat(keyChance, -1f)
            if (last < 0f) {
                editor.putFloat(keyChance, chance.toFloat())
                return@forEach
            }
            val delta = chance - last
            val lastAt = state.getLong(keyAt, 0L)
            if (kotlin.math.abs(delta) < 0.20 || now - lastAt < 30 * 60_000L) return@forEach

            editor.putFloat(keyChance, chance.toFloat())
            editor.putLong(keyAt, now)

            val up = delta > 0
            val title = (if (up) "📈 Nőtt a szelvényed esélye: " else "📉 Esett a szelvényed esélye: ") +
                "${(last * 100).toInt()}% → ${(chance * 100).toInt()}%"
            val lines = ArrayList<String>()
            insight.criticalIndex?.let { ci ->
                val leg = slip.legs.getOrNull(ci)
                val info = insight.legs.getOrNull(ci)
                if (leg != null) {
                    lines += "🔑 Kritikus láb: ${leg.homeTeam} – ${leg.awayTeam}" +
                        (info?.need?.let { " • $it" } ?: "")
                }
            }
            if (chance >= 0.7) {
                val states = com.example.tippscores.ui.components.legNowStates(slip, liveMatches)
                com.example.tippscores.domain.CashOut.estimate(slip, states)?.let { cash ->
                    lines += "💰 Becsült cash-out: " +
                        String.format(Locale.US, "%,d", cash.toInt()).replace(',', ' ') + " Ft"
                }
            }
            NotificationHelper.showReminderNotification(
                app, 9600 + (keyChance.hashCode() and 0xFFFF), title, lines.joinToString("\n").ifEmpty { "Élő meccsek változtak a szelvényeden." }
            )
        }
        editor.apply()
    }
}
