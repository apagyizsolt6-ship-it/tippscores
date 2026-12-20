package com.example.tippscores.domain

/** Mit kell megadni egy piachoz. A kimenetelekben „Hazai” és „Vendég” a két csapat helye. */
sealed class MarketInput {
    class Pick(val options: List<String>) : MarketInput()
    /** Gól- vagy darabszám vonala; [quarter]: negyedes lépések (ázsiai), különben mindig félre végződik. */
    class Line(val start: Double, val quarter: Boolean = false) : MarketInput()
    class Handicap(val quarter: Boolean) : MarketInput()
    class Range(val from: Int, val to: Int) : MarketInput()
    object Score : MarketInput()
    object Minutes : MarketInput()
    /** [line]: a játékos darabszámára szól a tipp. */
    class Player(val line: Boolean = false) : MarketInput()
}

/**
 * Egy kézzel kiválasztható piac. [market]: ahogy a szelvényen állna; a „{T}” helyére a csapat, a „{J}” helyére a játékos kerül.
 * [half]: félidőre is köthető, [team]: egy csapatra is köthető.
 */
class MarketEntry(val name: String, val note: String, val words: String, val market: String, val input: MarketInput, val half: Boolean = false, val team: Boolean = false) {
    val key = SlipReader.squash("$name $words")
}

/** A kézi javítás piacai, kereshetően. A tippet ugyanaz az olvasó értelmezi, amelyik a képet, így nem térhet el tőle. */
object MarketCatalog {
    private val SIDES = listOf("Hazai", "Döntetlen", "Vendég")
    private val TEAMS = listOf("Hazai", "Vendég")
    private val YES = listOf("Igen", "Nem")
    private fun pick(list: List<String>) = MarketInput.Pick(list)

