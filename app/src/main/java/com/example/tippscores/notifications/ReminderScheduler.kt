package com.example.tippscores.notifications

import com.example.tippscores.data.local.AppLog
import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import com.example.tippscores.data.local.ApiPreferences
import com.example.tippscores.data.model.Match
import org.json.JSONArray
import org.json.JSONObject
import java.util.Calendar

/**
 * Meccs előtti emlékeztetők: a kedvenc meccsekre és a követett csapatok meccseire
 * a kezdés előtt N perccel (alapból 15) értesítést ütemez az AlarmManagerrel.
 *
 * Az ütemezett emlékeztetőket elmentjük, így a telefon újraindítása után is
 * visszaállíthatók (BootReceiver).
 */
object ReminderScheduler {

    private const val PREFS = "tippscores_reminders"
    private const val KEY_ENTRIES = "entries"

    private val timeRegex = Regex("""^(\d{1,2}):(\d{2})$""")

    private class Entry(
        val matchId: String,
        val triggerAt: Long,
        val title: String,
        val text: String
    )

    /**
     * Összeveti a megjelenített nap meccseit az ütemezett emlékeztetőkkel.
     *
     * @param dayOffset a megjelenített nap a mai naphoz képest (0 = ma)
     */
    @Synchronized
    fun sync(context: Context, matches: List<Match>, dayOffset: Int) {

        val appContext = context.applicationContext
        val prefs = ApiPreferences(appContext)

        if (!prefs.reminderEnabled) {
            cancelAll(appContext)
            return
        }

        val leadMs = prefs.reminderMinutes.coerceIn(1, 240) * 60_000L
        val now = System.currentTimeMillis()

        val day = Calendar.getInstance().apply {
            add(Calendar.DAY_OF_YEAR, dayOffset)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }

        val entries = load(appContext).toMutableMap()
        var changed = false

        matches.forEach { match ->

            val relevant = match.isFavorite || match.isHomeTeamFollowed || match.isAwayTeamFollowed
            val kickoff = kickoffMillis(match, day)
            val existing = entries[match.id]

            if (!relevant || kickoff == null) {
                // Már nem kedvenc / elkezdődött / nincs időpont: az emlékeztető törölhető.
                if (existing != null) {
                    cancel(appContext, existing)
                    entries.remove(match.id)
                    changed = true
                }
                return@forEach
            }

            val trigger = kickoff - leadMs

            // Az időpont már elmúlt: újat nem ütemezünk. Egy már ütemezett, de késve
            // kézbesített (Doze) emlékeztetőt viszont békénhagyunk, magától elsül.
            if (trigger <= now) return@forEach

            if (existing == null || existing.triggerAt != trigger) {

                val entry = Entry(
                    matchId = match.id,
                    triggerAt = trigger,
                    title = "⏰ ${leadLabel(prefs.reminderMinutes)} múlva: ${match.homeTeam} – ${match.awayTeam}",
                    text = "${match.leagueName} • kezdés: ${match.status}"
                )
                schedule(appContext, entry)
                entries[match.id] = entry
                changed = true
            }
        }

        if (changed) save(appContext, entries.values)
    }

