package com.example.tippscores.domain

import com.example.tippscores.data.model.FormMatch
import com.example.tippscores.data.model.HeadToHeadMatch
import com.example.tippscores.data.model.MatchForm
import com.example.tippscores.data.model.StandingRow
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.pow

/** A modell bemenete: ami a meccshez az appban elérhető (bármelyik rész hiányozhat). */
data class PredictionInput(
    val homeTeam: String,
    val awayTeam: String,
    val homeTeamId: String? = null,
    val awayTeamId: String? = null,
    val standings: List<StandingRow> = emptyList(),
    val form: MatchForm? = null,
    val headToHead: List<HeadToHeadMatch> = emptyList(),
    /** A hazai / vendég csapat hiányzóinak súlyozott terhelése (0 = nincs adat vagy nincs hiányzó). */
    val homeAbsence: Double = 0.0,
    val awayAbsence: Double = 0.0,
    /** Hány napja játszott utoljára a hazai / vendég csapat (null = nincs adat). */
    val homeRestDays: Int? = null,
    val awayRestDays: Int? = null,
    /** Az adott bajnokság tanult korrekciója a globális hangoláshoz képest. */
    val leagueFactors: LeagueFactors? = null,
    /** Hamis: a modell nem használja az előző szezonok összesítését (a magyarázó „mi lenne nélküle” számításához). */
    val useHistory: Boolean = true,
    /** A formából (a tabella betűsorából) számolt gólszorzó a hazai / vendég csapatra (1,0 = nincs hatás). */
    val homeFormFactor: Double = 1.0,
    val awayFormFactor: Double = 1.0
)

/**
 * A modell hangolható korrekciói (a lezárt meccsek alapján).
 *
 * @param homeAdj hazai pálya szorzó (a hazai gólok szorzódnak vele, a vendégek osztódnak)
 * @param goalScale az összes gólszám skálázása
 * @param drawBoost a döntetlen valószínűségének szorzója
 */
data class Calibration(
    val homeAdj: Double = 1.0,
    val goalScale: Double = 1.0,
    val drawBoost: Double = 1.0
) {
    val isNeutral: Boolean
        get() = homeAdj == 1.0 && goalScale == 1.0 && drawBoost == 1.0
}

data class ScoreChance(
    val homeGoals: Int,
    val awayGoals: Int,
    val probability: Double
)

data class ModelPrediction(
    val homeWin: Double,
    val draw: Double,
    val awayWin: Double,
    val expectedHomeGoals: Double,
    val expectedAwayGoals: Double,
    val over25: Double,
    val bothTeamsScore: Double,
    val topScores: List<ScoreChance>,
    // Milyen adatokra épül a becslés
    val usedStandings: Boolean,
    val usedForm: Boolean,
    val usedVenueForm: Boolean,
    val usedHeadToHead: Boolean,
    // A hangolás (kalibráció) ELŐTTI várható gólok: a modell-hangoláshoz ezeket naplózzuk.
    val rawExpectedHome: Double = expectedHomeGoals,
    val rawExpectedAway: Double = expectedAwayGoals,
    /** A hiányzók terhelése, amellyel a modell számolt (a magyarázathoz). */
    val absenceHome: Double = 0.0,
    val absenceAway: Double = 0.0,
    /** A hiányzók hatása a várható gólokra (negatív = kevesebb gól a hiányzók miatt). */
    val absenceGoalsHome: Double = 0.0,
    val absenceGoalsAway: Double = 0.0,
    /** A pihenőnapok, amelyekkel a modell számolt (null = nem ismert). */
    val restHome: Int? = null,
    val restAway: Int? = null,
    /** Igaz, ha a becslés az előző szezonok összesítését (bajnokság gólátlag, hazai előny, csapaterősség) is használta. */
    val usedHistory: Boolean = false
) {
    /** 0..4: hány adatforrás állt rendelkezésre. */
    val dataScore: Int
        get() = listOf(usedStandings, usedForm, usedVenueForm, usedHeadToHead).count { it }

    val confidenceLabel: String
        get() = when {
            dataScore >= 4 -> "magas"
            dataScore == 3 -> "közepes"
            else -> "alacsony"
        }
}

