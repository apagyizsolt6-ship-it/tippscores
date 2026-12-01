package com.example.tippscores.domain

import com.example.tippscores.data.model.StandingRow
import kotlin.math.exp
import kotlin.math.max
import kotlin.random.Random

/** Egy hátralévő mérkőzés (csapatnevekkel, ahogy a tabellában szerepelnek). */
data class RemainingFixture(
    val home: String,
    val away: String
)

data class TeamSimulation(
    val team: String,
    val currentPosition: Int,
    val currentPoints: Int,
    val remaining: Int,
    val averagePoints: Double,
    val averagePosition: Double,
    /** 0..1 valószínűségek */
    val titleChance: Double,
    val topChance: Double,
    val relegationChance: Double
)

data class LeagueSimulation(
    val teams: List<TeamSimulation>,
    val simulations: Int,
    val remainingMatches: Int,
    val topZone: Int,
    val relegationZone: Int
)

/**
 * Monte Carlo bajnokság-szimuláció: a hátralévő meccseket Poisson-gólokkal
 * lejátssza sokszor (a tabellán lőtt/kapott gólokból számolt támadó/védő
 * erősséggel és hazai pálya előnnyel), és megszámolja, ki hányszor lett
 * bajnok, jutott a top zónába vagy esett ki.
 */
object LeagueSimulator {

    fun simulate(
        standings: List<StandingRow>,
        fixtures: List<RemainingFixture>,
        simulations: Int = 4000,
        random: Random = Random(System.nanoTime())
    ): LeagueSimulation? {
        val n = standings.size
        if (n < 4) return null

        val index = standings.mapIndexed { i, row -> normalize(row.team) to i }.toMap()

        fun find(name: String): Int? {
            val key = normalize(name)
            index[key]?.let { return it }
            // Laza egyezés: az egyik név tartalmazza a másikat (pl. "Man City" / "Manchester City")
            return index.entries.firstOrNull { (k, _) ->
                k.length >= 4 && key.length >= 4 && (k.contains(key) || key.contains(k))
            }?.value
        }

        val games = fixtures.mapNotNull { f ->
            val h = find(f.home) ?: return@mapNotNull null
            val a = find(f.away) ?: return@mapNotNull null
            if (h == a) null else h to a
        }
        if (games.isEmpty()) return null

        // --- Erősségek ---
        val totalGoals = standings.sumOf { it.goalsFor }
        val totalGames = standings.sumOf { it.played }
        val leagueAvg = if (totalGames > 0) totalGoals.toDouble() / totalGames else 1.35

        val attack = DoubleArray(n)
        val defence = DoubleArray(n)
        standings.forEachIndexed { i, row ->
            val p = max(row.played, 0)
            val shrink = p / (p + 8.0)
            val att = if (p > 0 && leagueAvg > 0) (row.goalsFor.toDouble() / p) / leagueAvg else 1.0
            val def = if (p > 0 && leagueAvg > 0) (row.goalsAgainst.toDouble() / p) / leagueAvg else 1.0
            attack[i] = 1.0 + (att - 1.0) * shrink
            defence[i] = 1.0 + (def - 1.0) * shrink
        }

        val lambdaHome = DoubleArray(games.size)
        val lambdaAway = DoubleArray(games.size)
        games.forEachIndexed { g, (h, a) ->
            lambdaHome[g] = (leagueAvg * HOME_ADV * attack[h] * defence[a]).coerceIn(0.15, 4.5)
            lambdaAway[g] = (leagueAvg * AWAY_ADV * attack[a] * defence[h]).coerceIn(0.15, 4.5)
        }

        val topZone = if (n >= 8) 4 else 2
        val relegationZone = when {
            n >= 16 -> 3
            n >= 10 -> 2
            else -> 0
        }

        val pointsSum = DoubleArray(n)
        val positionSum = DoubleArray(n)
        val titles = IntArray(n)
        val tops = IntArray(n)
        val relegations = IntArray(n)

        val basePoints = IntArray(n) { standings[it].points }
        val baseGd = IntArray(n) { standings[it].goalDifference }
        val baseGf = IntArray(n) { standings[it].goalsFor }

        val points = IntArray(n)
        val gd = IntArray(n)
        val gf = IntArray(n)

        repeat(simulations) {
            for (i in 0 until n) {
                points[i] = basePoints[i]
                gd[i] = baseGd[i]
                gf[i] = baseGf[i]
            }

            for (g in games.indices) {
                val h = games[g].first
                val a = games[g].second
                val hg = poisson(lambdaHome[g], random)
                val ag = poisson(lambdaAway[g], random)

                gf[h] += hg; gf[a] += ag
                gd[h] += hg - ag; gd[a] += ag - hg

                when {
                    hg > ag -> points[h] += 3
                    hg < ag -> points[a] += 3
                    else -> { points[h] += 1; points[a] += 1 }
                }
            }

            val order = (0 until n).sortedWith(
                compareByDescending<Int> { points[it] }
                    .thenByDescending { gd[it] }
                    .thenByDescending { gf[it] }
            )

            order.forEachIndexed { position, team ->
                pointsSum[team] += points[team].toDouble()
                positionSum[team] += position + 1.0
                if (position == 0) titles[team]++
                if (position < topZone) tops[team]++
                if (relegationZone > 0 && position >= n - relegationZone) relegations[team]++
            }
        }

        val remainingPerTeam = IntArray(n)
        games.forEach { (h, a) -> remainingPerTeam[h]++; remainingPerTeam[a]++ }

        val teams = standings.mapIndexed { i, row ->
            TeamSimulation(
                team = row.team,
                currentPosition = row.position,
                currentPoints = row.points,
                remaining = remainingPerTeam[i],
                averagePoints = pointsSum[i] / simulations,
                averagePosition = positionSum[i] / simulations,
                titleChance = titles[i].toDouble() / simulations,
                topChance = tops[i].toDouble() / simulations,
                relegationChance = relegations[i].toDouble() / simulations
            )
        }.sortedBy { it.averagePosition }

        return LeagueSimulation(
            teams = teams,
            simulations = simulations,
            remainingMatches = games.size,
            topZone = topZone,
            relegationZone = relegationZone
        )
    }

    /** Knuth-féle Poisson-mintavétel (kis λ-ra gyors és pontos). */
    private fun poisson(lambda: Double, random: Random): Int {
        val limit = exp(-lambda)
        var k = 0
        var p = 1.0
        do {
            k++
            p *= random.nextDouble()
        } while (p > limit)
        return k - 1
    }

    private fun normalize(name: String): String =
        name.lowercase().filter { it.isLetterOrDigit() }

    private const val HOME_ADV = 1.10
    private const val AWAY_ADV = 0.90
}
