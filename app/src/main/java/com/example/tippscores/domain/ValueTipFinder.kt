package com.example.tippscores.domain

import com.example.tippscores.data.local.TipStore
import com.example.tippscores.data.model.Match
import com.example.tippscores.data.model.OddsInfo
import com.example.tippscores.data.model.OddsOutcome
import com.example.tippscores.data.model.StandingRow
import com.example.tippscores.data.repository.MatchDetailsRepository
import com.example.tippscores.data.repository.MatchSidelined
import com.example.tippscores.data.repository.PreviewRepository
import com.example.tippscores.data.repository.StandingsRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/** Egy tipp megbízhatósági szintje. */
enum class ValueTier(val label: String) {
    STRONG("Erős"),
    MEDIUM("Közepes"),
    SUSPICIOUS("Gyanús")
}

/**
 * Egy "érték-tipp": ahol a (piac felé húzott) modell szerinti esély nagyobb, mint amit a
 * szorzó sugall.
 *
 * A [modelProb] már KORRIGÁLT: a nyers modell és a piac között van félúton, a modell
 * adatgazdagságától függő súllyal. A nyers érték a [rawModelProb].
 */
data class ValueTip(
    val matchId: String,
    val leagueName: String,
    val homeTeam: String,
    val awayTeam: String,
    val kickoff: String,
    val market: String,
    val outcome: String,
    val modelProb: Double,
    val marketProb: Double,
    val odd: Double,
    val bookmaker: String?,
    /** Igaz, ha a becslés a formát és az egymás elleni meccseket is felhasználta. */
    val enriched: Boolean = false,
    /** A modell korrekció előtti esélye. */
    val rawModelProb: Double = modelProb,
    /** Megbízhatósági pontszám 0..100. */
    val confidence: Int = 50,
    /** Hány iroda szorzója alapján számoltunk. */
    val bookmakerCount: Int = 0,
    /** Az irodák szorzóinak mediánja. */
    val consensusOdd: Double = odd,
    /** A modell és a piac által várt összgólszám (0 = nincs adat). */
    val modelGoals: Double = 0.0,
    val marketGoals: Double = 0.0,
    /** Rövid, emberi magyarázatok a pontszámhoz (✓ és ⚠ kezdetűek). */
    val reasons: List<String> = emptyList(),
    /** A legjobb szorzó változása az első látott érték óta (−0,05 = 5%-kal esett); null = nincs adat. */
    val marketMove: Double? = null,
    /** A bajnokság azonosítója (pl. a szorzóriasztáshoz). */
    val leagueId: String? = null,
    /** Rövid összefoglaló a hiányzókról (üres = nincs adat / nincs hiányzó). */
    val absenceNote: String? = null,
    /** A piac összes kimenetelének legjobb szorzója: "Hazai=2.10;Döntetlen=3.40;Vendég=3.20" (a szelvényhez). */
    val marketOdds: String? = null,
    /** A tippelt csapat hiányzóinak terhelése (döntetlen és gólpiac esetén 0). */
    val backedAbsence: Double = 0.0,
    /** A bajnokság országa (a szűrőhöz). */
    val country: String = ""
) {
    /** A korrigált modell és a piac súlyozott átlaga: ezzel számolunk (a szelvény is ezt használja). */
    val blendedProb: Double get() = 0.7 * modelProb + 0.3 * marketProb

    /** Várható hozam 1 egység tétre: pozitív = a modell szerint megéri. */
    val edge: Double get() = blendedProb * odd - 1.0

    /** Ennyi "érték" jön pusztán abból, hogy a legjobb szorzó jobb a piaci konszenzusnál. */
    val priceEdge: Double get() = marketProb * odd - 1.0

    /** Ennyi "érték" jön a modell véleményéből. */
    val modelEdge: Double get() = edge - priceEdge

    /** A becsült esélyhez tartozó "igazságos" szorzó. */
    val fairOdd: Double get() = if (blendedProb > 0.0) 1.0 / blendedProb else 0.0

    /** Egyedi azonosító: meccs + piac + kimenetel. */
    val key: String get() = "$matchId|$market|$outcome"

    val tier: ValueTier
        get() = when {
            confidence >= STRONG_MIN -> ValueTier.STRONG
            confidence >= MEDIUM_MIN -> ValueTier.MEDIUM
            else -> ValueTier.SUSPICIOUS
        }

    /** Rangsor: a várható érték, a megbízhatósággal súlyozva. */
    val rank: Double get() = edge * (0.4 + 0.6 * confidence / 100.0)

    /**
     * Javasolt tét a keret százalékában: törtrésszel számolt Kelly, a megbízhatósággal
     * csökkentve, legfeljebb 3%. 0, ha nincs pozitív várható érték.
     */
    fun suggestedStakePercent(kellyFraction: Double): Double {
        val b = odd - 1.0
        if (b <= 0.0 || edge <= 0.0) return 0.0
        val full = edge / b
        return (full * kellyFraction * confidence / 100.0).coerceIn(0.0, 0.03) * 100.0
    }

    companion object {
        const val STRONG_MIN = 72
        const val MEDIUM_MIN = 52
    }
}

data class ValueScan(
    /** A megbízhatónak ítélt tippek (közepes és erős), rangsorolva. */
    val tips: List<ValueTip>,
    val matchesChecked: Int,
    val leaguesChecked: Int,
    val leaguesTotal: Int,
    val enrichedMatches: Int = 0,
    /** Diagnosztika: miért lehet kevés a vizsgált meccs. */
    val upcomingMatches: Int = 0,
    val leaguesNoStandings: Int = 0,
    val matchesNoOdds: Int = 0,
    val matchesNoModel: Int = 0,
    val leagueErrors: Int = 0,
    /** A gyanús (valószínűleg adathibás) találatok: alapból rejtve. */
    val suspicious: List<ValueTip> = emptyList(),
    /** Hány hibás vagy kiugró szorzót szűrtünk ki a keresés során. */
    val droppedQuotes: Int = 0,
    /** Azok a meccsek, amelyeket ez a keresés ténylegesen kielemzett. */
    val scannedMatchIds: Set<String> = emptySet(),
    /** Diagnosztika: miért (nem) született szöglet-/laptipp ebben a keresésben. */
    val countNote: String = ""
)

