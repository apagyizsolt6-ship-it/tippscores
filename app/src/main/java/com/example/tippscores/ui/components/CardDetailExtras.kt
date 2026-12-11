package com.example.tippscores.ui.components

import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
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
import com.example.tippscores.data.local.SlipStore
import com.example.tippscores.data.localization.TeamNames
import com.example.tippscores.data.model.Match
import com.example.tippscores.data.model.OddsInfo
import com.example.tippscores.data.repository.TippmixBook
import com.example.tippscores.data.repository.TippmixOdds
import com.example.tippscores.data.repository.TippmixOddsService
import com.example.tippscores.ui.theme.CardHomeSettings
import com.example.tippscores.ui.theme.LocalAppColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.util.Locale

private const val X12_MARKET = "Mérkőzés kimenetele (1X2)"

private fun fmt(v: Double): String =
    if (v >= 10.0) String.format(Locale.US, "%.1f", v) else String.format(Locale.US, "%.2f", v)

/**
 * „Népszerű – 1X2” a kártyás stílusú meccs-részletekben: a piaci átlag, a Tippmix és a TippmixPRO 1X2 szorzója egymás alatt.
 * Alapból zárt (a zárt fejlécben a piaci átlag látszik); megnyitáskor tölti a Tippmix-adatot (a szerver gyorsítótáraz).
 * Egy szorzóra koppintva a meccs az iroda szorzójával a szelvényre kerül.
 */
@Composable
fun CardPopularOdds(match: Match, odds: OddsInfo?, onAdded: () -> Unit = {}) {
    val context = LocalContext.current
    val colors = LocalAppColors.current
    val pal = CardHomeSettings.palette
    var open by remember { mutableStateOf(false) }
    var state by remember { mutableStateOf<TippmixOdds?>(TippmixOddsService.cached(match.id)) }
    var loading by remember { mutableStateOf(false) }

    val avg: List<Double>? = remember(odds) {
        val m = odds?.markets?.firstOrNull { it.title.contains("1X2") }
            ?: odds?.markets?.firstOrNull { it.outcomes.size == 3 }
        m?.outcomes?.takeIf { it.size == 3 }?.map { it.average }
    }

    LaunchedEffect(open) {
        if (open && TippmixOddsService.available(context)) {
            loading = true
            state = withContext(Dispatchers.IO) { TippmixOddsService.get(context, match, force = false) }
            loading = false
        }
    }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = colors.cardBackground,
        border = androidx.compose.foundation.BorderStroke(1.dp, pal.accent.copy(alpha = 0.45f))
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth().clickable { open = !open },
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("⭐ Népszerű · 1X2", color = colors.primaryText, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                    if (!open && avg != null) {
                        Text(
                            "Piaci átlag: " + avg.joinToString(" · ") { fmt(it) },
                            color = colors.secondaryText,
                            fontSize = 11.sp
                        )
                    }
                }
                Text(if (open) "▾" else "▸", color = pal.accent, fontSize = 16.sp, fontWeight = FontWeight.Bold)
            }
            if (!open) return@Column

            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Spacer(Modifier.width(78.dp))
                listOf("1", "X", "2").forEach {
                    Text(it, modifier = Modifier.weight(1f), textAlign = TextAlign.Center, color = colors.secondaryText, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
            }
            Spacer(Modifier.height(4.dp))
            PopularRow("Piaci átlag", avg, colors.primaryText, null)
            val s = state
            val tm: TippmixBook? = s?.tippmix?.takeIf { it.x12 != null }
            val pro: TippmixBook? = s?.pro?.takeIf { it.x12 != null }
            val pick: (String, String, Double) -> Unit = { name, code, v ->
                val added = addTippmixLeg(context, match, X12_MARKET, code, v)
                Toast.makeText(
                    context,
                    if (added) "Szelvényre került ($name ${fmt(v)}): " + TeamNames.display(match.homeTeam) + " – " + TeamNames.display(match.awayTeam)
                    else "Nem fér a szelvényre",
                    Toast.LENGTH_SHORT
                ).show()
                if (added) onAdded()
            }
            if (tm != null) PopularRow("Tippmix", tm.x12, pal.accent) { i, v -> pick("Tippmix", listOf("Hazai", "Döntetlen", "Vendég")[i], v) }
            if (pro != null) PopularRow("TippmixPRO", pro.x12, pal.accent) { i, v -> pick("PRO", listOf("Hazai", "Döntetlen", "Vendég")[i], v) }
            if (tm == null && pro == null) {
                Spacer(Modifier.height(6.dp))
                Text(
                    when {
                        !TippmixOddsService.available(context) -> "A Tippmix-szorzókhoz állítsd be a családi szervert."
                        loading || s == null -> "Tippmix szorzók töltése…"
                        s.status == "notfound" -> "Ehhez a meccshez nincs Tippmix adat."
                        else -> "A Tippmix most nem adott 1X2 szorzót."
                    },
                    color = colors.secondaryText,
                    fontSize = 11.sp
                )
            }
        }
    }
}

