package com.example.tippscores.push

import android.content.Context
import com.example.tippscores.data.local.ApiPreferences
import com.example.tippscores.data.local.AppLog
import com.example.tippscores.notifications.AppForeground
import com.example.tippscores.notifications.EventKind
import com.example.tippscores.notifications.MyMatches
import com.example.tippscores.notifications.NotificationHelper
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** A szerver push-üzenetéből ugyanolyan értesítést készít, mint a helyi gólellenőrzés. */
object PushReceiver {

    fun handle(context: Context, data: Map<String, String>) {
        val app = context.applicationContext
        if (!PushPrefs(app).enabled) return
        val title = data["title"].orEmpty()
        var body = data["body"].orEmpty()
        if (title.isBlank()) return

        val type = data["type"].orEmpty()
        val force = data["force"] == "1" || type == "test"
        // Nyitott appnál a gólsáv és a rezgés jelez (mint a helyi ellenőrzésnél)
        if (AppForeground.inForeground && !force) return

        // A szerver csak azonosító alapján küld; a StatPal azonosítója viszont más meccsé is lehet. Ezért itt is
        // ellenőrizzük: a te meccsed-e (kedvenc / kitűzött / szelvényen élő tipp, mindkét csapat neve a szövegben),
        // vagy a kedvenc csapatodé. Ha egyik sem, nem jelenik meg.
        if (!force) {
            val ok = try {
                com.example.tippscores.notifications.NotifyScope.build(app).mentions("$title $body") || mentionsFavoriteTeam(app, "$title $body")
            } catch (e: Exception) {
                AppLog.warn("PushReceiver", e)
                true
            }
            if (!ok) return
        }

        if (type == "test") {
            body += "  " + SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date())
        }

        val id = data["notif_id"]?.toIntOrNull() ?: (title.hashCode() and 0x3FFFFFFF)
        val mine = try {
            MyMatches.note(app, "$title $body")
        } catch (e: Exception) {
            AppLog.warn("PushReceiver", e)
            null
        }
        val kind = MyMatches.kindFor(
            app, title, body,
            fallback = if (isFavoriteEvent(app, title, body)) EventKind.FAV else NotificationHelper.kindFromTitle(title)
        )

        NotificationHelper.showGoalNotification(
            context = app,
            notificationId = id,
            title = if (mine != null && mine.startsWith("🎟")) "🎟 $title" else title,
            text = if (mine != null) "$body\n$mine" else body,
            kind = kind
        )
    }

    private fun mentionsFavoriteTeam(context: Context, text: String): Boolean {
        val low = text.lowercase()
        return ApiPreferences(context).favoriteTeamNames.any { t ->
            t.isNotBlank() && (low.contains(t.lowercase()) ||
                low.contains(com.example.tippscores.data.localization.TeamNames.display(t).lowercase()))
        }
    }

    /** Kedvenc csapat gólja, visszavont gólja, piros lapja vagy a meccs vége: saját hang/rezgés. */
    private fun isFavoriteEvent(context: Context, title: String, text: String): Boolean {
        return try {
            val relevant = title.contains("⚽") || title.contains("🟥") || title.contains("❌") || title.contains("🏁")
            if (!relevant) return false
            val teams = ApiPreferences(context).favoriteTeamNames
            if (teams.isEmpty()) return false
            val low = text.lowercase()
            teams.any { t ->
                t.isNotBlank() && (low.contains(t.lowercase()) ||
                    low.contains(com.example.tippscores.data.localization.TeamNames.display(t).lowercase()))
            }
        } catch (e: Exception) {
            AppLog.warn("PushReceiver", e)
            false
        }
    }
}