/** Számlálók a szöglet-/laptippek keresésének szűrőihez: megmutatja, hol akad el a folyamat. */
object CountDiag {
    private val n = java.util.concurrent.atomic.AtomicIntegerArray(16)
    private const val MATCHES = 0
    private const val NO_STATS = 1
    private const val NO_MARKET = 2
    private const val LOW_SAMPLE = 3
    private const val ONE_SIDED = 4
    private const val FILTERED = 5
    private const val NO_GAP = 6
    private const val LOW_EDGE = 7
    private const val LOW_CONF = 8
    private const val PASSED = 9
    private const val LINES = 10
    private const val RAW_ZERO = 11
    private const val NO_TEAM = 12
    private const val ODD_RANGE = 13

    fun reset() { for (i in 0 until 16) n.set(i, 0) }
    fun matches() = n.incrementAndGet(MATCHES)
    fun noStats() = n.incrementAndGet(NO_STATS)
    fun noMarket() = n.incrementAndGet(NO_MARKET)
    fun lines() = n.incrementAndGet(LINES)
    fun rawZero() = n.incrementAndGet(RAW_ZERO)
    fun noTeam() = n.incrementAndGet(NO_TEAM)
    fun oddRange() = n.incrementAndGet(ODD_RANGE)
    fun lowSample() = n.incrementAndGet(LOW_SAMPLE)
    fun oneSided() = n.incrementAndGet(ONE_SIDED)
    fun filtered() = n.incrementAndGet(FILTERED)
    fun noGap() = n.incrementAndGet(NO_GAP)
    fun lowEdge() = n.incrementAndGet(LOW_EDGE)
    fun lowConf() = n.incrementAndGet(LOW_CONF)
    fun passed() = n.incrementAndGet(PASSED)

    fun summary(): String {
        if (n.get(MATCHES) == 0) return ""
        return "Szöglet/lap: ${n.get(MATCHES)} meccs • nincs bajnoki statisztika: ${n.get(NO_STATS)} • " +
            "nincs szöglet/lap szorzó: ${n.get(NO_MARKET)} • vonal: ${n.get(LINES)} " +
            "(nincs elég csapatadat ${n.get(NO_TEAM)}, kevés minta ${n.get(LOW_SAMPLE)}, egyoldalas ${n.get(ONE_SIDED)}) • " +
            "kimenetel kiesett: kevés iroda ${n.get(FILTERED)}, szorzó-tartomány ${n.get(ODD_RANGE)}, modell nem számolható ${n.get(RAW_ZERO)}, kicsi az eltérés ${n.get(NO_GAP)}, " +
            "kicsi az előny ${n.get(LOW_EDGE)}, alacsony megbízhatóság ${n.get(LOW_CONF)} • tipp: ${n.get(PASSED)}"
    }
}

/**
 * A mai, még el nem kezdődött meccseket végignézi:
 *  1. az irodák szorzóiból konszenzus-piacot épít (hibás, kiugró szorzók nélkül, margin nélkül),
 *  2. tabella-alapú gyorsbecslést készít, és a piac felé húzza (a modell önmagában túl magabiztos),
 *  3. a legjobb jelölteknél a formát és az egymás elleni meccseket is bevonja,
 *  4. minden tippre megbízhatósági pontot ad; a gyanús találatokat elrejti.
 */
object ValueTipFinder {

    private const val MAX_LEAGUES = 1000
    /** Ennyi legjobb jelöltnél kérjük le a formát és az egymás elleni meccseket (korábban 8). */
    private const val ENRICH_TOP = 14

    /** Ennyi bajnokság lekérdezése futhat egyszerre. */
    private const val PARALLEL_LEAGUES = 4
    private const val MIN_EDGE = 0.04

    /** Nagyon megbízható tippnél (>= STRONG_EDGE_CONF pont) már ez a kisebb várható érték is elég. */
    private const val MIN_EDGE_STRONG = 0.025
    private const val STRONG_EDGE_CONF = 76

    /** Az éles piac (Pinnacle) ennyivel kisebb esélyt ad → a tippet eldobjuk (a legjobb előrejelző ellenünk szól). */
    private const val SHARP_VETO = 0.03
    private const val MIN_PROB_GAP = 0.03
    private const val MIN_ODD = 1.30
    private const val MAX_ODD = 6.0
    private const val MIN_BOOKMAKERS = 3

    /** A nyers modell legfeljebb ennyivel (0,15 = 15 százalékpont) térhet el a piactól. */
    private const val MAX_GAP = 0.15

    /** Ennél nagyobb várható érték a hatékony piacon szinte biztos adat- vagy modellhiba. */
    private const val MAX_PLAUSIBLE_EDGE = 0.25

    /** A tanult súly mellé ennyi "előzetes minta" súlyt adunk a kézi alapértelmezésnek. */
    private const val PRIOR_SAMPLES = 40.0

    /** A blendedProb a modellt 0,7 súllyal veszi figyelembe: a hatékony súly ennek a szorzata. */
    private const val BLEND_MODEL_WEIGHT = 0.7
    private const val MAX_TIPS_PER_MATCH = 3

    /** Szöglet / lap: legalább ennyi meccs adatából legyen a várható érték, és nagyobb várható érték kell. */
    private const val COUNT_MIN_SAMPLE = 5
    private const val COUNT_MIN_EDGE = 0.035
    private const val COUNT_MIN_BOOKMAKERS = 2
    private const val COUNT_MAX_GAP = 0.12
    private const val MAX_TIPS = 120
    private const val MAX_SUSPICIOUS = 15

    private class LeagueOutcome(
        val candidates: List<Candidate>,
        val noStandings: Int,
        val noOdds: Int,
        val noModel: Int,
        val errors: Int
    )