@Composable
private fun PopularRow(name: String, values: List<Double>?, nameColor: Color, onPick: ((Int, Double) -> Unit)?) {
    val colors = LocalAppColors.current
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text(name, modifier = Modifier.width(78.dp), color = nameColor, fontWeight = FontWeight.Bold, fontSize = 11.sp, maxLines = 1)
        for (i in 0..2) {
            val v = values?.getOrNull(i)
            Surface(
                modifier = Modifier.weight(1f).then(if (v != null && onPick != null) Modifier.clickable { onPick(i, v) } else Modifier),
                shape = RoundedCornerShape(10.dp),
                color = colors.chipBackground
            ) {
                Text(
                    if (v != null) fmt(v) else "–",
                    modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                    textAlign = TextAlign.Center,
                    color = colors.primaryText,
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp
                )
            }
        }
    }
}

/** A kártyás stílusú meccs-részletek alsó sávja: kézi szorzó és a szelvény (a készülő szelvény tippjeinek számával). */
@Composable
fun CardDetailBottomBar(match: Match, onOpenSlip: (() -> Unit)?) {
    val context = LocalContext.current
    val pal = CardHomeSettings.palette
    var manualOpen by remember { mutableStateOf(false) }
    var count by remember { mutableStateOf(0) }
    LaunchedEffect(Unit) {
        while (true) {
            count = withContext(Dispatchers.Default) {
                try { SlipStore(context).draft().size } catch (_: Exception) { 0 }
            }
            delay(1000)
        }
    }

    if (manualOpen) {
        ManualOddsDialog(
            match = match,
            onDismiss = { manualOpen = false },
            onAdd = { market, outcome, odd ->
                manualOpen = false
                val added = addTippmixLeg(context, match, market, outcome, odd)
                Toast.makeText(
                    context,
                    if (added) "Szelvényre került (kézi szorzó): " + TeamNames.display(match.homeTeam) + " – " + TeamNames.display(match.awayTeam)
                    else "Nem fér a szelvényre",
                    Toast.LENGTH_SHORT
                ).show()
            }
        )
    }

    Surface(color = pal.page, shadowElevation = 8.dp) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Surface(
                modifier = Modifier.weight(1f).clickable { manualOpen = true },
                shape = RoundedCornerShape(14.dp),
                color = Color.White,
                border = androidx.compose.foundation.BorderStroke(1.dp, pal.accent)
            ) {
                Text(
                    "✍ Kézi szorzó",
                    modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
                    textAlign = TextAlign.Center,
                    color = pal.accent,
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp
                )
            }
            Surface(
                modifier = Modifier.weight(1f).then(if (onOpenSlip != null) Modifier.clickable { onOpenSlip() } else Modifier),
                shape = RoundedCornerShape(14.dp),
                color = pal.selected
            ) {
                Text(
                    "🎟 Szelvény ($count)",
                    modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
                    textAlign = TextAlign.Center,
                    color = pal.onSelected,
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp
                )
            }
        }
    }
}
