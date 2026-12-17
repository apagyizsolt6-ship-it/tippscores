package com.example.tippscores.data.model

import com.example.tippscores.domain.MatchStatRecord

/** Mi történik éppen a pályán (a StatPal state_name mezőjéből). */
enum class PitchPhase {
    POSSESSION, ATTACK, DANGER, SHOT, GOAL, CORNER, FREE_KICK, PENALTY, THROW_IN, GOAL_KICK, CARD, PAUSE, OTHER
}

/** Egy kétoldalas élő adat (hazai – vendég). */
data class PitchStat(val label: String, val home: Int, val away: Int)

enum class PitchEventKind { GOAL, CORNER, YELLOW, RED }

/** Egy meccsesemény a pálya alatti listához és a nyomásgrafikon jelöléseihez. */
data class PitchEvent(
    /** Ahogy kiírjuk, pl. "45+2'". */
    val clock: String,
    val minute: Int,
    val kind: PitchEventKind,
    val home: Boolean,
    /** pl. "Gól, 2 : 1", "4. szöglet" */
    val label: String
)

/** Egy élő pillanat a pályanézethez (StatPal odds/live, match_info + stats). */
data class PitchFrame(
    /** Meccsóra, pl. "67:15"; ha nincs, a perc ("67'"). */
    val clock: String,
    val homeGoals: Int,
    val awayGoals: Int,
    val phase: PitchPhase,
    /** true = hazai, false = vendég, null = semleges (pl. szünet). */
    val homeSide: Boolean?,
    /** Magyar felirat, pl. "Veszélyes támadás". */
    val title: String,
    /** A labda helye 0–1 között: x = 0 a hazai kapu, x = 1 a vendég kapu. Null, ha a szolgáltató most nem adja. */
    val ballX: Float? = null,
    val ballY: Float? = null,
    /** A csapatok színe (ARGB), már egymástól és a fűtől is jól elváló változatban. */
    val homeColor: Int,
    val awayColor: Int,
    val stats: List<PitchStat> = emptyList(),
    /** Élő szöglet- és lapszám a szelvényhez; null, ha a meccshez nincs ilyen adat. */
    val record: MatchStatRecord? = null,
    /** Az adat időbélyege (ms); a frissülés ütemének méréséhez. */
    val updatedTs: Long = 0L,
    val finished: Boolean = false,
    /** A meccsóra másodpercben a válasz pillanatában; null, ha nincs másodperces óra. */
    val clockSeconds: Int? = null,
    /** Megy-e az óra (szünetben, félbeszakításnál nem). */
    val ticking: Boolean = false,
    val minute: Int? = null,
    val events: List<PitchEvent> = emptyList(),
    /** A nyomásgrafikon forrása: összesített támadó mutatók. */
    val pressure: List<MatchStatistic> = emptyList(),
    /** A hazai csapat részesedése a veszélyes támadásokból (0–1); null, ha nincs adat. */
    val homeShare: Float? = null,
    /** A piac esélyei az élő szorzókból, árrés nélkül (hazai, döntetlen, vendég); null, ha nincs vagy szünetel. */
    val market: List<Float>? = null
)

/** frame = null, error = null: ehhez a meccshez nincs élő pályaadat. */
data class PitchResult(val frame: PitchFrame?, val error: String? = null)