    private class Candidate(
        val match: Match,
        val odds: OddsInfo,
        val standings: List<StandingRow>,
        var prediction: ModelPrediction,
        var tips: List<ValueTip>,
        var enriched: Boolean = false,
        val sidelined: MatchSidelined? = null,
        val leagueFactors: LeagueFactors? = null
    )

    /**
     * A jóslat, a szezonból illesztett csapaterővel ([TeamRatings]) óvatosan igazítva: a régi modell várható góljai a csapaterő
     * felé mozdulnak (a minta nagyságával arányosan, legfeljebb ±15%).
     */
    private fun predictRated(rated: TeamRatings.Expected?, input: PredictionInput): ModelPrediction {
        val base = MatchPredictor.predict(input)
        if (rated == null || !base.usedStandings) return base
        val (fh, fa) = TeamRatings.nudge(base.expectedHomeGoals, base.expectedAwayGoals, rated)
        if (kotlin.math.abs(fh - 1.0) < 0.01 && kotlin.math.abs(fa - 1.0) < 0.01) return base
        return MatchPredictor.predict(input.copy(homeFormFactor = input.homeFormFactor * fh, awayFormFactor = input.awayFormFactor * fa))
    }

    suspend fun find(
        matches: List<Match>,
        standingsRepository: StandingsRepository,
        previewRepository: PreviewRepository,
        detailsRepository: MatchDetailsRepository? = null,
        /** Minden vizsgált meccs (végleges) jóslata: a naplózáshoz. */
        onPrediction: (Match, ModelPrediction) -> Unit = { _, _ -> },
        /** Minden meccs szorzói: a szorzómozgás-naplóhoz. */
        onOdds: (Match, OddsInfo) -> Unit = { _, _ -> },
        /** Legfeljebb ennyi bajnokságot vizsgál. */
        maxLeagues: Int = MAX_LEAGUES,
        /** Ha nem üres, csak ezeket a bajnokságokat vizsgálja. */
        onlyLeagueIds: Set<String> = emptySet(),
        /** Tanult modell-súly (piac-csoport, piaci esély) alapján; null = nincs elég minta. */
        trustLookup: (String, Double) -> TrustEstimate? = { _, _ -> null },
        /** A legjobb szorzó változása (meccs, piac, kimenetel, jelenlegi szorzó); null = nincs adat. */
        oddsMovement: (String, String, String, Double) -> Double? = { _, _, _, _ -> null },
        /** Minden vizsgált meccs piachoz horgonyzott jóslata és szorzói: a tanuláshoz. */
        onAnalysis: (Match, ModelPrediction, OddsInfo) -> Unit = { _, _, _ -> },
        /** A meccs hiányzói (sérültek, eltiltottak); null = nincs adat. */
        sidelinedLookup: suspend (Match) -> MatchSidelined? = { null },
        /** A bajnokság tanult korrekciója (bajnokság-azonosító alapján); null = nincs elég minta. */
        leagueFactorsLookup: (String?) -> LeagueFactors? = { null },
        /** Haladás: (kész bajnokságok, összes bajnokság). Háttérszálról hívódik. */
        onProgress: (Int, Int) -> Unit = { _, _ -> },
        /** A meccs szöglet-/lapszám várható értéke a letöltött bajnoki statisztikából; null = nincs (akkor nem ajánlunk ilyen tippet). */
        countsLookup: (Match) -> BetMarkets.Counts? = { null },
        /** A saját lezárt meccsekből tanult második réteg (üres = nincs). */
        stack: StackModel = StackModel.EMPTY,
        /** Az egész szezonból illesztett csapaterő (gólok és lövések); null = nincs elég adat. */
        ratingsLookup: (Match) -> TeamRatings.Expected? = { null }
    ): ValueScan {
        CountDiag.reset()
        com.example.tippscores.data.remote.OddsFeedStatus.reset()

        val upcoming = matches.filter {
            !it.isLive &&
                !TipStore.isFinishedStatus(it.status) &&
                it.status != "Elhalasztva" && it.status != "Törölve" &&
                !it.leagueId.isNullOrBlank()
        }

        val byLeague = upcoming
            .groupBy { it.leagueId.orEmpty() }
            .entries
            .sortedWith(
                compareByDescending<Map.Entry<String, List<Match>>> { entry ->
                    entry.value.any { it.presetOrder >= 0 }
                }.thenByDescending { it.value.size }
            )

        val chosen = byLeague
            .filter { onlyLeagueIds.isEmpty() || it.key in onlyLeagueIds }
            .take(maxLeagues)
        val candidates = mutableListOf<Candidate>()
        var noStandings = 0
        var noOdds = 0
        var noModel = 0
        var errors = 0

        // Egy bajnokság feldolgozása. Önálló: a közös számlálókat a végén összegezzük.
        suspend fun scanLeague(leagueId: String, leagueMatches: List<Match>): LeagueOutcome {
            val found = mutableListOf<Candidate>()
            var leagueNoOdds = 0
            var leagueNoModel = 0
            try {
                // Előbb a szorzók: ha a bajnokságban egyetlen meccsnek sincs, a tabellát sem kérjük le
                // (az API-keret védelmére).
                val oddsList = mutableListOf<Pair<Match, OddsInfo>>()
                for (match in leagueMatches) {
                    val odds = previewRepository.fetchPrematchOdds(
                        match.id, leagueId, match.homeTeam, match.awayTeam
                    )
                    if (odds == null) {
                        leagueNoOdds++
                    } else if (!odds.isLive) {
                        oddsList += match to odds
                    }
                }
                if (oddsList.isEmpty()) return LeagueOutcome(found, 0, leagueNoOdds, leagueNoModel, 0)

                val standings = standingsRepository.fetchStandings(leagueId)
                if (standings.isEmpty()) return LeagueOutcome(found, 1, leagueNoOdds, leagueNoModel, 0)

                for ((match, odds) in oddsList) {

                    onOdds(match, odds)
                    val table = StandingGroups.forModel(standings, match.leagueName, match.homeTeam, match.homeTeamId, match.awayTeam, match.awayTeamId)

                    val sidelined = try {
                        sidelinedLookup(match)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        null
                    }
                    val factors = leagueFactorsLookup(match.leagueId)

                    val prediction = predictRated(
                        ratingsLookup(match),
                        PredictionInput(
                            homeTeam = match.homeTeam,
                            awayTeam = match.awayTeam,
                            homeTeamId = match.homeTeamId,
                            awayTeamId = match.awayTeamId,
                            standings = table,
                            homeAbsence = sidelined?.home?.load ?: 0.0,
                            awayAbsence = sidelined?.away?.load ?: 0.0,
                            leagueFactors = factors
                        )
                    )
                    if (!prediction.usedStandings) {
                        leagueNoModel++
                        continue
                    }

                    found += Candidate(
                        match = match,
                        odds = odds,
                        standings = table,
                        prediction = prediction,
                        tips = evaluate(
                            match, odds, prediction, false, trustLookup, oddsMovement, sidelined,
                            countsLookup(match), stack
                        ),
                        sidelined = sidelined,
                        leagueFactors = factors
                    )
                }
                return LeagueOutcome(found, 0, leagueNoOdds, leagueNoModel, 0)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Egy bajnokság hibája nem akaszthatja meg a többit.
                return LeagueOutcome(found, 0, leagueNoOdds, leagueNoModel, 1)
            }
        }

        // Bajnokságok párhuzamosan (egyszerre legfeljebb PARALLEL_LEAGUES), de EGYETLEN szálon: a hálózati
        // várakozások átfedik egymást, a repositorykban és a naplózó visszahívásokban lévő közös
        // állapotot viszont mindig csak ez az egy szál módosítja, így nincs adatverseny.
        val executor = java.util.concurrent.Executors.newSingleThreadExecutor()
        try {
            val results = withContext(executor.asCoroutineDispatcher()) {
                val gate = Semaphore(PARALLEL_LEAGUES)
                var finished = 0
                chosen.map { (leagueId, leagueMatches) ->
                    async {
                        gate.withPermit {
                            val outcome = scanLeague(leagueId, leagueMatches)
                            finished++
                            onProgress(finished, chosen.size)
                            outcome
                        }
                    }
                }.awaitAll()
            }
            results.forEach { r ->
                candidates += r.candidates
                noStandings += r.noStandings
                noOdds += r.noOdds
                noModel += r.noModel
                errors += r.errors
            }
        } finally {
            executor.shutdown()
        }

        // --- Pontosítás: a legjobb jelölteknél forma + egymás elleni ---
        var enrichedCount = 0
        if (detailsRepository != null) {
            val top = candidates
                .filter { it.tips.isNotEmpty() }
                .sortedByDescending { c -> c.tips.maxOf { it.rank } }
                .take(ENRICH_TOP)

            for (candidate in top) {
                try {
                    val match = candidate.match
                    val (form, h2h) = detailsRepository.fetchFormAndH2H(
                        match.homeTeamId, match.awayTeamId, match.homeTeam, match.awayTeam
                    )
                    if (form == null && h2h.size < 3) continue

                    val full = predictRated(
                        ratingsLookup(match),
                        PredictionInput(
                            homeTeam = match.homeTeam,
                            awayTeam = match.awayTeam,
                            homeTeamId = match.homeTeamId,
                            awayTeamId = match.awayTeamId,
                            standings = candidate.standings,
                            form = form,
                            headToHead = h2h,
                            homeAbsence = candidate.sidelined?.home?.load ?: 0.0,
                            awayAbsence = candidate.sidelined?.away?.load ?: 0.0,
                            homeRestDays = form?.let { RestDays.daysSinceLast(it.home.overall, System.currentTimeMillis()) },
                            awayRestDays = form?.let { RestDays.daysSinceLast(it.away.overall, System.currentTimeMillis()) },
                            leagueFactors = candidate.leagueFactors
                        )
                    )

                    candidate.prediction = full
                    candidate.tips = evaluate(
                        match, candidate.odds, full, true, trustLookup, oddsMovement,
                        candidate.sidelined, countsLookup(match), stack
                    )
                    candidate.enriched = true
                    enrichedCount++
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    // marad a gyorsbecslés
                }
            }
        }

        candidates.forEach { onPrediction(it.match, it.prediction) }
        candidates.forEach { c ->
            try {
                onAnalysis(c.match, anchored(c.prediction, c.odds), c.odds)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // a naplózás hibája nem akaszthatja meg a keresést
            }
        }

        val allTips = candidates.flatMap { it.tips }
        val visible = allTips
            .filter { it.confidence >= ValueTip.MEDIUM_MIN }
            .sortedByDescending { it.rank }
            .take(MAX_TIPS)
        val suspicious = allTips
            .filter { it.confidence < ValueTip.MEDIUM_MIN }
            .sortedByDescending { it.edge }
            .take(MAX_SUSPICIOUS)

        val dropped = candidates.sumOf { c ->
            c.odds.markets.sumOf { m -> m.rejectedSets + m.outcomes.sumOf { o -> o.droppedCount } }
        }

        return ValueScan(
            tips = visible,
            matchesChecked = candidates.size,
            leaguesChecked = chosen.size,
            leaguesTotal = byLeague.size,
            enrichedMatches = enrichedCount,
            upcomingMatches = upcoming.size,
            leaguesNoStandings = noStandings,
            matchesNoOdds = noOdds,
            matchesNoModel = noModel,
            leagueErrors = errors,
            suspicious = suspicious,
            droppedQuotes = dropped,
            scannedMatchIds = candidates.map { it.match.id }.toSet(),
            countNote = CountDiag.summary()
        )
    }

