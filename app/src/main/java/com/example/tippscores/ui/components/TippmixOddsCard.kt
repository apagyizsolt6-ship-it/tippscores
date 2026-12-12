package com.example.tippscores.ui.components

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.tippscores.data.local.SlipLeg
import com.example.tippscores.data.local.SlipStore
import com.example.tippscores.data.localization.TeamNames
import com.example.tippscores.data.model.Match
import com.example.tippscores.data.repository.TippmixBook
import com.example.tippscores.data.repository.TippmixOdds
import com.example.tippscores.data.repository.TippmixOddsService
import com.example.tippscores.domain.BetMarkets
import com.example.tippscores.ui.theme.LocalAppColors
import com.example.tippscores.ui.theme.ThemeSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale

/** Egy piac a Tippmix kártyán: cím, a szelvény piacneve, és a kimenetelek (rövid címke, kimenetel-kód). */
private class TmMarket(val title: String, val market: String, val outcomes: List<Pair<String, String>>)

private val TM_MARKETS = listOf(
    TmMarket(
        "1X2", "Mérkőzés kimenetele (1X2)",
        listOf("1" to "Hazai", "X" to "Döntetlen", "2" to "Vendég")
    ),
    TmMarket("G/G (mindkét csapat szerez gólt)", "Mindkét csapat szerez gólt", listOf("Igen" to "Igen", "Nem" to "Nem")),
    TmMarket(
        "2,5 gólos", "Gólok száma (2,5)",
        listOf("Felett" to "Több mint 2,5", "Alatt" to "Kevesebb mint 2,5")
    ),
    TmMarket(
        "3,5 gólos", "Gólszám 3,5",
        listOf("Felett" to "Több mint 3,5", "Alatt" to "Kevesebb mint 3,5")
    ),
    TmMarket(
        "G/G + 2,5 gól", BetMarkets.BUILDER,
        listOf(
            "Igen+felett" to "Igen + Több mint 2,5", "Igen+alatt" to "Igen + Kevesebb mint 2,5",
            "Nem+felett" to "Nem + Több mint 2,5", "Nem+alatt" to "Nem + Kevesebb mint 2,5"
        )
    ),
    TmMarket(
        "G/G + 3,5 gól", BetMarkets.BUILDER,
        listOf(
            "Igen+felett" to "Igen + Több mint 3,5", "Igen+alatt" to "Igen + Kevesebb mint 3,5",
            "Nem+felett" to "Nem + Több mint 3,5", "Nem+alatt" to "Nem + Kevesebb mint 3,5"
        )
    )
)

private fun oddFmt(v: Double): String =
    if (v >= 10.0) String.format(Locale.US, "%.1f", v) else String.format(Locale.US, "%.2f", v)

/** A meccset a megadott piacon, kézi (iroda-) szorzóval a készülő szelvényre teszi. Igaz, ha felkerült. */
internal fun addTippmixLeg(context: android.content.Context, match: Match, market: String, outcome: String, odd: Double): Boolean {
    val p = (1.0 / odd).coerceIn(0.001, 0.999)
    return SlipStore(context).addToDraft(
        SlipLeg(
            matchId = match.id,
            homeTeam = match.homeTeam,
            awayTeam = match.awayTeam,
            leagueName = match.leagueName,
            market = market,
            outcome = outcome,
            odd = odd,
            modelProb = p,
            marketProb = p,
            allOdds = if (market == BetMarkets.BUILDER) null
            else outcome + "=" + String.format(Locale.US, "%.2f", odd),
            manual = true
        )
    )
}

/**
 * A Tippmix és a TippmixPRO szorzói a meccs részleteiben. Alapból zárt; megnyitáskor tölt (a szerver gyorsítótáraz,
 * így a napi keret nem fogy). Egy szorzóra koppintva a meccs a szelvényre kerül az iroda szorzójával.
 */