    val ALL: List<MarketEntry> = listOf(
        MarketEntry("Ki nyer (1X2)", "Félidőre is", "vegeredmeny gyoztes kimenetel", "1X2", pick(SIDES), half = true),
        MarketEntry("Kétesélyes", "Két kimenetel együtt", "ketesely dupla esely", "Kétesély", pick(listOf("Hazai vagy Döntetlen", "Vendég vagy Döntetlen", "Hazai vagy Vendég")), half = true),
        MarketEntry("Döntetlennél a tét visszajár", "Csak a két csapat közül", "dnb penzvisszafizetes", "Döntetlennél a tét visszajár", pick(TEAMS), half = true),
        MarketEntry("Mindkét csapat szerez gólt", "Félidőre is", "btts mindketto gol", "Mindkét csapat szerez gólt", pick(YES), half = true),
        MarketEntry("Gólszám", "Az egész meccsen vagy egy csapatra", "golok szama tobb kevesebb felett alatt", "{T} gólszám", MarketInput.Line(2.5), half = true, team = true),
        MarketEntry("Ázsiai gólszám", "Egész és negyedes vonal, visszajáró téttel", "golok negyedes", "Gólszám", MarketInput.Line(2.25, quarter = true), half = true),
        MarketEntry("Pontos gólszám vagy sáv", "Például 2 gól, vagy 2–4 gól", "golszam savosan tol ig", "{T} gólszám", MarketInput.Range(2, 3), half = true, team = true),
        MarketEntry("Páros vagy páratlan gólszám", "Félidőre és csapatra is", "golok", "{T} gólszám", pick(listOf("Páros", "Páratlan")), half = true, team = true),
        MarketEntry("Pontos eredmény", "Félidőre is", "vegeredmeny pontos", "Pontos eredmény", MarketInput.Score, half = true),
        MarketEntry("Félidő/végeredmény", "Ki vezet a szünetben, és ki nyer", "felido vegeredmeny ht ft", "Félidő/végeredmény", pick(SIDES.flatMap { a -> SIDES.map { "$a / $it" } })),
        MarketEntry("Hendikep", "Döntetlen is lehet", "europai handicap", "Hendikep", MarketInput.Handicap(false), half = true),
        MarketEntry("Ázsiai hendikep", "Fél és negyedes is, visszajáró téttel", "handicap negyedes", "Ázsiai hendikep", MarketInput.Handicap(true), half = true),
        MarketEntry("Szögletszám", "Az egész meccsen vagy egy csapatra", "szogletek szama corner", "{T} szögletszám", MarketInput.Line(8.5), half = true, team = true),
        MarketEntry("Szögletek sávja", "Például 9–11 szöglet", "szogletek szama pontos", "{T} szögletek száma", MarketInput.Range(9, 11), half = true, team = true),
        MarketEntry("Páros vagy páratlan szöglet", "Az egész meccsen", "szogletszam", "Szögletszám", pick(listOf("Páros", "Páratlan"))),
        MarketEntry("Szöglet hendikep", "Szögletekre számolva", "handicap corner", "Szöglet hendikep", MarketInput.Handicap(false), half = true),
        MarketEntry("Melyik csapat végez el több szögletet", "Félidőre is", "tobb szoglet", "Melyik csapat végez el több szögletet?", pick(SIDES), half = true),
        MarketEntry("Melyik félidőben lesz több szöglet", "1. vagy 2. félidő", "tobb szoglet", "Melyik félidőben lesz több szöglet?", pick(listOf("1. félidő", "2. félidő", "Döntetlen"))),
        MarketEntry("Büntetőlap-szám", "Sárga 1, piros 2 pont", "lapok szama sarga piros kartya", "{T} büntetőlap-szám", MarketInput.Line(3.5), half = true, team = true),
        MarketEntry("Ki kapja az első büntetőlapot", "Melyik csapat játékosa", "elso lap sarga", "Melyik csapat játékosa kapja az első büntetőlapot?", pick(TEAMS)),
        MarketEntry("Mindkét csapat kap büntetőlapot", "Igen vagy nem", "lap sarga", "Mindkét csapat kap büntetőlapot", pick(YES)),
        MarketEntry("Szabálytalanságok száma", "Az egész meccsen vagy egy csapatra", "fault foul", "{T} szabálytalanságok száma", MarketInput.Line(22.5), team = true),
        MarketEntry("Lesszám", "Az egész meccsen vagy egy csapatra", "lesek szama offside", "{T} lesszám", MarketInput.Line(2.5), team = true),
        MarketEntry("Bedobások száma", "A meccs után te zárod le", "bedobas", "{T} bedobások száma", MarketInput.Line(40.5), team = true),
        MarketEntry("Kirúgások száma", "A meccs után te zárod le", "kirugas", "{T} kirúgások száma", MarketInput.Line(14.5), team = true),
        MarketEntry("Ki szerzi az 1. gólt (csapat)", "Félidőre is", "elso gol melyik csapat", "Melyik csapat szerzi a(z) 1. gólt?", pick(listOf("Hazai", "Nincs", "Vendég")), half = true),
        MarketEntry("Ki szerzi a 2. gólt (csapat)", "", "masodik gol melyik csapat", "Melyik csapat szerzi a(z) 2. gólt?", pick(listOf("Hazai", "Nincs", "Vendég"))),
        MarketEntry("Ki szerzi a 3. gólt (csapat)", "", "harmadik gol melyik csapat", "Melyik csapat szerzi a(z) 3. gólt?", pick(listOf("Hazai", "Nincs", "Vendég"))),
        MarketEntry("Ki szerzi az utolsó gólt (csapat)", "", "utolso gol melyik csapat", "Melyik csapat szerzi az utolsó gólt?", pick(listOf("Hazai", "Nincs", "Vendég"))),
        MarketEntry("Lesz gól az adott percekben", "Például az első 15 percben", "idoszakasz perc ig elott utan", "Lesz gól az adott időszakaszban (perc): {P}?", MarketInput.Minutes),
        MarketEntry("Melyik félidőben lesz több gól", "1. vagy 2. félidő", "tobb gol", "Melyik félidőben lesz több gól?", pick(listOf("1. félidő", "2. félidő", "Döntetlen"))),
        MarketEntry("Mindkét félidőben lesz gól", "Igen vagy nem", "", "Mindkét félidőben lesz gól", pick(YES)),
        MarketEntry("Mindkét félidőben szerez gólt", "Egy csapat", "", "Mindkét félidőben szerez gólt", pick(TEAMS)),
        MarketEntry("Megnyeri mindkét félidőt", "Egy csapat", "", "Megnyeri mindkét félidőt?", pick(TEAMS)),
        MarketEntry("Nyer legalább egy félidőt", "Egy csapat", "", "Nyer legalább egy félidőt?", pick(TEAMS)),
        MarketEntry("Kapott gól nélkül nyer", "0-ra nyeri", "nullara nyeri 0ra nyer", "0-ra nyeri", pick(TEAMS), half = true),
        MarketEntry("Nem kap gólt", "Egy csapat", "kapott gol nelkul tiszta", "Nem kap gólt", pick(TEAMS), half = true),
        MarketEntry("Hátrányból nyer", "Egy csapat", "fordit forditas", "Hátrányból nyer", pick(TEAMS)),
        MarketEntry("Hány csapat szerez gólt", "0, 1 vagy 2", "", "Hány csapat szerez gólt?", pick(listOf("0", "1", "2")), half = true),
        MarketEntry("Mindkét csapat szerez gólt, vagy 2,5 gól felett", "Elég az egyik", "btts vagy", "Mindkét csapat szerez gólt vagy több, mint 2,5 gól lesz", pick(YES)),
        MarketEntry("Mindkét csapat legalább 2 gólt szerez", "Igen vagy nem", "", "Mindkét csapat szerez legalább 2 gólt?", pick(YES)),
        MarketEntry("Lesz 11-es", "Igen vagy nem", "tizenegyes bunteto penalty", "Lesz 11-es?", pick(YES)),
        MarketEntry("Lesz öngól", "Igen vagy nem", "ongol", "Lesz öngól?", pick(YES)),
        MarketEntry("Lesz kiállítás", "Igen vagy nem", "piros lap", "Lesz kiállítás?", pick(YES)),
        MarketEntry("Gólszerző", "Egy játékos gólt szerez", "szerez golt jatekos", "Szerez gólt?", MarketInput.Player(), half = true),
        MarketEntry("Legalább 2 gólt szerez", "Egy játékos", "golszerzo duplazik 2 vagy tobb", "2 vagy több gólt szerez", MarketInput.Player()),
        MarketEntry("Első gólszerző", "Egy játékos", "ki szerzi az elso golt", "Ki szerzi a(z) 1. gólt?", MarketInput.Player()),
        MarketEntry("Utolsó gólszerző", "Egy játékos", "ki szerzi az utolso golt", "Ki szerzi az utolsó gólt?", MarketInput.Player()),
        MarketEntry("Gólpassz", "Egy játékos", "golpasszt ad assziszt", "Gólpasszt ad", MarketInput.Player()),
        MarketEntry("Gól vagy gólpassz", "Egy játékos", "golszerzo assziszt", "Szerez gólt vagy gólpasszt ad", MarketInput.Player()),
        MarketEntry("Egy játékos lapot kap", "Sárga vagy piros", "buntetolapot kap", "Büntetőlapot kap?", MarketInput.Player()),
        MarketEntry("Egy játékos szabálytalanságai", "A meccs után te zárod le", "elkovetett foul", "{J} elkövetett szabálytalanságok száma", MarketInput.Player(line = true)),
        MarketEntry("Egy játékos lesei", "A meccs után te zárod le", "les offside", "{J} lesek száma", MarketInput.Player(line = true)),
        MarketEntry("Egy játékos kaput eltaláló lövései", "A meccs után te zárod le", "loves kapura kiserlet", "{J} kaput eltaláló gólszerzési kísérletek száma", MarketInput.Player(line = true))
    )