    /** A piac által várt összgólszám a (margin nélküli) 2,5 feletti esélyből; 0 = nincs adat. */
    private fun marketGoalsOf(odds: OddsInfo): Double {
        val overFair = odds.markets
            .firstOrNull { it.title.contains("Gólok") }
            ?.outcomes?.firstOrNull { it.label == "Több mint 2,5" }
            ?.probability
        return if (overFair != null && overFair > 0.0) OddsMath.lambdaFromOver25(overFair) else 0.0
    }

    /** A modell jóslata a gólszintben a piachoz húzva (ha van gólpiac). */
    private fun anchored(prediction: ModelPrediction, odds: OddsInfo): ModelPrediction {
        val marketGoals = marketGoalsOf(odds)
        return if (marketGoals > 0.0) MatchPredictor.anchorToTotalGoals(prediction, marketGoals) else prediction
    }

    private fun groupOf(marketTitle: String): String = when {
        marketTitle.contains("1X2") -> "1X2"
        marketTitle.contains("Gólok") -> "Gólok"
        BetMarkets.isExtra(marketTitle) -> "Egyéb"
        else -> "BTTS"
    }

    /** Piaccsalád: egy meccsen egy családból csak egy tipp (a kétesélyes az 1X2-vel, a gólvonal a 2,5-tel erősen korrelál). */
    private fun familyOf(marketTitle: String): String = when {
        marketTitle.contains("1X2") || marketTitle == BetMarkets.DOUBLE_CHANCE -> "RESULT"
        marketTitle.contains("Gólok") || BetMarkets.isLineMarket(marketTitle) -> "GOALS"
        marketTitle == BetMarkets.CORNER_MARKET -> "CORNERS"
        BetMarkets.isCardMarket(marketTitle) -> "CARDS"
        else -> "BTTS"
    }

