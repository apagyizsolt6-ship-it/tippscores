package com.example.tippscores.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** A TippmixPro labdarúgás-kínálatának piacnevei és kimenetelei, ahogy az oldalon állnak. */
class MarketTextTest {
    private val home = "Arsenal"
    private val away = "Manchester Utd."

    private fun read(market: String, outcome: String) = SlipReader.tips(market, outcome, home, away).joinToString(" + ") { it.part ?: "?" }

    private fun all(vararg rows: Pair<Pair<String, String>, String>) =
        assertEquals(rows.joinToString("\n") { "${it.first}: ${it.second}" }, rows.joinToString("\n") { "${it.first}: ${read(it.first.first, it.first.second)}" })

    @Test fun eredmeny() = all(
        ("1X2 - Szuper odds - Rendes játékidő" to "Arsenal") to "Hazai",
        ("1X2 - Rendes játékidő Korai kifizetés" to "Manchester Utd.") to "Vendég",
        ("1X2 - 2. félidő" to "Döntetlen") to "2. félidő: Döntetlen",
        ("Kétesély - Rendes játékidő" to "Manchester Utd. vagy Döntetlen") to "Vendég vagy döntetlen",
        ("Kétesély - 1. félidő" to "Arsenal vagy Manchester Utd.") to "1. félidő: Hazai vagy vendég",
        ("Döntetlennél a tét visszajár - Rendes játékidő" to "Arsenal") to "Hazai 0",
        ("Döntetlennél a tét visszajár - 1. félidő" to "Manchester Utd.") to "1. félidő: Vendég 0",
        ("Félidő/végeredmény - Rendes játékidő" to "Döntetlen / Arsenal") to "Félidő/végeredmény: Döntetlen/Hazai",
        ("Félidő/végeredmény - Rendes játékidő 0:0-s döntetlennél a tét visszajár" to "Manchester Utd. / Döntetlen") to "Félidő/végeredmény: Vendég/Döntetlen",
        ("Félidő eredménye vagy végeredmény - Rendes játékidő" to "Manchester Utd.") to "Egyik: 1. félidő: Vendég / Vendég",
        ("Pontos eredmény - 1. félidő" to "2:1") to "1. félidő: Pontos eredmény: 2:1",
        ("Az eredmény a felsoroltak között található - Rendes játékidő" to "Manchester Utd. 1-0, 2-0, 3-0") to "Egyik: Pontos eredmény: 0:1 / Pontos eredmény: 0:2 / Pontos eredmény: 0:3",
        ("Nyertes különbség - Rendes játékidő" to "Döntetlen, kivéve 0:0") to "Döntetlen + Több mint 0,5"
    )

    @Test fun hendikep() = all(
        ("Hendikep - Rendes játékidő" to "Arsenal (-1)") to "Európai hendikep -1: Hazai",
        ("Hendikep - Rendes játékidő" to "Döntetlen - (Arsenal -1)") to "Európai hendikep -1: Döntetlen",
        ("Hendikep - Rendes játékidő" to "Manchester Utd. (+1)") to "Európai hendikep -1: Vendég",
        ("Hendikep - 1. félidő" to "Manchester Utd. (-1)") to "1. félidő: Európai hendikep +1: Vendég",
        ("Ázsiai hendikep - Rendes játékidő" to "Arsenal (-1,25)") to "Hazai -1,25",
        ("Ázsiai hendikep - 2. félidő" to "Manchester Utd. (+0,5)") to "2. félidő: Vendég +0,5",
        ("Szöglet hendikep - Rendes játékidő" to "Arsenal (-3)") to "Szöglet hendikep -3: Hazai",
        ("Szögletszám - Ázsiai hendikep - Rendes játékidő" to "Manchester Utd. (+4,5)") to "Szöglet hendikep: Vendég +4,5"
    )

