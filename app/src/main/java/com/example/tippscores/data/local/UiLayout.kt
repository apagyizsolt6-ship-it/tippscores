package com.example.tippscores.data.local

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** Egy kapcsolható felületi elem: kulcs + megjelenő név. */
data class UiItem(val key: String, val label: String)

/** Egy csoport (fül) kapcsolható elemekkel. */
data class UiGroup(val title: String, val items: List<UiItem>)

/**
 * A felület testreszabása: az elrejtett elemek kulcsai. Alapból semmi sincs elrejtve (= az "Alap" nézet).
 * A halmaz Compose-állapot, így a változás azonnal látszik; a tárolás SharedPreferences-ben történik.
 */
object UiLayout {
    private const val PREFS = "tippscores_ui_layout"
    private const val KEY = "hidden"

    var hidden: Set<String> by mutableStateOf(emptySet())
        private set
    private var loaded = false

    fun ensureLoaded(context: Context) {
        if (loaded) return
        loaded = true
        hidden = try {
            context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .getString(KEY, "").orEmpty().split("|").filter { it.isNotEmpty() }.toSet()
        } catch (_: Exception) {
            emptySet()
        }
    }

    fun visible(key: String): Boolean = key !in hidden

    fun set(context: Context, key: String, visible: Boolean) =
        replace(context, if (visible) hidden - key else hidden + key)

    fun replace(context: Context, newHidden: Set<String>) {
        hidden = newHidden
        try {
            context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit().putString(KEY, newHidden.joinToString("|")).apply()
        } catch (_: Exception) {
        }
    }

    // ---- Kulcsok ----
    const val HDR_DATE = "hdr_date"
    const val HDR_UPDATED = "hdr_updated"
    const val HDR_REFRESH = "hdr_refresh"
    const val HDR_COLLAPSE = "hdr_collapse"
    const val HDR_CALENDAR = "hdr_calendar"
    const val DATE_STRIP = "date_strip"
    const val LIST_TABS = "list_tabs"
    const val STATUS_CHIPS = "status_chips"
    const val SAVED_VIEWS = "saved_views"
    const val SEARCH = "search"
    const val SUMMARY_CARD = "summary_card"
    const val NAV_LIVE = "nav_live"
    const val NAV_SLIP = "nav_slip"
    const val NAV_TIPS = "nav_tips"
    const val NAV_DASH = "nav_dash"
    const val NAV_STATS = "nav_stats"
    const val SLIP_BANKROLL = "slip:💰 Bankroll"
    const val SLIP_OPEN = "slip_open"
    const val SLIP_HISTORY = "slip_history"
    const val SLIP_TOOLS = "slip_tools"

    private fun card(prefix: String, vararg titles: String) =
        titles.map { UiItem("$prefix:$it", it) }

    val groups: List<UiGroup> = listOf(
        UiGroup("⚽ Meccslista – fejléc", listOf(
            UiItem(HDR_DATE, "Dátum a fejlécben"),
            UiItem(HDR_UPDATED, "„Frissítve” sor"),
            UiItem(HDR_REFRESH, "Frissítés gomb"),
            UiItem(HDR_COLLAPSE, "Mind összecsuk / kinyit gomb"),
            UiItem(HDR_CALENDAR, "Naptár gomb")
        )),
        UiGroup("⚽ Meccslista – lista fölött", listOf(
            UiItem(DATE_STRIP, "Napválasztó sáv"),
            UiItem(LIST_TABS, "Összes / Kedvencek / Bajnokságok"),
            UiItem(STATUS_CHIPS, "Szűrőgombok (Élő, Hamarosan…)"),
            UiItem(SAVED_VIEWS, "Mentett nézetek"),
            UiItem(SEARCH, "Keresősáv"),
            UiItem(SUMMARY_CARD, "Dátum / meccsszám kártya")
        )),
        UiGroup("🔻 Alsó sáv", listOf(
            UiItem(NAV_LIVE, "Élő"),
            UiItem(NAV_SLIP, "Szelvény"),
            UiItem(NAV_TIPS, "Tippek"),
            UiItem(NAV_DASH, "Áttekintő"),
            UiItem(NAV_STATS, "Statisztika")
        )),
        UiGroup("🎟 Szelvény fül", listOf(
            UiItem(SLIP_BANKROLL, "Bankroll"),
            UiItem(SLIP_OPEN, "Nyitott szelvények"),
            UiItem(SLIP_TOOLS, "Eszközök"),
            UiItem(SLIP_HISTORY, "Előzmények")
        ) + card("slip",
            "📊 Összesítés", "📓 Fogadási napló", "🧩 Fogadáskészítő statisztika", "📅 Profit naptár",
            "🏦 Fogadóirodák", "🏷 Címkék", "🏆 Ligák", "👕 Csapatok",
            "🧩 Mentett fogadáskészítő-kombók", "📌 Mentett sablonok")),
        UiGroup("📈 Statisztika fül", card("stats",
            "🤖 Bot", "🧪 Stratégia labor", "📅 Szezon adatok", "🎯 Esélyes tippek elemzése", "🎫 Szelvények",
            "💡 Tippek", "🧠 Modell", "⏪ Visszatesztelés", "📊 Teljesítmény", "🎛 Szűrőhangoló",
            "🔮 Mi lett volna, ha", "📈 CLV", "🗓 Havi összesítő", "🏦 Fogadóirodák", "💹 Tőkegörbe",
            "⚠ Kockázat", "😤 Tilt-figyelő", "📆 Éves riport", "🏆 Ligák pontossága",
            "🕘 Javaslat-előzmények", "ℹ Adatforrás", "🌍 Liga profilok"))
    )

    /** Előre elkészített nézetek: név -> az elrejtendő kulcsok. Az "Alap" mindent mutat. */
    val presets: List<Pair<String, Set<String>>> = listOf(
        "Alap (minden látszik)" to emptySet(),
        "Minimalista" to setOf(HDR_UPDATED, HDR_COLLAPSE, SAVED_VIEWS, SUMMARY_CARD, NAV_DASH, NAV_STATS),
        "Csak a lista" to setOf(
            HDR_UPDATED, HDR_COLLAPSE, HDR_CALENDAR,
            LIST_TABS, STATUS_CHIPS, SAVED_VIEWS, SUMMARY_CARD, NAV_DASH, NAV_STATS, NAV_TIPS
        )
    )

    fun isPreset(hiddenNow: Set<String>, preset: Set<String>) = hiddenNow == preset
}