/**
 * Egyszerű, átlátható előrejelző modell (Poisson-eloszlás):
 *
 *  1. A bajnokság átlagos gólszámából kiindulva minden csapatnak van egy támadó és egy védő
 *     erőssége (a tabellán lőtt/kapott gólokból, az utolsó 5 meccs és az adott pályán játszott
 *     utolsó 5 meccs gólátlagából, súlyozva; kevés adatnál az 1.0 átlag felé húzva).
 *  2. Hazai pálya előny, kis módosítás az egymás elleni gólkülönbségből.
 *  3. A két várható gólszámból Poisson-eloszlással kiszámoljuk az összes eredmény esélyét
 *     (Dixon–Coles-féle korrekcióval az alacsony eredményekre), ebből 1X2, 2,5 gól feletti és
 *     mindkét csapat gólt szerez valószínűség.
 *  4. Opcionálisan a modell összgól-szintjét a piac által várt szint felé húzzuk
 *     ([anchorToTotalGoals]), hogy ne becsülje irreálisan magasra vagy alacsonyra a gólokat.
 *
 * Ez statisztikai becslés, nem biztos kimenet.
 */
object MatchPredictor {

    /** A felhasználó adataiból hangolt korrekció (alapértelmezés: semleges). */
    @Volatile
    var calibration: Calibration = Calibration()

    private const val DEFAULT_LEAGUE_AVG = 1.35   // gól / csapat / meccs
    private const val HOME_ADVANTAGE = 1.10
    private const val AWAY_FACTOR = 0.90
    private const val SHRINK = 0.85               // a szélsőséges értékek visszafogása
    private const val MAX_GOALS = 9

    /** Dixon–Coles függés: negatív érték = több 0–0 és 1–1, kevesebb 1–0 / 0–1 az egyszerű Poissonhoz képest. */
    private const val DC_RHO = -0.08

    /** A tabella megbízhatósága: ennyi meccsnyi "előzetes" húzza az átlag (1.0) felé. */
    private const val STANDINGS_PRIOR_GAMES = 4.0

    private const val W_STANDINGS = 0.45
    private const val W_FORM = 0.25
    private const val W_VENUE = 0.30

    /** Az előző szezonok csapaterősségének súlya a többi forráshoz képest. */
    private const val W_HISTORY = 0.20

    /** Ennyi csapat-meccsnyi „előzetes” a szezon-átlagból húzza a mostani tabella gólátlagát. */
    private const val HISTORY_AVG_PRIOR_GAMES = 120.0