    @Test fun golok() = all(
        ("Gólszám 2,5 - Rendes játékidő" to "Több, mint 2,5") to "Több mint 2,5",
        ("Gólszám - Rendes játékidő" to "Kevesebb, mint 2,25") to "Kevesebb mint 2,25",
        ("Gólszám - 1. félidő" to "Több, mint 1") to "1. félidő: Több mint 1",
        ("Gólszám - 2. félidő" to "Több, mint 1,5") to "2. félidő: Több mint 1,5",
        ("Gólszám - Rendes játékidő" to "Páratlan") to "Páratlan gólszám",
        ("Gólszám - 1. félidő" to "Páros") to "1. félidő: Páros gólszám",
        ("Gólszám - Rendes játékidő" to "2-4") to "Gólszám: 2-4 gól",
        ("Gólszám - Rendes játékidő" to "3") to "Pontos gólszám: 3",
        ("Gólszám - Rendes játékidő" to "5") to "Több mint 4,5 + Kevesebb mint 5,5",
        ("Gólszám - Rendes játékidő" to "7+") to "Több mint 6,5",
        ("Arsenal gólszám - Rendes játékidő" to "Arsenal: Több, mint 1,5") to "Hazai gól: Több mint 1,5",
        ("Manchester Utd. gólszám - 1. félidő" to "Kevesebb, mint 0,5") to "1. félidő: Vendég gól: Kevesebb mint 0,5",
        ("Arsenal gólszám - Rendes játékidő" to "2") to "Hazai gólszám: 2",
        ("Arsenal gólszám - Rendes játékidő" to "1-2") to "Hazai gól: Több mint 0,5 + Hazai gól: Kevesebb mint 2,5",
        ("Melyik félidőben lesz több gól? - Rendes játékidő" to "2. félidő") to "Több gól: 2. félidő",
        ("Arsenal melyik félidőben szerez több gólt? - Rendes játékidő" to "Döntetlen") to "Több hazai gól: egyenlő",
        ("Mindkét félidőben lesz gól - Rendes játékidő" to "Igen") to "1. félidő: Több mint 0,5 + 2. félidő: Több mint 0,5",
        ("Mindkét félidőben szerez gólt - Rendes játékidő" to "Arsenal") to "1. félidő: Hazai szerez gólt + 2. félidő: Hazai szerez gólt",
        ("Hány csapat szerez gólt? - Rendes játékidő" to "1") to "Nem + Több mint 0,5",
        ("Nem kap gólt - Rendes játékidő" to "Arsenal") to "Vendég nem szerez gólt",
        ("0-ra nyeri - 2. félidő" to "Manchester Utd.") to "2. félidő: Vendég nyer kapott gól nélkül",
        ("Arsenal 0-ra nyeri - Rendes játékidő" to "Nem") to "Hazai nem nyer kapott gól nélkül",
        ("Megnyeri mindkét félidőt? - Rendes játékidő" to "Arsenal") to "1. félidő: Hazai + 2. félidő: Hazai",
        ("Megnyeri mindkét félidőt és 0-ra nyer - Rendes játékidő" to "Arsenal") to "1. félidő: Hazai + 2. félidő: Hazai + Hazai nyer kapott gól nélkül",
        ("Megnyeri mindkét félidőt + Gólszám - Rendes játékidő" to "Arsenal és Több, mint 3,5") to "1. félidő: Hazai + 2. félidő: Hazai + Több mint 3,5",
        ("Nyer legalább egy félidőt? - Rendes játékidő" to "Manchester Utd.") to "Egyik: 1. félidő: Vendég / 2. félidő: Vendég",
        ("Hátrányból nyer - Rendes játékidő" to "Arsenal") to "Fordít: Hazai"
    )

