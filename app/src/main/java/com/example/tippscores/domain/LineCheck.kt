package com.example.tippscores.domain

import java.util.Locale

/** Mennyire reális egy darabszámos vonal: a két csapat eddigi átlagából, vagy ha az nincs, az általános átlagból. */
object LineCheck {
    /** [sample]: hány meccs adatából; 0, ha csak az általános átlag ismert. [price]: a szorzóból adódó esély. */
    class Result(val mean: Double, val sample: Int, val chance: Double, val price: Double?, val noun: String, val over: Boolean) {
        /** Igaz, ha a csapatok adatai szerint jóval kisebb az esély, mint amit a szorzó sugall. */
        val risky: Boolean get() = sample > 0 && price != null && chance < price - 0.12

        val text: String get() {
            val avg = String.format(Locale.US, "%.1f", mean).replace('.', ',')
            val p = "${Math.round(chance * 100).coerceIn(1, 99)}%"
            return (if (sample > 0) "A két csapat átlagából kb. $avg $noun várható (legalább $sample meccs alapján). Ennek az esélye kb. $p" else "Általában kb. $avg $noun szokott lenni, ebből kb. $p az esély") +
                (if (price != null) ", a szorzó ${Math.round(price * 100)}%-ot sugall." else ".") + (if (sample == 0) " A két csapatról még nincs elég adat." else "")
        }
    }

    /** [part]: egy rész a BetMarkets alakjában; [odd]: csak akkor, ha a szorzó egyedül erre a részre szól. */
    fun of(part: String, index: TeamStatIndex?, home: String, away: String, homeId: String?, awayId: String?, odd: Double?): Result? {
        val c = MoreMarkets.line(part) ?: return null
        val usual = BetMarkets.countOf(part) ?: general(c) ?: return null
        val teams = index?.expect(c.kind, home, away, homeId, awayId)
        val mean = if (teams == null) usual.prior else (when (c.team) { "Hazai" -> teams.home; "Vendég" -> teams.away; else -> teams.total }) / (if (c.half != null) 2 else 1)
        val over = CountModel.over(mean, c.line, usual.dispersion)
        val noun = (if (c.team == "Hazai") "hazai " else if (c.team == "Vendég") "vendég " else "") + (if (c.kind == MoreMarkets.Kind.CARD) "lappont" else c.kind.team) + (if (c.half != null) " a félidőben" else "")
        return Result(mean, teams?.sample ?: 0, if (c.over) over else 1 - over, odd?.takeIf { it > 1.0 }?.let { 1 / it }, noun, c.over)
    }

    private fun general(c: MoreMarkets.CountLine): LivePitch.Count? =
        if (c.half != null || (c.kind != MoreMarkets.Kind.CORNER && c.kind != MoreMarkets.Kind.CARD)) null
        else LivePitch.countOf(if (c.kind == MoreMarkets.Kind.CORNER) BetMarkets.CORNER else BetMarkets.CARD, if (c.team == "Hazai") 'H' else if (c.team == "Vendég") 'A' else 'T')
}