    fun predict(input: PredictionInput): ModelPrediction {

        val rows = input.standings.filter { it.played > 0 }

        val hist = if (input.useHistory) HistoryPriors.lookup(input.homeTeam, input.awayTeam) else null

        val currentAvg =
            if (rows.size >= 4) {
                (rows.sumOf { it.goalsFor }.toDouble() / rows.sumOf { it.played })
                    .coerceIn(0.8, 2.2)
            } else {
                null
            }
        val leagueAvg = when {
            hist != null && hist.avgGoals > 0.0 && currentAvg != null -> {
                val played = rows.sumOf { it.played }.toDouble()
                val w = played / (played + HISTORY_AVG_PRIOR_GAMES)
                (w * currentAvg + (1.0 - w) * hist.avgGoals).coerceIn(0.8, 2.2)
            }
            hist != null && hist.avgGoals > 0.0 -> hist.avgGoals.coerceIn(0.8, 2.2)
            currentAvg != null -> currentAvg
            else -> DEFAULT_LEAGUE_AVG
        }
        val homeHist = hist?.strength(input.homeTeam, input.homeTeamId)
        val awayHist = hist?.strength(input.awayTeam, input.awayTeamId)

        val homeRow = rows.firstOrNull { sameTeam(it, input.homeTeam, input.homeTeamId) }
        val awayRow = rows.firstOrNull { sameTeam(it, input.awayTeam, input.awayTeamId) }

        val form = input.form

        val homeStand = standingsStrength(homeRow, leagueAvg)
        val awayStand = standingsStrength(awayRow, leagueAvg)

        val homeOverall = formStrength(form?.home?.overall.orEmpty(), leagueAvg)
        val awayOverall = formStrength(form?.away?.overall.orEmpty(), leagueAvg)

        val homeVenue = formStrength(form?.home?.venue.orEmpty(), leagueAvg)
        val awayVenue = formStrength(form?.away?.venue.orEmpty(), leagueAvg)

        val homeAttack = blend(homeStand?.first to W_STANDINGS, homeOverall?.first to W_FORM, homeVenue?.first to W_VENUE, homeHist?.first to W_HISTORY)
        val homeDefense = blend(homeStand?.second to W_STANDINGS, homeOverall?.second to W_FORM, homeVenue?.second to W_VENUE, homeHist?.second to W_HISTORY)
        val awayAttack = blend(awayStand?.first to W_STANDINGS, awayOverall?.first to W_FORM, awayVenue?.first to W_VENUE, awayHist?.first to W_HISTORY)
        val awayDefense = blend(awayStand?.second to W_STANDINGS, awayOverall?.second to W_FORM, awayVenue?.second to W_VENUE, awayHist?.second to W_HISTORY)

        val homeAdvantage = hist?.homeAdvantage ?: HOME_ADVANTAGE
        val awayFactor = hist?.awayFactor ?: AWAY_FACTOR

        var homeLambda = leagueAvg * homeAdvantage * homeAttack * awayDefense
        var awayLambda = leagueAvg * awayFactor * awayAttack * homeDefense

        // Hiányzók: minden hiányzó kissé gyengíti a csapat támadását és védekezését
        // (a játékosok súlyát nem ismerjük, ezért mérsékelt, plafonozott hatás).
        val homeLoad = input.homeAbsence.coerceIn(0.0, 10.0)
        val awayLoad = input.awayAbsence.coerceIn(0.0, 10.0)
        val homeBeforeAbsence = homeLambda
        val awayBeforeAbsence = awayLambda
        homeLambda *= (1.0 - minOf(0.12, 0.012 * homeLoad)) * (1.0 + minOf(0.10, 0.010 * awayLoad))
        awayLambda *= (1.0 - minOf(0.12, 0.012 * awayLoad)) * (1.0 + minOf(0.10, 0.010 * homeLoad))
        val absenceGoalsHome = homeLambda - homeBeforeAbsence
        val absenceGoalsAway = awayLambda - awayBeforeAbsence

        // Forma-lendület (a tabella utolsó 5 meccséből, a szezonátlaghoz képest): legfeljebb ±7%
        homeLambda *= input.homeFormFactor.coerceIn(0.85, 1.15)
        awayLambda *= input.awayFormFactor.coerceIn(0.85, 1.15)

        // Pihenőnapok: a sűrű menetrend kissé fárasztja a csapatot
        homeLambda *= RestDays.factor(input.homeRestDays)
        awayLambda *= RestDays.factor(input.awayRestDays)

        // Egymás elleni gólkülönbség: legfeljebb ±6% módosítás
        val meetings = input.headToHead.mapNotNull { goalDifferenceForHome(it, input.homeTeam) }.take(8)
        val usedH2h = meetings.size >= 3
        if (usedH2h) {
            val tilt = (meetings.average() * 0.04).coerceIn(-0.06, 0.06)
            homeLambda *= (1 + tilt)
            awayLambda *= (1 - tilt)
        }

        homeLambda = homeLambda.coerceIn(0.2, 3.6)
        awayLambda = awayLambda.coerceIn(0.2, 3.6)

        val rawHome = homeLambda
        val rawAway = awayLambda

        val cal = input.leagueFactors?.applyTo(calibration) ?: calibration
        val probs = probabilities(rawHome, rawAway, cal)

        return ModelPrediction(
            homeWin = probs.home,
            draw = probs.draw,
            awayWin = probs.away,
            expectedHomeGoals = probs.lambdaHome,
            expectedAwayGoals = probs.lambdaAway,
            over25 = probs.over25,
            bothTeamsScore = probs.btts,
            topScores = probs.topScores,
            usedStandings = homeRow != null && awayRow != null && homeRow.played >= 3 && awayRow.played >= 3,
            usedForm = homeOverall != null && awayOverall != null,
            usedVenueForm = homeVenue != null && awayVenue != null,
            usedHeadToHead = usedH2h,
            rawExpectedHome = rawHome,
            rawExpectedAway = rawAway,
            absenceHome = homeLoad,
            absenceAway = awayLoad,
            absenceGoalsHome = absenceGoalsHome,
            absenceGoalsAway = absenceGoalsAway,
            restHome = input.homeRestDays,
            restAway = input.awayRestDays,
            usedHistory = hist != null
        )
    }

