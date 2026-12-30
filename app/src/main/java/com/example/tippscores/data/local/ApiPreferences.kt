package com.example.tippscores.data.local

import android.content.Context
import android.content.SharedPreferences
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken

class ApiPreferences(context: Context) {
    private val prefs: SharedPreferences =
        context.getSharedPreferences("api_settings", Context.MODE_PRIVATE)

    private val gson = Gson()

    var statpalApiKey: String
        get() = prefs.getString("statpal_key", "") ?: ""
        set(value) = prefs.edit().putString("statpal_key", value).apply()

    /**
     * Az odds-api.io kulcs (Tippmix / TippmixPRO szorzók közvetlenül a telefonról). Csak ezen a telefonon,
     * a SharedPreferences-ben tárolódik: a kódba, a GitHubra és a biztonsági mentésbe nem kerül.
     */
    var oddsApiIoKey: String
        get() = prefs.getString("oddsapiio_key", "") ?: ""
        set(value) = prefs.edit().putString("oddsapiio_key", value.trim()).apply()

    // ========================================================
    // KEDVENC MECCSEK (a csillag a mérkőzéssoron)
    //
    // Ez a lista NEM a Room "matches" táblájában van (az minden
    // frissítéskor törlődik), hanem itt, a SharedPreferences-ben -
    // így a kedvenc jelölés túléli a nap-/frissítés-váltásokat.
    // ========================================================

    var favoriteMatchIds: Set<String>
        get() = prefs.getStringSet("favorite_matches", emptySet()) ?: emptySet()
        set(value) = prefs.edit().putStringSet("favorite_matches", value).apply()

    /** Be- vagy kikapcsolja egy meccs kedvenc állapotát, és visszaadja az új listát. */
    fun toggleFavoriteMatch(matchId: String, home: String = "", away: String = ""): Set<String> {
        val updated = favoriteMatchIds.toMutableSet()
        val pairs = favoriteMatchPairs.toMutableMap()
        if (!updated.add(matchId)) {
            updated.remove(matchId)
            pairs.remove(matchId)
        } else if (home.isNotBlank() || away.isNotBlank()) {
            pairs[matchId] = "$home|$away"
        }
        favoriteMatchIds = updated
        favoriteMatchPairs = pairs
        return updated
    }

    /**
     * A kedvenc meccsek csapatai (azonosító → „hazai|vendég”). A StatPal néha ugyanazt az azonosítót
     * más meccsnek is kiadja; a csapatnevekből látszik, hogy tényleg a kedvencről szól-e az esemény.
     */
    var favoriteMatchPairs: Map<String, String>
        get() = (prefs.getStringSet("favorite_match_pairs", emptySet()) ?: emptySet()).mapNotNull { row ->
            val i = row.indexOf('\u0001')
            if (i <= 0) null else row.substring(0, i) to row.substring(i + 1)
        }.toMap()
        set(value) = prefs.edit().putStringSet("favorite_match_pairs", value.map { (k, v) -> k + "\u0001" + v }.toSet()).apply()

    // ========================================================
    // KEDVENC CSAPATOK
    //
    // A csapat NEVE a kulcs (nem az API id-je, mert az gyakran
    // üres alacsonyabb szintű bajnokságoknál). Ha egy követett
    // csapat játszik - bármelyik napon, bármelyik meccsén -,
    // az a "Kedvencek" fülön megjelenik.
    // ========================================================

    var favoriteTeamNames: Set<String>
        get() = prefs.getStringSet("favorite_teams", emptySet()) ?: emptySet()
        set(value) = prefs.edit().putStringSet("favorite_teams", value).apply()

    fun toggleFavoriteTeam(teamName: String): Set<String> {
        val updated = favoriteTeamNames.toMutableSet()
        if (!updated.add(teamName)) {
            updated.remove(teamName)
        }
        favoriteTeamNames = updated
        return updated
    }

    // ========================================================
    // KIEMELT BAJNOKSÁGOK
    //
    // Az 5 alapértelmezett (top) bajnokság kiemelése kódban van
    // eldöntve (lásd FeaturedLeagues.kt), NEM itt van tárolva - ide
    // csak azt mentjük, hogy a felhasználó min változtatott ehhez
    // képest: mit vett fel pluszban ("additions"), és mit vett le
    // az 5 alapértelmezett közül ("removals"). Így bármelyik
    // bajnokság kiemelhető és a kiemelés visszavonható is,
    // az 5 alapértelmezettet is beleértve.
    // ========================================================

    var featuredLeagueAdditions: Set<String>
        get() = prefs.getStringSet("featured_additions", emptySet()) ?: emptySet()
        set(value) = prefs.edit().putStringSet("featured_additions", value).apply()

