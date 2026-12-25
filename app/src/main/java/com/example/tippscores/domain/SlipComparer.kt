package com.example.tippscores.domain

import com.example.tippscores.data.local.Slip
import com.example.tippscores.data.local.SlipLeg
import java.util.Locale

/** Egy szelvény összehasonlításhoz kiszámolt adatai. */
data class SlipSide(
    val title: String,
    val kind: String,
    val legCount: Int,
    val stake: Int,
    /** A legnagyobb kifizetés (minden tipp bejön). */
    val maxReturn: Double,
    /** Várható hozam százalékban a tét arányában. */
    val expectedProfitPercent: Double,
    val chance: Double,
    val chanceLabel: String,
    val weakest: String?,
    val weakestProb: Double
)

data class SlipComparison(
    val a: SlipSide,
    val b: SlipSide,
    /** A mindkét szelvényen szereplő meccsek (azonos tippel). */
    val sameTip: List<String>,
    /** A mindkét szelvényen szereplő meccsek, de más tippel: az egyik szelvény bukása a másik nyerése. */
    val oppositeTip: List<String>,
    val verdict: List<String>
)

/**
 * Szelvény-összehasonlítás: két szelvény (vagy a készülő és egy leadott) egymás mellett, hogy lásd,
 * melyiknek jobb a várható hozama, nagyobb az esélye és mennyire fedik egymást.
 * A már eldőlt lábak esélye 100% (bejött) vagy 0% (elbukott).
 */
object SlipComparer {

    private fun effective(leg: SlipLeg): SlipLeg = when (leg.won) {
        true -> leg.copy(modelProb = 1.0, marketProb = 1.0)
        false -> leg.copy(modelProb = 0.0, marketProb = 0.0)
        null -> leg
    }

    private fun title(slip: Slip): String =
        if (slip.id == DRAFT_ID) "Készülő szelvény" else "#" + slip.id.takeLast(5).uppercase()

    fun side(slip: Slip): SlipSide {
        val legs = slip.legs.map { effective(it) }
        val weakest = slip.legs.filter { it.won == null }.minByOrNull { it.blendedProb }

        return if (slip.isSystem) {
            val calc = SystemBets.calc(legs, slip.systemSizes, slip.stake.toDouble(), slip.bankerMask)
            SlipSide(
                title = title(slip),
                kind = "${slip.system} (${slip.betCount} fogadás)",
                legCount = slip.legs.size,
                stake = slip.stake,
                maxReturn = calc.maxReturn,
                expectedProfitPercent = calc.expectedProfitPercent,
                chance = calc.profitChance,
                chanceLabel = "esély a nyereségre",
                weakest = weakest?.let { "${it.homeTeam} – ${it.awayTeam}: ${it.label}" },
                weakestProb = weakest?.blendedProb ?: 0.0
            )
        } else {
            val odd = legs.fold(1.0) { acc, l -> acc * l.odd }
            val chance = legs.fold(1.0) { acc, l -> acc * l.blendedProb }
            SlipSide(
                title = title(slip),
                kind = if (slip.legs.size > 1) "Kombi (${slip.legs.size} tipp)" else "Egyes",
                legCount = slip.legs.size,
                stake = slip.stake,
                maxReturn = slip.stake * odd,
                expectedProfitPercent = (chance * odd - 1.0) * 100.0,
                chance = chance,
                chanceLabel = "esély, hogy minden bejön",
                weakest = weakest?.let { "${it.homeTeam} – ${it.awayTeam}: ${it.label}" },
                weakestProb = weakest?.blendedProb ?: 0.0
            )
        }
    }

    fun compare(a: Slip, b: Slip): SlipComparison {
        val sa = side(a)
        val sb = side(b)

        val sameTip = mutableListOf<String>()
        val oppositeTip = mutableListOf<String>()
        a.legs.forEach { la ->
            val lb = b.legs.firstOrNull { it.matchId == la.matchId } ?: return@forEach
            val name = "${la.homeTeam} – ${la.awayTeam}"
            if (la.market == lb.market && la.outcome == lb.outcome) sameTip += name else oppositeTip += name
        }

        val verdict = mutableListOf<String>()
        val roiDiff = sa.expectedProfitPercent - sb.expectedProfitPercent
        if (kotlin.math.abs(roiDiff) >= 1.0) {
            val better = if (roiDiff > 0) sa.title else sb.title
            verdict += "Jobb várható hozam: $better (" + fmt(kotlin.math.abs(roiDiff)) + " százalékponttal)."
        } else {
            verdict += "A két szelvény várható hozama közel azonos."
        }
        val chanceDiff = (sa.chance - sb.chance) * 100.0
        if (kotlin.math.abs(chanceDiff) >= 2.0) {
            val better = if (chanceDiff > 0) sa.title else sb.title
            verdict += "Nagyobb esély a találatra: $better (" + fmt(kotlin.math.abs(chanceDiff)) + " pont). " +
                "Figyelem: a két szelvény esélye nem teljesen összevethető, ha a kötés típusa eltér."
        }
        if (sa.maxReturn != sb.maxReturn) {
            val better = if (sa.maxReturn > sb.maxReturn) sa.title else sb.title
            verdict += "Nagyobb legnagyobb nyeremény: $better."
        }
        if (sameTip.isNotEmpty()) {
            verdict += "${sameTip.size} közös meccs azonos tippel: ezek együtt buknak vagy nyernek, a két szelvény kockázata összefügg."
        }
        if (oppositeTip.isNotEmpty()) {
            verdict += "${oppositeTip.size} meccsen eltér a tipp: ezekben az egyik szelvény fedezi a másikat."
        }
        return SlipComparison(sa, sb, sameTip, oppositeTip, verdict)
    }

    const val DRAFT_ID = "draft"

    private fun fmt(v: Double) = String.format(Locale.US, "%.1f", v)
}