    @Test fun osszevont() = all(
        ("1X2 + Gólszám 1,5 - Rendes játékidő" to "Hazai és Több, mint 1,5") to "Hazai + Több mint 1,5",
        ("1X2 + Gólszám 2,5 - 1. félidő" to "Vendég és Kevesebb, mint 2,5") to "1. félidő: Vendég + 1. félidő: Kevesebb mint 2,5",
        ("1X2 + Mindkét csapat szerez gólt - 2. félidő" to "Döntetlen és Igen") to "2. félidő: Döntetlen + 2. félidő: Igen",
        ("Kétesély + Gólszám 3,5 - Rendes játékidő" to "Arsenal vagy Döntetlen és Kevesebb, mint 3,5") to "Hazai vagy döntetlen + Kevesebb mint 3,5",
        ("Mindkét csapat szerez gólt + Gólszám - Rendes játékidő" to "Igen és Több, mint 3,5") to "Igen + Több mint 3,5",
        ("Mindkét csapat szerez gólt vagy több, mint 2,5 gól lesz - Rendes játékidő" to "Igen") to "Egyik: Igen / Több mint 2,5",
        ("Mindkét csapat szerez gólt vagy több, mint 2,5 gól lesz - Rendes játékidő" to "Nem") to "Nem + Kevesebb mint 2,5",
        ("1.félidő/2.félidő - Mindkét csapat szerez gólt - Rendes játékidő" to "Igen") to "1. félidő: Igen + 2. félidő: Igen",
        ("Mindkét csapat szerez gólt + Melyik félidőben lesz több gól? - Rendes játékidő" to "Nem és 1. félidő") to "Nem + Több gól: 1. félidő",
        ("Mindkét csapat szerez legalább 2 gólt? - Rendes játékidő" to "Igen") to "Hazai gól: Több mint 1,5 + Vendég gól: Több mint 1,5",
        ("Játékrész eredménye vagy mindkét csapat szerez gólt - Rendes játékidő" to "Hazai vagy Igen") to "Egyik: Hazai / Igen",
        ("Játékrész eredménye vagy Gólszám - Rendes játékidő" to "Döntetlen vagy Több, mint 2,5") to "Egyik: Döntetlen / Több mint 2,5",
        ("1X2 + Melyik csapat szerzi a(z) 1. gólt - Rendes játékidő" to "Döntetlen és Gól 1: Manchester Utd.") to "Döntetlen + 1. gól: Vendég"
    )

    @Test fun szamok() = all(
        ("Szögletszám - Rendes játékidő" to "Több, mint 10,5") to "Szöglet: Több mint 10,5",
        ("Szögletszám - 1. félidő" to "Kevesebb, mint 4,5") to "1. félidő: Szöglet: Kevesebb mint 4,5",
        ("Arsenal szögletszám - Rendes játékidő" to "Arsenal: Kevesebb, mint 6,5") to "Hazai szöglet: Kevesebb mint 6,5",
        ("Manchester Utd. szögletek száma - Rendes játékidő" to "3-5") to "Vendég szöglet száma: 3-5",
        ("Szögletszám - Rendes játékidő" to "Páros") to "Szöglet: páros",
        ("Melyik félidőben lesz több szöglet? - Rendes játékidő" to "2. félidő") to "Több szöglet: 2. félidő",
        ("Melyik csapat végez el több szögletet? - 1. félidő" to "Arsenal") to "1. félidő: Több szöglet: Hazai",
        ("Büntetőlap-szám - Rendes játékidő" to "Kevesebb, mint 5,5") to "Lap: Kevesebb mint 5,5",
        ("Büntetőlapok száma - Rendes játékidő" to "0-3") to "Lap száma: 0-3",
        ("Arsenal büntetőlap-szám - 1. félidő" to "Több, mint 0,5") to "1. félidő: Hazai büntetőlap: Több mint 0,5",
        ("Melyik csapat játékosa kapja az első büntetőlapot? - Rendes játékidő" to "Arsenal") to "Első lap: Hazai",
        ("Mindkét csapat kap büntetőlapot - Rendes játékidő" to "Igen") to "Hazai büntetőlap: Több mint 0,5 + Vendég büntetőlap: Több mint 0,5",
        ("Szabálytalanságok száma 22,5 - Rendes játékidő" to "Több, mint 22,5") to "Szabálytalanság: Több mint 22,5",
        ("Lesszám 2,5 - Rendes játékidő" to "Több, mint 2,5") to "Les: Több mint 2,5",
        ("Bedobások száma - Rendes játékidő" to "Több, mint 40,5") to "Bedobás: Több mint 40,5",
        ("Manchester Utd. kirúgások száma - Rendes játékidő" to "Több, mint 7,5") to "Vendég kirúgás: Több mint 7,5",
        ("Melyik csapatnak lesz több kaput eltaláló gólszerzési kísérlete? - Rendes játékidő" to "Arsenal") to "Több kaput eltaláló lövés: Hazai",
        ("Lesz 11-es? - Rendes játékidő" to "Igen") to "Tizenegyes: lesz",
        ("Lesz öngól? - Rendes játékidő" to "Nem") to "Öngól: nem lesz",
        ("Lesz kiállítás + Lesz 11-es - Rendes játékidő" to "Nem") to "Egyik: Kiállítás: nem lesz / Tizenegyes: nem lesz"
    )