    var featuredLeagueRemovals: Set<String>
        get() = prefs.getStringSet("featured_removals", emptySet()) ?: emptySet()
        set(value) = prefs.edit().putStringSet("featured_removals", value).apply()

    fun toggleFeaturedLeague(leagueKey: String, isPreset: Boolean, currentlyFeatured: Boolean) {

        if (currentlyFeatured) {
            if (isPreset) {
                featuredLeagueRemovals = featuredLeagueRemovals + leagueKey
            } else {
                featuredLeagueAdditions = featuredLeagueAdditions - leagueKey
            }
        } else {
            if (isPreset) {
                featuredLeagueRemovals = featuredLeagueRemovals - leagueKey
            } else {
                featuredLeagueAdditions = featuredLeagueAdditions + leagueKey
            }
        }
    }

    // ========================================================
    // SÖTÉT MÓD
    // ========================================================

    var darkModeEnabled: Boolean
        get() = prefs.getBoolean("dark_mode", false)
        set(value) = prefs.edit().putBoolean("dark_mode", value).apply()

    /**
     * Téma: 0 = rendszer szerinti, 1 = világos, 2 = sötét.
     * Ha még nincs elmentve, a régi "Sötét mód" kapcsolóból származik
     * (sötét volt -> sötét, különben a rendszer szerinti).
     */
    var themeMode: Int
        get() = if (prefs.contains("theme_mode")) {
            prefs.getInt("theme_mode", 0)
        } else if (prefs.getBoolean("dark_mode", false)) {
            2
        } else {
            0
        }
        set(value) = prefs.edit().putInt("theme_mode", value).apply()

    /** Élő szelvénykövetés az értesítési sávban (folyamatosan frissülő értesítés a nyitott szelvényekről). */
    var slipTrackerOn: Boolean
        get() = prefs.getBoolean("slip_tracker_on", false)
        set(value) = prefs.edit().putBoolean("slip_tracker_on", value).apply()

    /** Az akcentszín sorszáma a ThemeSettings.ACCENTS listában (0 = alap kék). */
    var accentIndex: Int
        get() = prefs.getInt("accent_index", 0)
        set(value) = prefs.edit().putInt("accent_index", value).apply()

    /** Az élő meccssor keretszínének sorszáma a ThemeSettings.LIVE_COLORS listában (0 = piros). */
    var liveColorIndex: Int
        get() = prefs.getInt("live_color_index", 0)
        set(value) = prefs.edit().putInt("live_color_index", value).apply()

    /** A nem élő meccssorok keretszíne (ThemeSettings.FRAME_COLORS sorszáma; -1 = alap, nincs külön szín). */
    var frameColorIndex: Int
        get() = prefs.getInt("frame_color_index", -1)
        set(value) = prefs.edit().putInt("frame_color_index", value).apply()

    /** A liga-fejlécek színe (ThemeSettings.FRAME_COLORS sorszáma; -1 = alap). */
    var headerColorIndex: Int
        get() = prefs.getInt("header_color_index", -1)
        set(value) = prefs.edit().putInt("header_color_index", value).apply()

    /** Fülenkénti színek: "kulcs=index" párok vesszővel (index: ThemeSettings.FRAME_COLORS, -1 = alap). */
    var tabColors: String
        get() = prefs.getString("tab_colors", "") ?: ""
        set(value) = prefs.edit().putString("tab_colors", value).apply()

    /** Az akcentszín is kövesse az aktív fül színét. */
    var tabAccentFollow: Boolean
        get() = prefs.getBoolean("tab_accent_follow", true)
        set(value) = prefs.edit().putBoolean("tab_accent_follow", value).apply()

    /** A fülek háttér-árnyalatának erőssége: 0 = halvány, 1 = közepes, 2 = erős. */
    var tabTintLevel: Int
        get() = prefs.getInt("tab_tint_level", 1)
        set(value) = prefs.edit().putInt("tab_tint_level", value).apply()

    /** Hang/rezgés profil eseményenként: 0 = néma, 1 = rezgés, 2 = hang + rezgés, 3 = csak hang. */
    var goalSoundProfile: Int
        get() = prefs.getInt("sound_profile_goal", 2)
        set(value) = prefs.edit().putInt("sound_profile_goal", value).apply()

    var redCardSoundProfile: Int
        get() = prefs.getInt("sound_profile_red", 2)
        set(value) = prefs.edit().putInt("sound_profile_red", value).apply()

