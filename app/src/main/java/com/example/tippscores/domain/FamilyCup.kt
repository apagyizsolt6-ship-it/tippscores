package com.example.tippscores.domain

import java.io.ByteArrayOutputStream
import java.util.zip.Deflater
import java.util.zip.Inflater

/** Egy meccs a családi tippbajnokságban. [day]: "2026-12-18", a kör azonosítója. */
data class CupGame(
    val id: String, val day: String, val home: String, val away: String, val kickoff: Long,
    val homeGoals: Int? = null, val awayGoals: Int? = null
) {
    val done get() = homeGoals != null && awayGoals != null
}

data class CupTip(val player: String, val game: String, val home: Int, val away: Int, val at: Long)

data class CupData(val games: List<CupGame> = emptyList(), val tips: List<CupTip> = emptyList())

/**
 * Pénz nélküli tippbajnokság két (vagy több) telefon között. Nincs szerver: az egyik telefon kódot ad, a másik beolvassa,
 * és az összefésülés mindkét irányban ugyanazt adja.
 */
object FamilyCup {
    const val EXACT = 5
    const val DIFFERENCE = 3
    const val WINNER = 2
    const val GAMES_A_DAY = 8
    private const val MARK = "TIPPKUPA-"
    private const val SHARE_DAYS_MS = 10L * 24 * 3600 * 1000

    fun points(tip: CupTip, game: CupGame): Int? {
        val h = game.homeGoals ?: return null
        val a = game.awayGoals ?: return null
        return when {
            tip.home == h && tip.away == a -> EXACT
            tip.home - tip.away == h - a -> DIFFERENCE
            Integer.signum(tip.home - tip.away) == Integer.signum(h - a) -> WINNER
            else -> 0
        }
    }

    class Row(val player: String, val points: Int, val exact: Int, val tips: Int)

    /** A tabella; [month]: "2026-12", null = minden. Csak a kezdés előtt leadott tipp számít. */
    fun table(data: CupData, month: String? = null): List<Row> {
        val games = data.games.filter { month == null || it.day.startsWith(month) }.associateBy { it.id }
        return data.tips.filter { t -> games[t.game]?.let { t.at < it.kickoff } == true }.groupBy { it.player }.map { (p, tips) ->
            val scored = tips.mapNotNull { points(it, games.getValue(it.game)) }
            Row(p, scored.sum(), scored.count { it == EXACT }, tips.size)
        }.sortedWith(compareBy({ -it.points }, { -it.exact }, { it.player.lowercase() }))
    }

    /** A lezárult hónapok győztesei, a legfrissebb elöl; döntetlennél többen is. */
    fun trophies(data: CupData, thisMonth: String): List<Pair<String, List<String>>> =
        data.games.filter { it.done }.map { it.day.take(7) }.distinct().filter { it < thisMonth }.sortedDescending().mapNotNull { m ->
            val rows = table(data, m)
            val top = rows.firstOrNull()?.takeIf { it.points > 0 } ?: return@mapNotNull null
            m to rows.filter { it.points == top.points && it.exact == top.exact }.map { it.player }
        }

    /** A másik tippje csak a kezdés után látszik. */
    fun open(game: CupGame, now: Long) = now >= game.kickoff

    fun tip(data: CupData, tip: CupTip): CupData {
        val game = data.games.firstOrNull { it.id == tip.game } ?: return data
        if (tip.at >= game.kickoff) return data
        return data.copy(tips = data.tips.filterNot { it.player == tip.player && it.game == tip.game } + tip)
    }

    fun merge(a: CupData, b: CupData): CupData {
        val games = (a.games + b.games).groupBy { it.id }.values.map { same ->
            val base = same.minWith(compareBy({ it.kickoff }, { it.home }, { it.day }))
            val result = same.filter { it.done }.minWithOrNull(compareBy({ -(it.homeGoals!! + it.awayGoals!!) }, { -it.homeGoals!! }))
            if (result != null) base.copy(homeGoals = result.homeGoals, awayGoals = result.awayGoals) else base
        }.sortedWith(compareBy({ it.kickoff }, { it.id }))
        val start = games.associate { it.id to it.kickoff }
        // Ugyanattól a játékostól a kezdés előtti utolsó tipp él
        val tips = (a.tips + b.tips).filter { t -> start[t.game]?.let { t.at < it } == true }
            .groupBy { it.player to it.game }.values
            .map { same -> same.maxWith(compareBy({ it.at }, { it.home }, { it.away })) }
            .sortedWith(compareBy({ it.game }, { it.player }))
        return CupData(games, tips)
    }