    /** A tipp részei; null, ha ebből nem áll össze tipp (például hiányzik a játékos neve). */
    fun parts(e: MarketEntry, outcome: String, team: String? = null, half: Int? = null, player: String = "", minutes: String = ""): List<String>? {
        if (e.input is MarketInput.Player && player.count { it.isLetter() } < 3) return null
        val m = e.market.replace("{T} ", if (e.team && team != null) "$team " else "").replace("{J}", player.trim()).replace("{P}", minutes) + (if (e.half && half != null) " - $half. félidő" else "")
        return SlipReader.tips(m, outcome, "Hazai", "Vendég").map { it.part ?: return null }
    }

    /** Keresés; minden beírt szónak szerepelnie kell. Üres keresésnél a [raw] (a szelvényen olvasott szöveg) alapján a legvalószínűbbek jönnek előre. */
    fun find(query: String, raw: String = ""): List<MarketEntry> {
        val q = query.trim().split(Regex("\\s+")).map { SlipReader.squash(it) }.filter { it.isNotEmpty() }
        if (q.isEmpty()) {
            val text = raw.split(Regex("[\\s\\-–/:,.()]+")).map { SlipReader.squash(it) }.filter { w -> w.length >= 4 && w.any { it.isLetter() } && w !in COMMON }
            return if (text.isEmpty()) ALL else ALL.sortedByDescending { e -> text.sumOf { w -> if (SlipReader.near(e.key, w, w.length / 4)) w.length else 0 } }
        }
        val exact = ALL.filter { e -> q.all { e.key.contains(it) } }
        val loose = if (exact.size >= 3) emptyList() else ALL.filter { e -> e !in exact && q.all { SlipReader.near(e.key, it, if (it.length < 5) 0 else if (it.length < 9) 1 else 2) } }
        return exact.sortedBy { e -> if (SlipReader.squash(e.name).startsWith(q[0])) 0 else 1 } + loose
    }

    private val COMMON = setOf("rendes", "jatekido", "tobb", "mint", "kevesebb", "igen")

    /** „2,5” vagy „2”. */
    fun number(v: Double): String = String.format(java.util.Locale.US, "%.2f", Math.abs(v)).trimEnd('0').trimEnd('.').replace('.', ',')
    fun signed(v: Double): String = (if (v > 0) "+" else if (v < 0) "-" else "") + number(v)
}