    /** Minél nagyobb a szorzó, annál kevésbé hiszünk a modellnek (esélytelenekre a legtorzabb). */
    private fun longshotFactor(odd: Double): Double = when {
        odd <= 2.2 -> 1.0
        odd >= 5.0 -> 0.5
        else -> 1.0 - 0.5 * (odd - 2.2) / 2.8
    }

    private fun evaluate(
        match: Match,
        odds: OddsInfo,
        prediction: ModelPrediction,
        enriched: Boolean,
        trustLookup: (String, Double) -> TrustEstimate?,
        oddsMovement: (String, String, String, Double) -> Double?,
        sidelined: MatchSidelined?,
        counts: BetMarkets.Counts? = null,
        stack: StackModel = StackModel.EMPTY
    ): List<ValueTip> {
        // A piac által "várt" összgólszám ellenőrzi, hogy a modell gólszint-becslése életszerű-e.
        val marketGoals = marketGoalsOf(odds)
        val modelGoals = prediction.expectedHomeGoals + prediction.expectedAwayGoals

        // A valószínűségeket a piac gólszintjéhez húzott modellből vesszük.
        val usable = if (marketGoals > 0.0) {
            MatchPredictor.anchorToTotalGoals(prediction, marketGoals)
        } else {
            prediction
        }

        // Minél több adatforrásra épül a modell, annál nagyobb súlyt kap a piaccal szemben.
        val priorTrust = 0.45 + 0.10 * (prediction.dataScore - 1).coerceIn(0, 3)

        val absenceNote = sidelined?.let { sd ->
            val parts = mutableListOf<String>()
            if (sd.home.confirmed > 0) {
                parts += "${match.homeTeam}: ${sd.home.confirmed} (${sd.home.describe()})"
            }
            if (sd.away.confirmed > 0) {
                parts += "${match.awayTeam}: ${sd.away.confirmed} (${sd.away.describe()})"
            }
            if (parts.isEmpty()) null else {
                var text = parts.joinToString(" • ")
                val dh = prediction.absenceGoalsHome
                val da = prediction.absenceGoalsAway
                if (kotlin.math.abs(dh) >= 0.03 || kotlin.math.abs(da) >= 0.03) {
                    text += "\nModellhatás a várható gólokra: ${match.homeTeam} " + signedGoals(dh) +
                        ", ${match.awayTeam} " + signedGoals(da)
                }
                text
            }
        }

        val found = mutableListOf<ValueTip>()

        // A fő piacok + a kétesélyes és a gólvonalak (1,5 / 3,5 stb.), utóbbiakat a modell gólszámaiból árazzuk
        val extra = odds.extraMarkets.orEmpty().filter {
            it.title == BetMarkets.DOUBLE_CHANCE || BetMarkets.isLineMarket(it.title)
        }
        (odds.markets + extra).forEach { market ->
            market.outcomes.forEach { outcome ->
                val raw = (if (BetMarkets.isExtra(market.title)) {
                    BetMarkets.modelProbability(
                        market.title, outcome.label,
                        usable.expectedHomeGoals, usable.expectedAwayGoals
                    )
                } else {
                    modelProbability(market.title, outcome.label, usable)
                }) ?: return@forEach

                val fair = outcome.probability
                if (outcome.bookmakerCount < MIN_BOOKMAKERS) return@forEach
                if (outcome.best < MIN_ODD || outcome.best > MAX_ODD) return@forEach
                if (raw - fair < MIN_PROB_GAP) return@forEach

                // Hatékony modell-súly: a tanult érték és az esélytelen-szűrővel csökkentett
                // alapérték súlyozott átlaga (kevés mintánál az alapérték dominál).
                val priorEffective = priorTrust * longshotFactor(outcome.best) * BLEND_MODEL_WEIGHT
                val learned = trustLookup(groupOf(market.title), fair)
                val effective = if (learned != null) {
                    (learned.samples * learned.weight + PRIOR_SAMPLES * priorEffective) /
                        (learned.samples + PRIOR_SAMPLES)
                } else {
                    priorEffective
                }
                val trust = (effective / BLEND_MODEL_WEIGHT).coerceIn(0.0, 1.0)

                // Tanuló réteg: ha a saját adataidon bizonyított, ez adja a becslést a súlyozott keverék helyett
                val stackProb: Double? = if (stack.isEmpty || BetMarkets.isExtra(market.title)) null else {
                    modelProbability(market.title, outcome.label, prediction)?.let { unanchored ->
                        stack.predict(
                            groupOf(market.title), unanchored, fair,
                            StackModel.richnessOf(SourceReport.mask(prediction)),
                            StackModel.restSignal(
                                prediction.restHome, prediction.restAway,
                                if (groupOf(market.title) != "1X2") 0 else when (outcome.label) {
                                    "Hazai" -> 1
                                    "Vendég" -> -1
                                    else -> 0
                                }
                            )
                        )
                    }
                }

                val clamped = raw.coerceIn(fair - MAX_GAP, fair + MAX_GAP)
                val adjusted = if (stackProb != null) {
                    stackProb.coerceIn(fair - MAX_GAP, fair + MAX_GAP).coerceIn(0.01, 0.99)
                } else {
                    (fair + trust * (clamped - fair)).coerceIn(0.01, 0.99)
                }

                val move = oddsMovement(match.id, market.title, outcome.label, outcome.best)

                // Hiányzók a tippelt csapatnál és az ellenfélnél (csak 1X2 hazai / vendég tippnél)
                val backedLoad: Double
                val opponentLoad: Double
                if (market.title.contains("1X2") && outcome.label == "Hazai") {
                    backedLoad = sidelined?.home?.load ?: 0.0
                    opponentLoad = sidelined?.away?.load ?: 0.0
                } else if (market.title.contains("1X2") && outcome.label == "Vendég") {
                    backedLoad = sidelined?.away?.load ?: 0.0
                    opponentLoad = sidelined?.home?.load ?: 0.0
                } else {
                    backedLoad = 0.0
                    opponentLoad = 0.0
                }

                val base = ValueTip(
                    matchId = match.id,
                    leagueName = match.leagueName,
                    country = match.leagueCountry,
                    homeTeam = match.homeTeam,
                    awayTeam = match.awayTeam,
                    kickoff = match.status,
                    market = market.title,
                    outcome = outcome.label,
                    modelProb = adjusted,
                    marketProb = fair,
                    odd = outcome.best,
                    bookmaker = outcome.bestBookmaker,
                    enriched = enriched,
                    rawModelProb = raw,
                    bookmakerCount = outcome.bookmakerCount,
                    consensusOdd = outcome.median,
                    modelGoals = modelGoals,
                    marketGoals = marketGoals,
                    marketMove = move,
                    leagueId = match.leagueId,
                    absenceNote = absenceNote,
                    marketOdds = market.outcomes.joinToString(";") {
                        it.label + "=" + String.format(java.util.Locale.US, "%.2f", it.best)
                    }
                )
                // Hirtelen kis érték: csak a nagyon megbízható tippeknél engedjük a kisebb küszöböt
                if (base.edge < MIN_EDGE_STRONG) return@forEach

                // Az éles piac ellenünk szól: nem ajánljuk
                val sharpDiff = outcome.sharpProbability?.let { it - fair }
                if (sharpDiff != null && sharpDiff <= -SHARP_VETO) return@forEach

                val (confidence, reasons) = assess(
                    outcome = outcome,
                    raw = raw,
                    fair = fair,
                    edge = base.edge,
                    modelGoals = modelGoals,
                    marketGoals = marketGoals,
                    dataScore = prediction.dataScore,
                    move = move,
                    learned = learned,
                    odd = outcome.best,
                    backedAbsence = backedLoad,
                    opponentAbsence = opponentLoad
                )
                if (base.edge < MIN_EDGE && confidence < STRONG_EDGE_CONF) return@forEach
                val restReasons = mutableListOf<String>()
                if (stackProb != null) {
                    restReasons += "🤖 A saját lezárt meccseiden tanult modell: ${(stackProb * 100).roundToInt()}% " +
                        "(piac: ${(fair * 100).roundToInt()}%)"
                }
                if (market.title.contains("1X2") && (outcome.label == "Hazai" || outcome.label == "Vendég")) {
                    val backedRest = if (outcome.label == "Hazai") prediction.restHome else prediction.restAway
                    val oppRest = if (outcome.label == "Hazai") prediction.restAway else prediction.restHome
                    if (backedRest != null && backedRest <= 3) {
                        restReasons += "⚠ A tippelt csapat $backedRest napja játszott utoljára (sűrű menetrend)"
                    }
                    if (oppRest != null && oppRest <= 3) {
                        restReasons += "✓ Az ellenfél csak $oppRest napja játszott utoljára"
                    }
                }
                found += base.copy(
                    confidence = confidence,
                    reasons = reasons + restReasons,
                    backedAbsence = backedLoad
                )
            }
        }

        found += evaluateCounts(match, odds, usable, enriched, counts, modelGoals, marketGoals, absenceNote, stack)

        // Családonként a legjobb, így nem kerül ugyanarra az eredményre két korrelált tipp
        return found.sortedByDescending { it.rank }
            .distinctBy { familyOf(it.market) }
            .take(MAX_TIPS_PER_MATCH)
    }