@Composable
fun TippmixOddsCard(match: Match, onAdded: () -> Unit = {}) {
    val context = LocalContext.current
    val colors = LocalAppColors.current
    val accent = ThemeSettings.accent
    var open by remember { mutableStateOf(false) }
    var reload by remember { mutableStateOf(0) }
    var loading by remember { mutableStateOf(false) }
    var state by remember { mutableStateOf<TippmixOdds?>(TippmixOddsService.cached(match.id)) }

    LaunchedEffect(open, reload) {
        if (open && TippmixOddsService.available(context)) {
            loading = true
            state = withContext(Dispatchers.IO) { TippmixOddsService.get(context, match, force = reload > 0) }
            loading = false
        }
    }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = colors.cardBackground,
        border = BorderStroke(0.8.dp, colors.divider.copy(alpha = 0.55f))
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth().clickable { open = !open },
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "🎫 Tippmix szorzók",
                    modifier = Modifier.weight(1f),
                    color = colors.primaryText,
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp
                )
                Text(if (open) "▾" else "▸", color = accent, fontSize = 16.sp, fontWeight = FontWeight.Bold)
            }
            if (!open) return@Column

            Spacer(Modifier.height(8.dp))
            val s = state
            when {
                !TippmixOddsService.available(context) ->
                    Note("Állítsd be a családi szervert (cím + családi kód) a beállításokban.", colors.secondaryText)
                loading && s == null -> Note("Szorzók töltése…", colors.secondaryText)
                s == null -> Note("Szorzók töltése…", colors.secondaryText)
                s.status == "notfound" -> Note("Ehhez a meccshez nincs Tippmix adat.", colors.secondaryText)
                s.status == "pending" || s.status == "budget" ->
                    Note(
                        "A szerver most nem töltött le adatot" + (if (s.message.isNotBlank()) " (${s.message})" else " (várakozás vagy napi keret)") +
                            ". Zárd be és nyisd meg újra a panelt egy perc múlva.",
                        colors.secondaryText
                    )
                s.status == "error" && s.message.contains("kvóta", ignoreCase = true) ->
                    Note(
                        "A szerver szorzókerete most elfogyott (óránként / naponta korlátos). A már letöltött szorzók megmaradnak, " +
                            "később újra próbálkozhatsz.",
                        colors.secondaryText
                    )
                s.status == "error" -> Note("Nem sikerült a lekérés: " + s.message, colors.secondaryText)
                !s.hasAny -> {
                    Note("A Tippmix nem adott szorzót ehhez a meccshez.", colors.secondaryText)
                    if (s.event.isNotBlank()) Note("Párosított esemény: " + s.event, colors.secondaryText)
                    val shownNames = listOf("PRO" to s.pro, "Tippmix" to s.tippmix)
                        .filter { (_, b) -> b != null && b.names.isNotEmpty() }
                        .joinToString(" · ") { (n, b) -> n + ": " + b!!.names.take(8).joinToString(", ") }
                    if (shownNames.isNotBlank()) Note("Piacok: $shownNames", colors.secondaryText)
                }
                else -> {
                    var shown = 0
                    TM_MARKETS.forEach { m ->
                        val rows = listOf("PRO" to s.pro, "Tippmix" to s.tippmix).filter { (_, b) ->
                            b != null && m.outcomes.any { (_, code) -> b.valueFor(m.market, code) != null }
                        }
                        if (rows.isEmpty()) return@forEach
                        shown++
                        Text(m.title, color = colors.primaryText, fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
                        Spacer(Modifier.height(4.dp))
                        rows.forEach { (bookName, book) ->
                            BookRow(bookName, book!!, m, colors, accent) { outcome, odd ->
                                val added = addTippmixLeg(context, match, m.market, outcome, odd)
                                Toast.makeText(
                                    context,
                                    if (added) "Szelvényre került ($bookName ${oddFmt(odd)}): " +
                                        TeamNames.display(match.homeTeam) + " – " + TeamNames.display(match.awayTeam)
                                    else "Nem fér a szelvényre",
                                    Toast.LENGTH_SHORT
                                ).show()
                                if (added) onAdded()
                            }
                            Spacer(Modifier.height(4.dp))
                        }
                        Spacer(Modifier.height(6.dp))
                    }
                    if (shown == 0) Note("Nincs a kártyán megjeleníthető piac ennél a meccsnél.", colors.secondaryText)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            if (s.ageSec > 0) "Szerver: " + (s.ageSec / 60) + " perce frissült" else "Most frissült",
                            modifier = Modifier.weight(1f),
                            color = colors.secondaryText,
                            fontSize = 10.sp
                        )
                        TextButton(onClick = { reload++ }) { Text("Újratöltés", fontSize = 11.sp) }
                    }
                }
            }
        }
    }
}

@Composable
private fun Note(text: String, color: androidx.compose.ui.graphics.Color) {
    Text(text, color = color, fontSize = 12.sp)
}

@Composable
private fun BookRow(
    name: String,
    book: TippmixBook,
    m: TmMarket,
    colors: com.example.tippscores.ui.theme.AppColorScheme,
    accent: androidx.compose.ui.graphics.Color,
    onPick: (String, Double) -> Unit
) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(name, modifier = Modifier.width(52.dp), color = accent, fontWeight = FontWeight.Bold, fontSize = 11.sp)
        m.outcomes.forEach { (label, code) ->
            val v = book.valueFor(m.market, code)
            Surface(
                modifier = Modifier.weight(1f).then(if (v != null) Modifier.clickable { onPick(code, v) } else Modifier),
                shape = RoundedCornerShape(10.dp),
                color = colors.chipBackground
            ) {
                Column(
                    modifier = Modifier.padding(vertical = 6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(label, color = colors.secondaryText, fontSize = 9.sp, maxLines = 1, textAlign = TextAlign.Center)
                    Text(
                        if (v != null) oddFmt(v) else "–",
                        color = if (v != null) colors.primaryText else colors.secondaryText,
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp
                    )
                }
            }
        }
    }
}
