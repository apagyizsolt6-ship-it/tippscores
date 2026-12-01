package com.example.tippscores.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.tippscores.data.local.SlipLeg
import com.example.tippscores.data.local.SlipStore
import com.example.tippscores.data.model.Match
import com.example.tippscores.data.repository.PreviewRepository
import com.example.tippscores.data.repository.StandingsRepository
import com.example.tippscores.domain.ValueScan
import com.example.tippscores.domain.ValueTip
import com.example.tippscores.domain.ValueTipFinder
import com.example.tippscores.ui.theme.LocalAppColors
import java.util.Locale
import kotlin.math.roundToInt

private val Accent = Color(0xFF2563EB)
private val Good = Color(0xFF16A34A)

/** Az utolsó keresés eredménye: így a fülök közti váltás nem indít új lekérdezést. */
private object ValueScanCache {
    var key: String = ""
    var at: Long = 0L
    var scan: ValueScan? = null
}

private const val CACHE_MS = 10 * 60 * 1000L

/**
 * Értékes tippek: a mai meccsek közül azok, ahol a modell szerinti esély
 * jóval nagyobb, mint amit a szorzó sugall.
 */
@Composable
fun ValueTipsTab(
    matches: List<Match>,
    standingsRepository: StandingsRepository?,
    previewRepository: PreviewRepository?,
    slipVersion: Int,
    onSlipChanged: () -> Unit
) {
    val colors = LocalAppColors.current
    val context = LocalContext.current
    val slipStore = remember { SlipStore(context) }

    val cacheKey = remember(matches) { matches.map { it.id }.sorted().joinToString(",") }

    var scan by remember(cacheKey) {
        mutableStateOf(
            if (ValueScanCache.key == cacheKey &&
                System.currentTimeMillis() - ValueScanCache.at < CACHE_MS
            ) ValueScanCache.scan else null
        )
    }
    var loading by remember(cacheKey) { mutableStateOf(false) }
    var reload by remember(cacheKey) { mutableIntStateOf(0) }

    LaunchedEffect(cacheKey, reload) {
        val canRun = standingsRepository != null && previewRepository != null && matches.isNotEmpty()
        if (canRun && (scan == null || reload > 0)) {
            loading = true
            val result = ValueTipFinder.find(
                matches = matches,
                standingsRepository = standingsRepository!!,
                previewRepository = previewRepository!!
            )
            scan = result
            ValueScanCache.key = cacheKey
            ValueScanCache.at = System.currentTimeMillis()
            ValueScanCache.scan = result
            loading = false
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                color = colors.cardBackground
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Text(
                        "💎 Értékes tippek",
                        color = colors.primaryText,
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp
                    )
                    Text(
                        "A kiválasztott nap még el nem kezdődött meccsei közül azok, ahol a modell " +
                            "esélye jóval nagyobb, mint amit a legjobb szorzó sugall. A modell itt " +
                            "gyorsbecslés (csak a tabellára épül), ezért a modell és a piac " +
                            "súlyozott átlagával számolunk. Ez nem biztos nyeremény.",
                        color = colors.secondaryText,
                        fontSize = 11.sp
                    )
                    Spacer(Modifier.height(8.dp))
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(enabled = !loading) { reload++ },
                        shape = RoundedCornerShape(10.dp),
                        color = colors.chipBackground
                    ) {
                        Text(
                            if (loading) "Keresés…" else "Keresés újra",
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 9.dp),
                            color = Accent,
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }
        }

        if (loading) {
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CircularProgressIndicator(modifier = Modifier.width(18.dp).height(18.dp), strokeWidth = 2.dp)
                    Text("  Tabellák és szorzók lekérdezése…", color = colors.secondaryText, fontSize = 12.sp)
                }
            }
        }

        val current = scan

        if (standingsRepository == null || previewRepository == null) {
            item { InfoText("Az adatforrás nem érhető el.") }
        } else if (matches.isEmpty()) {
            item { InfoText("Nincs betöltött meccs. Válassz egy napot a meccslistán.") }
        } else if (current != null) {
            item {
                Text(
                    "${current.matchesChecked} meccs vizsgálva ${current.leaguesChecked}/" +
                        "${current.leaguesTotal} bajnokságból" +
                        if (current.leaguesChecked < current.leaguesTotal) {
                            " (az API-keret védelmére a legfontosabb bajnokságok)"
                        } else {
                            ""
                        },
                    color = colors.tertiaryText,
                    fontSize = 10.sp
                )
            }

            if (current.tips.isEmpty()) {
                item {
                    InfoText(
                        "Most nincs olyan meccs, ahol a modell érdemi értéket látna. " +
                            "Ez teljesen normális: a szorzók többnyire pontosak."
                    )
                }
            } else {
                items(current.tips, key = { "${it.matchId}-${it.market}-${it.outcome}" }) { tip ->
                    ValueTipCard(
                        tip = tip,
                        slipVersion = slipVersion,
                        slipStore = slipStore,
                        onSlipChanged = onSlipChanged
                    )
                }
            }
        }
    }
}