    /** Egy meccs számolt valószínűségei (a hangolás után). */
    class Probs(
        val home: Double,
        val draw: Double,
        val away: Double,
        val over25: Double,
        val btts: Double,
        val lambdaHome: Double,
        val lambdaAway: Double,
        val topScores: List<ScoreChance>
    )

    /**
     * A nyers várható gólokból (és a hangolásból) kiszámolja az eredmény-mátrixot
     * és az összes származtatott valószínűséget. A hangoló is ezt használja.
     */
    fun probabilities(rawHome: Double, rawAway: Double, cal: Calibration, withScores: Boolean = true): Probs {
        val homeLambda = (rawHome * cal.goalScale * cal.homeAdj).coerceIn(0.15, 4.2)
        val awayLambda = (rawAway * cal.goalScale / cal.homeAdj).coerceIn(0.15, 4.2)

        val homeDist = poisson(homeLambda)
        val awayDist = poisson(awayLambda)

        var home = 0.0
        var draw = 0.0
        var away = 0.0
        var over25 = 0.0
        var btts = 0.0
        var total = 0.0
        val scores = mutableListOf<ScoreChance>()

        for (h in 0..MAX_GOALS) {
            for (a in 0..MAX_GOALS) {
                val p = homeDist[h] * awayDist[a] * dixonColes(h, a, homeLambda, awayLambda)
                total += p
                when {
                    h > a -> home += p
                    h == a -> draw += p
                    else -> away += p
                }
                if (h + a >= 3) over25 += p
                if (h > 0 && a > 0) btts += p
                if (withScores) scores += ScoreChance(h, a, p)
            }
        }

        val norm = if (total > 0) total else 1.0

        // Döntetlen-korrekció (a Poisson-modell általában alulbecsüli a döntetlent)
        val drawAdjusted = draw / norm * cal.drawBoost
        val rest = (home + away) / norm
        val scale = if (rest > 0) (1.0 - drawAdjusted) / rest else 1.0

        return Probs(
            home = home / norm * scale,
            draw = drawAdjusted,
            away = away / norm * scale,
            over25 = over25 / norm,
            btts = btts / norm,
            lambdaHome = homeLambda,
            lambdaAway = awayLambda,
            topScores = if (withScores) {
                scores.sortedByDescending { it.probability }
                    .take(3)
                    .map { it.copy(probability = it.probability / norm) }
            } else {
                emptyList()
            }
        )
    }

    /**
     * A modell összgól-szintjét a piac által várt összgólszám felé húzza (a hazai/vendég arány
     * változatlan marad). A [strength] 0..1: 1 = teljesen a piac szintjére állítja.
     * Így a modell csak abban mondhat mást, hogy ki az erősebb, abban nem, hogy mennyi gól lesz.
     */
    fun anchorToTotalGoals(p: ModelPrediction, marketGoals: Double, strength: Double = 0.6): ModelPrediction {
        val modelTotal = p.expectedHomeGoals + p.expectedAwayGoals
        if (marketGoals <= 0.0 || modelTotal <= 0.0) return p

        val ratio = (marketGoals / modelTotal).pow(strength)
        // A várható gólok már hangoltak: csak a döntetlen-korrekciót tartjuk meg.
        val neutral = Calibration(homeAdj = 1.0, goalScale = 1.0, drawBoost = calibration.drawBoost)
        val probs = probabilities(
            p.expectedHomeGoals * ratio,
            p.expectedAwayGoals * ratio,
            neutral,
            withScores = false
        )

        return p.copy(
            homeWin = probs.home,
            draw = probs.draw,
            awayWin = probs.away,
            expectedHomeGoals = probs.lambdaHome,
            expectedAwayGoals = probs.lambdaAway,
            over25 = probs.over25,
            bothTeamsScore = probs.btts
        )
    }