    @Test fun sorrendEsPercek() = all(
        ("Melyik csapat szerzi a(z) 2. gólt? - Rendes játékidő" to "Nincs") to "2. gól: nincs",
        ("Melyik csapat szerzi a(z) 1. gólt? - 2. félidő" to "Arsenal") to "2. félidő: 1. gól: Hazai",
        ("Melyik csapat szerzi az utolsó gólt? - Rendes játékidő" to "Manchester Utd.") to "Utolsó gól: Vendég",
        ("Ki ér el először 2 gólt? - Rendes játékidő" to "Egyik sem") to "Elsőként 2 gól: egyik sem",
        ("Arsenal szerez 2 egymást követő gólt - Rendes játékidő" to "Igen") to "Két gól zsinórban: Hazai",
        ("1. gól megszerzésének módja - Rendes játékidő" to "Büntető") to "1. gól módja: Büntető",
        ("Az adott időszakasz eredménye (perc): 0:00-79:59 - Rendes játékidő" to "Arsenal") to "1-80. perc: Hazai",
        ("Lesz gól az adott időpont előtt (perc): 28:00? - Rendes játékidő" to "Igen") to "1-28. perc: Több mint 0,5",
        ("Lesz gól az adott időpont után (perc): 80:00? - Rendes játékidő" to "Nem") to "81-90. perc: Kevesebb mint 0,5",
        ("Manchester Utd. szerez gólt az adott időszakaszban (perc): 0:00-14:59? - Rendes játékidő" to "Igen") to "1-15. perc: Vendég szerez gólt",
        ("Kétesély az adott időszakaszban: 0:00-14:59 - Rendes játékidő" to "Arsenal vagy Döntetlen") to "1-15. perc: Hazai vagy döntetlen",
        ("Mindkét csapat szerez gólt az adott időszakaszban: 0:00-14:59 - Rendes játékidő" to "Nem") to "1-15. perc: Nem"
    )

    @Test fun jatekosok() = all(
        ("Szerez gólt? - Rendes játékidő" to "Kai Havertz") to "Gólszerző: Kai Havertz",
        ("Szerez gólt? (Csodacserével) - Rendes játékidő" to "Kai Havertz") to "Gólszerző: Kai Havertz",
        ("Szerez gólt? - 1. félidő" to "Viktor Gyökeres") to "1. félidő: Gólszerző: Viktor Gyökeres",
        ("2 vagy több gólt szerez - Rendes játékidő" to "Bruno Fernandes") to "Gólszerző (2+): Bruno Fernandes",
        ("Ki szerzi a(z) 1. gólt? - Rendes játékidő" to "Declan Rice") to "Első gólszerző: Declan Rice",
        ("Arsenal Ki szerzi az első gólt? - Rendes játékidő" to "Declan Rice") to "Hazai első gólszerző: Declan Rice",
        ("Ki szerzi az utolsó gólt? - Rendes játékidő" to "Amad Diallo") to "Utolsó gólszerző: Amad Diallo",
        ("Gólpasszt ad - Rendes játékidő" to "Martin Ödegaard") to "Gólpassz: Martin Ödegaard",
        ("Szerez gólt vagy gólpasszt ad - Rendes játékidő" to "Martin Ödegaard") to "Gól vagy gólpassz: Martin Ödegaard",
        ("Büntetőlapot kap? - Rendes játékidő" to "Declan Rice") to "Lapot kap: Declan Rice"
    )