    /** Szöglet és büntetőlap (összesen) piacok: csak ha van letöltött bajnoki statisztika, és szigorúbb küszöbökkel. */
    private fun evaluateCounts(
        match: Match,
        odds: OddsInfo,
        usable: ModelPrediction,
        enriched: Boolean,
        counts: BetMarkets.Counts?,
        modelGoals: Double,
        marketGoals: Double,
        absenceNote: String?,
        stack: StackModel = StackModel.EMPTY
    ): List<ValueTip> {
        CountDiag.matches()
        if (counts == null || counts.fallback) { CountDiag.noStats(); return emptyList() }
        val out = mutableListOf<ValueTip>()

        val countMarkets = odds.extraMarkets.orEmpty()
            .filter { it.partMarket && (it.title.startsWith("Szögletek száma ") || it.title.startsWith("Büntetőlapok száma ")) }
        if (countMarkets.isEmpty()) { CountDiag.noMarket(); return emptyList() }

        countMarkets
            .forEach { market ->
                CountDiag.lines()
                val isCorner = market.title.startsWith("Szögletek")
                val expectation = (if (isCorner) counts.corners else counts.cards) ?: run { CountDiag.noTeam(); return@forEach }
                if (expectation.sample < COUNT_MIN_SAMPLE) { CountDiag.lowSample(); return@forEach }

                val over = market.outcomes.firstOrNull { it.label.contains("Több mint") }
                val under = market.outcomes.firstOrNull { it.label.contains("Kevesebb mint") }
                if (over == null || under == null) { CountDiag.oneSided(); return@forEach } // egyoldalas piacot nem tudunk árrés nélkülivé tenni

                val invOver = 1.0 / over.average
                val invUnder = 1.0 / under.average
                val sum = invOver + invUnder
                if (sum <= 0.0) return@forEach
                val fairOf = mapOf(over to invOver / sum, under to invUnder / sum)

                val marketKind = if (isCorner) BetMarkets.CORNER_MARKET else BetMarkets.CARD_MARKET
                for (outcome in listOf(over, under)) {
                    val fair = fairOf.getValue(outcome)
                    if (outcome.bookmakerCount < COUNT_MIN_BOOKMAKERS) { CountDiag.filtered(); continue }
                    if (outcome.best < MIN_ODD || outcome.best > MAX_ODD) { CountDiag.oddRange(); continue }

                    val raw = BetMarkets.jointProbability(
                        listOf(outcome.label), usable.expectedHomeGoals, usable.expectedAwayGoals, counts
                    )
                    if (raw <= 0.0) { CountDiag.rawZero(); continue }
                    if (raw - fair < MIN_PROB_GAP) { CountDiag.noGap(); continue }

                    // A szöglet-/lapmodell kevésbé megbízható: kisebb súly és szűkebb eltérés
                    val learnedTau = stack.countTrust(isCorner)
                    val trust = ((learnedTau ?: 0.50) * longshotFactor(outcome.best)).coerceIn(0.0, 1.0)
                    val clamped = raw.coerceIn(fair - COUNT_MAX_GAP, fair + COUNT_MAX_GAP)
                    val adjusted = (fair + trust * (clamped - fair)).coerceIn(0.01, 0.99)

                    val shortLabel = outcome.label.substringAfter(": ")
                    val base = ValueTip(
                        matchId = match.id,
                        leagueName = match.leagueName,
                        country = match.leagueCountry,
                        homeTeam = match.homeTeam,
                        awayTeam = match.awayTeam,
                        kickoff = match.status,
                        market = marketKind,
                        outcome = shortLabel,
                        modelProb = adjusted,
                        marketProb = fair,
                        odd = outcome.best,
                        bookmaker = outcome.bestBookmaker,
                        enriched = enriched,
                        rawModelProb = raw,
                        bookmakerCount = outcome.bookmakerCount,
                        consensusOdd = outcome.median,
                        modelGoals = modelGoals,
                        marketGoals = marketGoals,
                        leagueId = match.leagueId,
                        absenceNote = absenceNote,
                        marketOdds = listOf(over, under).joinToString(";") {
                            it.label.substringAfter(": ") + "=" + String.format(java.util.Locale.US, "%.2f", it.best)
                        }
                    )
                    if (base.edge < COUNT_MIN_EDGE) { CountDiag.lowEdge(); continue }

                    val (confidence, reasons) = assess(
                        outcome = outcome,
                        raw = raw,
                        fair = fair,
                        edge = base.edge,
                        modelGoals = modelGoals,
                        marketGoals = marketGoals,
                        dataScore = 3,
                        move = null,
                        learned = null,
                        odd = outcome.best,
                        backedAbsence = 0.0,
                        opponentAbsence = 0.0
                    )
                    // A statisztika-alapú modell nincs a saját eredményeiden mérve: pontlevonás
                    val penalty = if (learnedTau != null) 4 else if (expectation.sample < 8) 18 else if (expectation.sample < 15) 14 else 10
                    val note = if (learnedTau != null) {
                        "🤖 ${if (isCorner) "Szöglet" else "Lap"}: a modell súlya a saját lezárt tippjeid alapján " +
                            "${(learnedTau * 100).roundToInt()}% (${expectation.sample} meccses bajnoki átlagból)"
                    } else {
                        "⚠ ${if (isCorner) "Szöglet" else "Lap"}: bajnoki átlagokból számol a modell " +
                            "(${expectation.sample} meccs), nincs rajta mért eredményed"
                    }
                    val finalConfidence = (confidence - penalty).coerceIn(0, 100)
                    if (finalConfidence < ValueTip.MEDIUM_MIN) { CountDiag.lowConf(); continue }
                    CountDiag.passed()
                    out += base.copy(confidence = finalConfidence, reasons = listOf(note) + reasons)
                }
            }
        return out
    }

