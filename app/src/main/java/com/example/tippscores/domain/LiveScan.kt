package com.example.tippscores.domain

/**
 * Élő kamera: a szelvényt több képkockából rakja össze. Minden meccsnél azt a szorzót és tippet tartja meg, amit a legtöbbször
 * olvasott; akkor kész, ha a leolvasás megnyugodott, és ha van eredő szorzó, az is kijön.
 */
class LiveScan {
    private class Seen(var leg: ReadLeg) {
        val odds = HashMap<Double, Int>()
        val tips = HashMap<List<ReadTip>, Int>()
        var count = 0

        /** Az utolsó olvasat a tippel együtt: ugyanaz a meccs más tippel külön tétel. */
        var last: ReadLeg = leg
        fun now(): ReadLeg = last
    }

    private val seen = ArrayList<Seen>()
    /** Egy képkocka lábléce, és hogy mely meccseket látta rajta. Ha közben másik szelvény kerül a kamera elé, annak a tétje nem keveredik bele. */
    private class Foot(val legs: List<Seen>, val stake: Int?, val odd: Double?, val bets: Int, val count: Int?)
    private val foots = ArrayList<Foot>()
    private var last: ReadSlip? = null
    private var best: ReadSlip? = null
    private var lastNew = 0
    var frames = 0
        private set

    /** Hány meccset látott már legalább kétszer. */
    val found: Int get() = solid().size

    /** Egy képkocka leolvasása. Igaz, ha eddig ez a legjobb: ezt a képet érdemes megőrizni. */
    fun add(read: ReadSlip): Boolean {
        // A félig látszó, név nélküli meccs a következő képkockán úgyis teljes lesz
        val s = read.copy(legs = read.legs.filter { it.home.isNotBlank() })
        if (s.legs.isEmpty()) return false
        frames++
        val hit = ArrayList<Seen>()
        s.legs.forEach { l ->
            val e = SlipRepair.pick(l, seen.map { it.now() }).let { p -> seen.firstOrNull { it.now() === p } } ?: Seen(l).also { seen += it; lastNew = frames }
            e.count++
            l.odd?.let { e.odds[it] = (e.odds[it] ?: 0) + 1 }
            if (l.tips.any { it.part != null }) e.last = l
            if (l.tips.isNotEmpty()) e.tips[l.tips] = (e.tips[l.tips] ?: 0) + 1
            if (e.leg.day == null && l.day != null) e.leg = l
            hit += e
        }
        foots += Foot(hit, s.stake, s.odd, s.bets, s.count)
        last = s
        val b = best
        if (b != null && SlipRepair.score(s) <= SlipRepair.score(b)) return false
        best = s
        return true
    }

    /** A félreolvasott nevű, egyszer felbukkanó meccsek nélkül. */
    private fun solid(): List<Seen> = seen.filter { it.count >= 2 && it.count * 4 >= frames }

    private fun <K> top(m: Map<K, Int>): K? = m.maxByOrNull { it.value }?.key
    private fun <K> top(list: List<Foot>, f: (Foot) -> K?): K? = list.mapNotNull(f).groupingBy { it }.eachCount().maxByOrNull { it.value }?.key
    private fun tips(e: Seen): List<ReadTip> = e.tips.entries.maxWithOrNull(compareBy<Map.Entry<List<ReadTip>, Int>>({ t -> -t.key.count { it.part == null } }, { it.value }, { it.key.size }))?.key.orEmpty()

    /** A többségi olvasat; a meccsek helye a legjobb képkockán értendő. */
    fun slip(): ReadSlip? {
        val b = best ?: return null
        val use = solid().ifEmpty { seen }
        val legs = use.map { e ->
            val at = SlipRepair.pick(e.leg.copy(odd = top(e.odds), tips = tips(e)), b.legs)
            b.legs.indexOf(at) to (at ?: e.leg.copy(top = 0, bottom = 0)).copy(odd = top(e.odds), tips = tips(e), day = e.leg.day ?: at?.day, minute = e.leg.minute ?: at?.minute)
        }.sortedBy { if (it.first < 0) 999 else it.first }.map { it.second }
        // Csak azok a képkockák számítanak a tétnél és az eredőnél, amelyeken kizárólag ennek a szelvénynek a meccsei látszottak
        val mine = foots.filter { f -> f.legs.all { it in use } }.ifEmpty { foots }
        return SlipRepair.fill(b.copy(legs = legs, stake = top(mine) { it.stake }, odd = top(mine) { it.odd }, bets = top(mine) { it.bets } ?: 1, count = top(mine) { it.count }))
    }

    val ready: Boolean get() {
        val legs = solid()
        if (frames < 3 || legs.isEmpty() || frames - lastNew < 2) return false
        val s = slip() ?: return false
        if (s.missing > 0 && frames < 24) return false
        val calm = legs.all { e -> (e.odds.values.maxOrNull() ?: 0) >= 2 && tips(e).let { t -> t.isNotEmpty() && t.all { it.part != null } } }
        val sum = s.odd?.takeIf { s.bets <= 1 && s.legs.all { l -> l.odd != null } }?.let { SlipReader.oddsAgree(s.legs.map { l -> l.odd!! }, it) }
        return if (sum == true) calm && s.stake != null || frames >= 8 else if (sum == null) calm && frames >= 8 || frames >= 16 else frames >= 16
    }
}
