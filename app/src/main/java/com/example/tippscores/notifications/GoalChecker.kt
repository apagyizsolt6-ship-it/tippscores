package com.example.tippscores.notifications

import com.example.tippscores.data.local.AppLog
import android.content.Context
import com.example.tippscores.data.local.ApiPreferences
import com.example.tippscores.data.local.FollowStore
import com.example.tippscores.data.local.FollowedPlayer
import com.example.tippscores.data.remote.NetworkModule
import com.example.tippscores.data.remote.StatpalMatchItem
import com.example.tippscores.data.util.JsonX
import com.example.tippscores.domain.MatchIds
import com.example.tippscores.domain.ScoreGuard
import kotlinx.coroutines.CancellationException

/**
 * A gól-, kezdés-, félidő- és vége-értesítések közös logikája. Ezt használja
 * a 15 percenkénti háttér-worker (GoalCheckWorker) és a folyamatosan futó,
 * valós idejű szolgáltatás (GoalWatchService) is.
 *
 * Megnézi az ÉLŐ meccseket, összeveti az előző futáskor mentett állással,
 * és ha egy KÖVETETT (kedvenc) csapatnál vagy KEDVENC meccsnél nőtt a
 * gólszám, helyi értesítést küld.
 */
object GoalChecker {

    /**
     * @param withLineups kezdőcsapat-értesítések ellenőrzése is (a valós idejű
     *        szolgáltatás ezt csak ritkán kéri, hogy ne fogyjon az API-keret)
     * @return a követett (kedvenc), éppen élő meccsek száma
     * @throws Exception hálózati / feldolgozási hiba esetén (a hívó kezeli)
     */
    suspend fun run(context: Context, withLineups: Boolean = true): Int {

        val appContext = context.applicationContext
        val prefs = ApiPreferences(appContext)

        if (!prefs.goalNotificationsEnabled) return 0

        val statpalKey = prefs.statpalApiKey.trim()
        if (statpalKey.isEmpty()) return 0

            val response = NetworkModule.statpalApi.getLiveMatches(statpalKey)
            val leagues = response.data?.leagues.orEmpty()

            // Közös azonosítójú meccsek szétválasztása, hogy ne a másik meccs góljáról szóljon az értesítés
            MatchIds.learn(
                leagues.flatMap { l -> l.matches.orEmpty() }.mapNotNull { m ->
                    m.mainId?.takeIf { it.isNotBlank() }
                        ?.let { MatchIds.Row(it, m.home?.name.orEmpty(), m.away?.name.orEmpty()) }
                }
            )

            // Szögletre / lapra szóló nyitott tippek mérföldkövei (bejött / elbukott / már csak 1 kell)
            val liveRefs = leagues.flatMap { l ->
                l.matches.orEmpty().map { m ->
                    LiveRef(localMatchId(m), l.id, m.home?.name.orEmpty(), m.away?.name.orEmpty(),
                        com.example.tippscores.domain.CountTracks.minuteOf(m.status?.trim().orEmpty()))
                }
            }
            CountAlerts.check(appContext, liveRefs)
            // Élő tempó-jelzés a követett meccseken (szabálytalanság, szöglet, les, lap)
            LivePaceAlerts.check(appContext, liveRefs)

            val favoriteMatchIds = prefs.favoriteMatchIds
            // Kedvenc, nyitott szelvényen / készülő szelvényen lévő meccsek – azonosító ÉS csapatnév alapján,
            // mert a StatPal ugyanazt az azonosítót más meccsnek is kiadhatja
            val scope = NotifyScope.load(appContext, favorites = true, pinned = false, slips = true)
            val favoriteTeamNames = prefs.favoriteTeamNames
            val previousScores = prefs.lastKnownScores

            val newScores = mutableMapOf<String, String>()
            val state = appContext.getSharedPreferences(
                "tippscores_worker_state",
                Context.MODE_PRIVATE
            )
            val stateEditor = state.edit()
            val liveMatchIds = mutableSetOf<String>()
            val seenStatusKeys = mutableSetOf<String>()

            // Kedvenc (követett) játékosok eseményei - függetlenül attól, hogy a meccs kedvenc-e.
            val followedPlayers = FollowStore(appContext).all().associateBy { it.id }
            // Azok a bajnokságok, amelyeknek minden meccséről értesítést kértél (liga-hub csengő).
            val alertLeagues = com.example.tippscores.data.local.LeagueAlertStore(appContext).all()
            val seenPlayerEvents = HashSet(
                state.getStringSet("player_events_seen", emptySet()).orEmpty()
            )
            var playerEventsChanged = false

            // Ugyanaz a meccs többször is szerepelhet a feedben (eltérő, elavult állással): ilyenkor csak a
            // legtöbb gólos bejegyzést dolgozzuk fel, egyszer. Különben az elavult bejegyzés felülírná a mentett
            // állást, és a következő körben ugyanaz a gól újra és újra értesítést adna.
            val bestSum = HashMap<String, Int>()
            leagues.forEach { l ->
                l.matches.orEmpty().forEach { m ->
                    val id = localMatchId(m)
                    val sum = (m.home?.goals?.toIntOrNull() ?: 0) + (m.away?.goals?.toIntOrNull() ?: 0)
                    if (sum > (bestSum[id] ?: -1)) bestSum[id] = sum
                }
            }
            val handledIds = HashSet<String>()

            leagues.forEach { league ->

                league.matches.orEmpty().forEach { match ->

                    val localId = localMatchId(match)
                    val entrySum = (match.home?.goals?.toIntOrNull() ?: 0) + (match.away?.goals?.toIntOrNull() ?: 0)
                    if (entrySum < (bestSum[localId] ?: 0)) return@forEach
                    if (!handledIds.add(localId)) return@forEach

                    val homeScore = match.home?.goals?.toIntOrNull()
                    val awayScore = match.away?.goals?.toIntOrNull()

                    newScores[localId] = "${homeScore ?: -1}-${awayScore ?: -1}"

                    val mainId = match.mainId
                    val homeName = match.home?.name.orEmpty()
                    val awayName = match.away?.name.orEmpty()

                    if (followedPlayers.isNotEmpty()) {
                        if (handlePlayerEvents(
                                context = appContext,
                                prefs = prefs,
                                match = match,
                                localId = localId,
                                homeName = homeName,
                                awayName = awayName,
                                homeScore = homeScore,
                                awayScore = awayScore,
                                followed = followedPlayers,
                                seen = seenPlayerEvents
                            )
                        ) {
                            playerEventsChanged = true
                        }
                    }

                    val isRelevant =
                        (!league.id.isNullOrBlank() && league.id in alertLeagues) ||
                            scope.watches(mainId, localId, homeName, awayName) ||
                            favoriteTeamNames.contains(homeName) ||
                            favoriteTeamNames.contains(awayName)

                    if (!isRelevant) {
                        return@forEach
                    }

                    if (mainId != null && mainId.isNotBlank()) liveMatchIds.add(mainId)

                    // --- Kezdés / félidő / vége értesítések ---
                    val statusNow = match.status?.trim()?.uppercase().orEmpty()
                    val statusBefore = state.getString("status:$localId", null)
                    val scoreText = "$homeName ${homeScore ?: 0} - ${awayScore ?: 0} $awayName"
                    val finished = statusNow in FINISHED_STATUSES
                    val halfTime = statusNow in HALF_TIME_STATUSES
                    val notificationBase = localId.hashCode() and 0x3FFFFFFF

                    val minuteNow = statusNow.filter { it.isDigit() }.toIntOrNull()
                    val justStarted = minuteNow == null || minuteNow <= 15

                    if (prefs.notifyKickoff && statusBefore == null && !finished && !halfTime && justStarted) {
                        notifyIfBackground(
                            context = appContext,
                            notificationId = notificationBase + 1,
                            title = "▶ Elkezdődött a meccs",
                            text = "$homeName – $awayName"
                        )
                    }

                    if (prefs.notifyHalfTime && halfTime && statusBefore != null && statusBefore != statusNow) {
                        notifyIfBackground(
                            context = appContext,
                            notificationId = notificationBase + 2,
                            title = "⏸ Félidő",
                            text = scoreText
                        )
                    }

                    if (prefs.notifyFullTime && finished && statusBefore != null && statusBefore !in FINISHED_STATUSES) {
                        notifyIfBackground(
                            context = appContext,
                            notificationId = notificationBase + 3,
                            title = "🏁 Vége a meccsnek",
                            text = scoreText
                        )
                    }

                    stateEditor.putString("status:$localId", statusNow)
                    seenStatusKeys.add("status:$localId")

                    // A kezdés előtti "-1--1" ismeretlen állás, nem 1 gól
                    val (prevHome, prevAway) = ScoreGuard.parse(previousScores[localId])

                    var suppressCancelEvents = false
                    val homeGoal =
                        prevHome != null && homeScore != null && homeScore > prevHome

                    val awayGoal =
                        prevAway != null && awayScore != null && awayScore > prevAway

                    // Ugyanarra az állásra csak egyszer értesítünk (a feed ingadozása ne ismételje a gólt)
                    val goalKey = "gn:$localId"
                    val goalScoreKey = "${homeScore ?: -1}-${awayScore ?: -1}"
                    val goalNew = (homeGoal || awayGoal) && state.getString(goalKey, null) != goalScoreKey
                    if (homeGoal || awayGoal) {
                        stateEditor.putString(goalKey, goalScoreKey)
                    }
                    seenStatusKeys.add(goalKey)

                    if (goalNew && prefs.notifyGoal) {

                        val scorer = if (homeGoal) homeName else awayName
                        val parts = lastGoalParts(match, homeGoal)
                        val scorerInfo = when {
                            parts == null -> null
                            prefs.goalShowScorer && prefs.goalShowMinute -> "${parts.first} ${parts.second}'"
                            prefs.goalShowScorer -> parts.first
                            prefs.goalShowMinute -> "${parts.second}. perc"
                            else -> null
                        }

                        notifyIfBackground(
                            context = appContext,
                            notificationId = (localId.hashCode() and 0x7FFFFFFF),
                            title = "⚽ Gól! $scorer",
                            text = "$homeName ${homeScore ?: 0} - ${awayScore ?: 0} $awayName" +
                                (scorerInfo?.let { "\n⚽ $it" } ?: ""),
                            speech = SpeechCommentator.goalSpeech(
                                minute = if (prefs.goalShowMinute) parts?.second else null,
                                home = homeName,
                                away = awayName,
                                homeScore = homeScore ?: 0,
                                awayScore = awayScore ?: 0,
                                scorer = if (prefs.goalShowScorer) parts?.first else null
                            )
                        )
                    }

                    var homeCancelled = prevHome != null && homeScore != null && homeScore < prevHome
                    var awayCancelled = prevAway != null && awayScore != null && awayScore < prevAway
                    // Kezdéskor a feed pár másodpercre magasabb állást is mutathat: ha a magasabb állás csak <90 mp-ig
                    // látszott, az nem volt valódi gól, az új állást csendben elfogadjuk.
                    val satKey = "sat:$localId"
                    seenStatusKeys.add(satKey)
                    val nowMs = System.currentTimeMillis()
                    val satParts = state.getString(satKey, null)?.split("@")
                    val satScore = satParts?.getOrNull(0)
                    val satAt = satParts?.getOrNull(1)?.toLongOrNull() ?: 0L
                    val curScoreStr = "${homeScore ?: -1}-${awayScore ?: -1}"
                    if ((homeCancelled || awayCancelled) && satScore == "${prevHome ?: -1}-${prevAway ?: -1}" &&
                        nowMs - satAt < 90_000L
                    ) {
                        homeCancelled = false
                        awayCancelled = false
                        suppressCancelEvents = true
                    } else if (homeCancelled || awayCancelled) {
                        // valódi (hosszabb ideje fennálló) állás csökkent: az eredeti ellenőrzés dönt
                    }
                    if (satScore != curScoreStr) stateEditor.putString(satKey, "$curScoreStr@$nowMs")
                    // Kezdéskor a feed néha ingadozik: a csökkenést csak akkor hisszük el, ha a meccs már
                    // korábban is futott, és a csökkent állás a következő ellenőrzésnél is ugyanaz.
                    val pendingKey = "cpend:$localId"
                    seenStatusKeys.add(pendingKey)
                    val glitchKey = "glitch:$localId"
                    seenStatusKeys.add(glitchKey)
                    val glitch = (homeCancelled || awayCancelled) &&
                        ScoreGuard.isGlitch(prevHome, prevAway, homeScore, awayScore)
                    if (!glitch) stateEditor.remove(glitchKey)
                    if (glitch) {
                        // Több gól egyszerre tűnt el: adathiba, nem szólunk. Egy ideig a régi állás az alap,
                        // utána csendben elfogadjuk az újat.
                        val since = state.getString(glitchKey, null)?.toLongOrNull() ?: nowMs
                        stateEditor.putString(glitchKey, since.toString())
                        stateEditor.remove(pendingKey)
                        homeCancelled = false
                        awayCancelled = false
                        suppressCancelEvents = true
                        if (nowMs - since < ScoreGuard.GLITCH_HOLD_MS) newScores[localId] = "$prevHome-$prevAway"
                    } else if (homeCancelled || awayCancelled) {
                        val nowText = "${homeScore ?: -1}-${awayScore ?: -1}"
                        // „állás@mióta”: a csökkent állásnak két ellenőrzésen át ÉS legalább 6 percig kell látszania,
                        // mert a StatPal élő állása néha visszaugrik (0-1 → 0-0 → 0-1)
                        val pend = state.getString(pendingKey, null).orEmpty()
                        val pendText = pend.substringBefore("@")
                        val pendSince = pend.substringAfter("@", "").toLongOrNull() ?: nowMs
                        val confirmed = statusBefore != null && pendText == nowText && nowMs - pendSince >= 6 * 60_000L
                        if (confirmed) {
                            stateEditor.remove(pendingKey)
                        } else {
                            stateEditor.putString(pendingKey, if (pendText == nowText) "$nowText@$pendSince" else "$nowText@$nowMs")
                            homeCancelled = false
                            awayCancelled = false
                            // A régi állás marad az alap, így a következő ellenőrzés újra összeveti
                            newScores[localId] = "${prevHome ?: -1}-${prevAway ?: -1}"
                            suppressCancelEvents = true
                        }
                    } else {
                        stateEditor.remove(pendingKey)
                    }
                    if (homeCancelled || awayCancelled) {
                        // megerősített visszavonás: ugyanaz az állás később újra gólnak számít
                        stateEditor.remove(goalKey)
                    }
                    if ((homeCancelled || awayCancelled) && prefs.notifyGoalCancelled) {
                        val who = if (homeCancelled) homeName else awayName
                        com.example.tippscores.data.local.AppLog.warn(
                            "GoalCancel",
                            Exception("pontcsökkenés: $homeName–$awayName, előző=$prevHome-$prevAway, most=$homeScore-$awayScore, státusz=$statusNow")
                        )
                        notifyIfBackground(
                            context = appContext,
                            notificationId = notificationBase + 6,
                            title = "↩ Állás módosult: $who (gól visszavonva vagy javítva)",
                            text = "$homeName ${homeScore ?: 0} - ${awayScore ?: 0} $awayName",
                            force = true
                        )
                    }

                    // A feed visszavonás-eseményei (VAR): akkor is jelez, ha az állás még nem változott,
                    // vagy a gól és a visszavonás két ellenőrzés között történt
                    val cancelEvents = cancelEventCount(match)
                    val suppressVar = suppressCancelEvents
                    suppressCancelEvents = false
                    val cancelBefore = state.getInt("varc:$localId", -1)
                    if (prefs.notifyGoalCancelled && !(homeCancelled || awayCancelled) && !suppressVar &&
                        statusBefore != null && cancelBefore >= 0 && cancelEvents > cancelBefore
                    ) {
                        com.example.tippscores.data.local.AppLog.warn(
                            "GoalCancel",
                            Exception("VAR-esemény: $homeName–$awayName, állás=$homeScore-$awayScore, státusz=$statusNow, események=$cancelBefore→$cancelEvents")
                        )
                        notifyIfBackground(
                            context = appContext,
                            notificationId = notificationBase + 6,
                            title = "❌ Gól visszavonva! (VAR)",
                            text = scoreText,
                            force = true
                        )
                    }
                    stateEditor.putInt("varc:$localId", cancelEvents)
                    seenStatusKeys.add("varc:$localId")

                    if (goalNew && prefs.goalRecalcNotify && !finished) {
                        GoalRecalcNotifier.afterGoal(
                            context = appContext,
                            leagueId = league.id,
                            matchId = mainId,
                            homeName = homeName,
                            awayName = awayName,
                            homeTeamId = match.home?.id,
                            awayTeamId = match.away?.id
                        )
                    }

                    // --- Piros lap ---
                    val reds = redCards(match, homeName, awayName)
                    val redsBefore = state.getInt("reds:$localId", -1)
                    if (prefs.notifyRedCard && redsBefore >= 0 && reds.size > redsBefore) {
                        val last = reds.last()
                        notifyIfBackground(
                            context = appContext,
                            notificationId = notificationBase + 5,
                            title = "🟥 Piros lap! ${last.first}",
                            text = "$scoreText\n🟥 ${last.second}"
                        )
                    }
                    stateEditor.putInt("reds:$localId", reds.size)
                    seenStatusKeys.add("reds:$localId")
                }
            }

            prefs.lastKnownScores = newScores

            // --- Kezdőcsapat-értesítés a kedvenc (még nem kezdődött) meccsekre ---
            if (withLineups && prefs.notifyLineup) {
                checkLineups(
                    context = appContext,
                    key = statpalKey,
                    favoriteMatchIds = favoriteMatchIds - liveMatchIds,
                    state = state,
                    stateEditor = stateEditor
                )
            }

            if (followedPlayers.isNotEmpty() && playerEventsChanged) {
                // A már nem látott meccsek bejegyzéseit időnként töröljük.
                if (seenPlayerEvents.size > 1500) {
                    val liveLocalIds = newScores.keys
                    seenPlayerEvents.removeAll { entry ->
                        val parts = entry.split(":")
                        parts.size >= 2 && parts[1] !in liveLocalIds
                    }
                }
                stateEditor.putStringSet("player_events_seen", seenPlayerEvents)
            }

            // A régi, már nem látott meccsállapotokat időnként töröljük.
            val oldStatusKeys = state.all.keys.filter { it.startsWith("status:") || it.startsWith("reds:") || it.startsWith("varc:") }
            if (oldStatusKeys.size > 400) {
                oldStatusKeys
                    .filterNot { it in seenStatusKeys }
                    .forEach { stateEditor.remove(it) }
            }

            stateEditor.apply()

        return liveMatchIds.size
    }