    @Test fun kezzelZarhato() {
        listOf(
            "Amad Diallo elkövetett szabálytalanságok száma - Rendes játékidő" to "Amad Diallo: Több, mint 0,5", "Kai Havertz lesek száma - Rendes játékidő" to "Kai Havertz: Több, mint 0,5",
            "Kai Havertz kapura tartó gólszerzési kísérletek száma - Rendes játékidő" to "Kai Havertz: Több, mint 1,5", "Fejes gólt szerez - Rendes játékidő" to "Kai Havertz",
            "Lesz fejes gól? - Rendes játékidő" to "Igen", "Melyik csapat végez el előbb 5 szögletet? - Rendes játékidő" to "Arsenal", "Melyik csapat végzi el az „X”. szögletet? - Rendes játékidő" to "Szöglet 1: Arsenal",
            "Szögletszám 1,5 az adott időszakaszban: 0:00-14:59 - Rendes játékidő" to "Több, mint 1,5", "Mindkét csapat legalább 2 büntetőlapot kap? - Rendes játékidő" to "Igen",
            "Arsenal mikor szerzi a(z) 1. gólját? - Rendes játékidő" to "1-10. perc"
        ).forEach { (m, o) ->
            val p = SlipReader.tips(m, o, home, away).single().part
            assertTrue("$m: $p", p != null && MoreMarkets.byHand(p) && !p.contains(" + "))
            assertNull(BetMarkets.partWins(p!!, 1, 0, rec))
        }
    }

    /** Amit nem lehet biztosan érteni, abból kérdés lesz, nem tipp. */
    @Test fun bizonytalan() = all(
        ("Szabálytalanságok száma 22,5 - Rendes játékidő" to "Több, mint 27,5") to "?",
        ("Chelsea gólszám - Rendes játékidő" to "Több, mint 1,5") to "?",
        ("Ázsiai hendikep - Rendes játékidő" to "-1,5") to "?",
        ("Szerez gólt? - Rendes játékidő" to "") to "?"
    )

    // ================================================================ kiértékelés

    /** 2:3: hazai 10., vendég 14. (büntető), hazai 45+2. (öngól), vendég 60., 88. */
    private val rec = MatchStatRecord(
        matchId = "1", homeId = "", homeName = "", awayId = "", awayName = "", homeCorners = 4, awayCorners = 9, homeYellow = 2, awayYellow = 1, homeRed = 0, awayRed = 1, htHome = 2, htAway = 1,
        facts = MatchFacts(
            goals = listOf(
                GoalFact(true, 10, player = "K. Havertz", assist = "Martin Ödegaard"), GoalFact(false, 14, player = "Bruno Fernandes", penalty = true), GoalFact(true, 45, 2, player = "Harry Maguire", own = true),
                GoalFact(false, 60, player = "Amad Diallo"), GoalFact(false, 88, player = "Bruno Fernandes")
            ),
            cards = listOf(CardFact(true, 30, false, "Declan Rice"), CardFact(true, 70, false, "Ben White"), CardFact(false, 40, false, "Kobbie Mainoo"), CardFact(false, 80, true, "Luke Shaw")),
            counts = mapOf("Szabálytalanság" to "12-17", "Szöglet1" to "3-2"), missedPenalties = 0
        )
    )