    /** A megosztható kód: az utolsó tíz nap meccsei, tippjei és eredményei. */
    fun encode(data: CupData, now: Long): String {
        val games = data.games.filter { it.kickoff > now - SHARE_DAYS_MS }
        val index = games.withIndex().associate { it.value.id to it.index }
        val text = buildString {
            append("1\n")
            games.forEach { g ->
                append(listOf("G", g.id, g.day, clean(g.home), clean(g.away), g.kickoff / 1000, g.homeGoals ?: "", g.awayGoals ?: "").joinToString("\t")).append('\n')
            }
            data.tips.forEach { t ->
                index[t.game]?.let { append(listOf("T", clean(t.player), it, t.home, t.away, t.at / 1000).joinToString("\t")).append('\n') }
            }
        }
        val z = Deflater(9)
        z.setInput(text.toByteArray(Charsets.UTF_8))
        z.finish()
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(4096)
        while (!z.finished()) out.write(buffer, 0, z.deflate(buffer))
        z.end()
        return MARK + pack(out.toByteArray())
    }

    /** A kód bárhol lehet a bemásolt üzenetben; null, ha nincs benne, vagy csonka. */
    fun decode(message: String): CupData? {
        val code = Regex("$MARK([A-Za-z0-9_-]+)").find(message)?.groupValues?.get(1) ?: return null
        val z = Inflater()
        return try {
            z.setInput(unpack(code))
            val out = ByteArrayOutputStream()
            val buffer = ByteArray(4096)
            while (!z.finished()) {
                val n = z.inflate(buffer)
                if (n == 0 && !z.finished()) return null
                out.write(buffer, 0, n)
                if (out.size() > 400_000) return null
            }
            parse(String(out.toByteArray(), Charsets.UTF_8))
        } catch (e: Exception) {
            null
        } finally {
            z.end()
        }
    }

    private fun parse(text: String): CupData? {
        val lines = text.split("\n").filter { it.isNotEmpty() }
        if (lines.firstOrNull() != "1") return null
        val games = ArrayList<CupGame>()
        val tips = ArrayList<CupTip>()
        lines.drop(1).forEach { line ->
            val p = line.split("\t")
            if (p[0] == "G") games += CupGame(p[1], p[2], p[3], p[4], p[5].toLong() * 1000, p[6].toIntOrNull(), p[7].toIntOrNull())
            else if (p[0] == "T") {
                val h = p[3].toInt()
                val a = p[4].toInt()
                if (h in 0..20 && a in 0..20) tips += CupTip(p[1], games[p[2].toInt()].id, h, a, p[5].toLong() * 1000)
            }
        }
        return CupData(games, tips)
    }

    private fun clean(s: String) = s.replace(Regex("[\\t\\n\\r]"), " ").trim()

    // A java.util.Base64 csak Android 8-tól van, az app régebbin is fut
    private const val ABC = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_"

    private fun pack(b: ByteArray): String = buildString {
        var bits = 0
        var n = 0
        b.forEach { x ->
            bits = (bits shl 8) or (x.toInt() and 255)
            n += 8
            while (n >= 6) { n -= 6; append(ABC[(bits shr n) and 63]) }
            bits = bits and ((1 shl n) - 1)
        }
        if (n > 0) append(ABC[(bits shl (6 - n)) and 63])
    }

    private fun unpack(s: String): ByteArray {
        val out = ByteArrayOutputStream()
        var bits = 0
        var n = 0
        s.forEach { c ->
            bits = (bits shl 6) or ABC.indexOf(c)
            n += 6
            if (n >= 8) { n -= 8; out.write((bits shr n) and 255) }
            bits = bits and ((1 shl n) - 1)
        }
        return out.toByteArray()
    }
}