    /**
     * A kedvenc mérkőzésekre (legfeljebb 5 darab futásonként) megnézi, hogy
     * megjelent-e az összeállítás; ha igen, egyszer értesít. Egy meccsre
     * legfeljebb 40 próbálkozás (kb. 10 óra) van, hogy ne fogyjon feleslegesen
     * az API-keret.
     */
    private suspend fun checkLineups(
        context: Context,
        key: String,
        favoriteMatchIds: Set<String>,
        state: android.content.SharedPreferences,
        stateEditor: android.content.SharedPreferences.Editor
    ) {
        var checked = 0

        for (matchId in favoriteMatchIds) {
            if (checked >= 5) break
            if (state.getBoolean("lineupNotified:$matchId", false)) continue

            val attempts = state.getInt("lineupTries:$matchId", 0)
            if (attempts >= 40) continue

            checked++
            stateEditor.putInt("lineupTries:$matchId", attempts + 1)

            try {
                val json = NetworkModule.statpalMatchDetailsApi.getDetails(
                    url = "https://statpal.io/api/v2/soccer/team-lineups?match_id=$matchId",
                    accessKey = key
                )
                val text = json.toString().lowercase()
                val hasLineup = text.contains("starting_xi") || text.contains("startxi")

                if (hasLineup) {
                    val home = json.getAsJsonObject("home")?.get("team_name")?.asString.orEmpty()
                    val away = json.getAsJsonObject("away")?.get("team_name")?.asString.orEmpty()

                    notifyIfBackground(
                        context = context,
                        notificationId = (matchId.hashCode() and 0x3FFFFFFF) + 4,
                        title = "📋 Megvan a kezdőcsapat",
                        text = if (home.isNotBlank() && away.isNotBlank()) "$home – $away" else "Kedvenc meccsed összeállítása elérhető"
                    )
                    stateEditor.putBoolean("lineupNotified:$matchId", true)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                AppLog.warn("GoalChecker", e)
            }
        }
    }

    /**
     * Ha az app nyitva van, nem küldünk rendszerértesítést (a gólsáv és a rezgés
     * jelzi a gólt), de az állapotot ettől még frissítjük, így később nincs dupla.
     */
    /** Csak a gólok és a lapok (és a kedvenc játékosok eseményei) kerülnek felolvasásra. */
    private fun shouldSpeak(title: String): Boolean =
        listOf("⚽", "❌", "🟥", "🟨", "⭐", "🅰").any { title.startsWith(it) }

    private fun notifyIfBackground(
        context: Context,
        notificationId: Int,
        title: String,
        text: String,
        speech: String? = null,
        /** Igaz: az app előterében is jelez (a visszavont gólt az előtér-sáv nem mindig fedi le). */
        force: Boolean = false
    ) {
        if (AppForeground.inForeground && !force) return

        // Hangos kommentár (gól, lap, kedvenc játékos eseménye) - a beállítások szerint
        if (shouldSpeak(title)) {
            SpeechCommentator.speakIfEnabled(context, speech ?: "$title. ${SpeechCommentator.scoreForSpeech(text)}", background = true)
        }

        // „Nálam” meccs (szelvényen vagy kitűzve): a szöveg jelzi, mit jelent a szelvényednek
        val mine = MyMatches.note(context, "$title $text")

        NotificationHelper.showGoalNotification(
            context = context,
            notificationId = notificationId,
            title = if (mine != null && mine.startsWith("🎟")) "🎟 $title" else title,
            text = if (mine != null) "$text\n$mine" else text,
            kind = MyMatches.kindFor(
                context, title, text,
                fallback = if (isFavoriteEvent(context, title, text)) EventKind.FAV else NotificationHelper.kindFromTitle(title)
            )
        )
    }

    /** Kedvenc csapat gólja, visszavont gólja, piros lapja vagy a meccs vége: saját hang/rezgés. */
    private fun isFavoriteEvent(context: Context, title: String, text: String): Boolean {
        return try {
            val relevant = title.contains("⚽") || title.contains("🟥") || title.contains("❌") || title.contains("🏁")
            if (!relevant) return false
            val teams = com.example.tippscores.data.local.ApiPreferences(context).favoriteTeamNames
            if (teams.isEmpty()) return false
            val low = text.lowercase()
            teams.any { t ->
                t.isNotBlank() && (low.contains(t.lowercase()) ||
                    low.contains(com.example.tippscores.data.localization.TeamNames.display(t).lowercase()))
            }
        } catch (e: Exception) {
            AppLog.warn("GoalChecker", e)
            false
        }
    }

    /**
     * Kedvenc játékosok eseményei: gól, gólpassz, lap, csere.
     * Egy meccset először látva csak "megjegyezzük" az eseményeket (nem értesítünk a régiekről).
     *
     * @return true, ha a már látott események halmaza változott
     */
    private fun handlePlayerEvents(
        context: Context,
        prefs: com.example.tippscores.data.local.ApiPreferences,
        match: StatpalMatchItem,
        localId: String,
        homeName: String,
        awayName: String,
        homeScore: Int?,
        awayScore: Int?,
        followed: Map<String, FollowedPlayer>,
        seen: MutableSet<String>
    ): Boolean {
        var changed = false

        val marker = "m:$localId"
        val firstSight = !seen.contains(marker)
        if (firstSight) {
            seen.add(marker)
            changed = true
        }

        val scoreLine = "$homeName ${homeScore ?: 0} - ${awayScore ?: 0} $awayName"

        JsonX.objects(JsonX.obj(match.events)?.get("event")).forEach { e ->
            val eventId = JsonX.text(e, "id") ?: return@forEach

            val playerId = JsonX.text(e, "player_id")
            val assistId = JsonX.text(e, "assist_id")
            val onId = JsonX.text(e, "player_on_id")
            val offId = JsonX.text(e, "player_off_id")

            val involved = listOfNotNull(playerId, assistId, onId, offId).any { followed.containsKey(it) }
            if (!involved) return@forEach

            val key = "e:$localId:$eventId"
            if (!seen.add(key)) return@forEach
            changed = true
            if (firstSight) return@forEach

            val type = JsonX.text(e, "type")?.lowercase().orEmpty()
            val minute = JsonX.text(e, "minute")?.let { "$it'" }.orEmpty()
            val base = (key.hashCode() and 0x3FFFFFFF) + 8

            fun nameOf(id: String?, eventName: String?): String =
                eventName?.takeIf { it.isNotBlank() }
                    ?: followed[id]?.name
                    ?: "Kedvenc játékos"

            when {
                type.contains("red") && playerId != null && followed.containsKey(playerId) ->
                    if (prefs.notifyPlayerCards) {
                        notifyIfBackground(
                            context, base,
                            "🟥 ${nameOf(playerId, JsonX.text(e, "player"))}: piros lap",
                            "$scoreLine\n$minute"
                        )
                    }

                type.contains("yellow") && playerId != null && followed.containsKey(playerId) ->
                    if (prefs.notifyPlayerCards) {
                        notifyIfBackground(
                            context, base,
                            "🟨 ${nameOf(playerId, JsonX.text(e, "player"))}: sárga lap",
                            "$scoreLine\n$minute"
                        )
                    }

                type.contains("goal") && !type.contains("miss") -> {
                    if (prefs.notifyPlayerGoals) {
                        if (playerId != null && followed.containsKey(playerId)) {
                            notifyIfBackground(
                                context, base,
                                "⭐ ${nameOf(playerId, JsonX.text(e, "player"))} gólt lőtt!",
                                "$scoreLine\n⚽ $minute"
                            )
                        } else if (assistId != null && followed.containsKey(assistId)) {
                            notifyIfBackground(
                                context, base,
                                "⭐ ${nameOf(assistId, JsonX.text(e, "assist_player"))}: gólpassz!",
                                "$scoreLine\n🅰️ $minute"
                            )
                        }
                    }
                }

                type.contains("sub") ->
                    if (prefs.notifyPlayerSubs) {
                        if (onId != null && followed.containsKey(onId)) {
                            notifyIfBackground(
                                context, base,
                                "🔄 ${nameOf(onId, JsonX.text(e, "player_on"))} beállt",
                                "$scoreLine\n$minute"
                            )
                        } else if (offId != null && followed.containsKey(offId)) {
                            notifyIfBackground(
                                context, base,
                                "🔄 ${nameOf(offId, JsonX.text(e, "player_off"))} lecserélve",
                                "$scoreLine\n$minute"
                            )
                        }
                    }
            }
        }

        return changed
    }

    /** A feed piros lapos eseményei időrendben: (csapat neve, "Játékos 67'"). */
    private fun redCards(
        match: StatpalMatchItem,
        homeName: String,
        awayName: String
    ): List<Pair<String, String>> {
        val result = mutableListOf<Triple<Int, String, String>>()

        JsonX.objects(JsonX.obj(match.events)?.get("event")).forEach { e ->
            val type = JsonX.text(e, "type")?.lowercase().orEmpty()
            if (!type.contains("red")) return@forEach
            val team = if (JsonX.text(e, "team")?.lowercase() == "home") homeName else awayName
            val minute = JsonX.toInt(JsonX.text(e, "minute")) ?: 0
            val player = JsonX.text(e, "player") ?: "Játékos"
            result += Triple(minute, team, "$player $minute'")
        }

        return result.sortedBy { it.first }.map { it.second to it.third }
    }

    /** A feed visszavont gólra / VAR-döntésre utaló eseményeinek száma. */
    private fun cancelEventCount(match: StatpalMatchItem): Int {
        var n = 0
        JsonX.objects(JsonX.obj(match.events)?.get("event")).forEach { e ->
            val text = listOf("type", "result", "comment", "detail", "description")
                .mapNotNull { JsonX.text(e, it) }.joinToString(" ").lowercase()
            if (isCancelText(text)) n++
        }
        return n
    }

    private val VAR_WORD = Regex("\\bvar\\b")

    internal fun isCancelText(text: String): Boolean {
        val t = text.lowercase()
        val strong = t.contains("cancel") || t.contains("disallow") || t.contains("annul") ||
            t.contains("no goal") || t.contains("overturn") ||
            (VAR_WORD.containsMatchIn(t) && t.contains("revoked"))
        if (!strong) return false
        // Tizenegyes-visszavonás vagy más nem gólra vonatkozó esemény nem „gól visszavonva”
        if (t.contains("penalt") && !t.contains("goal")) return false
        return true
    }

    /** A pontszerző csapat utolsó gólja: (játékos, perc). */
    private fun lastGoalParts(match: StatpalMatchItem, home: Boolean): Pair<String, Int>? {
        val side = if (home) "home" else "away"
        var best: Pair<String, Int>? = null
        JsonX.objects(JsonX.obj(match.events)?.get("event")).forEach { e ->
            val type = JsonX.text(e, "type")?.lowercase().orEmpty()
            if (!type.contains("goal") && !type.contains("pen")) return@forEach
            if (type.contains("miss")) return@forEach
            if (JsonX.text(e, "team")?.lowercase() != side) return@forEach
            val player = JsonX.text(e, "player") ?: return@forEach
            val minute = JsonX.toInt(JsonX.text(e, "minute")) ?: 0
            if (best == null || minute >= best!!.second) best = player to minute
        }
        return best
    }

    /** A pontszerző csapat utolsó gólja a feed eseményeiből, pl. "Tanaka 75'". */
    private fun lastGoalText(match: StatpalMatchItem, home: Boolean): String? {
        val side = if (home) "home" else "away"
        var bestMinute = -1
        var bestText: String? = null

        JsonX.objects(JsonX.obj(match.events)?.get("event")).forEach { e ->
            val type = JsonX.text(e, "type")?.lowercase().orEmpty()
            if (!type.contains("goal") && !type.contains("pen")) return@forEach
            if (type.contains("miss")) return@forEach
            if (JsonX.text(e, "team")?.lowercase() != side) return@forEach
            val player = JsonX.text(e, "player") ?: return@forEach
            val minute = JsonX.toInt(JsonX.text(e, "minute")) ?: 0
            if (minute >= bestMinute) {
                bestMinute = minute
                bestText = "$player $minute'"
            }
        }
        return bestText
    }

    private val FINISHED_STATUSES = setOf("FT", "AET", "PEN", "AP", "FINISHED")
    private val HALF_TIME_STATUSES = setOf("HT", "HALF TIME", "HALFTIME", "PAUSE", "PAUSED")

    private fun localMatchId(match: StatpalMatchItem): String {
        return match.mainId?.takeIf { it.isNotBlank() }
            ?.let { MatchIds.idFor(it, match.home?.name.orEmpty(), match.away?.name.orEmpty()) }
            ?: listOf(
                match.date.orEmpty(),
                match.time.orEmpty(),
                match.home?.name.orEmpty(),
                match.away?.name.orEmpty()
            ).joinToString("|")
    }
}