    private fun check(expected: Boolean?, vararg parts: String) = parts.forEach { assertEquals(it, expected, BetMarkets.partWins(it, 2, 3, rec)) }

    @Test fun kiertekeles() {
        check(
            true, "Szabálytalanság: Több mint 28,5", "Vendég szabálytalanság: Több mint 16,5", "1. félidő: Szöglet: Több mint 4,5", "2. félidő: Vendég szöglet: Több mint 6,5", "Szöglet száma: 12-14", "Szöglet: páratlan",
            "Több szöglet: 2. félidő", "Több szöglet: Vendég", "1. félidő: Több szöglet: Hazai", "Szöglet hendikep +5: Döntetlen", "Szöglet hendikep: Hazai +5,5", "1. félidő: Lap: Kevesebb mint 2,5", "2. félidő: Lap: Több mint 2,5",
            "Kiállítás: lesz", "Tizenegyes: lesz", "Öngól: lesz", "Első lap: Hazai", "Egyik: Hazai / Igen", "Több gól: 1. félidő", "Több vendég gól: 2. félidő", "1. gól: Hazai", "2. gól: Vendég", "6. gól: nincs",
            "2. félidő: 1. gól: Vendég", "Utolsó gól: Vendég", "Elsőként 2 gól: Hazai", "Elsőként 3 gól: Vendég", "Elsőként 4 gól: egyik sem", "Fordít: Vendég", "Két gól zsinórban: Vendég", "1-80. perc: Döntetlen", "1-15. perc: Igen",
            "81-90. perc: Több mint 0,5", "Gólszerző: Kai Havertz", "Gólszerző (2+): Bruno Fernandes", "Első gólszerző: Kai Havertz", "Utolsó gólszerző: Bruno Fernandes", "Gólpassz: Martin Ödegaard", "Lapot kap: Declan Rice",
            "1. gól módja: Lövés".replace("Lövés", "Büntető").let { "Egyik: $it / Igen" }
        )
        check(false, "Szabálytalanság: Több mint 29,5", "Több szöglet: egyenlő", "Fordít: Hazai", "Két gól zsinórban: Hazai", "Egyik: Hazai / Nem", "1. gól módja: Öngól", "Gólszerző (2+): Amad Diallo", "Első gólszerző: Bruno Fernandes", "1-80. perc: Vendég")
        // Nincs adat, vagy a játékos talán nem is lépett pályára: nyitva marad
        check(null, "Les: Több mint 2,5", "Bedobás: Több mint 40,5", "Gólszerző: Harry Maguire", "Lapot kap: Kai Havertz", "1. gól módja: Fejes", "Kézi tipp: valami")
    }

    @Test fun hianyosAdat() {
        val old = rec.copy(facts = null)
        listOf("1. gól: Hazai", "Fordít: Vendég", "Szabálytalanság: Több mint 1,5", "1-15. perc: Igen", "Elsőként 4 gól: egyik sem").forEach { assertNull(it, BetMarkets.partWins(it, 2, 3, null)) }
        listOf("1. gól: Hazai", "Szabálytalanság: Több mint 1,5", "Első lap: Hazai").forEach { assertNull(it, BetMarkets.partWins(it, 2, 3, old)) }
        // Ha a góllista nem adja ki a végeredményt, nem szabad belőle dönteni
        assertNull(BetMarkets.partWins("1. gól: Hazai", 2, 4, rec))
        // A fogadáskészítő egy biztosan rossz résznél adat nélkül is elveszett
        assertEquals(false, BetMarkets.evaluate(BetMarkets.BUILDER, "Hazai + Les: Több mint 2,5", 2, 3, rec))
        assertNull(BetMarkets.evaluate(BetMarkets.BUILDER, "Vendég + Les: Több mint 2,5", 2, 3, rec))
        assertTrue(BetMarkets.needsRecord(BetMarkets.BUILDER, "Vendég + Les: Több mint 2,5"))
    }