    private fun signedGoals(v: Double): String =
        (if (v >= 0) "+" else "−") + String.format(java.util.Locale.US, "%.2f", kotlin.math.abs(v)).replace('.', ',') + " gól"

    /**
     * Megbízhatósági pontszám (0..100) és a magyarázata. Pontot vonunk le, ha vékony a piac,
     * a legjobb szorzó magányos vagy kiugró, a nyers modell szélsőségesen eltér a piactól,
     * a modell gólszáma nem egyezik a piacéval, kevés a modell adata, vagy gyanúsan nagy az érték.
     */
    private fun assess(
        outcome: OddsOutcome,
        raw: Double,
        fair: Double,
        edge: Double,
        modelGoals: Double,
        marketGoals: Double,
        dataScore: Int,
        move: Double?,
        learned: TrustEstimate?,
        odd: Double,
        backedAbsence: Double,
        opponentAbsence: Double
    ): Pair<Int, List<String>> {
        var score = 100
        val good = mutableListOf<String>()
        val bad = mutableListOf<String>()

        // 1. Hány iroda szorzója alapján
        val books = outcome.bookmakerCount
        if (books >= 8) {
            good += "✓ $books iroda szorzója alapján"
        } else if (books >= 5) {
            score -= 8
            good += "✓ $books iroda szorzója alapján"
        } else {
            score -= 20
            bad += "⚠ Csak $books iroda: vékony piac"
        }

        // 2. A legjobb szorzót megerősíti-e más iroda
        if (outcome.bestSupport >= 2) {
            good += "✓ A legjobb szorzót ${outcome.bestSupport + 1} iroda is közel azonosan adja"
        } else if (outcome.bestSupport == 1) {
            score -= 3
        } else {
            score -= 8
            bad += "⚠ A legjobb szorzót csak egy iroda adja"
        }

        // 3. Kiszűrt kiugró szorzók
        if (outcome.droppedCount >= 3) {
            score -= 6
            bad += "⚠ ${outcome.droppedCount} kiugró szorzót kiszűrtünk: szórt a piac"
        } else if (outcome.droppedCount >= 1) {
            good += "✓ ${outcome.droppedCount} kiugró szorzót kiszűrtünk"
        }

        // 4. A legjobb szorzó távolsága a mediántól
        if (outcome.median > 0.0) {
            val above = outcome.best / outcome.median - 1.0
            if (above > 0.20) {
                score -= 14
                bad += "⚠ A legjobb szorzó ${(above * 100).roundToInt()}%-kal a medián felett van"
            } else if (above > 0.12) {
                score -= 8
            }
        }

        // 5. A nyers modell és a piac távolsága (százalékpont)
        val gap = abs(raw - fair) * 100.0
        if (gap <= 6.0) {
            good += "✓ A modell és a piac közel áll egymáshoz"
        } else {
            score -= when {
                gap <= 10.0 -> 8
                gap <= 15.0 -> 18
                gap <= 25.0 -> 32
                else -> 50
            }
            bad += "⚠ A nyers modell ${gap.roundToInt()} ponttal tér el a piactól, ezért visszafogtuk"
        }

        // 6. A modell várt gólszáma egyezik-e a piacéval
        if (marketGoals > 0.0) {
            val diff = abs(modelGoals - marketGoals)
            if (diff <= 0.4) {
                good += "✓ A várt gólszám egyezik a piaccal"
            } else {
                score -= when {
                    diff <= 0.8 -> 8
                    diff <= 1.2 -> 18
                    else -> 30
                }
                bad += "⚠ A modell ${f1(modelGoals)} gólt vár, a piac ${f1(marketGoals)}-t"
            }
        }

        // 7. Mennyi adatra épül a modell
        if (dataScore >= 3) {
            good += "✓ Forma és egymás elleni adatokkal pontosítva"
        } else if (dataScore == 2) {
            score -= 4
        } else {
            score -= 10
            bad += "⚠ Csak tabella-alapú gyorsbecslés"
        }

        // 8. Az éles piac (Pinnacle) véleménye
        val sharp = outcome.sharpProbability
        if (sharp != null) {
            val diff = sharp - fair
            if (diff <= -0.015) {
                score -= 10
                bad += "⚠ A Pinnacle (éles piac) kisebb esélyt ad"
            } else if (diff >= 0.01) {
                score += 5
                good += "✓ A Pinnacle (éles piac) is magasabbra teszi"
            }
        }

        // 9. A szorzó mozgása az első látott érték óta: a piac egyetért-e velünk
        if (move != null) {
            val pct = (abs(move) * 100).roundToInt()
            if (move <= -0.04) {
                score += 6
                good += "✓ A szorzó $pct%-ot esett: a piac is ebbe az irányba mozog"
            } else if (move >= 0.10) {
                score -= 14
                bad += "⚠ A szorzó $pct%-ot emelkedett: a piac erősen távolodik a tipptől"
            } else if (move >= 0.04) {
                score -= 8
                bad += "⚠ A szorzó $pct%-ot emelkedett: a piac távolodik a tipptől"
            }
        }

        // 10. Esélytelenek és döntetlenek: itt a legnagyobb a modell torzítása
        if (odd >= 3.5) {
            score -= if (odd >= 4.5) 10 else 5
            bad += "⚠ Nagy szorzó (${f1(odd)}): az esélytelenekre a modell kevésbé megbízható"
        }

        // 11. A saját eredményekből tanult súly
        if (learned != null) {
            if (learned.weight < 0.15) {
                score -= 8
                bad += "⚠ A mért eredményeid szerint a modell itt alig jobb a piacnál"
            } else if (learned.weight >= 0.35) {
                score += 4
                good += "✓ A mért eredményeid szerint a modell itt hasznos (${learned.samples} meccs)"
            }
        }

        // 12. Hiányzók: a piac a sérüléseket már beárazta, a modell esetleg még nem
        if (backedAbsence >= 4.0) {
            score -= 10
            bad += "⚠ A tippelt csapatnál sok a hiányzó: a piac ezt már beárazta"
        } else if (backedAbsence >= 2.5) {
            score -= 5
            bad += "⚠ A tippelt csapatnál több a hiányzó"
        } else if (opponentAbsence >= 4.0) {
            good += "✓ Az ellenfélnél sok a hiányzó"
        }

        // 13. Gyanúsan nagy várható érték: a hatékony piacon ritkán valódi
        score -= when {
            edge > 0.30 -> 30
            edge > 0.20 -> 18
            edge > 0.12 -> 6
            else -> 0
        }
        if (edge > 0.20) bad += "⚠ Szokatlanul nagy várható érték: valószínűleg adathiba"

        var result = score.coerceIn(0, 100)
        // A + MAX_PLAUSIBLE_EDGE feletti érték sosem lehet "megbízható"
        if (edge > MAX_PLAUSIBLE_EDGE) result = minOf(result, ValueTip.MEDIUM_MIN - 1)

        return result to (bad + good)
    }

    private fun f1(value: Double): String =
        String.format(Locale.US, "%.1f", value).replace('.', ',')

    /** A modell becslése egy kimenetelre (1X2, gólok 2,5, mindkét csapat szerez); null, ha nem támogatott. */
    fun modelProbability(market: String, outcome: String, p: ModelPrediction): Double? =
        when {
            market.contains("1X2") -> when (outcome) {
                "Hazai" -> p.homeWin
                "Döntetlen" -> p.draw
                "Vendég" -> p.awayWin
                else -> null
            }
            market.contains("Gólok") -> when (outcome) {
                "Több mint 2,5" -> p.over25
                "Kevesebb mint 2,5" -> 1.0 - p.over25
                else -> null
            }
            market.contains("Mindkét") -> when (outcome) {
                "Igen" -> p.bothTeamsScore
                "Nem" -> 1.0 - p.bothTeamsScore
                else -> null
            }
            else -> null
        }
}
