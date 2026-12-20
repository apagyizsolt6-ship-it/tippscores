package com.example.tippscores.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Négy meccses TippmixPro szelvény, ahol az utolsó meccs egyik sorát a szövegfelismerő elrontotta. */
class LostLegTest {
    private fun l(t: String, a: Int, b: Int, c: Int, d: Int) = OcrLine(t, a, b, c, d)

    private fun slip(odd: String? = "1,50", name: String? = "Riviera FC - Monaco", total: String? = "6,25", badge: String? = "4", first: String? = "1,65"): ReadSlip = SlipReader.read(
        listOfNotNull(
            l("SZELVÉNY", 52, 600, 168, 625), badge?.let { l(it, 205, 600, 222, 625) }, l("NAPLÓ", 302, 600, 378, 625), l("FOGADÁS", 275, 700, 362, 718), l("SZIMULÁCIÓ", 664, 700, 780, 718),
            l("Egyes", 167, 798, 228, 820), l("Kötés", 510, 798, 570, 820), l("Kombináció", 822, 798, 944, 820),
            l("Több, mint 3,5", 127, 882, 288, 906), first?.let { l(it, 944, 887, 991, 911) }, l("Lesszám 3,5 - Rendes játékidő", 127, 916, 406, 938), l("Arsenal - Manchester Utd.", 127, 944, 368, 966),
            l("Több, mint 8,5", 127, 1020, 288, 1044), l("1,55", 944, 1025, 991, 1049), l("Szögletszám 8,5 - Rendes játékidő", 127, 1054, 444, 1076), l("Puskás Akadémia - ZTE", 127, 1082, 340, 1104),
            l("Több, mint 21,5", 127, 1158, 301, 1182), l("1,63", 944, 1163, 991, 1187), l("Szabálytalanságok száma 21,5 - Rendes játékidő", 127, 1192, 574, 1214), l("Union Berlin - Hoffenheim", 127, 1220, 371, 1242),
            l("Több, mint 4,5", 127, 1296, 288, 1320), odd?.let { l(it, 944, 1301, 1032, 1325) }, l("Gólszám 4,5 - Rendes játékidő", 127, 1330, 406, 1352), name?.let { l(it, 127, 1358, 310, 1380) },
            total?.let { l("Odds összesen", 127, 1500, 280, 1524) }, total?.let { l(it, 944, 1500, 991, 1524) }
        )
    )

    private fun good(s: ReadSlip, why: String) {
        assertEquals(why, listOf("Arsenal", "Puskás Akadémia", "Union Berlin", "Riviera FC"), s.legs.map { it.home })
        assertEquals(why, listOf("Les: Több mint 3,5", "Szögletszám: Több mint 8,5", "Szabálytalanság: Több mint 21,5", "Több mint 4,5").size, s.legs.sumOf { it.tips.size })
        assertTrue(why, s.legs.all { x -> x.tips.all { it.part != null } })
        assertEquals(why, "Monaco", s.legs[3].away)
        assertEquals(why, 1.5, s.legs[3].odd!!, 0.001)
        assertEquals(why, 0, s.missing)
    }

    @Test fun csapatnev() = listOf("Riviera FC - Monaco", "Riviera FC- Monaco", "Riviera FC -Monaco", "Riviera FC-Monaco", "Riviera FC • Monaco", "Riviera FC ~ Monaco").forEach { good(slip(name = it), it) }

    @Test fun elveszettKotojel() {
        val s = slip(name = "Riviera FC Monaco")
        assertTrue((listOf(s.legs[3].home to s.legs[3].away) + s.legs[3].splits).contains("Riviera FC" to "Monaco"))
        val c = SlipReader.Candidate("jo", listOf("Riviera FC"), listOf("Monaco"), null)
        assertEquals("jo", SlipReader.find(s.legs[3], listOf(c)).item)
    }

    @Test fun szorzo() {
        listOf("1,50V", "1,5O", "150", "1.50", "1,50 ✓", null).forEach { good(slip(odd = it), "szorzó: $it") }
        // Eredő szorzó nélkül a hiányzót nem találja ki, hanem megkérdezi
        assertEquals(null, slip(odd = null, total = null).legs[3].odd)
        assertEquals(listOf("Arsenal", "Puskás Akadémia", "Union Berlin", "Riviera FC"), slip(first = null).legs.map { it.home })
    }

    @Test fun olvashatatlanNev() {
        val s = slip(name = null)
        assertEquals(4, s.legs.size)
        assertEquals("", s.legs[3].home)
        assertEquals("Több mint 4,5", s.legs[3].tips.single().part)
        assertFalse(SlipRepair.perfect(s.copy(stake = 1000)))
    }

    @Test fun kimaradtMeccs() {
        val s = slip()
        assertEquals(4, s.count)
        val cut = s.copy(legs = s.legs.take(3), stake = 1000, odd = null)
        assertEquals(1, cut.missing)
        assertFalse(SlipRepair.perfect(cut))
        assertEquals(4, SlipRepair.better(cut, s.copy(stake = 1000, odd = null)).legs.size)
        assertEquals(0, slip(badge = null).missing)
        // A fejléc más számát nem olvassa darabszámnak
        assertEquals(null, slip(badge = null).count)
    }
}
