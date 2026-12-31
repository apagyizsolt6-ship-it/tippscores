package com.example.tippscores.data.repository

import com.example.tippscores.data.local.AppLog
import com.example.tippscores.data.local.ApiPreferences
import com.example.tippscores.data.local.MatchDao
import com.example.tippscores.data.local.MatchEntity
import com.example.tippscores.data.local.TipStore
import com.example.tippscores.data.local.toMatch
import com.example.tippscores.data.localization.CountryLocalizer
import com.example.tippscores.data.localization.FeaturedLeagues
import com.example.tippscores.data.localization.LeagueLocalizer
import com.example.tippscores.data.model.Match
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import com.example.tippscores.data.model.ScheduleEntry
import com.example.tippscores.data.remote.NetworkModule
import com.example.tippscores.data.remote.StatpalLeagueItem
import com.example.tippscores.data.remote.StatpalMatchItem
import com.example.tippscores.domain.MatchIds
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.flowOn
import retrofit2.HttpException
import java.io.IOException
import java.text.Normalizer
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

/** Naplózási célú kivétel-típus (a Diagnosztika „csendes hibák” listájában jelenik meg). */
private class LiveDropout(message: String) : Exception(message)

/** Ennyi ideig marad a listában egy korábban élő meccs, ha a StatPal félidőben kihagyja a hírfolyamból. */
private const val MISSING_LIVE_GRACE_MS = 40L * 60 * 1000

