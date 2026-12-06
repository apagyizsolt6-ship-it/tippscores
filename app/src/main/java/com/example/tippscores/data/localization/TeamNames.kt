package com.example.tippscores.data.localization

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import java.text.Normalizer
import java.util.concurrent.ConcurrentHashMap

/**
 * Csapatnevek magyaros megjelenítése: ékezetek (Ferencvaros → Ferencváros), a magyar bajnokság melléknévi
 * alakjai (Zalaegerszegi TE → Zalaegerszeg) és az elterjedt magyar városnevek (Sparta Prague → Sparta Prága).
 *
 * CSAK MEGJELENÍTÉSRE való: a csapat azonosítása, a kedvencek, a szelvények és a tabella-egyeztetés továbbra is
 * az eredeti (API-s) névvel működik, így semmi nem törik el, és a régi mentések is érvényesek maradnak.
 * Ismeretlen nevet változatlanul hagy.
 *
 * A felhasználó saját átírása (Beállítások → Csapatnevek) mindennél előbbre való: tartósan elmentjük,
 * és minden megjelenítésnél érvényesül. A kulcs a megjelenített (vagy az eredeti) név normalizált alakja,
 * így az összes írásmód (pl. „Zalaegerszegi TE”, „Zalaegerszeg”) egyszerre átíródik.
 */
object TeamNames {

    private const val PREFS = "tippscores_team_names"
    private const val KEY = "overrides"

    /** Egy felhasználói átírás: amit beírt („Zalaegerszeg”) → amit látni szeretne („ZTE”). */
    data class Override(val from: String, val to: String)

    private val gson = Gson()

    @Volatile
    private var overrides: List<Override> = emptyList()

    @Volatile
    private var overrideMap: Map<String, String> = emptyMap()

    @Volatile
    private var overrideRegex: Regex? = null

    /** Változáskor nő: a megjelenítést olvasó Compose-részek így maguktól újrarajzolódnak. */
    private var revision by mutableIntStateOf(0)

