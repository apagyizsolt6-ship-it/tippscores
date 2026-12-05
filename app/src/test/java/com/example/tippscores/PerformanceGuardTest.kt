package com.example.tippscores

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Teljesítmény- és stabilitás-őr: a már megoldott hibákat nem engedi visszahozni.
 * A forrásfájlokat olvassa, ezért gyors és nem kell hozzá eszköz.
 */
class PerformanceGuardTest {

    private fun src(path: String): String? {
        val candidates = listOf(
            File("src/main/java/com/example/tippscores/$path"),
            File("app/src/main/java/com/example/tippscores/$path")
        )
        return candidates.firstOrNull { it.exists() }?.readText()
    }

    private fun check(path: String, banned: List<String>, why: String) {
        val text = src(path) ?: return // más munkakönyvtárból futtatva nincs mit ellenőrizni
        banned.forEach { pattern ->
            assertTrue("$path: tiltott minta \"$pattern\" – $why", !text.contains(pattern))
        }
    }

    @Test
    fun teamBadgeAvoidsSubcomposition() =
        check("ui/components/TeamBadge.kt", listOf("SubcomposeAsyncImage("), "soronként részkompozíciót indít, lassítja a görgetést")

    @Test
    fun matchListRowsHaveNoPerRowAnimatedVisibility() =
        check("ui/screens/MatchListScreen.kt", listOf("AnimatedVisibility("), "soronként átmenetet hoz létre")

    @Test
    fun advisorAvoidsIntrinsicSize() =
        check("ui/components/AdvisorTab.kt", listOf("IntrinsicSize"), "kétszeres mérés, lassú lista")

    @Test
    fun cardsDoNotReturnEarlyFromComposableLambdas() {
        listOf("ui/components/AdvisorReportCard.kt", "ui/components/AdvisorTab.kt", "ui/components/ReportTab.kt")
            .forEach { check(it, listOf("return@Column", "return@Row", "return@Surface"), "korai kilépés a Compose lambdából: SlotTable-összeomlás") }
    }

    @Test
    fun gsonTypeTokensStayUnminified() {
        val gradle = listOf(File("build.gradle.kts"), File("app/build.gradle.kts")).firstOrNull { it.exists() }?.readText() ?: return
        assertTrue(
            "R8 (isMinifyEnabled = true) a Gson TypeToken-eket összetöri: csak a Gson-szabályok bevezetése után kapcsold be",
            !gradle.contains("isMinifyEnabled = true")
        )
    }
}