    var infoSoundProfile: Int
        get() = prefs.getInt("sound_profile_info", 2)
        set(value) = prefs.edit().putInt("sound_profile_info", value).apply()

    /** A kedvenc csapat eseményeinek (gól, piros lap, vége) saját profilja. */
    var favSoundProfile: Int
        get() = prefs.getInt("sound_profile_fav", 2)
        set(value) = prefs.edit().putInt("sound_profile_fav", value).apply()

    /** A nyitott szelvényen szereplő meccsek eseményeinek saját profilja (a jó/rossz hír külön rezgést kap). */
    var slipSoundProfile: Int
        get() = prefs.getInt("sound_profile_slip", 2)
        set(value) = prefs.edit().putInt("sound_profile_slip", value).apply()

    /** Betűméret-szorzó (1.0 = normál). */
    var fontScale: Float
        get() = prefs.getFloat("font_scale", 1.0f)
        set(value) = prefs.edit().putFloat("font_scale", value).apply()

    // ========================================================
    // ÉRTÉKES TIPPEK: automatikus jóslat-naplózás és napi értesítés
    // ========================================================

    /** Az app a háttérben / megnyitáskor magától naplózza a modell jóslatait (API-lekérdezésekkel). */
    var autoPredictionLog: Boolean
        get() = prefs.getBoolean("auto_prediction_log", true)
        set(value) = prefs.edit().putBoolean("auto_prediction_log", value).apply()

    /** Napi értesítés az értékes tippekről. */
    var valueTipNotify: Boolean
        get() = prefs.getBoolean("value_tip_notify", false)
        set(value) = prefs.edit().putBoolean("value_tip_notify", value).apply()

    /** Reggeli értesítés a nap legerősebb Esélyes tippjeiről. */
    var advisorMorningNotify: Boolean
        get() = prefs.getBoolean("advisor_morning_notify", false)
        set(value) = prefs.edit().putBoolean("advisor_morning_notify", value).apply()

    /** Értesítés a Napi tippek fül új tippjeiről (a kiválasztott szinten). */
    var dailyTipsNotify: Boolean
        get() = prefs.getBoolean("daily_tips_notify", false)
        set(value) = prefs.edit().putBoolean("daily_tips_notify", value).apply()

    /** A Napi tippek kiválasztott szintje (0 = biztonságos, 1 = kiegyensúlyozott, 2 = merész). */
    var dailyTipsLevel: Int
        get() = prefs.getInt("daily_tips_level", 1)
        set(value) = prefs.edit().putInt("daily_tips_level", value.coerceIn(0, 2)).apply()

    /** A Napi tippek háttér-ellenőrzésének utolsó ideje (ms). */
    var lastDailyTipsRun: Long
        get() = prefs.getLong("last_daily_tips_run", 0L)
        set(value) = prefs.edit().putLong("last_daily_tips_run", value).apply()

    /** Az Esélyes reggeli értesítés utolsó napja (éééé-hh-nn). */
    var lastAdvisorNotifyDay: String
        get() = prefs.getString("last_advisor_notify_day", "") ?: ""
        set(value) = prefs.edit().putString("last_advisor_notify_day", value).apply()

    /** Az utolsó értesítés napja (éééé-hh-nn): naponta legfeljebb egyszer. */
    var lastValueNotifyDay: String
        get() = prefs.getString("last_value_notify_day", "") ?: ""
        set(value) = prefs.edit().putString("last_value_notify_day", value).apply()

    /** A főképernyő meccslistájának automatikus frissítése másodpercben (0 = ki). */
    var listRefreshSeconds: Int
        get() = prefs.getInt("list_refresh_seconds", 30)
        set(value) = prefs.edit().putInt("list_refresh_seconds", value).apply()

    /** Napi API-keret az automatikus szkenneléshez (0 = nincs korlát): elérésekor az auto-szkennelés megáll. */
    var dailyApiBudget: Int
        get() = prefs.getInt("daily_api_budget", 0)
        set(value) = prefs.edit().putInt("daily_api_budget", value).apply()

    /** Értesítés új ERŐS értékes tippről és az elszállt lehetőségekről (háttérben, 2 óránként keres). */
    var strongTipNotify: Boolean
        get() = prefs.getBoolean("strong_tip_notify", true)
        set(value) = prefs.edit().putBoolean("strong_tip_notify", value).apply()

    /** Értesítés, ha egy értékes tipp vagy követett meccs szorzója gyorsan esik (háttérkeresés). */
    var oddsDropNotify: Boolean
        get() = prefs.getBoolean("odds_drop_notify", true)
        set(value) = prefs.edit().putBoolean("odds_drop_notify", value).apply()