    /** Az átírások betöltése (az Application indulásakor egyszer). */
    fun attach(context: Context) {
        try {
            val raw = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, null)
            val list: List<Override> =
                if (raw.isNullOrBlank()) emptyList()
                else gson.fromJson(raw, object : TypeToken<List<Override>>() {}.type) ?: emptyList()
            applyOverrides(list)
        } catch (_: Exception) {
            applyOverrides(emptyList())
        }
    }

    fun overrideList(): List<Override> {
        revision // olvasás: a felület frissüljön
        return overrides
    }

    /** Új vagy módosított átírás mentése; üres „to” esetén az átírás törlődik. */
    fun setOverride(context: Context, from: String, to: String) {
        val f = from.trim()
        val t = to.trim()
        if (f.isEmpty()) return
        val key = keyOf(tokens(f))
        val next = overrides.filter { keyOf(tokens(it.from)) != key }.toMutableList()
        if (t.isNotEmpty() && t != f) next += Override(f, t)
        persist(context, next)
    }

    fun removeOverride(context: Context, from: String) {
        val key = keyOf(tokens(from))
        persist(context, overrides.filter { keyOf(tokens(it.from)) != key })
    }

    private fun persist(context: Context, list: List<Override>) {
        try {
            context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit().putString(KEY, gson.toJson(list)).apply()
        } catch (_: Exception) {
        }
        applyOverrides(list)
    }

    private fun applyOverrides(list: List<Override>) {
        val map = HashMap<String, String>()
        for (o in list) {
            val k = keyOf(tokens(o.from))
            if (k.isNotEmpty()) map[k] = o.to
            // a beírt név szótár szerinti alakja is átíródjon (pl. az eredeti API-s írásmód)
            val shown = dict[k]
            if (shown != null) map[keyOf(tokens(shown))] = o.to
        }
        overrides = list
        overrideMap = map
        overrideRegex = if (list.isEmpty()) null else {
            val forms = list.flatMap { o ->
                val k = keyOf(tokens(o.from))
                listOfNotNull(o.from, dict[k])
            }.filter { it.length >= 3 }.distinct().sortedByDescending { it.length }
            if (forms.isEmpty()) null
            else Regex("(?<![\\p{L}\\d])(" + forms.joinToString("|") { Regex.escape(it) } + ")(?![\\p{L}\\d])", RegexOption.IGNORE_CASE)
        }
        displayMemo.clear()
        fixMemo.clear()
        revision++
    }

    /** A névből kihagyott klubrövidítések a kulcs képzésekor (pl. „Debreceni VSC” = „Debreceni”). */
    private val STOP = setOf(
        "fc", "sc", "se", "te", "vsc", "fk", "sk", "afc", "cf", "ac", "nk", "kf", "ud", "cd", "sd", "tsv", "sv",
        "fsv", "vfb", "vfl", "ssc", "if", "bk", "il", "kv", "rsc", "kaa", "mfk", "hnk"
    )

    /** A név végén álló, megőrzött jelölések (tartalék / utánpótlás / női csapat). */
    private val TAIL = setOf(
        "ii", "iii", "b", "u17", "u18", "u19", "u20", "u21", "u23", "w", "women", "reserves", "res", "youth", "jr", "juniors"
    )

    /** Megjelenítendő név → az API-ban előforduló alakok (ékezet és nagybetű nélkül). */
    private val ENTRIES: List<Pair<String, List<String>>> = listOf(
        // ---- Magyar bajnokságok ----
        "Ferencváros" to listOf("ferencvaros", "ferencvarosi tc", "ferencvarosi", "ferencvaros budapest"),
        "Újpest" to listOf("ujpest", "ujpest fc", "ujpesti te", "ujpesti"),
        "Debrecen" to listOf("debrecen", "debreceni vsc", "debreceni", "debreceni vsc"),
        "Paks" to listOf("paks", "paksi fc", "paksi se", "paksi"),
        "Győr" to listOf("gyor", "gyori eto", "eto fc gyor", "eto gyor", "gyori", "gyori eto fc"),
        "Zalaegerszeg" to listOf("zalaegerszeg", "zalaegerszegi te", "zalaegerszegi", "zalaegerszegi te fc"),
        "Kisvárda" to listOf("kisvarda", "kisvarda fc", "kisvardai", "kisvarda master good"),
        "Nyíregyháza" to listOf("nyiregyhaza", "nyiregyhaza spartacus", "nyiregyhazi", "nyiregyhazi spartacus"),
        "Diósgyőr" to listOf("diosgyor", "diosgyori vtk", "diosgyori", "diosgyor vtk"),
        "Puskás Akadémia" to listOf("puskas akademia", "puskas akademia fc", "puskas akademia felcsut", "felcsut"),
        "Kazincbarcika" to listOf("kazincbarcika", "kazincbarcikai sc", "kazincbarcikai"),
        "MTK Budapest" to listOf("mtk", "mtk budapest", "mtk hungaria", "mtk budapest fc"),
        "Vasas" to listOf("vasas", "vasas fc", "vasas budapest"),
        "Szeged" to listOf("szeged", "szeged csanad", "szeged csanad grosics akademia", "szegedi"),
        "Békéscsaba" to listOf("bekescsaba", "bekescsaba 1912 elore", "bekescsabai elore", "bekescsabai"),
        "Soroksár" to listOf("soroksar", "soroksari sc", "soroksari"),
        "Mezőkövesd" to listOf("mezokovesd", "mezokovesd zsory", "mezokovesdi", "mezokovesd zsory se"),
        "Tatabánya" to listOf("tatabanya", "tatabanyai sc", "tatabanyai", "fc tatabanya"),
        "Budafok" to listOf("budafok", "budafoki mte", "budafoki"),
        "Haladás" to listOf("haladas", "szombathelyi haladas", "szombathely", "szombathelyi"),
        "Gyirmót" to listOf("gyirmot", "gyirmot fc gyor", "gyirmoti", "gyirmot gyor"),
        "Kecskemét" to listOf("kecskemet", "kecskemeti te", "kecskemeti", "kecskemeti te fc"),
        "Honvéd" to listOf("honved", "budapest honved", "budapesti honved", "honved budapest"),
        "BVSC" to listOf("bvsc", "bvsc budapest", "bvsc zuglo", "budapesti vasutas sc"),
        "Csákvár" to listOf("csakvar", "aqvital fc csakvar", "aqvital csakvar", "csakvari tk"),
        "Fehérvár" to listOf("fehervar", "videoton", "mol fehervar", "fehervar fc", "videoton fc", "mol fehervar fc"),
        "Pécs" to listOf("pecs", "pecsi mfc", "pmfc", "pecsi"),
        "Kaposvár" to listOf("kaposvar", "kaposvari rakoczi", "kaposvari", "kaposvari rakoczi fc"),
        "Ajka" to listOf("ajka", "ajkai", "ajka fc"),
        "Siófok" to listOf("siofok", "siofoki", "siofoki banyasz"),
        "Szentlőrinc" to listOf("szentlorinc", "szentlorinci sc", "szentlorinci"),
        "Cegléd" to listOf("cegled", "cegledi vse", "cegledi"),
        "Budaörs" to listOf("budaors", "budaorsi", "budaorsi sc"),
        "Mosonmagyaróvár" to listOf("mosonmagyarovar", "mosonmagyarovari te", "mosonmagyarovari"),
        "Balmazújváros" to listOf("balmazujvaros", "balmazujvarosi", "balmazujvarosi fc"),
        "Orosháza" to listOf("oroshaza", "oroshazi", "oroshazi fc"),
        "Gyöngyös" to listOf("gyongyos", "gyongyosi", "gyongyosi kk"),
        "Eger" to listOf("egri fc", "egri", "eger fc"),
        "Szolnok" to listOf("szolnok", "szolnoki mav", "szolnoki"),
        "Rákospalota" to listOf("rakospalota", "rakospalotai eac", "reac"),
        "Dorog" to listOf("dorog", "dorogi fc", "dorogi"),
        "Karcag" to listOf("karcag", "karcagi", "karcagi sc"),
        "Nagykanizsa" to listOf("nagykanizsa", "nagykanizsai", "nagykanizsai fc"),
        "Veszprém" to listOf("veszprem", "veszpremi", "veszpremi lse"),
        "Sopron" to listOf("sopron", "soproni", "soproni vse"),
        "Érd" to listOf("erd", "erdi", "erdi vsk"),
        "Gödöllő" to listOf("godollo", "godolloi", "godolloi sk"),
        // ---- Német nyelvterület ----
        "Bayern München" to listOf("bayern munich", "bayern munchen", "bayern"),
        "Köln" to listOf("koln", "cologne", "fc koln", "1 fc koln", "1 fc cologne"),
        "Mönchengladbach" to listOf("monchengladbach", "borussia monchengladbach", "b monchengladbach", "gladbach"),
        "Fortuna Düsseldorf" to listOf("fortuna dusseldorf", "dusseldorf", "f dusseldorf"),
        "Nürnberg" to listOf("nurnberg", "1 fc nurnberg", "nuremberg"),
        "Greuther Fürth" to listOf("greuther furth", "spvgg greuther furth", "furth"),
        "1860 München" to listOf("1860 munich", "1860 munchen", "tsv 1860 munich"),
        "Rapid Bécs" to listOf("rapid wien", "rapid vienna", "sk rapid wien"),
        "Austria Bécs" to listOf("austria wien", "austria vienna", "fk austria wien"),
        "Salzburg" to listOf("rb salzburg", "red bull salzburg", "fc salzburg", "salzburg"),
        "Zürich" to listOf("zurich", "fc zurich"),
        "Grasshoppers Zürich" to listOf("grasshoppers zurich", "grasshopper zurich", "grasshopper club zurich", "grasshoppers"),
        "Luzern" to listOf("lucerne", "luzern", "fc luzern"),
        "St. Gallen" to listOf("st gallen", "sankt gallen", "fc st gallen", "saint gallen"),
        // ---- Spanyol / portugál ----
        "Atlético Madrid" to listOf("atletico madrid", "atletico de madrid", "atl madrid", "club atletico de madrid"),
        "Málaga" to listOf("malaga", "malaga cf"),
        "Cádiz" to listOf("cadiz", "cadiz cf"),
        "Almería" to listOf("almeria", "ud almeria"),
        "Leganés" to listOf("leganes", "cd leganes"),
        "Alavés" to listOf("alaves", "deportivo alaves"),
        "Sporting Gijón" to listOf("sporting gijon", "real sporting de gijon", "real sporting"),
        "Castellón" to listOf("castellon", "cd castellon"),
        "Córdoba" to listOf("cordoba", "cordoba cf"),
        "Mirandés" to listOf("mirandes", "cd mirandes"),
        "Vitória Guimarães" to listOf("vitoria guimaraes", "vitoria sc", "vitoria de guimaraes"),
        "Famalicão" to listOf("famalicao", "fc famalicao"),
        "Académica" to listOf("academica", "academica de coimbra", "academica coimbra"),
        // ---- Francia / belga ----
        "Saint-Étienne" to listOf("saint etienne", "as saint etienne", "st etienne"),
        "Paris Saint-Germain" to listOf("paris saint germain", "paris sg", "psg", "paris saint-germain"),
        "Standard Liège" to listOf("standard liege", "standard de liege"),
        // ---- Török ----
        "Beşiktaş" to listOf("besiktas", "besiktas jk"),
        "Fenerbahçe" to listOf("fenerbahce", "fenerbahce sk"),
        "Başakşehir" to listOf("basaksehir", "istanbul basaksehir", "istanbul basaksehir fk"),
        "Göztepe" to listOf("goztepe", "goztepe sk"),
        "Kasımpaşa" to listOf("kasimpasa", "kasimpasa sk"),
        "Eyüpspor" to listOf("eyupspor"),
        "Fatih Karagümrük" to listOf("fatih karagumruk", "karagumruk"),
        "Gençlerbirliği" to listOf("genclerbirligi", "genclerbirligi sk"),
        "Çaykur Rizespor" to listOf("caykur rizespor", "rizespor"),
        "Şanlıurfaspor" to listOf("sanliurfaspor"),
        // ---- Skandináv ----
        "Malmö FF" to listOf("malmo ff", "malmo", "malmo fc"),
        "IFK Göteborg" to listOf("ifk goteborg", "goteborg"),
        "Örebro" to listOf("orebro", "orebro sk"),
        "Djurgården" to listOf("djurgarden", "djurgardens if", "djurgarden if"),
        "Häcken" to listOf("hacken", "bk hacken"),
        "Brøndby" to listOf("brondby", "brondby if"),
        "København" to listOf("kobenhavn", "fc kobenhavn", "copenhagen", "fc copenhagen"),
        "Bodø/Glimt" to listOf("bodo glimt", "fk bodo glimt", "bodo/glimt"),
        "Tromsø" to listOf("tromso", "tromso il"),
        "Vålerenga" to listOf("valerenga", "valerenga if"),
        "Lillestrøm" to listOf("lillestrom", "lillestrom sk"),
        "Strømsgodset" to listOf("stromsgodset", "stromsgodset if"),
        // ---- Közép-Kelet-Európa (magyarosított városnevekkel) ----
        "Sparta Prága" to listOf("sparta prague", "sparta praha", "ac sparta prague", "ac sparta praha"),
        "Slavia Prága" to listOf("slavia prague", "slavia praha", "sk slavia prague", "sk slavia praha"),
        "Viktoria Plzeň" to listOf("viktoria plzen", "fc viktoria plzen"),
        "Baník Ostrava" to listOf("banik ostrava", "fc banik ostrava"),
        "Mladá Boleslav" to listOf("mlada boleslav", "fk mlada boleslav"),
        "Slovan Pozsony" to listOf("slovan bratislava", "sk slovan bratislava", "slovan bratislava fc"),
        "DAC Dunaszerdahely" to listOf("dac dunajska streda", "dac 1904", "dac 1904 dunajska streda", "dunajska streda"),
        "Spartak Nagyszombat" to listOf("spartak trnava", "fc spartak trnava"),
        "Dinamo Zágráb" to listOf("dinamo zagreb", "gnk dinamo zagreb", "dinamo zagreb gnk"),
        "Partizan Belgrád" to listOf("partizan belgrade", "partizan beograd", "fk partizan"),
        "CFR Kolozsvár" to listOf("cfr cluj", "cfr 1907 cluj", "cfr cluj napoca"),
        "Dinamo Bukarest" to listOf("dinamo bucuresti", "fc dinamo bucuresti", "dinamo bucharest"),
        "Rapid Bukarest" to listOf("rapid bucuresti", "fc rapid bucuresti", "rapid bucharest"),
        "Csíkszereda" to listOf("csikszereda", "fk csikszereda", "fk csikszereda miercurea ciuc", "csikszereda miercurea ciuc"),
        "Legia Varsó" to listOf("legia warszawa", "legia warsaw"),
        "Lech Poznań" to listOf("lech poznan"),
        "Wisła Krakkó" to listOf("wisla krakow", "wisla cracow"),
        "Śląsk Wrocław" to listOf("slask wroclaw", "wks slask wroclaw"),
        "Raków Częstochowa" to listOf("rakow czestochowa"),
        "Górnik Zabrze" to listOf("gornik zabrze"),
        "Dinamo Kijev" to listOf("dynamo kyiv", "dynamo kiev", "dinamo kiev", "dinamo kyiv"),
        "Sahtar Doneck" to listOf("shakhtar donetsk", "shakhtar", "shakhtar donetsk fc"),
        "AEK Athén" to listOf("aek athens", "aek athens fc", "aek athen"),
        "Olimpija Ljubljana" to listOf("olimpija ljubljana", "nk olimpija ljubljana")
    )

    private fun strip(s: String): String =
        Normalizer.normalize(s, Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "").lowercase()

    private fun tokens(s: String): List<String> =
        strip(s).split(Regex("[^a-z0-9]+")).filter { it.isNotEmpty() }

    private fun keyOf(tokens: List<String>): String = tokens.filter { it !in STOP }.joinToString(" ")

    private val dict: Map<String, String> by lazy {
        val m = HashMap<String, String>()
        for ((display, aliases) in ENTRIES) {
            for (a in aliases) {
                val k = keyOf(tokens(a))
                if (k.isNotEmpty()) m[k] = display
            }
        }
        m
    }

    /** Szövegben kereshető alakok (legalább 5 karakter, hogy rövid szavakat ne cseréljünk), a leghosszabbal kezdve. */
    private val aliasRegex: Regex by lazy {
        // Kihagyjuk azt az alakot, amely a saját megjelenített nevének része (pl. „bayern” → „Bayern München”),
        // különben az már javított szövegben kétszer cserélne.
        val aliases = ENTRIES.flatMap { (display, list) -> list.map { it to strip(display) } }
            .filter { (a, shown) -> a.length >= 5 && (shown == a || !shown.contains(a)) }
            .map { it.first }
            .distinct()
            .sortedByDescending { it.length }
        val body = aliases.joinToString("|") { a ->
            a.split(" ").joinToString("[\\s.\\-]+") { Regex.escape(it) }
        }
        Regex("(?<![\\p{L}\\d])($body)(?![\\p{L}\\d])", RegexOption.IGNORE_CASE)
    }

    private val displayMemo = ConcurrentHashMap<String, String>()
    private val fixMemo = ConcurrentHashMap<String, String>()

    private fun compute(raw: String): String {
        val words = raw.trim().split(Regex("\\s+")).toMutableList()
        val tail = ArrayList<String>()
        while (words.size > 1 && strip(words.last()).trim('.') in TAIL) {
            tail.add(0, words.removeAt(words.size - 1))
        }
        val key = keyOf(tokens(words.joinToString(" ")))
        val user = overrideMap[key]
        val hit = user ?: dict[key]?.let { overrideMap[keyOf(tokens(it))] ?: it } ?: return raw
        return if (tail.isEmpty()) hit else hit + " " + tail.joinToString(" ")
    }

    /** Egy csapatnév magyaros megjelenítése; ismeretlen nevet változatlanul ad vissza. */
    fun display(raw: String): String {
        if (raw.isBlank()) return raw
        revision // olvasás: átíráskor a megjelenítő Compose-részek újrarajzolódnak
        if (displayMemo.size > 5000) displayMemo.clear()
        return displayMemo.getOrPut(raw) { try { compute(raw) } catch (_: Exception) { raw } }
    }

    /** Egy szövegben (címke, értesítés) előforduló ismert csapatnevek cseréje. */
    fun fix(text: String): String {
        if (text.length < 5) return text
        if (fixMemo.size > 3000) fixMemo.clear()
        revision
        return fixMemo.getOrPut(text) {
            try {
                val base = aliasRegex.replace(text) { m -> dict[keyOf(tokens(m.value))] ?: m.value }
                val re = overrideRegex
                if (re == null) base
                else re.replace(base) { m ->
                    val k = keyOf(tokens(m.value))
                    overrideMap[k] ?: m.value
                }
            } catch (_: Exception) {
                text
            }
        }
    }
}