class MatchRepository(
    private val matchDao: MatchDao,
    private val apiPreferences: ApiPreferences
) {

    // Rendezett, stabil sorrend: az élő frissítés (REPLACE) új sorazonosítót
    // adna a soroknak, ezért a sorrendet itt, determinisztikusan állítjuk elő.
    val allMatches: Flow<List<Match>> =
        matchDao.getAllMatches().map { entities ->
            entities
                .sortedWith(
                    compareBy<MatchEntity> { timeSortKey(it.status, it.isLive) }
                        .thenBy { it.leagueCountry }
                        .thenBy { it.leagueName }
                        .thenBy { it.homeTeam }
                        .thenBy { it.id }
                )
                .map { it.toMatch() }
        }.flowOn(Dispatchers.Default)

    // ========================================================
    // NAPI MÉRKŐZÉSEK
    // ========================================================

    suspend fun fetchMatchesForOffset(
        offset: Int = 0,
        clearOnError: Boolean = true
    ) {

        val statpalKey =
            apiPreferences.statpalApiKey.trim()

        if (statpalKey.isEmpty()) {
            matchDao.clearMatches()
            throw IllegalStateException(
                "A StatPal API-kulcs nincs megadva."
            )
        }

        val safeOffset =
            offset.coerceIn(-7, 7)

        try {

            val previousById =
                snapshotPreviousMatches()

            // FIGYELEM: itt már NEM töröljük előre a listát – a végén
            // egyetlen tranzakcióban cseréljük (nincs villogás).

            // ------------------------------------------------
            // 1. StatPal mérkőzések
            // ------------------------------------------------

            val response =
                fetchDailyAligned(
                    offset = safeOffset,
                    key = statpalKey
                )

            // ------------------------------------------------
            // StatPal mérkőzések (csak Statpal logók)
            // ------------------------------------------------

            if (safeOffset == 0) {
                com.example.tippscores.data.remote.FeedStatus.record(response.data?.updated)
            }

            val entities =
                buildEntities(
                    leagues = response.data?.leagues.orEmpty(),
                    offsetDays = safeOffset,
                    forceLive = false,
                    previousById = previousById,
                    teamLogos = emptyMap()
                )

            val sortedEntities =
                entities.sortedWith(
                    compareBy<MatchEntity> {
                        timeSortKey(
                            it.status,
                            it.isLive
                        )
                    }
                        .thenBy {
                            it.leagueCountry
                        }
                        .thenBy {
                            it.leagueName
                        }
                        .thenBy {
                            it.homeTeam
                        }
                )

            if (response.data == null) {
                if (clearOnError) matchDao.clearMatches()
                throw IllegalStateException(
                    "A StatPal üres választ adott a kiválasztott napra."
                )
            }

            // A napi hírfolyam szünetben / napváltáskor kihagyhat egy még futó meccset:
            // az élő hírfolyamból pótoljuk a hiányzó, valóban élő meccseket, és ami egyik forrásban
            // sincs, de az előbb még élő volt, azt (legfeljebb 40 percig) megtartjuk. Mindez a csere ELŐTT,
            // memóriában készül el, és egyetlen tranzakcióban kerül be: a lista egy pillanatra sem veszít el
            // élő meccset (korábban a csere után külön írás pótolta, és közben „kiesett" a meccs).
            val finalList = ArrayList<MatchEntity>(sortedEntities)

            if (safeOffset == 0) {
                try {
                    val liveResponse =
                        NetworkModule.statpalApi.getLiveMatches(statpalKey)

                    val have =
                        sortedEntities.map { it.id }.toHashSet()

                    val haveById = sortedEntities.associateBy { it.id }
                    val extra =
                        buildEntities(
                            leagues = liveResponse.data?.leagues.orEmpty(),
                            offsetDays = 0,
                            forceLive = false,
                            previousById = previousById,
                            teamLogos = emptyMap()
                        ).map { e ->
                            val f = haveById[e.id]
                            if (f != null && (f.homeTeam != e.homeTeam || f.awayTeam != e.awayTeam)) e.copy(id = uniqueIdFor(e)) else e
                        }.filter {
                            it.id !in have &&
                                it.isLive &&
                                !TipStore.isFinishedStatus(it.status)
                        }

                    finalList.addAll(extra)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    AppLog.warn("MatchRepository", e)
                    // A pótlás hibája nem akaszthatja meg a napi lista betöltését.
                }

                val present = finalList.map { it.id }.toHashSet()
                finalList.addAll(retainMissingLive(previousById, present, finalList.map { pairKey(it) }.toHashSet()))
            }

            matchDao.replaceAll(finalList)

        } catch (e: HttpException) {

            e.printStackTrace()

            if (clearOnError) matchDao.clearMatches()

            val detail =
                try {
                    e.response()
                        ?.errorBody()
                        ?.string()
                } catch (e: Exception) {
                    AppLog.warn("MatchRepository", e)
                    null
                }

            throw Exception(
                "Statpal API hiba (${e.code()}): " +
                    when (e.code()) {

                        401, 403 ->
                            "érvénytelen vagy inaktív API kulcs."

                        429 ->
                            "túllépted a napi/perces lekérési limitet."

                        else ->
                            detail?.takeIf {
                                it.isNotBlank()
                            } ?: e.message()
                    }
            )

        } catch (e: IOException) {

            e.printStackTrace()

            if (clearOnError) matchDao.clearMatches()

            throw Exception(
                "Nincs internetkapcsolat, vagy a szerver nem elérhető: ${e.message}"
            )

        } catch (e: Exception) {

            e.printStackTrace()

            if (clearOnError) matchDao.clearMatches()

            throw e
        }
    }

    // ========================================================
    // ÉLŐ EREDMÉNYEK FRISSÍTÉSE A LISTA TÖRLÉSE NÉLKÜL
    // ========================================================

    /**
     * A megnyitott meccs 15 másodperces automatikus frissítéséhez: az élő
     * mérkőzések új állását beírja az adatbázisba (azonos azonosító alapján
     * felülírja a sort), de a napi listát NEM törli, így nem villog a lista.
     */
    suspend fun refreshLiveScores(): Boolean {
        val statpalKey = apiPreferences.statpalApiKey.trim()
        if (statpalKey.isEmpty()) return false

        return try {
            val previousById = snapshotPreviousMatches()

            val response = NetworkModule.statpalApi.getLiveMatches(statpalKey)

            val entities = buildEntities(
                leagues = response.data?.leagues.orEmpty(),
                offsetDays = 0,
                forceLive = false,
                previousById = previousById,
                teamLogos = emptyMap()
            ).map { entity ->
                val prev = previousById[entity.id]
                var e = entity
                // Ha a live feed nem ad logót / azonosítót, a napi listából megőrizzük.
                if (prev != null) {
                    e = e.copy(
                        homeTeamLogo = e.homeTeamLogo.ifBlank { prev.homeTeamLogo },
                        awayTeamLogo = e.awayTeamLogo.ifBlank { prev.awayTeamLogo },
                        homeTeamId = e.homeTeamId ?: prev.homeTeamId,
                        awayTeamId = e.awayTeamId ?: prev.awayTeamId
                    )
                }
                // A live feed a nap NEM élő meccseit is tartalmazhatja: az "élő" jelzést
                // csak a valódi státusz alapján adjuk (forceLive = false).
                if (TipStore.isFinishedStatus(e.status)) e.copy(isLive = false) else e
            }

            if (entities.isNotEmpty()) {
                matchDao.insertMatches(entities)
            }
            entities.isNotEmpty()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            e.printStackTrace()
            false
        }
    }

    // ========================================================
    // ÉLŐ MÉRKŐZÉSEK
    // ========================================================

    suspend fun fetchLiveMatches() {

        val statpalKey =
            apiPreferences.statpalApiKey.trim()

        if (statpalKey.isEmpty()) {
            matchDao.clearMatches()

            throw IllegalStateException(
                "A StatPal API-kulcs nincs megadva."
            )
        }

        var previousById0: Map<String, MatchEntity> = emptyMap()

        try {

            val previousById =
                snapshotPreviousMatches()
            previousById0 = previousById

            // A listát nem töröljük előre: a hálózati várakozás alatt sem üresedik ki (a csere atomi).

            // ------------------------------------------------
            // StatPal LIVE
            // ------------------------------------------------

            val response =
                NetworkModule.statpalApi.getLiveMatches(
                    statpalKey
                )

            val entities =
                buildEntities(
                    leagues = response.data?.leagues.orEmpty(),
                    offsetDays = 0,
                    forceLive = true,
                    previousById = previousById,
                    teamLogos = emptyMap()
                )

            val keep = retainMissingLive(
                previousById,
                entities.map { it.id }.toHashSet(),
                entities.map { pairKey(it) }.toHashSet()
            )
            matchDao.replaceAll(entities + keep)

        } catch (e: HttpException) {

            e.printStackTrace()

            if (previousById0.isEmpty()) matchDao.clearMatches()

            throw Exception(
                "Statpal API hiba (${e.code()}): " +
                    when (e.code()) {

                        401, 403 ->
                            "érvénytelen vagy inaktív API kulcs."

                        429 ->
                            "túllépted a napi/perces lekérési limitet."

                        else ->
                            e.message()
                    }
            )

        } catch (e: IOException) {

            e.printStackTrace()

            if (previousById0.isEmpty()) matchDao.clearMatches()

            throw Exception(
                "Nincs internetkapcsolat, vagy a szerver nem elérhető: ${e.message}"
            )

        } catch (e: Exception) {

            e.printStackTrace()

            if (previousById0.isEmpty()) matchDao.clearMatches()

            throw e
        }
    }

    // ========================================================
    // NAPI LISTA – A VALÓDI DÁTUMHOZ IGAZÍTVA
    // ========================================================

    /**
     * A StatPal "mai" napja hajnalban még a tegnapi lehet (más időzóna szerint vált).
     * Ha a kapott meccsek túlnyomó többségének dátuma korábbi, mint a kért nap,
     * a következő offset listáját kérjük le, és ha annak dátuma stimmel, azt használjuk.
     */
    private suspend fun fetchDailyAligned(
        offset: Int,
        key: String
    ): com.example.tippscores.data.remote.StatpalDailyResponseDto {

        val first = NetworkModule.statpalApi.getDailyMatches(
            offset = offset,
            accessKey = key
        )

        val expected = ymdForOffset(offset)
        val got = dominantYmd(first)

        if (got != null && got < expected && offset < 7) {
            try {
                val second = NetworkModule.statpalApi.getDailyMatches(
                    offset = offset + 1,
                    accessKey = key
                )
                if (dominantYmd(second) == expected) return second
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                AppLog.warn("MatchRepository", e)
                // marad az első válasz
            }
        }

        return first
    }

    private fun ymdForOffset(offsetDays: Int): Int {
        val c = Calendar.getInstance()
        c.add(Calendar.DAY_OF_YEAR, offsetDays)
        return c.get(Calendar.YEAR) * 10000 +
            (c.get(Calendar.MONTH) + 1) * 100 +
            c.get(Calendar.DAY_OF_MONTH)
    }

    /** A válasz leggyakoribb meccsdátuma (ééééhhnn), vagy null, ha nem olvasható. */
    private fun dominantYmd(
        response: com.example.tippscores.data.remote.StatpalDailyResponseDto
    ): Int? {
        val counts = HashMap<Int, Int>()
        val dmy = Regex("(\\d{1,2})[.\\-/](\\d{1,2})[.\\-/](\\d{4})")
        val ymd = Regex("(\\d{4})[.\\-/](\\d{1,2})[.\\-/](\\d{1,2})")

        response.data?.leagues.orEmpty().forEach { league ->
            league.matches.orEmpty().forEach { m ->
                val raw = m.date.orEmpty()
                val a = dmy.find(raw)
                val b = ymd.find(raw)
                val value = when {
                    a != null -> {
                        val d = a.groupValues[1].toIntOrNull()
                        val mo = a.groupValues[2].toIntOrNull()
                        val y = a.groupValues[3].toIntOrNull()
                        if (d != null && mo != null && y != null) y * 10000 + mo * 100 + d else null
                    }
                    b != null -> {
                        val y = b.groupValues[1].toIntOrNull()
                        val mo = b.groupValues[2].toIntOrNull()
                        val d = b.groupValues[3].toIntOrNull()
                        if (d != null && mo != null && y != null) y * 10000 + mo * 100 + d else null
                    }
                    else -> null
                }
                if (value != null) counts[value] = (counts[value] ?: 0) + 1
            }
        }
        return counts.maxByOrNull { it.value }?.key
    }

    // ========================================================
    // DÁTUM OFFSET
    // ========================================================

    private fun dateForOffset(
        offsetDays: Int
    ): String {

        val calendar =
            Calendar.getInstance()

        calendar.add(
            Calendar.DAY_OF_YEAR,
            offsetDays
        )

        return String.format(
            Locale.US,
            "%04d-%02d-%02d",
            calendar.get(Calendar.YEAR),
            calendar.get(Calendar.MONTH) + 1,
            calendar.get(Calendar.DAY_OF_MONTH)
        )
    }

    // ========================================================
    // CSAPATNÉV NORMALIZÁLÁS
    // ========================================================

    private fun normalizeTeamName(
        value: String
    ): String {

        var text =
            value.trim().lowercase(Locale.getDefault())

        // Ékezetek eltávolítása
        text =
            Normalizer
                .normalize(
                    text,
                    Normalizer.Form.NFD
                )
                .replace(
                    Regex("\\p{InCombiningDiacriticalMarks}+"),
                    ""
                )

        // Gyakori jelek eltávolítása
        text =
            text.replace(
                Regex("[^a-z0-9]+"),
                ""
            )

        // Néhány gyakori elnevezési eltérés
        text =
            text.replace(
                "footballclub",
                ""
            )

        text =
            text.replace(
                "fc",
                ""
            )

        text =
            text.replace(
                "cf",
                ""
            )

        text =
            text.replace(
                "afc",
                ""
            )

        text =
            text.replace(
                "sc",
                ""
            )

        text =
            text.replace(
                "club",
                ""
            )

        return text
    }

    // ========================================================
    // LOGÓ FELKERESÉSE
    // ========================================================

    // ========================================================
    // NÉPSZERŰ CSAPATOK LOGÓ FALLBACK (ha az API nem ad logót)
    // ========================================================

        private val popularTeamLogos = mapOf(
        // Angol Premier League
        "manchestercity" to "https://upload.wikimedia.org/wikipedia/en/e/eb/Manchester_City_FC_badge.svg",
        "manchesterunited" to "https://upload.wikimedia.org/wikipedia/en/7/7a/Manchester_United_FC_crest.svg",
        "liverpool" to "https://upload.wikimedia.org/wikipedia/en/0/0c/Liverpool_FC.svg",
        "arsenal" to "https://upload.wikimedia.org/wikipedia/en/5/53/Arsenal_FC.svg",
        "chelsea" to "https://upload.wikimedia.org/wikipedia/en/c/cc/Chelsea_FC.svg",
        "tottenham" to "https://upload.wikimedia.org/wikipedia/en/b/b4/Tottenham_Hotspur.svg",
        "newcastle" to "https://upload.wikimedia.org/wikipedia/en/5/56/Newcastle_United_Logo.svg",
        "astonvilla" to "https://upload.wikimedia.org/wikipedia/en/f/f9/Aston_Villa_FC_crest_%282016%29.svg",
        "brighton" to "https://upload.wikimedia.org/wikipedia/en/f/fd/Brighton_%26_Hove_Albion_logo.svg",
        "westham" to "https://upload.wikimedia.org/wikipedia/en/c/c2/West_Ham_United_FC_logo.svg",
        // Spanyol
        "realmadrid" to "https://upload.wikimedia.org/wikipedia/en/5/56/Real_Madrid_CF.svg",
        "barcelona" to "https://upload.wikimedia.org/wikipedia/en/4/47/FC_Barcelona_%28crest%29.svg",
        "atleticomadrid" to "https://upload.wikimedia.org/wikipedia/en/f/f4/Atletico_Madrid_2017_logo.svg",
        "sevilla" to "https://upload.wikimedia.org/wikipedia/en/3/3b/Sevilla_FC_logo.svg",
        "valencia" to "https://upload.wikimedia.org/wikipedia/en/c/ce/Valenciacf.svg",
        "athletic" to "https://upload.wikimedia.org/wikipedia/en/9/98/Club_Athletic_Bilbao_logo.svg",
        // Német
        "bayern" to "https://upload.wikimedia.org/wikipedia/commons/1/1b/FC_Bayern_M%C3%BCnchen_logo_%282017%29.svg",
        "bayernmunich" to "https://upload.wikimedia.org/wikipedia/commons/1/1b/FC_Bayern_M%C3%BCnchen_logo_%282017%29.svg",
        "dortmund" to "https://upload.wikimedia.org/wikipedia/commons/6/67/Borussia_Dortmund_logo.svg",
        "leverkusen" to "https://upload.wikimedia.org/wikipedia/en/5/59/Bayer_04_Leverkusen_logo.svg",
        "leipzig" to "https://upload.wikimedia.org/wikipedia/en/0/04/RB_Leipzig_2014_logo.svg",
        "frankfurt" to "https://upload.wikimedia.org/wikipedia/commons/0/04/Eintracht_Frankfurt_Logo.svg",
        // Olasz
        "juventus" to "https://upload.wikimedia.org/wikipedia/commons/1/15/Juventus_FC_2017_logo.svg",
        "inter" to "https://upload.wikimedia.org/wikipedia/commons/0/05/FC_Internazionale_Milano_2021.svg",
        "milan" to "https://upload.wikimedia.org/wikipedia/commons/d/d0/Logo_of_AC_Milan.svg",
        "napoli" to "https://upload.wikimedia.org/wikipedia/commons/2/2d/SSC_Neapel.svg",
        "roma" to "https://upload.wikimedia.org/wikipedia/en/f/f7/AS_Roma_logo_%282017%29.svg",
        "lazio" to "https://upload.wikimedia.org/wikipedia/en/c/ce/S.S._Lazio_badge.svg",
        // Francia
        "psg" to "https://upload.wikimedia.org/wikipedia/en/a/a7/Paris_Saint-Germain_F.C..svg",
        "paris" to "https://upload.wikimedia.org/wikipedia/en/a/a7/Paris_Saint-Germain_F.C..svg",
        "marseille" to "https://upload.wikimedia.org/wikipedia/commons/d/d8/Olympique_Marseille_logo.svg",
        "lyon" to "https://upload.wikimedia.org/wikipedia/en/c/c6/Olympique_Lyonnais.svg",
        "monaco" to "https://upload.wikimedia.org/wikipedia/en/b/ba/AS_Monaco_FC.svg",
        // Magyar
        "ferencvaros" to "https://upload.wikimedia.org/wikipedia/en/8/8a/Ferencvarosi_TC_logo.svg",
        "ftc" to "https://upload.wikimedia.org/wikipedia/en/8/8a/Ferencvarosi_TC_logo.svg",
        "ujpest" to "https://upload.wikimedia.org/wikipedia/en/2/2e/Ujpest_FC_logo.svg",
        "debrecen" to "https://upload.wikimedia.org/wikipedia/en/4/4a/Debreceni_VSC_logo.svg",
        "honved" to "https://upload.wikimedia.org/wikipedia/en/1/1a/Budapest_Honved_FC_logo.svg",
        "puskas" to "https://upload.wikimedia.org/wikipedia/en/5/5a/Puskas_Akademia_FC_logo.svg"
    )

    private fun findTeamLogo(
        teamName: String?,
        teamLogos: Map<String, String>
    ): String {

        val name =
            teamName?.trim().orEmpty()

        if (name.isEmpty()) {
            return ""
        }

        val normalized =
            normalizeTeamName(name)

        if (normalized.isEmpty()) {
            return ""
        }

        // ----------------------------------------------------
        // 1. Pontos egyezés
        // ----------------------------------------------------

        teamLogos[normalized]
            ?.takeIf { it.isNotBlank() }
            ?.let {
                return it
            }

        // ----------------------------------------------------
        // 2. Tartalmazásos egyezés
        //
        // Pl. kisebb névváltozás esetén.
        // ----------------------------------------------------

        val candidate =
            teamLogos.entries.firstOrNull { entry ->

                val key =
                    entry.key

                key.length >= 4 &&
                    normalized.length >= 4 &&
                    (
                        key.contains(normalized) ||
                            normalized.contains(key)
                        )
            }

        return candidate?.value?.takeIf {
            it.isNotBlank()
        } ?: popularTeamLogos[normalized].orEmpty()
    }

    // ========================================================
    // ELŐZŐ ÁLLAPOT
    // ========================================================

    /**
     * A StatPal a félidő idejére kiveheti a meccset a hírfolyamból. Ami az előző listában élő volt,
     * de most egyik forrásban sincs, azt legfeljebb 40 percig megtartjuk (amíg vissza nem kerül).
     */
    private val missingLiveSince = HashMap<String, Long>()
    private val SCORE_DROP_CONFIRM_MS = 6 * 60_000L

    /**
     * Az utolsó frissítés ideje ebben a futásban. Ha az app újraindult, vagy régen frissült, az adatbázisban
     * maradt "élő" sorok elavultak (pl. tegnap esti meccsek 89'-nál megakadva): azokat nem szabad megtartani.
     */
    @Volatile
    private var lastRetainCheckAt = 0L

    private fun retainMissingLive(
        previousById: Map<String, MatchEntity>,
        presentIds: Set<String>,
        presentPairs: Set<String> = emptySet()
    ): List<MatchEntity> {
        val now = System.currentTimeMillis()
        val last = lastRetainCheckAt
        lastRetainCheckAt = now
        if (last == 0L || now - last > MISSING_LIVE_GRACE_MS) {
            synchronized(missingLiveSince) { missingLiveSince.clear() }
            return emptyList()
        }
        synchronized(missingLiveSince) {
            // Visszatért meccsek naplózása (a Diagnosztikában látszik, mennyi ideig hiányzott).
            missingLiveSince.entries.filter { it.key in presentIds }.forEach { (id, since) ->
                val m = previousById[id]
                val minutes = (now - since) / 60_000
                AppLog.warn(
                    "ÉlőKiesés",
                    LiveDropout("visszatért ~$minutes perc után: ${m?.homeTeam} – ${m?.awayTeam}")
                )
            }
            missingLiveSince.keys.removeAll(presentIds)

            val keep = ArrayList<MatchEntity>()
            for (m in previousById.values) {
                if (!m.isLive || m.id in presentIds || TipStore.isFinishedStatus(m.status)) continue
                // Ugyanaz a meccs más azonosítóval jött vissza (azonosító-ütközés után): nem esett ki
                if (pairKey(m) in presentPairs) { missingLiveSince.remove(m.id); continue }
                val isNew = !missingLiveSince.containsKey(m.id)
                val since = missingLiveSince.getOrPut(m.id) { now }
                if (isNew) {
                    AppLog.warn(
                        "ÉlőKiesés",
                        LiveDropout("kiesett a hírfolyamból: ${m.homeTeam} – ${m.awayTeam} (${m.status})")
                    )
                }
                if (now - since < MISSING_LIVE_GRACE_MS) keep.add(m)
            }
            return keep
        }
    }

    private suspend fun snapshotPreviousMatches():
        Map<String, MatchEntity> {

        return try {

            matchDao
                .getAllMatchesSnapshot()
                .associateBy {
                    it.id
                }

        } catch (e: Exception) {

            e.printStackTrace()

            emptyMap()
        }
    }

    // ========================================================
    // MECCSNAPTÁR (a következő napok kedvenc / követett meccsei)
    // ========================================================

    private class ScheduleDayItem(
        val entity: MatchEntity,
        val kickoffMillis: Long?
    )

    private val dayCache =
        java.util.concurrent.ConcurrentHashMap<Int, Pair<Long, List<Match>>>()

    /**
     * Egy tetszőleges nap (mai naptól számított [offset]) meccsei, az adatbázis ÉRINTÉSE nélkül.
     * A Tippjáték képernyő napválasztója használja; a főoldali lista így nem változik.
     * 20 percig gyorsítótárban marad; hiba esetén a lejárt gyorsítótár még jobb a semminél.
     */
    suspend fun fetchMatchesForDay(offset: Int, forceRefresh: Boolean = false): List<Match> {
        val key = apiPreferences.statpalApiKey.trim()
        if (key.isEmpty()) {
            throw IllegalStateException("A StatPal API-kulcs nincs megadva.")
        }
        val safeOffset = offset.coerceIn(-7, 7)
        val now = System.currentTimeMillis()
        val cached = dayCache[safeOffset]
        if (!forceRefresh && cached != null && now - cached.first < 20 * 60_000L) {
            return cached.second
        }
        return try {
            val response = fetchDailyAligned(offset = safeOffset, key = key)
            if (response.data == null) {
                throw IllegalStateException("A StatPal üres választ adott a kiválasztott napra.")
            }
            val entities = buildEntities(
                leagues = response.data?.leagues.orEmpty(),
                offsetDays = safeOffset,
                forceLive = false,
                previousById = emptyMap(),
                teamLogos = emptyMap()
            )
            val list = entities
                .sortedWith(
                    compareBy<MatchEntity> { timeSortKey(it.status, it.isLive) }
                        .thenBy { it.leagueCountry }
                        .thenBy { it.leagueName }
                        .thenBy { it.homeTeam }
                        .thenBy { it.id }
                )
                .map { it.toMatch() }
            dayCache[safeOffset] = now to list
            list
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            e.printStackTrace()
            cached?.second ?: throw e
        }
    }

    private val scheduleCache =
        java.util.concurrent.ConcurrentHashMap<Int, Pair<Long, List<ScheduleDayItem>>>()

    /**
     * A mai naptól [days] napra előre lekéri a napi listákat (az adatbázist NEM írja át),
     * és kiszűri a kedvenc meccseket / követett csapatok meccseit. A napi listák
     * 30 percig gyorsítótárban maradnak (a StatPal 12 óránként frissíti őket).
     */
    suspend fun fetchSchedule(
        days: Int = 7,
        followedTeams: Set<String>,
        favoriteIds: Set<String>,
        forceRefresh: Boolean = false
    ): List<ScheduleEntry> = coroutineScope {

        val key = apiPreferences.statpalApiKey.trim()
        if (key.isEmpty()) {
            throw IllegalStateException("A StatPal API-kulcs nincs megadva.")
        }

        val now = System.currentTimeMillis()

        val perDay = (0..days.coerceIn(1, 7)).map { offset ->
            async {
                val cached = scheduleCache[offset]
                if (!forceRefresh && cached != null && now - cached.first < 30 * 60_000L) {
                    cached.second
                } else {
                    try {
                        val response = NetworkModule.statpalApi.getDailyMatches(
                            offset = offset,
                            accessKey = key
                        )
                        val leagues = response.data?.leagues.orEmpty()

                        val entities = buildEntities(
                            leagues = leagues,
                            offsetDays = offset,
                            forceLive = false,
                            previousById = emptyMap(),
                            teamLogos = emptyMap()
                        )

                        // A pontos kezdési idő (UTC dátum + idő) azonosító szerint.
                        val kickoffById = HashMap<String, Long>()
                        leagues.forEach { league ->
                            val info = resolveLeagueInfo(league)
                            league.matches.orEmpty().forEach { match ->
                                val id = match.mainId?.takeIf { it.isNotBlank() }
                                    ?: buildFallbackId(match, info.leagueName)
                                utcKickoffMillis(match.date, match.time, offset)?.let {
                                    kickoffById[id] = it
                                }
                            }
                        }

                        val items = entities.map { ScheduleDayItem(it, kickoffById[it.id]) }
                        scheduleCache[offset] = now to items
                        items
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        e.printStackTrace()
                        // Hiba esetén a régebbi (lejárt) gyorsítótár még jobb a semminél.
                        cached?.second
                    }
                }
            }
        }.awaitAll()

        if (perDay.all { it == null }) {
            throw IllegalStateException("A meccsnaptár most nem tölthető be. Próbáld újra később.")
        }

        perDay
            .filterNotNull()
            .flatten()
            .distinctBy { it.entity.id }
            .mapNotNull { item ->
                val match = item.entity.toMatch()

                val homeFollowed = followedTeams.contains(match.homeTeam)
                val awayFollowed = followedTeams.contains(match.awayTeam)
                val favorite = favoriteIds.contains(match.id)

                if (!homeFollowed && !awayFollowed && !favorite) return@mapNotNull null
                if (TipStore.isFinishedStatus(match.status)) return@mapNotNull null

                ScheduleEntry(
                    match = match.copy(
                        isFavorite = favorite,
                        isHomeTeamFollowed = homeFollowed,
                        isAwayTeamFollowed = awayFollowed
                    ),
                    kickoffMillis = item.kickoffMillis
                )
            }
            .sortedWith(
                compareBy<ScheduleEntry> { it.kickoffMillis ?: Long.MAX_VALUE }
                    .thenBy { it.match.homeTeam }
            )
    }

    /** A StatPal dátuma ("DD.MM.YYYY") és UTC-ben megadott ideje alapján a kezdés epoch ms-ben. */
    private fun utcKickoffMillis(rawDate: String?, rawTime: String?, offsetDays: Int): Long? {
        val t = Regex("^(\\d{1,2}):(\\d{2})").find(rawTime?.trim().orEmpty()) ?: return null
        val hh = t.groupValues[1].toIntOrNull() ?: return null
        val mm = t.groupValues[2].toIntOrNull() ?: return null

        val cal = Calendar.getInstance(TimeZone.getTimeZone("UTC"))
        val d = Regex("(\\d{1,2})[.\\-/](\\d{1,2})[.\\-/](\\d{4})").find(rawDate.orEmpty())

        if (d != null) {
            val day = d.groupValues[1].toIntOrNull()
            val month = d.groupValues[2].toIntOrNull()
            val year = d.groupValues[3].toIntOrNull()
            if (day == null || month == null || year == null) return null
            cal.clear()
            cal.set(year, month - 1, day, hh, mm, 0)
        } else {
            cal.add(Calendar.DAY_OF_YEAR, offsetDays)
            cal.set(Calendar.HOUR_OF_DAY, hh)
            cal.set(Calendar.MINUTE, mm)
            cal.set(Calendar.SECOND, 0)
            cal.set(Calendar.MILLISECOND, 0)
        }
        return cal.timeInMillis
    }

    // ========================================================
    // KÖZÖS FELDOLGOZÁS
    // ========================================================

    private fun buildEntities(
        leagues: List<StatpalLeagueItem>,
        offsetDays: Int,
        forceLive: Boolean,
        previousById: Map<String, MatchEntity>,
        teamLogos: Map<String, String>
    ): List<MatchEntity> {

        val result =
            mutableListOf<MatchEntity>()

        for (league in leagues) {

            val info =
                resolveLeagueInfo(league)

            for (match in league.matches.orEmpty()) {

                val isLive =
                    if (forceLive) {
                        true
                    } else {
                        isLiveStatus(
                            match.status
                        )
                    }

                val localTime =
                    convertUtcTimeToLocal(
                        match.time,
                        offsetDays
                    )

                val status =
                    displayStatus(
                        rawStatus = match.status,
                        localTime = localTime,
                        rawDate = match.date,
                        rawTime = match.time,
                        isLive = isLive
                    )

                val matchId =
                    match.mainId
                        ?.takeIf {
                            it.isNotBlank()
                        }
                        ?: buildFallbackId(
                            match,
                            info.leagueName
                        )

                utcKickoffMillis(match.date, match.time, offsetDays)?.let {
                    com.example.tippscores.data.local.KickoffClock.put(matchId, it)
                }

                val newHomeScore =
                    match.home
                        ?.goals
                        ?.toIntOrNull()

                val newAwayScore =
                    match.away
                        ?.goals
                        ?.toIntOrNull()

                val previous =
                    previousById[matchId]

                com.example.tippscores.data.local.LiveReds.update(matchId, match.events)

                val homeJustScored =
                    previous != null &&
                        previous.homeScore != null &&
                        newHomeScore != null &&
                        newHomeScore >
                        previous.homeScore

                val awayJustScored =
                    previous != null &&
                        previous.awayScore != null &&
                        newAwayScore != null &&
                        newAwayScore >
                        previous.awayScore

                // ------------------------------------------------
                // LOGÓ – csak StatPal saját logója
                // ------------------------------------------------

                val homeLogo =
                    match.home
                        ?.logoUrl
                        ?.trim()
                        ?.takeIf {
                            it.isNotEmpty()
                        }
                        ?: findTeamLogo(
                            match.home?.name,
                            teamLogos
                        )

                val awayLogo =
                    match.away
                        ?.logoUrl
                        ?.trim()
                        ?.takeIf {
                            it.isNotEmpty()
                        }
                        ?: findTeamLogo(
                            match.away?.name,
                            teamLogos
                        )

                result.add(
                    MatchEntity(
                        id = matchId,

                        leagueName =
                            info.leagueName,

                        leagueCountry =
                            info.country,

                        leagueCountryFlag =
                            info.flag,

                        leagueId =
                            league.id
                                ?.trim()
                                ?.takeIf { it.isNotEmpty() },

                        presetOrder =
                            info.presetOrder,

                        homeTeam =
                            match.home
                                ?.name
                                ?.trim()
                                ?.takeUnless {
                                    it.isEmpty()
                                }
                                ?: "Hazai",

                        homeTeamId =
                            match.home?.id
                                ?.trim()
                                ?.takeIf { it.isNotEmpty() },

                        homeTeamLogo =
                            homeLogo,

                        awayTeam =
                            match.away
                                ?.name
                                ?.trim()
                                ?.takeUnless {
                                    it.isEmpty()
                                }
                                ?: "Vendég",

                        awayTeamId =
                            match.away?.id
                                ?.trim()
                                ?.takeIf { it.isNotEmpty() },

                        awayTeamLogo =
                            awayLogo,

                        homeScore =
                            newHomeScore,

                        awayScore =
                            newAwayScore,

                        homeJustScored =
                            homeJustScored,

                        awayJustScored =
                            awayJustScored,

                        status =
                            status,

                        isLive =
                            isLive,

                        tipPrediction =
                            null,

                        tipConfidence =
                            null,

                        hasVideoHighlight =
                            false,

                        videoUrl =
                            null
                    )
                )
            }
        }

        return dedupeIds(result, previousById)
    }

    /**
     * A feedben előfordulhat, hogy két különböző meccs ugyanazt az azonosítót kapja; az adatbázis egy azonosítóhoz
     * egy sort tárol, így az egyik eltűnne a listából (és a szelvény másik meccs állását mutatná).
     * Ilyenkor a másik meccs tartósan egyedi azonosítót kap ([MatchIds]). Ugyanaz a meccs kétszer: egyszer marad.
     */
    private fun dedupeIds(list: List<MatchEntity>, previousById: Map<String, MatchEntity>): List<MatchEntity> {
        MatchIds.learn(list.map { MatchIds.Row(it.id, it.homeTeam, it.awayTeam) }) { id ->
            previousById[id]?.let { MatchIds.Row(id, it.homeTeam, it.awayTeam) }
        }.forEach { AppLog.warn("AzonosítóÜtközés", LiveDropout("$it ugyanazt az azonosítót kapta")) }
        val seen = HashSet<String>()
        return list.map { e ->
            val mapped = MatchIds.idFor(e.id, e.homeTeam, e.awayTeam)
            val unique = uniqueIdFor(e)
            // Korábban már egyedi azonosítót kapott (pl. az app újraindulása előtt): azt tartja meg,
            // különben a meccs „kiesne", és új sorként jönne vissza
            val id = if (mapped != unique && previousById[unique]?.let { sameMatch(it, e) } == true) unique else mapped
            e.copy(id = id)
        }.filter { seen.add(it.id) }.map { stabilizeScore(it, previousById) }
    }

    /** Élő meccsnél a csökkenő állás kezdete (azonosító → (új állás, mikor láttuk először)). */
    private val scoreDropSince = HashMap<String, Pair<String, Long>>()

    /**
     * A StatPal élő állása néha visszaugrik (pl. 0-1 → 0-0 → 0-1), vagy a napi lista késik az élőhöz képest.
     * Ha egy élő meccs állása csökkenne, a korábbit tartjuk meg, amíg a kisebb állás folyamatosan,
     * legalább [SCORE_DROP_CONFIRM_MS] ideig látszik (valódi VAR-visszavonásnál ez megtörténik).
     * Ha közben a magasabb állás visszajön, az időzítő újraindul.
     */
    @Synchronized
    private fun stabilizeScore(e: MatchEntity, previousById: Map<String, MatchEntity>): MatchEntity {
        val p = previousById[e.id]
        val ph = p?.homeScore
        val pa = p?.awayScore
        val h = e.homeScore
        val a = e.awayScore
        val dropped = p != null && ph != null && pa != null && h != null && a != null && (h < ph || a < pa) &&
            (e.isLive || p.isLive) && homeAwayStable(p, e)
        if (!dropped) {
            scoreDropSince.remove(e.id)
            return e
        }
        val key = "$h-$a"
        val now = System.currentTimeMillis()
        val seen = scoreDropSince[e.id]
        if (seen == null || seen.first != key) {
            scoreDropSince[e.id] = key to now
            return e.copy(homeScore = ph, awayScore = pa)
        }
        return if (now - seen.second >= SCORE_DROP_CONFIRM_MS) {
            scoreDropSince.remove(e.id)
            e
        } else {
            e.copy(homeScore = ph, awayScore = pa)
        }
    }

    /** Ugyanaz a párosítás (az azonosító-ütközésnél ne vigyük át egy másik meccs állását). */
    private fun homeAwayStable(a: MatchEntity, b: MatchEntity): Boolean = sameMatch(a, b)

    private fun pairKey(e: MatchEntity): String = e.homeTeam.trim() + "|" + e.awayTeam.trim()

    private fun sameMatch(a: MatchEntity, b: MatchEntity): Boolean = pairKey(a) == pairKey(b)

    private fun uniqueIdFor(e: MatchEntity): String =
        e.id + "~" + Integer.toHexString((e.homeTeam + "|" + e.awayTeam).hashCode())

    // ========================================================
    // BAJNOKSÁG / ORSZÁG
    // ========================================================

    private data class ResolvedLeagueInfo(
        val country: String,
        val flag: String,
        val leagueName: String,
        val presetOrder: Int
    )

    private fun resolveLeagueInfo(
        league: StatpalLeagueItem
    ): ResolvedLeagueInfo {

        val countryAndLeague =
            league.name
                ?.trim()
                ?.takeUnless {
                    it.isEmpty()
                }
                ?: "Bajnokság"

        val parts =
            countryAndLeague.split(
                ":",
                limit = 2
            )

        val rawCountry =
            parts.getOrNull(0)
                ?.trim()
                ?.uppercase(
                    Locale.getDefault()
                )
                ?.takeUnless {
                    it.isEmpty()
                }
                ?: league.country
                    ?.trim()
                    ?.uppercase(
                        Locale.getDefault()
                    )
                    ?.takeUnless {
                        it.isEmpty()
                    }
                ?: "FOCI"

        val rawLeagueName =
            parts.getOrNull(1)
                ?.trim()
                ?.takeUnless {
                    it.isEmpty()
                }
                ?: countryAndLeague

        val country =
            CountryLocalizer.hungarianName(
                rawCountry
            )

        val flag =
            CountryLocalizer.flagEmoji(
                rawCountry
            )

        val leagueName =
            FeaturedLeagues.displayNameOverride(
                rawCountry,
                rawLeagueName
            )
                ?: LeagueLocalizer.hungarianLeagueName(
                    rawLeagueName
                )

        val presetOrder =
            FeaturedLeagues.presetOrder(
                rawCountry,
                rawLeagueName
            )

        return ResolvedLeagueInfo(
            country = country,
            flag = flag,
            leagueName = leagueName,
            presetOrder = presetOrder
        )
    }

    // ========================================================
    // UTC -> HELYI IDŐ
    // ========================================================

    private fun convertUtcTimeToLocal(
        rawTime: String?,
        offsetDays: Int
    ): String? {

        val trimmed =
            rawTime?.trim().orEmpty()

        val match =
            Regex(
                "^(\\d{1,2}):(\\d{2})"
            ).find(trimmed)
                ?: return rawTime

        val hh =
            match.groupValues[1]
                .toIntOrNull()
                ?: return rawTime

        val mm =
            match.groupValues[2]
                .toIntOrNull()
                ?: return rawTime

        val dayMillis =
            Calendar.getInstance().apply {
                add(
                    Calendar.DAY_OF_YEAR,
                    offsetDays
                )
            }.timeInMillis

        val offsetMinutes =
            TimeZone
                .getDefault()
                .getOffset(dayMillis) / 60000

        val total =
            (
                (
                    hh * 60 +
                        mm +
                        offsetMinutes
                    ) % 1440 + 1440
                ) % 1440

        return "%02d:%02d".format(
            total / 60,
            total % 60
        )
    }

    // ========================================================
    // STÁTUSZ
    // ========================================================

    private fun displayStatus(
        rawStatus: String?,
        localTime: String?,
        rawDate: String?,
        rawTime: String?,
        isLive: Boolean
    ): String {

        val normalized =
            rawStatus
                ?.trim()
                ?.uppercase(
                    Locale.getDefault()
                )
                .orEmpty()

        val normalizedTime =
            localTime
                ?.trim()
                .orEmpty()

        return when {

            normalized.contains("POST") ||
                normalized.contains("POSTP") ->
                "Elhalasztva"

            normalized.contains("CANCEL") ->
                "Törölve"

            normalized == "AET" ->
                "Hosszabbítás"

            normalized == "PEN" ->
                "Tizenegyesek"

            normalized == "FT" ||
                normalized == "FINISHED" ->
                "Vége"

            normalized == "HT" ||
                (normalized == "HALF TIME" || normalized == "HALFTIME" || normalized == "HALF-TIME") ||
                normalized == "BREAK" ||
                normalized == "PAUSE" ->
                "SZÜNET"

            isLive -> {

                extractLiveMinute(
                    normalized
                )?.let {
                    "$it'"
                }
                    ?: calculateLiveMinute(
                        normalizedTime
                    )
                    ?: "1'"
            }

            normalizedTime.isNotEmpty() ->
                normalizedTime

            normalized.isNotEmpty() ->
                normalized

            else ->
                "–"
        }
    }

    // ========================================================
    // ÉLŐ PERC
    // ========================================================

    private fun extractLiveMinute(
        status: String
    ): Int? {

        val match =
            Regex(
                "^(\\d{1,3})'?"
            ).find(status)
                ?: return null

        return match
            .groupValues[1]
            .toIntOrNull()
            ?.coerceIn(
                1,
                130
            )
    }

    private fun calculateLiveMinute(
        localTime: String?
    ): String? {

        val timeMatch =
            Regex(
                "^(\\d{1,2}):(\\d{2})"
            ).find(
                localTime
                    ?.trim()
                    .orEmpty()
            )
                ?: return null

        val hour =
            timeMatch
                .groupValues[1]
                .toIntOrNull()
                ?: return null

        val minute =
            timeMatch
                .groupValues[2]
                .toIntOrNull()
                ?: return null

        val calendar =
            Calendar.getInstance().apply {

                set(
                    Calendar.HOUR_OF_DAY,
                    hour
                )

                set(
                    Calendar.MINUTE,
                    minute
                )

                set(
                    Calendar.SECOND,
                    0
                )

                set(
                    Calendar.MILLISECOND,
                    0
                )
            }

        val elapsedMinutes =
            (
                (
                    System.currentTimeMillis() -
                        calendar.timeInMillis
                    ) / 60000L
                )
                .toInt()

        if (
            elapsedMinutes < 1 ||
            elapsedMinutes > 130
        ) {
            return null
        }

        return elapsedMinutes
            .coerceIn(
                1,
                130
            )
            .toString() + "'"
    }

    // ========================================================
    // ÉLŐ STÁTUSZ
    // ========================================================

    private fun isLiveStatus(
        status: String?
    ): Boolean {

        val normalized =
            status
                ?.trim()
                ?.uppercase(
                    Locale.getDefault()
                )
                .orEmpty()

        if (normalized.isEmpty()) {
            return false
        }

        return normalized.contains("LIVE") ||
            normalized == "1H" ||
            normalized == "2H" ||
            normalized == "HT" ||
            (normalized == "HALF TIME" || normalized == "HALFTIME" || normalized == "HALF-TIME") ||
            normalized == "BREAK" ||
            normalized == "PAUSE" ||
            normalized == "ET" ||
            normalized.matches(
                Regex("\\d{1,3}'?")
            )
    }

    // ========================================================
    // BEFEJEZETT
    // ========================================================

    private fun isFinishedStatus(
        status: String?
    ): Boolean {

        val normalized =
            status
                ?.trim()
                ?.uppercase(
                    Locale.getDefault()
                )
                .orEmpty()

        return normalized == "FT" ||
            normalized == "FINISHED" ||
            normalized == "AET" ||
            normalized == "PEN" ||
            normalized.contains("POST") ||
            normalized.contains("CANCEL")
    }

    // ========================================================
    // RENDEZÉSI KULCS
    // ========================================================

    private fun timeSortKey(
        status: String,
        isLive: Boolean
    ): Int {

        if (isLive) {
            return 0
        }

        if (
            status == "Vége" ||
            status == "Hosszabbítás" ||
            status == "Tizenegyesek"
        ) {
            return 3000
        }

        val match =
            Regex(
                "(\\d{1,2}):(\\d{2})"
            ).find(status)

        return if (match != null) {

            match.groupValues[1]
                .toInt() * 60 +
                match.groupValues[2]
                    .toInt()

        } else {
            2000
        }
    }

    // ========================================================
    // FALLBACK ID
    // ========================================================

    private fun buildFallbackId(
        match: StatpalMatchItem,
        leagueName: String
    ): String {

        return listOf(
            leagueName,
            match.date.orEmpty(),
            match.time.orEmpty(),
            match.home?.id.orEmpty(),
            match.home?.name.orEmpty(),
            match.away?.id.orEmpty(),
            match.away?.name.orEmpty()
        ).joinToString("|")
            .hashCode()
            .toString()
    }
}