    @Test fun piacba() {
        fun of(m: String, o: String) = SlipReader.marketOf(SlipReader.tips(m, o, home, away).map { it.part!! })
        assertEquals(BetMarkets.ASIAN to "Hazai -1,25", of("Ázsiai hendikep - Rendes játékidő", "Arsenal (-1,25)"))
        assertEquals(BetMarkets.ASIAN to "1. félidő: Több mint 1", of("Gólszám - 1. félidő", "Több, mint 1"))
        assertEquals(BetMarkets.PART_SINGLE to "1. félidő: Több mint 1,5", of("Gólszám - 1. félidő", "Több, mint 1,5"))
        assertEquals(BetMarkets.PART_SINGLE to "Szabálytalanság: Több mint 22,5", of("Szabálytalanságok száma 22,5 - Rendes játékidő", "Több, mint 22,5"))
        assertEquals("Gólszám 3,5" to "Több mint 3,5", of("Gólszám 3,5 - Rendes játékidő", "Több, mint 3,5"))
    }

    @Test fun szoveg() {
        assertEquals("Arsenal szabálytalanság: Több mint 9,5", BetMarkets.describePart("Hazai szabálytalanság: Több mint 9,5", home, away))
        assertEquals("Arsenal nyer vagy Mindkét csapat szerez gólt", BetMarkets.describePart("Egyik: Hazai / Igen", home, away))
        assertEquals("Gólszerző: Kai Havertz", BetMarkets.describePart("Gólszerző: Kai Havertz", home, away))
        assertEquals("1-15. perc: Manchester Utd. szerez gólt", BetMarkets.describePart("1-15. perc: Vendég szerez gólt", home, away))
    }

    /** A StatPal válaszának szerkezete: egyetlen eseménynél objektum, többnél tömb, üresen szöveg. */
    @Test fun adatkinyeres() {
        val json = """{"team_stats":{"home":{"corners":{"total":"4","total_h1":"3","total_h2":"1"},"fouls":{"total":"17"}},"away":{"corners":{"total":"9","total_h1":"6","total_h2":"3"},"fouls":{"total":"12"}}},
            "event_summary":{"home":{"goals":{"event":{"minute":"45","extra_min":"2","player_name":"Bellegarde","assist_player_name":"Wolfe","own_goal":"False","penalty":"False","penalty_missed":"False","var_cancelled":"False"}},
            "yellowcards":{"event":[{"minute":"81","extra_min":"","player_name":"Mosquera"}]},"redcards":"","var":""},
            "away":{"goals":{"event":[{"minute":"82","extra_min":"","player_name":"Bruno Fernandes","own_goal":"False","penalty":"True","penalty_missed":"False","var_cancelled":"False"},
            {"minute":"20","player_name":"Cunha","penalty":"True","penalty_missed":"True"},{"minute":"30","player_name":"Cunha","var_cancelled":"True"}]},"yellowcards":"","redcards":"","var":""}}}"""
        val f = FactsParser.parse(com.google.gson.JsonParser.parseString(json).asJsonObject)!!
        assertEquals(listOf(GoalFact(true, 45, 2, "Bellegarde", "Wolfe"), GoalFact(false, 82, 0, "Bruno Fernandes", null, penalty = true)), f.goals)
        assertEquals(1, f.missedPenalties)
        assertEquals(listOf(CardFact(true, 81, false, "Mosquera")), f.cards)
        assertEquals(mapOf("Szöglet" to "4-9", "Szöglet1" to "3-6", "Szabálytalanság" to "17-12"), f.counts)
        val r = MatchStatRecord(matchId = "1", homeId = "", homeName = "", awayId = "", awayName = "", facts = f)
        assertEquals(true, BetMarkets.partWins("Szabálytalanság: Több mint 28,5", 1, 1, r))
        assertEquals(true, BetMarkets.partWins("1. gól: Hazai", 1, 1, r))
        assertNull(FactsParser.parse(com.google.gson.JsonObject()))
    }
}