    /** Értesítés, ha egy követett élő meccsen (kitűzött / szelvényen lévő) értékes az élő szorzó. */
    var liveValueNotify: Boolean
        get() = prefs.getBoolean("live_value_notify", false)
        set(value) = prefs.edit().putBoolean("live_value_notify", value).apply()

    /** Gól után újraszámolt élő esélyek és szorzók értesítése a követett meccseken. */
    var goalRecalcNotify: Boolean
        get() = prefs.getBoolean("goal_recalc_notify", false)
        set(value) = prefs.edit().putBoolean("goal_recalc_notify", value).apply()

    /** Heti mentési emlékeztető: a mentésfájl a megosztás menüből menthető (pl. felhőbe). */
    var weeklyBackupNotify: Boolean
        get() = prefs.getBoolean("weekly_backup_notify", false)
        set(value) = prefs.edit().putBoolean("weekly_backup_notify", value).apply()

    var lastWeeklyBackupAt: Long
        get() = prefs.getLong("last_weekly_backup_at", 0L)
        set(value) = prefs.edit().putLong("last_weekly_backup_at", value).apply()

    /** Esti napi összefoglaló értesítés (a nap tippjei és szelvényei). */
    var dailySummaryNotify: Boolean
        get() = prefs.getBoolean("daily_summary_notify", true)
        set(value) = prefs.edit().putBoolean("daily_summary_notify", value).apply()

    /** Az utolsó összefoglaló napja (yyyy-MM-dd): naponta legfeljebb egyszer küldjük. */
    var lastDailySummaryDay: String
        get() = prefs.getString("last_daily_summary_day", "") ?: ""
        set(value) = prefs.edit().putString("last_daily_summary_day", value).apply()

    /** Értesítés, ha a nyitott szelvény tippjére jelentősen változik a szorzó. */
    var slipOddsNotify: Boolean
        get() = prefs.getBoolean("slip_odds_notify", true)
        set(value) = prefs.edit().putBoolean("slip_odds_notify", value).apply()

    /** Értesítés a szelvény meccseinek fontos fordulatairól (elbukott láb, nyertes szelvény). */
    var slipNotify: Boolean
        get() = prefs.getBoolean("slip_notify", true)
        set(value) = prefs.edit().putBoolean("slip_notify", value).apply()

    /** Az utolsó automatikus szkennelés ideje (ms): az API-keret védelmére korlátozva. */
    var lastAutoScanAt: Long
        get() = prefs.getLong("last_auto_scan_at", 0L)
        set(value) = prefs.edit().putLong("last_auto_scan_at", value).apply()

    // ========================================================
    // PUSH ÉRTESÍTÉS GÓLNÁL
    // ========================================================

    var goalNotificationsEnabled: Boolean
        get() = prefs.getBoolean("goal_notifications", false)
        set(value) = prefs.edit().putBoolean("goal_notifications", value).apply()

    // Valós idejű gólkövetés (folyamatosan futó előtér-szolgáltatás, állandó értesítéssel).
    var realtimeGoalService: Boolean
        get() = prefs.getBoolean("realtime_goal_service", false)
        set(value) = prefs.edit().putBoolean("realtime_goal_service", value).apply()

    // Indító animáció (~15 mp) bekapcsolva?
    var startupAnimation: Boolean
        get() = prefs.getBoolean("startup_animation", true)
        set(value) = prefs.edit().putBoolean("startup_animation", value).apply()

    // ---- Értesítési típusok (a "gólértesítés" főkapcsoló alatt) ----
    var notifyGoal: Boolean
        get() = prefs.getBoolean("notify_goal", true)
        set(value) = prefs.edit().putBoolean("notify_goal", value).apply()

    /** Gól értesítésben szerepeljen a gólszerző neve. */
    var goalShowScorer: Boolean
        get() = prefs.getBoolean("goal_show_scorer", true)
        set(value) = prefs.edit().putBoolean("goal_show_scorer", value).apply()

    /** Gól értesítésben szerepeljen a gól perce. */
    var goalShowMinute: Boolean
        get() = prefs.getBoolean("goal_show_minute", true)
        set(value) = prefs.edit().putBoolean("goal_show_minute", value).apply()

    /** Értesítés visszavont (VAR) gólról. */
    /** Értesítés, ha a kezdőcsapat miatt egy nyitott tipp esélye legalább 3%-ot változik. */
    var lineupImpactNotify: Boolean
        get() = prefs.getBoolean("lineup_impact_notify", true)
        set(value) = prefs.edit().putBoolean("lineup_impact_notify", value).apply()