@Composable
private fun InfoText(text: String) {
    val colors = LocalAppColors.current
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = colors.cardBackground
    ) {
        Text(
            text,
            modifier = Modifier.padding(18.dp),
            color = colors.secondaryText,
            fontSize = 12.sp,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
private fun ValueTipCard(
    tip: ValueTip,
    slipVersion: Int,
    slipStore: SlipStore,
    onSlipChanged: () -> Unit
) {
    val colors = LocalAppColors.current

    val onSlip = remember(slipVersion, tip.matchId, tip.outcome) {
        slipStore.isInDraft(tip.matchId, tip.market, tip.outcome)
    }

    val outcomeText = when {
        tip.market.contains("1X2") -> when (tip.outcome) {
            "Hazai" -> "${tip.homeTeam} nyer"
            "Vendég" -> "${tip.awayTeam} nyer"
            else -> "Döntetlen"
        }
        tip.market.contains("Gólok") -> "Gólok: ${tip.outcome}"
        else -> "Mindkét csapat szerez gólt: ${tip.outcome}"
    }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = colors.cardBackground
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Text(
                "${tip.homeTeam} – ${tip.awayTeam}",
                color = colors.primaryText,
                fontWeight = FontWeight.Bold,
                fontSize = 13.sp
            )
            Text(
                "${tip.leagueName}  •  ${tip.kickoff}",
                color = colors.tertiaryText,
                fontSize = 10.sp
            )

            Spacer(Modifier.height(8.dp))

            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    outcomeText,
                    modifier = Modifier.weight(1f),
                    color = colors.primaryText,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 13.sp
                )
                Surface(shape = RoundedCornerShape(10.dp), color = Good) {
                    Text(
                        "+${(tip.edge * 100).roundToInt()}%",
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp
                    )
                }
            }

            Spacer(Modifier.height(4.dp))

            Text(
                "Szorzó ${String.format(Locale.US, "%.2f", tip.odd)}" +
                    (tip.bookmaker?.let { " ($it)" } ?: "") +
                    "   •   modell ${pct(tip.modelProb)}  vs  piac ${pct(tip.marketProb)}",
                color = colors.secondaryText,
                fontSize = 11.sp
            )
            Text(
                "A + érték a várható hozam 1 egység tétre, a modell és a piac átlagával számolva.",
                color = colors.tertiaryText,
                fontSize = 9.sp
            )

            Spacer(Modifier.height(8.dp))

            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable {
                        if (onSlip) {
                            slipStore.removeFromDraft(tip.matchId)
                        } else {
                            slipStore.addToDraft(
                                SlipLeg(
                                    matchId = tip.matchId,
                                    homeTeam = tip.homeTeam,
                                    awayTeam = tip.awayTeam,
                                    leagueName = tip.leagueName,
                                    market = tip.market,
                                    outcome = tip.outcome,
                                    odd = tip.odd,
                                    modelProb = tip.modelProb,
                                    marketProb = tip.marketProb
                                )
                            )
                        }
                        onSlipChanged()
                    },
                shape = RoundedCornerShape(10.dp),
                color = if (onSlip) colors.statusChipBackground else Accent
            ) {
                Text(
                    if (onSlip) "✓ Szelvényen (koppints az eltávolításhoz)" else "+ Szelvényhez",
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 9.dp),
                    color = if (onSlip) colors.secondaryText else Color.White,
                    fontWeight = FontWeight.Bold,
                    fontSize = 12.sp,
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}

private fun pct(value: Double): String = "${(value * 100).roundToInt()}%"
