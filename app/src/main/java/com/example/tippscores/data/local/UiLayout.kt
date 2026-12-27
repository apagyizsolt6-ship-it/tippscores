package com.example.tippscores.data.local

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** Egy kapcsolható felületi elem: kulcs + megjelenő név. */
data class UiItem(val key: String, val label: String)

/** Egy csoport (fül) kapcsolható elemekkel. */
data class UiGroup(
    val title: String,
    val items: List<UiItem>,
    /** Ha meg van adva, a csoport elemei átrendezhetők (a Testreszabás gombbal / a Megjelenésben). */
    val scope: String? = null,
    /** A rendezhető csoport azon elemei, amelyek nem rejthetők el (csak mozgathatók). */
    val fixed: Set<String> = emptySet(),
    /** Mely fül(ek) „✎ Testreszabás” ablakában jelenik meg (vesszővel elválasztva: LIST, LIVE, SLIP, FIB, TIPS, DASH, STATS). */
    val tab: String = ""
)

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

    /** A felhasználó saját, elnevezett nézetei: név -> az elrejtett elemek kulcsai. */
    var profiles: List<Pair<String, Set<String>>> by mutableStateOf(emptyList())
        private set

    private const val PROFILES_KEY = "profiles"

    private fun encodeProfiles(list: List<Pair<String, Set<String>>>): String =
        list.joinToString("\n") { (name, set) -> name.replace("\n", " ").replace("\u0001", " ") + "\u0001" + set.joinToString("|") }

    private fun decodeProfiles(raw: String): List<Pair<String, Set<String>>> =
        raw.split("\n").filter { it.isNotBlank() }.map { line ->
            val parts = line.split("\u0001", limit = 2)
            parts[0] to (parts.getOrNull(1).orEmpty().split("|").filter { it.isNotEmpty() }.toSet())
        }

    private fun persistProfiles(context: Context) {
        try {
            context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit().putString(PROFILES_KEY, encodeProfiles(profiles)).apply()
        } catch (_: Exception) {
        }
    }

    /** A jelenlegi beállítás mentése névvel (azonos névnél felülírja). */
    fun saveProfile(context: Context, name: String) {
        val clean = name.trim().take(24)
        if (clean.isEmpty()) return
        profiles = profiles.filter { it.first != clean } + (clean to hidden)
        persistProfiles(context)
    }

    fun deleteProfile(context: Context, name: String) {
        profiles = profiles.filter { it.first != name }
        persistProfiles(context)
    }

    fun ensureLoaded(context: Context) {
        if (loaded) return
        loaded = true
        TabOrder.ensureLoaded(context)
        try {
            profiles = decodeProfiles(
                context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                    .getString(PROFILES_KEY, "").orEmpty()
            )
        } catch (_: Exception) {
        }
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
    const val NAV_ALL = "nav_all"
    const val NAV_SLIP = "nav_slip"
    const val NAV_FIB = "nav_fib"
    const val FIB_STRIP = "fib_strip"
    const val FIB_BRAKE = "fib_brake"
    const val FIB_INFO = "fib_info"
    const val FIB_RISK = "fib_risk"
    const val FIB_LIMITS = "fib_limits"
    const val FIB_STAIRS = "fib_stairs"
    const val FIB_SETTINGS = "fib_settings"
    const val FIB_TOOLS = "fib_tools"
    const val FIB_PICKER = "fib_picker"
    const val FIB_NEW = "fib_new"
    const val FIB_OPEN = "fib_open"
    const val FIB_TODAY = "fib_today"
    const val FIB_HISTORY = "fib_history"
    const val NAV_TIPS = "nav_tips"
    const val NAV_DASH = "nav_dash"
    const val NAV_STATS = "nav_stats"
    const val SLIP_BANKROLL = "slip:💰 Bankroll"
    const val SLIP_QUICK = "slip_quick"
    const val SLIP_SAVED = "slip:🕓 Mentett szelvények (nincs feladva)"
    const val SLIP_TODAY = "slip_today"
    const val FIB_SERIES = "fib_series"
    const val SLIP_OPEN = "slip_open"
    const val SLIP_HISTORY = "slip_history"
    const val SLIP_TOOLS = "slip_tools"
    const val NAV_FAV = "nav_fav"
    const val LIVE_SUMMARY = "live_summary"
    const val LIVE_VIEW = "live_view"
    const val LIVE_SORT = "live_sort"
    const val LIVE_SLIPS = "live_slips"
    const val ROW_FORECAST = "row_forecast"
    const val TIPS_MODE_VALUE = "tips_mode_value"
    const val TIPS_MODE_ADV = "tips_mode_adv"
    const val TIPS_MODE_DAILY = "tips_mode_daily"
    const val TIPS_MODE_OWN = "tips_mode_own"
    const val TIPS_V_INFO = "tips_v_info"
    const val TIPS_V_CONFIG = "tips_v_config"
    const val TIPS_V_FILTER = "tips_v_filter"
    const val TIPS_V_SUGGEST = "tips_v_suggest"
    const val TIPS_V_WEEKEND = "tips_v_weekend"
    const val ADV_HEADER = "adv_header"
    const val ADV_FILTERS = "adv_filters"
    const val ADV_BOARD = "adv_board"
    const val ADV_MEASURE = "adv_measure"
    const val ADV_COUNT = "adv_count"
    const val OWN_STATS = "own_stats"
    const val CARD_TABS = "card_tabs"
    const val CARD_FILTERS = "card_filters"
    const val CARD_SEARCH = "card_search"
    const val CARD_DAYS = "card_days"
    const val CARD_SUMMARY = "card_summary"
    const val CARD_QUICK = "card_quick"
    const val DASH_EDIT = "dash_edit"
    // Színes kinézet: meccslista elemei
    const val COL_TABS = "col_tabs"
    const val COL_DAY = "col_day"
    const val COL_SEARCH = "col_search"
    const val COL_EDIT = "col_edit"
    const val COL_ODDS = "col_odds"
    const val COL_LEAGUE = "col_league"
    const val COL_KIT = "col_kit"
    const val COL_FORYOU = "col_foryou"
    const val COL_SLIPTAG = "col_sliptag"
    const val COL_LIVE_RED = "col_live_red"
    const val COL_MOVE = "col_move"
    const val COL_SRC = "col_src"
    const val COL_FAV = "col_fav"
    // Színes kinézet: meccsoldal és csapatoldal
    // Prémium funkciók (színes kinézet)
    const val PR_CELEB = "pr_celeb"
    const val PR_SWIPE = "pr_swipe"
    const val PR_FLY = "pr_fly"
    const val PR_DANGER = "pr_danger"
    const val PR_SLOT = "pr_slot"
    const val PR_WALK = "pr_walk"
    const val PR_COUNT = "pr_count"
    const val PR_CLOCK = "pr_clock"
    const val PR_RECIPE = "pr_recipe"
    const val PR_BOMB = "pr_bomb"
    const val PR_SIM = "pr_sim"
    const val PR_SLIPSIM = "pr_slipsim"
    const val COL_SIM = "col_sim"
    const val HIDE_DEAD = "hide_dead"
    const val PR_TURBO = "pr_turbo"
    const val PR_VARIANTS = "pr_variants"
    const val PR_HOMEDECK = "pr_homedeck"
    const val PR_PATTERNS = "pr_patterns"
    // Animációk
    const val FX_ENTER = "fx_enter"
    const val FX_GOAL = "fx_goal"
    const val FX_LIVE = "fx_live"
    const val FX_ODDS = "fx_odds"
    const val FX_KICK = "fx_kick"
    const val FX_TIP = "fx_tip"
    const val FX_PRESS = "fx_press"
    const val FX_MOVE = "fx_move"
    const val FX_NAV = "fx_nav"
    const val FX_STATS = "fx_stats"
    const val FX_SLIPS = "fx_slips"
    const val FX_STICKY = "fx_sticky"
    const val FX_SWIPE = "fx_swipe"
    const val FX_TILT = "fx_tilt"
    const val FX_CHANCE = "fx_chance"
    const val FX_STRIP = "fx_strip"
    const val FX_NOTE = "fx_note"
    const val FX_DETAIL = "fx_detail"
    const val FX_FOLLOW = "fx_follow"
    const val FX_STYLES = "fx_styles"
    const val CS_THEME = "cs_theme"
    const val CS_PILLS = "cs_pills"
    const val CS_ACCENT = "cs_accent"
    const val CS_HEADS = "cs_heads"
    const val CD_HEAD = "cd_head"
    const val CD_TEAMCOLORS = "cd_teamcolors"
    const val CD_KITS = "cd_kits"
    const val CD_LEAGUE = "cd_league"
    const val CD_FAV = "cd_fav"
    const val CD_EDIT = "cd_edit"
    const val CD_TABS = "cd_tabs"
    const val CT_HEAD = "ct_head"
    const val CT_TEAMCOLOR = "ct_teamcolor"
    const val CT_KIT = "ct_kit"
    const val CT_LEAGUE = "ct_league"
    const val CT_EDIT = "ct_edit"
    const val CT_TABS = "ct_tabs"
    const val DASH_FAB = "dash_fab"

    private fun card(prefix: String, vararg titles: String) =
        titles.map { UiItem("$prefix:$it", it) }

    /** A Statisztika fül kártyái az alapsorrendben (a címük egyben a kulcsuk része: "stats:cím"). */
    val STATS_TITLES: List<String> = listOf(
        "🤖 Bot", "🧪 Stratégia labor", "📅 Szezon adatok", "🎯 Esélyes tippek elemzése", "🎫 Szelvények",
        "💡 Tippek", "🧠 Modell", "⏪ Visszatesztelés", "📊 Teljesítmény", "🎛 Szűrőhangoló",
        "🔮 Mi lett volna, ha", "📈 CLV", "🗓 Havi összesítő", "🏦 Fogadóirodák", "💹 Tőkegörbe",
        "⚠ Kockázat", "😤 Tilt-figyelő", "📆 Éves riport", "🏆 Ligák pontossága",
        "🕘 Javaslat-előzmények", "ℹ Adatforrás", "🌍 Liga profilok"
    )

    /** Egy rendezhető csoport elemei a felhasználó sorrendjében (kulcsok). */
    fun ordered(scope: String): List<String> {
        val g = groups.firstOrNull { it.scope == scope } ?: return emptyList()
        return TabOrder.order(scope, g.items.map { it.key })
    }

    private val rawGroups: List<UiGroup> = listOf(
        UiGroup("⚽ Meccslista – fejléc", listOf(
            UiItem(HDR_DATE, "Dátum a fejlécben"),
            UiItem(HDR_UPDATED, "„Frissítve” sor"),
            UiItem(HDR_REFRESH, "Frissítés gomb"),
            UiItem(HDR_COLLAPSE, "Mind összecsuk / kinyit gomb"),
            UiItem(HDR_CALENDAR, "Naptár gomb")
        )),
        UiGroup("⚽ Meccslista – lista fölött (sorrend)", listOf(
            UiItem(DATE_STRIP, "Napválasztó sáv"),
            UiItem(LIST_TABS, "Összes / Kedvencek / Bajnokságok"),
            UiItem(STATUS_CHIPS, "Szűrőgombok (Élő, Hamarosan…)"),
            UiItem(SAVED_VIEWS, "Mentett nézetek"),
            UiItem(SEARCH, "Keresősáv"),
            UiItem(SUMMARY_CARD, "Dátum / meccsszám kártya")
        ), scope = "list"),
        UiGroup("🌈 Színes meccslista", listOf(
            UiItem(COL_TABS, "Hátralévő / Élő kapcsoló"),
            UiItem(COL_DAY, "„Ma ▾” napválasztó gomb"),
            UiItem(COL_SEARCH, "Keresés gomb"),
            UiItem(COL_EDIT, "✎ Elrendezés gomb"),
            UiItem(COL_FORYOU, "„Ma neked” sáv a lista tetején"),
            UiItem(COL_KIT, "Mezkarikák a csapatnevek előtt"),
            UiItem(COL_LEAGUE, "Bajnokság neve a csempén"),
            UiItem(COL_ODDS, "Szorzók a csempén"),
            UiItem(COL_SLIPTAG, "„Szelvényen: …” címke a saját tippjeidnél"),
            UiItem(COL_LIVE_RED, "Élő eredmény piros alapon (kikapcsolva: fehér alapon piros)"),
            UiItem(COL_MOVE, "Szorzómozgás nyilai (▲ ▼)"),
            UiItem(COL_SRC, "Szorzó forrása (P = TippmixPRO, T = Tippmix)"),
            UiItem(COL_FAV, "Az esélyes szorzója kiemelve")
        )),
        UiGroup("✨ Prémium funkciók", listOf(
            UiItem(PR_CELEB, "Nyertes szelvény-ceremónia"),
            UiItem(PR_SWIPE, "🃏 Húzogatós tippelés gomb"),
            UiItem(PR_SLOT, "🎰 Tipp-automata gomb"),
            UiItem(PR_RECIPE, "🧩 Szelvény-recept gomb"),
            UiItem(PR_BOMB, "💣 Bombatipp-radar gomb"),
            UiItem(PR_SIM, "🎲 Meccs-szimulátor fül a meccsoldalon"),
            UiItem(PR_SLIPSIM, "🎲 Szelvény-szimuláció gomb"),
            UiItem(COL_SIM, "🎲 Szimulációs esély-jelvény a színes meccslistán"),
            UiItem(HIDE_DEAD, "Elrejti a meccset, ha a rá tett tipped már biztosan nem jöhet be (minden stílusban)"),
            UiItem(PR_TURBO, "🧾 Turbó szelvényépítő (minden stílusban)"),
            UiItem(PR_VARIANTS, "🔀 Szelvény-testvérek gomb"),
            UiItem(PR_HOMEDECK, "🎨 Saját kezdőlap a Meccslista tetején"),
            UiItem(PR_PATTERNS, "🧱 Szelvény-építőkockák (minták)"),
            UiItem(PR_FLY, "Repülő tippek és szelvénysáv"),
            UiItem(PR_DANGER, "Veszély-izzás az élő csempéken"),
            UiItem(PR_CLOCK, "Kezdésig-óra a szelvényes meccseken"),
            UiItem(PR_WALK, "Bevonulás az összeállításnál"),
            UiItem(PR_COUNT, "Darabszám-mérő gyűrűkkel")
        )),
        UiGroup("🎬 Animációk", listOf(
            UiItem(FX_ENTER, "Beúszó meccskártyák"),
            UiItem(FX_GOAL, "Gól, fordítás, egyenlítés: szalag és villanás"),
            UiItem(FX_LIVE, "Élő pulzus és meccs-idő csík"),
            UiItem(FX_ODDS, "Szorzó-mozgás felvillanása"),
            UiItem(FX_KICK, "Kezdés, szünet és lefújás jelzése"),
            UiItem(FX_TIP, "Tipp-jelvény és „Most nyerő” csillogás"),
            UiItem(FX_PRESS, "Besüppedő kártya koppintáskor"),
            UiItem(FX_MOVE, "Átrendeződő lista (a gólos meccs felcsúszik)"),
            UiItem(FX_NAV, "Ugró ikonok az alsó sávban"),
            UiItem(FX_STATS, "Feltöltődő statisztika és rajzolódó esélygörbe"),
            UiItem(FX_SLIPS, "Felpörgő egyenleg, kirajzolódó pipák, csúszó szűrő"),
            UiItem(FX_STICKY, "Lebegő bajnokság-címke görgetéskor"),
            UiItem(FX_SWIPE, "Elhúzós gyorsgombok a kártyán (kitűzés, esélyes tipp)"),
            UiItem(FX_TILT, "Megdőlő kártyák gyors görgetésnél"),
            UiItem(FX_CHANCE, "1/X/2 esélycsík a kártyán"),
            UiItem(FX_STRIP, "Élő szelvénysáv: hány láb nyerő"),
            UiItem(FX_NOTE, "Lepottyanó gól-értesítés az appban"),
            UiItem(FX_DETAIL, "Meccsoldal: kinyíló oldal, csúszó fülek, lépcsős eseménysor"),
            UiItem(FX_FOLLOW, "Követett meccsek: szöglet-számláló, piros lap, nyomás-hullám"),
            UiItem(FX_STYLES, "Animációk az Új, Kártyás és Klasszikus stílusban")
        )),
        UiGroup("🌈 Színes oldalak (Szelvény, Tippek, Fibonacci…)", listOf(
            UiItem(CS_THEME, "Színes háttér és kártyák"),
            UiItem(CS_ACCENT, "Lila kiemelőszín (gombok, jelölők)"),
            UiItem(CS_PILLS, "Kerek fülek a ferdék helyett"),
            UiItem(CS_HEADS, "Színes fejléc: Egyenleg, Beállítások, Beolvasás")
        )),
        UiGroup("🌈 Színes meccsoldal", listOf(
            UiItem(CD_HEAD, "Színes fejléc (kikapcsolva a régi)"),
            UiItem(CD_TEAMCOLORS, "Fejléc a két csapat színében"),
            UiItem(CD_KITS, "Nagy mezkarikák"),
            UiItem(CD_LEAGUE, "Bajnokság-kapszula"),
            UiItem(CD_FAV, "☆ Kedvenc gomb"),
            UiItem(CD_EDIT, "✎ Elrendezés gomb"),
            UiItem(CD_TABS, "Kerek fülek (kikapcsolva a ferdék)")
        )),
        UiGroup("🌈 Színes csapatoldal", listOf(
            UiItem(CT_HEAD, "Színes fejléc (kikapcsolva a régi)"),
            UiItem(CT_TEAMCOLOR, "Fejléc a csapat színében"),
            UiItem(CT_KIT, "Nagy mezkarika"),
            UiItem(CT_LEAGUE, "Ország és bajnokság"),
            UiItem(CT_EDIT, "✎ Elrendezés gomb"),
            UiItem(CT_TABS, "Kerek fülek")
        )),
        UiGroup("⚽ Meccslista – meccssor", listOf(
            UiItem(ROW_FORECAST, "Meccssor: várható szöglet / lap")
        )),
        UiGroup("🔻 Alsó sáv (sorrend és láthatóság)", listOf(
            UiItem(NAV_ALL, "Meccslista"),
            UiItem(NAV_FAV, "Kedvencek"),
            UiItem(NAV_LIVE, "Élő"),
            UiItem(NAV_SLIP, "Szelvény"),
            UiItem(NAV_FIB, "Fibonacci"),
            UiItem(NAV_TIPS, "Tippek"),
            UiItem(NAV_DASH, "Egyenleg"),
            UiItem(NAV_STATS, "Statisztika (csak ha az Egyenleg rejtett)")
        ), scope = "nav", fixed = setOf(NAV_ALL)),
        UiGroup("🔴 Élő fül (sorrend)", listOf(
            UiItem(LIVE_SUMMARY, "Élő összefoglaló sáv"),
            UiItem(LIVE_SLIPS, "Nyitott szelvényeim élőben"),
            UiItem(LIVE_VIEW, "Lista / szorzók váltó"),
            UiItem(LIVE_SORT, "Rendezés gombok")
        ), scope = "live"),
        UiGroup("💎 Tippek fül", listOf(
            UiItem(TIPS_MODE_VALUE, "„Értékes” gomb"),
            UiItem(TIPS_MODE_DAILY, "„Napi” gomb"),
            UiItem(TIPS_MODE_ADV, "„Esélyes” gomb"),
            UiItem(TIPS_MODE_OWN, "„Saját tippjáték” gomb"),
            UiItem(TIPS_V_INFO, "Értékes: leírás és Keresés újra"),
            UiItem(TIPS_V_CONFIG, "Értékes: beállítások kártya"),
            UiItem(TIPS_V_FILTER, "Értékes: szűrő kártya"),
            UiItem(TIPS_V_SUGGEST, "Értékes: javaslatok"),
            UiItem(TIPS_V_WEEKEND, "Értékes: hétvége-tervező"),
            UiItem(ADV_HEADER, "Esélyes: fejléc"),
            UiItem(ADV_FILTERS, "Esélyes: szűrő gombok"),
            UiItem(ADV_BOARD, "Esélyes: napi tábla"),
            UiItem(ADV_MEASURE, "Esélyes: mérés kártya"),
            UiItem(ADV_COUNT, "Esélyes: számláló adatok"),
            UiItem(OWN_STATS, "Saját tippjáték: statisztika")
        )),
        UiGroup("📊 Áttekintő fül", listOf(
            UiItem(DASH_EDIT, "Testreszabás gomb"),
            UiItem(DASH_FAB, "Lebegő „＋ Szelvény” gomb")
        ) + DashboardPrefs.DEFAULT_ORDER.map { UiItem("dash:$it", DashboardPrefs.title(it)) }),
        UiGroup("🎟 Szelvény fül – fő nézet (sorrend)", listOf(
            UiItem(SLIP_SAVED, "Mentett szelvények (nincs feladva)"),
            UiItem(SLIP_OPEN, "Nyitott szelvények"),
            UiItem(SLIP_TODAY, "„Lezárt ma” sor")
        ), scope = "slipMain"),
        UiGroup("🎟 Szelvény fül – Előzmény nézet", listOf(
            UiItem(SLIP_HISTORY, "Előzmények")
        )),
        UiGroup("🎟 Szelvény fül – Eszközök nézet (sorrend)", listOf(
            UiItem(SLIP_BANKROLL, "Bankroll"),
            UiItem(SLIP_QUICK, "Gyors szelvény (üres szelvény)"),
            UiItem(SLIP_TOOLS, "Eszközök")
        ) + card("slip",
            "📊 Összesítés", "📓 Fogadási napló", "🧩 Fogadáskészítő statisztika", "📐 Piac-mérleg", "📅 Profit naptár",
            "🏦 Fogadóirodák", "🏷 Címkék", "🏆 Ligák", "👕 Csapatok",
            "🧩 Mentett fogadáskészítő-kombók", "📌 Mentett sablonok"), scope = "slip", fixed = setOf(SLIP_QUICK)),
        UiGroup("🔢 Fibonacci fül – szakaszok (sorrend)", listOf(
            UiItem(FIB_BRAKE, "Fibonacci-fék"),
            UiItem(FIB_INFO, "Leírás a tetején"),
            UiItem(FIB_RISK, "Együttes kockázat"),
            UiItem(FIB_LIMITS, "Korlátok (szint / kitettség)"),
            UiItem(FIB_SERIES, "Sorozat-kártyák"),
            UiItem(FIB_NEW, "Új sorozat űrlap"),
            UiItem(FIB_PICKER, "Meccsajánló")
        ), scope = "fib", fixed = setOf(FIB_SERIES)),
        UiGroup("🔢 Fibonacci fül – további elemek", listOf(
            UiItem(FIB_STRIP, "Felső sáv (Keret / Kint van / Mai eredmény)"),
            UiItem(FIB_STAIRS, "Lépcső (szintek oszlopai)"),
            UiItem(FIB_SETTINGS, "Sorozat beállításai (Mód, Egység, Szint, Piac…)"),
            UiItem(FIB_TOOLS, "Elemzés / Grafikon / Kalkulátor / Körök / Export"),
            UiItem(FIB_OPEN, "Nyitott Fibonacci-szelvények"),
            UiItem(FIB_TODAY, "„Lezárt ma” sor"),
            UiItem(FIB_HISTORY, "Előzmény")
        )),
        UiGroup("🃏 Kártyás főképernyő – sorrend", listOf(
            UiItem(CARD_TABS, "Összes / Élő / Befejezett / Kedvencek sor"),
            UiItem(CARD_FILTERS, "Szűrő gombok (Nálam, Csak szorzóval, 1X2, Bajnokságok)")
        ), scope = "card", fixed = setOf(CARD_TABS)),
        UiGroup("🃏 Kártyás főképernyő – további elemek", listOf(
            UiItem(CARD_SEARCH, "Keresés gomb a fejlécben"),
            UiItem(CARD_DAYS, "Napsáv a fejlécben"),
            UiItem(CARD_SUMMARY, "Összefoglaló sor (Élő / Befejezett)"),
            UiItem(CARD_QUICK, "Lebegő szelvénysáv alul")
        )),
        UiGroup("📈 Statisztika fül", STATS_TITLES.map { UiItem("stats:$it", it) }, scope = "stats")
    )

    private fun tabOf(title: String): String = when {
        title.startsWith("⚽ Meccslista – fejléc") -> "LIST,LIVE"
        title.startsWith("⚽ Meccslista") -> "LIST"
        title.startsWith("🔴 Élő") -> "LIVE"
        title.startsWith("💎 Tippek") -> "TIPS"
        title.startsWith("📊 Áttekintő") -> "DASH"
        title.startsWith("🎟 Szelvény") -> "SLIP"
        title.startsWith("🔢 Fibonacci") -> "FIB"
        title.startsWith("📈 Statisztika") -> "STATS,DASH"
        title.startsWith("🃏") -> "CARD"
        title.startsWith("🌈 Színes oldalak") -> "COLOR,SLIP,FIB,TIPS,DASH,STATS,NAV"
        title.startsWith("✨") -> "COLOR,SLIP,CDETAIL,NAV"
        title.startsWith("🌈 Színes meccsoldal") -> "CDETAIL"
        title.startsWith("🌈 Színes csapatoldal") -> "CTEAM"
        title.startsWith("🌈") -> "COLOR"
        title.startsWith("🔻") -> "NAV,COLOR"
        else -> ""
    }

    val groups: List<UiGroup> = rawGroups.map { it.copy(tab = tabOf(it.title)) }

    /** Egy fül „✎ Testreszabás” ablakának csoportjai. */
    fun groupsForTab(tab: String): List<UiGroup> = groups.filter { g -> g.tab.split(",").contains(tab) }

    /** Előre elkészített nézetek: név -> az elrejtendő kulcsok. Az "Alap" mindent mutat. */
    val presets: List<Pair<String, Set<String>>> = listOf(
        "Alap (minden látszik)" to emptySet(),
        "Minimalista" to setOf(HDR_UPDATED, HDR_COLLAPSE, SAVED_VIEWS, SUMMARY_CARD, NAV_FIB, NAV_DASH, NAV_STATS),
        "Csak a lista" to setOf(
            HDR_UPDATED, HDR_COLLAPSE, HDR_CALENDAR,
            LIST_TABS, STATUS_CHIPS, SAVED_VIEWS, SUMMARY_CARD, NAV_FIB, NAV_DASH, NAV_STATS, NAV_TIPS
        )
    )

    fun isPreset(hiddenNow: Set<String>, preset: Set<String>) = hiddenNow == preset
}