    /** Élő tempó-jelzés a követett meccseken (szabálytalanság, szöglet, les, lap). */
    var livePaceNotify: Boolean
        get() = prefs.getBoolean("live_pace_notify", true)
        set(value) = prefs.edit().putBoolean("live_pace_notify", value).apply()

    /** Szöglet-/lapszám mérföldkövek a nyitott szelvényeken (bejött / elbukott / már csak 1 kell). */
    var notifyCountMilestones: Boolean
        get() = prefs.getBoolean("notify_count_milestones", true)
        set(value) = prefs.edit().putBoolean("notify_count_milestones", value).apply()

    var notifyGoalCancelled: Boolean
        get() = prefs.getBoolean("notify_goal_cancelled", true)
        set(value) = prefs.edit().putBoolean("notify_goal_cancelled", value).apply()

    var notifyRedCard: Boolean
        get() = prefs.getBoolean("notify_red_card", true)
        set(value) = prefs.edit().putBoolean("notify_red_card", value).apply()

    var notifyKickoff: Boolean
        get() = prefs.getBoolean("notify_kickoff", true)
        set(value) = prefs.edit().putBoolean("notify_kickoff", value).apply()

    var notifyHalfTime: Boolean
        get() = prefs.getBoolean("notify_half_time", true)
        set(value) = prefs.edit().putBoolean("notify_half_time", value).apply()

    var notifyFullTime: Boolean
        get() = prefs.getBoolean("notify_full_time", true)
        set(value) = prefs.edit().putBoolean("notify_full_time", value).apply()

    var notifyLineup: Boolean
        get() = prefs.getBoolean("notify_lineup", true)
        set(value) = prefs.edit().putBoolean("notify_lineup", value).apply()

    // ---- Hangos kommentár ----
    var voiceCommentary: Boolean
        get() = prefs.getBoolean("voice_commentary", false)
        set(value) = prefs.edit().putBoolean("voice_commentary", value).apply()

    var voiceInBackground: Boolean
        get() = prefs.getBoolean("voice_in_background", true)
        set(value) = prefs.edit().putBoolean("voice_in_background", value).apply()

    // ---- Appon belüli frissítés ----
    // Opcionális GitHub token (csak privát tárolónál kell; csak olvasási jog elég).
    var githubToken: String
        get() = prefs.getString("github_token", "").orEmpty()
        set(value) = prefs.edit().putString("github_token", value.trim()).apply()

    var lastUpdateCheck: Long
        get() = prefs.getLong("last_update_check", 0L)
        set(value) = prefs.edit().putLong("last_update_check", value).apply()

    var dismissedUpdateCode: Long
        get() = prefs.getLong("dismissed_update_code", 0L)
        set(value) = prefs.edit().putLong("dismissed_update_code", value).apply()

    // ---- Kedvenc játékosok értesítései ----
    var notifyPlayerGoals: Boolean
        get() = prefs.getBoolean("notify_player_goals", true)
        set(value) = prefs.edit().putBoolean("notify_player_goals", value).apply()

    var notifyPlayerCards: Boolean
        get() = prefs.getBoolean("notify_player_cards", true)
        set(value) = prefs.edit().putBoolean("notify_player_cards", value).apply()

    var notifyPlayerSubs: Boolean
        get() = prefs.getBoolean("notify_player_subs", false)
        set(value) = prefs.edit().putBoolean("notify_player_subs", value).apply()

    // ---- Meccs előtti emlékeztető (kedvenc meccsek / követett csapatok) ----
    var reminderEnabled: Boolean
        get() = prefs.getBoolean("reminder_enabled", false)
        set(value) = prefs.edit().putBoolean("reminder_enabled", value).apply()

    var reminderMinutes: Int
        get() = prefs.getInt("reminder_minutes", 15)
        set(value) = prefs.edit().putInt("reminder_minutes", value).apply()

    // Az utoljára ismert állás meccsenként ("matchId" -> "hazaiGól-vendégGól"),
    // hogy a háttérellenőrzés fel tudja ismerni, mikor NŐTT egy gólszám
    // (vagyis mikor kell értesítést küldeni). Csak a háttérfolyamat
    // (GoalCheckWorker) használja, nem a UI.
    var lastKnownScores: Map<String, String>
        get() {
            val raw = prefs.getString("last_known_scores", null) ?: return emptyMap()
            return try {
                val type = object : TypeToken<Map<String, String>>() {}.type
                gson.fromJson(raw, type) ?: emptyMap()
            } catch (e: Exception) {
                emptyMap()
            }
        }
        set(value) = prefs.edit().putString("last_known_scores", gson.toJson(value)).apply()
}
