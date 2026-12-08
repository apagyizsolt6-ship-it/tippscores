package com.example.tippscores.notifications

import com.example.tippscores.data.local.AppLog
import android.content.Context
import com.example.tippscores.domain.ValueScan
import com.example.tippscores.domain.ValueTier
import com.example.tippscores.domain.ValueTip
import com.google.gson.Gson
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Értesítések a háttérben futó keresés után:
 *  - 💎 új ERŐS tipp jelent meg (naponta egy tippről legfeljebb egyszer),
 *  - ⏳ elszállt a lehetőség: egy korábban jelzett tippnél már nem látszik érték.
 */
object StrongTipAlerts {

    private const val PREFS = "tippscores_strong_alerts"
    private const val KEY = "state"
    private const val NEW_TIP_ID = 9800
    private const val GONE_TIP_ID = 9801

    private const val MIN_CONFIDENCE = 78
    private const val MIN_EDGE = 0.06
    private const val MAX_PER_RUN = 3

    /** Egy jelzett tipp a megjelenítéshez szükséges adatokkal. */
    private data class Alerted(
        val label: String = "",
        val pick: String = "",
        val odd: Double = 0.0
    )

    private data class State(
        val day: String = "",
        val alerted: MutableMap<String, Alerted> = LinkedHashMap(),
        val gone: MutableSet<String> = LinkedHashSet()
    )

    private val gson = Gson()

    fun process(context: Context, scan: ValueScan) {
        val app = context.applicationContext
        val prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val today = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())

        var state = load(prefs)
        if (state.day != today) state = State(day = today)

        val currentKeys = HashSet<String>()
        scan.tips.forEach { currentKeys += it.key }

        // 1. Új, erős tippek
        val fresh = scan.tips
            .filter {
                it.tier == ValueTier.STRONG &&
                    it.confidence >= MIN_CONFIDENCE &&
                    it.edge >= MIN_EDGE &&
                    it.key !in state.alerted
            }
            .sortedByDescending { it.rank }
            .take(MAX_PER_RUN)

        // 2. Elszállt lehetőségek: korábban jelzett, a keresés által most is vizsgált meccs,
        //    de a tipp már nem szerepel az értékes tippek között.
        //    (Ha a lista tele van, a kiesés lehet pusztán a lista vágása: ilyenkor nem jelzünk.)
        val vanished = if (scan.tips.size < 40) {
            state.alerted.entries.filter { (key, _) ->
                key !in state.gone &&
                    key !in currentKeys &&
                    key.substringBefore('|') in scan.scannedMatchIds
            }
        } else {
            emptyList()
        }

        if (fresh.isNotEmpty()) {
            val title = if (fresh.size == 1) {
                "💎 Erős tipp: ${fresh[0].homeTeam} – ${fresh[0].awayTeam}"
            } else {
                "💎 ${fresh.size} új erős tipp"
            }
            val text = fresh.joinToString("\n") { tip ->
                "• ${tip.homeTeam} – ${tip.awayTeam}: ${pickLabel(tip)} @ " +
                    String.format(Locale.US, "%.2f", tip.odd) +
                    " (megbízhatóság ${tip.confidence}, +${Math.round(tip.edge * 100)}%)"
            }
            NotificationHelper.showReminderNotification(
                app,
                NEW_TIP_ID,
                title,
                text,
                SlipDraftReceiver.action(app, NEW_TIP_ID, fresh)
            )

            fresh.forEach { tip ->
                state.alerted[tip.key] = Alerted(
                    label = "${tip.homeTeam} – ${tip.awayTeam}",
                    pick = pickLabel(tip),
                    odd = tip.odd
                )
            }
        }

        if (vanished.isNotEmpty()) {
            val text = vanished.joinToString("\n") { (_, info) ->
                "• ${info.label}: ${info.pick} (jelzéskor " +
                    String.format(Locale.US, "%.2f", info.odd) + ") – már nem látszik érték"
            }
            NotificationHelper.showReminderNotification(
                app,
                GONE_TIP_ID,
                "⏳ Elszállt a lehetőség",
                text
            )
            vanished.forEach { state.gone += it.key }
        }

        if (fresh.isNotEmpty() || vanished.isNotEmpty()) save(prefs, state)
    }

    private fun pickLabel(tip: ValueTip): String = when {
        tip.market.contains("1X2") -> when (tip.outcome) {
            "Hazai" -> "${tip.homeTeam} nyer"
            "Vendég" -> "${tip.awayTeam} nyer"
            else -> "Döntetlen"
        }
        tip.market.contains("Gólok") -> tip.outcome
        else -> "Mindkét csapat szerez gólt: ${tip.outcome}"
    }

    private fun load(prefs: android.content.SharedPreferences): State {
        val raw = prefs.getString(KEY, null) ?: return State()
        return try {
            gson.fromJson(raw, State::class.java) ?: State()
        } catch (e: Exception) {
            AppLog.warn("StrongTipAlerts", e)
            State()
        }
    }

    private fun save(prefs: android.content.SharedPreferences, state: State) {
        prefs.edit().putString(KEY, gson.toJson(state)).apply()
    }
}
