package com.example.tippscores.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import com.example.tippscores.R
import com.example.tippscores.data.local.ApiPreferences
import com.example.tippscores.data.local.AppDatabase
import com.example.tippscores.data.local.AppLog
import com.example.tippscores.data.local.TipStore
import com.example.tippscores.data.local.toMatch
import com.example.tippscores.data.localization.TeamNames
import com.example.tippscores.data.model.Match
import com.example.tippscores.domain.KickoffTime

/**
 * Kezdőképernyő widget: a kedvenc csapataid soron következő (vagy éppen élő) meccse.
 * Nem hív API-t: a meccslista legutóbbi mentett adatából dolgozik, és a lista frissülésekor újrarajzolja magát.
 */
class FavMatchWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(context: Context, manager: AppWidgetManager, appWidgetIds: IntArray) {
        val app = context.applicationContext
        val pending = goAsync()
        Thread {
            try {
                val views = build(app)
                for (id in appWidgetIds) manager.updateAppWidget(id, views)
            } catch (e: Exception) {
                AppLog.warn("FavMatchWidget", e)
            } finally {
                pending.finish()
            }
        }.start()
    }

    companion object {

        /** Háttérszálról vagy bárhonnan hívható: a saját szálán rajzol újra. */
        fun refresh(context: Context) {
            val app = context.applicationContext
            Thread {
                try {
                    val manager = AppWidgetManager.getInstance(app)
                    val ids = manager.getAppWidgetIds(ComponentName(app, FavMatchWidgetProvider::class.java))
                    if (ids.isEmpty()) return@Thread
                    val views = build(app)
                    for (id in ids) manager.updateAppWidget(id, views)
                } catch (e: Exception) {
                    AppLog.warn("FavMatchWidget", e)
                }
            }.start()
        }

        private fun involves(m: Match, teams: Set<String>): Boolean =
            m.homeTeam in teams || m.awayTeam in teams

        /** A kiemelendő meccs: élő > hamarosan kezdődő > legutóbb lejátszott. */
        internal fun pick(matches: List<Match>, teams: Set<String>): Pair<Match, String>? {
            val mine = matches.filter { involves(it, teams) }
            if (mine.isEmpty()) return null
            mine.firstOrNull { it.isLive }?.let { m ->
                return m to "🔴 Élő " + m.status
            }
            val upcoming = mine
                .mapNotNull { m -> KickoffTime.minutesUntilUtc(m.status)?.let { m to it } }
                .minByOrNull { it.second }
            if (upcoming != null) {
                return upcoming.first to ("⏰ " + KickoffTime.format(upcoming.second))
            }
            mine.firstOrNull { TipStore.isFinishedStatus(it.status) }?.let { m ->
                return m to "✅ Lejátszva"
            }
            return mine.first() to m_status(mine.first())
        }

        private fun m_status(m: Match): String = m.status

        private fun build(context: Context): RemoteViews {
            val views = RemoteViews(context.packageName, R.layout.widget_fav_match)
            val teams = try {
                ApiPreferences(context).favoriteTeamNames
            } catch (e: Exception) {
                AppLog.warn("FavMatchWidget", e)
                emptySet()
            }

            var title = "⭐ Kedvenc csapat"
            var line = if (teams.isEmpty()) "Jelölj meg kedvenc csapatot az appban." else "Ma nincs meccse a kedvenceidnek."
            var sub = ""
            try {
                if (teams.isNotEmpty()) {
                    val all = AppDatabase.getDatabase(context).matchDao()
                        .let { dao -> kotlinx.coroutines.runBlocking { dao.getAllMatchesSnapshot() } }
                        .map { it.toMatch() }
                    val picked = pick(all, teams)
                    if (picked != null) {
                        val (m, state) = picked
                        title = "⭐ " + (if (m.homeTeam in teams) TeamNames.display(m.homeTeam) else TeamNames.display(m.awayTeam))
                        line = TeamNames.display(m.homeTeam) + " – " + TeamNames.display(m.awayTeam)
                        val h = m.homeScore
                        val a = m.awayScore
                        sub = state + (if (h != null && a != null) "  ·  $h–$a" else "") + "\n" + m.leagueName
                    }
                }
            } catch (e: Exception) {
                AppLog.warn("FavMatchWidget", e)
            }
            views.setTextViewText(R.id.fav_title, title)
            views.setTextViewText(R.id.fav_line, line)
            views.setTextViewText(R.id.fav_sub, sub)

            context.packageManager.getLaunchIntentForPackage(context.packageName)?.apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }?.let { launch ->
                val pi = PendingIntent.getActivity(
                    context, 13, launch, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                views.setOnClickPendingIntent(R.id.fav_root, pi)
            }
            return views
        }
    }
}