    /** Dixon–Coles korrekciós tényező az alacsony eredményekre (0–0, 1–0, 0–1, 1–1). */
    private fun dixonColes(h: Int, a: Int, lambdaHome: Double, lambdaAway: Double): Double =
        when {
            h == 0 && a == 0 -> 1.0 - lambdaHome * lambdaAway * DC_RHO
            h == 0 && a == 1 -> 1.0 + lambdaHome * DC_RHO
            h == 1 && a == 0 -> 1.0 + lambdaAway * DC_RHO
            h == 1 && a == 1 -> 1.0 - DC_RHO
            else -> 1.0
        }

    // ------------------------------------------------------------

    /**
     * (támadó, védő) erősség a tabella alapján; null, ha kevés a meccs.
     * Kevés lejátszott meccsnél az érték az átlag (1.0) felé húzódik: a 4–5 meccses minta zajos.
     */
    private fun standingsStrength(row: StandingRow?, leagueAvg: Double): Pair<Double, Double>? {
        if (row == null || row.played < 3) return null
        val reliability = row.played / (row.played + STANDINGS_PRIOR_GAMES)
        val attack = row.goalsFor.toDouble() / row.played / leagueAvg
        val defense = row.goalsAgainst.toDouble() / row.played / leagueAvg
        return (1.0 + (attack - 1.0) * reliability) to (1.0 + (defense - 1.0) * reliability)
    }

    /** (támadó, védő) erősség egy meccslistából; null, ha kevesebb mint 3 meccs van. */
    private fun formStrength(matches: List<FormMatch>, leagueAvg: Double): Pair<Double, Double>? {
        if (matches.size < 3) return null
        return (matches.map { it.goalsFor }.average() / leagueAvg) to
            (matches.map { it.goalsAgainst }.average() / leagueAvg)
    }

    /** Súlyozott átlag a meglévő komponensekből, az 1.0 felé húzva. */
    private fun blend(vararg parts: Pair<Double?, Double>): Double {
        val available = parts.filter { it.first != null }
        if (available.isEmpty()) return 1.0
        val weight = available.sumOf { it.second }
        val value = available.sumOf { (it.first ?: 1.0) * it.second } / weight
        return 1.0 + (value - 1.0) * SHRINK
    }

    private fun poisson(lambda: Double): DoubleArray {
        val result = DoubleArray(MAX_GOALS + 1)
        var factorial = 1.0
        for (k in 0..MAX_GOALS) {
            if (k > 0) factorial *= k
            result[k] = exp(-lambda) * lambda.pow(k) / factorial
        }
        return result
    }

    private fun goalDifferenceForHome(match: HeadToHeadMatch, homeTeam: String): Int? {
        val hs = match.homeScore.trim().toIntOrNull() ?: return null
        val aws = match.awayScore.trim().toIntOrNull() ?: return null
        return if (sameName(match.homeTeam, homeTeam)) hs - aws else aws - hs
    }

    private fun sameTeam(row: StandingRow, name: String, id: String?): Boolean {
        if (!id.isNullOrBlank() && row.teamId == id) return true
        return sameName(row.team, name)
    }

    private fun sameName(a: String, b: String): Boolean {
        val x = a.trim().lowercase()
        val y = b.trim().lowercase()
        return x.isNotEmpty() && y.isNotEmpty() && (x == y || x.contains(y) || y.contains(x))
    }
}