    /**
     * Fibonacci-szelvény meccsének kezdése előtt 15 perccel emlékeztet. A kulcs „fib-” előtagú,
     * így a kedvenc-szinkron nem törli. Igaz, ha sikerült ütemezni.
     */
    @Synchronized
    fun scheduleFib(context: Context, match: Match, dayOffset: Int, label: String, stake: Int): Boolean {
        val appContext = context.applicationContext
        val day = Calendar.getInstance().apply {
            add(Calendar.DAY_OF_YEAR, dayOffset)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val kickoff = kickoffMillis(match, day) ?: return false
        val trigger = kickoff - 15 * 60_000L
        if (trigger <= System.currentTimeMillis()) return false
        val entry = Entry(
            matchId = "fib-" + match.id,
            triggerAt = trigger,
            title = "🔢 #$label: 15 perc múlva kezdődik",
            text = "${match.homeTeam} – ${match.awayTeam} • tét: $stake Ft • kezdés: ${match.status}"
        )
        schedule(appContext, entry)
        val entries = load(appContext).toMutableMap()
        entries[entry.matchId] = entry
        save(appContext, entries.values)
        return true
    }

    /**
     * Az Esti műsor emlékeztetői: a kijelölt meccsek előtt 10 perccel szól, a kivetteket törli. A kulcs „est-” előtagú,
     * így a kedvenc-szinkron nem nyúl hozzá. Visszaadja, hány emlékeztető él.
     */
    @Synchronized
    fun syncEvening(context: Context, matches: List<Match>): Int {
        val appContext = context.applicationContext
        val now = System.currentTimeMillis()
        val day = Calendar.getInstance()
        val entries = load(appContext).toMutableMap()
        entries.values.filter { it.matchId.startsWith("est-") }.forEach {
            cancel(appContext, it)
            entries.remove(it.matchId)
        }
        var count = 0
        matches.forEach { match ->
            val kickoff = kickoffMillis(match, day)
            if (kickoff != null && kickoff - 10 * 60_000L > now) {
                val entry = Entry(
                    matchId = "est-" + match.id,
                    triggerAt = kickoff - 10 * 60_000L,
                    title = "📺 10 perc múlva: ${match.homeTeam} – ${match.awayTeam}",
                    text = "Az esti műsorodból • ${match.leagueName} • kezdés: ${match.status}"
                )
                schedule(appContext, entry)
                entries[entry.matchId] = entry
                count++
            }
        }
        save(appContext, entries.values)
        return count
    }

    /** Minden ütemezett emlékeztető törlése (pl. kikapcsoláskor). */
    @Synchronized
    fun cancelAll(context: Context) {
        val appContext = context.applicationContext
        val entries = load(appContext)
        if (entries.isEmpty()) return
        entries.values.forEach { cancel(appContext, it) }
        save(appContext, emptyList())
    }

    /** A telefon újraindítása után visszaállítja a még jövőbeli emlékeztetőket. */
    @Synchronized
    fun restoreAfterBoot(context: Context) {
        val appContext = context.applicationContext
        if (!ApiPreferences(appContext).reminderEnabled) return

        val now = System.currentTimeMillis()
        val future = load(appContext).values.filter { it.triggerAt > now }
        future.forEach { schedule(appContext, it) }
        save(appContext, future)
    }

    /** Az emlékeztető elsült: kivesszük a nyilvántartásból és megmutatjuk az értesítést. */
    @Synchronized
    fun onFired(context: Context, matchId: String, title: String, text: String) {
        val appContext = context.applicationContext

        val entries = load(appContext).toMutableMap()
        entries.remove(matchId)
        save(appContext, entries.values)

        // Ha az app épp nyitva van, akkor is jelezzük: ez egy időzített emlékeztető.
        NotificationHelper.showReminderNotification(
            context = appContext,
            notificationId = (matchId.hashCode() and 0x3FFFFFFF) + 6,
            title = title,
            text = text
        )
    }

    // ------------------------------------------------------------

    private fun kickoffMillis(match: Match, day: Calendar): Long? {
        if (match.isLive) return null

        val m = timeRegex.find(match.status.trim()) ?: return null
        val hour = m.groupValues[1].toIntOrNull() ?: return null
        val minute = m.groupValues[2].toIntOrNull() ?: return null
        if (hour > 23 || minute > 59) return null

        val kickoff = day.clone() as Calendar
        kickoff.set(Calendar.HOUR_OF_DAY, hour)
        kickoff.set(Calendar.MINUTE, minute)
        kickoff.set(Calendar.SECOND, 0)
        kickoff.set(Calendar.MILLISECOND, 0)
        return kickoff.timeInMillis
    }

    private fun leadLabel(minutes: Int): String =
        if (minutes % 60 == 0) "${minutes / 60} óra" else "$minutes perc"

    private fun pendingIntent(context: Context, entry: Entry): PendingIntent {
        val intent = Intent(context, ReminderReceiver::class.java).apply {
            putExtra(ReminderReceiver.EXTRA_MATCH_ID, entry.matchId)
            putExtra(ReminderReceiver.EXTRA_TITLE, entry.title)
            putExtra(ReminderReceiver.EXTRA_TEXT, entry.text)
        }
        return PendingIntent.getBroadcast(
            context,
            entry.matchId.hashCode(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun schedule(context: Context, entry: Entry) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val pending = pendingIntent(context, entry)

        try {
            val exactAllowed =
                Build.VERSION.SDK_INT < Build.VERSION_CODES.S || alarmManager.canScheduleExactAlarms()

            if (exactAllowed) {
                alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, entry.triggerAt, pending)
            } else {
                alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, entry.triggerAt, pending)
            }
        } catch (e: SecurityException) {
            alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, entry.triggerAt, pending)
        }
    }

    private fun cancel(context: Context, entry: Entry) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        alarmManager.cancel(pendingIntent(context, entry))
    }

    private fun load(context: Context): Map<String, Entry> {
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_ENTRIES, null) ?: return emptyMap()

        return try {
            val array = JSONArray(raw)
            (0 until array.length()).mapNotNull { index ->
                val o = array.optJSONObject(index) ?: return@mapNotNull null
                Entry(
                    matchId = o.getString("id"),
                    triggerAt = o.getLong("at"),
                    title = o.getString("title"),
                    text = o.getString("text")
                )
            }.associateBy { it.matchId }
        } catch (e: Exception) {
            AppLog.warn("ReminderScheduler", e)
            emptyMap()
        }
    }

    private fun save(context: Context, entries: Collection<Entry>) {
        val array = JSONArray()
        entries.forEach {
            array.put(
                JSONObject()
                    .put("id", it.matchId)
                    .put("at", it.triggerAt)
                    .put("title", it.title)
                    .put("text", it.text)
            )
        }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_ENTRIES, array.toString())
            .apply()
    }
}
