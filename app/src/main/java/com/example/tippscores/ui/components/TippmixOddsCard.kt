package com.example.tippscores.ui.components

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.background
import androidx.compose.foundation.rememberScrollState
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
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
 * A Tippmix és a TippmixPRO szorzói a meccs részleteiben, Tippmix-jegy formában: számozott sorok, két oszlop
 * (Tippmix és PRO). Alapból zárt; megnyitáskor tölt (a szerver gyorsítótáraz, így a napi keret nem fogy).
 * Egy szorzóra koppintva a meccs a szelvényre kerül az iroda szorzójával.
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
    var category by remember { mutableStateOf("Mind") }
    var draftVersion by remember { mutableStateOf(0) }
    var opened by remember(match.id) { mutableStateOf(setOf<String>()) }
    val draft = remember(draftVersion, match.id) { SlipStore(context).draft() }

    LaunchedEffect(open, reload) {
        if (open && TippmixOddsService.available(context)) {
            loading = true
            state = withContext(Dispatchers.IO) { TippmixOddsService.get(context, match, force = reload > 0) }
            loading = false
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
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
                if (open) {
                    Spacer(Modifier.height(8.dp))
                    val s = state
                    when {
                        !TippmixOddsService.available(context) ->
                            TmNote("Állítsd be a családi szervert (cím + családi kód) a beállításokban.", colors.secondaryText)
                        loading && s == null -> TmNote("Szorzók töltése…", colors.secondaryText)
                        s == null -> TmNote("Szorzók töltése…", colors.secondaryText)
                        s.status == "notfound" -> TmNote("Ehhez a meccshez nincs Tippmix adat.", colors.secondaryText)
                        s.status == "pending" || s.status == "budget" ->
                            TmNote(
                                "A szerver most nem töltött le adatot" + (if (s.message.isNotBlank()) " (${s.message})" else " (várakozás vagy napi keret)") +
                                    ". Zárd be és nyisd meg újra a panelt egy perc múlva.",
                                colors.secondaryText
                            )
                        s.status == "error" && s.message.contains("kvóta", ignoreCase = true) ->
                            TmNote(
                                "A szerver szorzókerete most elfogyott (óránként / naponta korlátos). A már letöltött szorzók megmaradnak, " +
                                    "később újra próbálkozhatsz.",
                                colors.secondaryText
                            )
                        s.status == "error" -> TmNote("Nem sikerült a lekérés: " + s.message, colors.secondaryText)
                        !s.hasAny -> {
                            TmNote("A Tippmix nem adott szorzót ehhez a meccshez.", colors.secondaryText)
                            if (s.event.isNotBlank()) TmNote("Párosított esemény: " + s.event, colors.secondaryText)
                            val shownNames = listOf("PRO" to s.pro, "Tippmix" to s.tippmix)
                                .filter { (_, b) -> b != null && b.names.isNotEmpty() }
                                .joinToString(" · ") { (n, b) -> n + ": " + b!!.names.take(8).joinToString(", ") }
                            if (shownNames.isNotBlank()) TmNote("Piacok: $shownNames", colors.secondaryText)
                        }
                        else -> Row(verticalAlignment = Alignment.CenterVertically) {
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

        val s = state
        if (open && s != null && s.status == "ok" && s.hasAny) {
            val tickets = remember(s) { buildTippmixTickets(s.tippmix, s.pro) }
            val cats = listOf("Mind", TM_CAT_RESULT, TM_CAT_GOALS, TM_CAT_COMBO, TM_CAT_HCP, TM_CAT_HALF, TM_CAT_OTHER).filter { c ->
                c == "Mind" || tickets.any { it.category == c }
            }
            val sel = if (category in cats) category else "Mind"
            // A fejlécek zártak, a sorok csak nyitáskor készülnek el, így a hosszú lista is gyors marad
            val shown = remember(tickets, sel) {
                if (sel == "Mind") tickets else tickets.filter { it.category == sel }
            }
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                cats.forEach { c ->
                    val on = c == sel
                    val n = if (c == "Mind") tickets.size else tickets.count { it.category == c }
                    Surface(
                        modifier = Modifier.heightIn(min = 44.dp).clickable { category = c },
                        shape = RoundedCornerShape(22.dp),
                        color = if (on) accent else colors.cardBackground,
                        border = BorderStroke(0.8.dp, if (on) accent else colors.divider.copy(alpha = 0.7f))
                    ) {
                        Box(modifier = Modifier.padding(horizontal = 16.dp), contentAlignment = Alignment.Center) {
                            Text(
                                "$c  $n",
                                color = if (on) Color.White else colors.primaryText,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 13.sp,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
            if (shown.isEmpty()) TmNote("Ebben a csoportban nincs piac ennél a meccsnél.", colors.secondaryText)
            else {
                val allOpen = shown.all { it.key in opened }
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "${shown.size} piac · koppints a fejlécre a nyitáshoz",
                        modifier = Modifier.weight(1f),
                        color = colors.secondaryText,
                        fontSize = 11.sp
                    )
                    Surface(
                        modifier = Modifier.heightIn(min = 44.dp).clickable {
                            opened = if (allOpen) opened - shown.map { it.key }.toSet() else opened + shown.map { it.key }
                        },
                        shape = RoundedCornerShape(22.dp),
                        color = colors.cardBackground,
                        border = BorderStroke(0.8.dp, colors.divider.copy(alpha = 0.7f))
                    ) {
                        Box(modifier = Modifier.padding(horizontal = 14.dp), contentAlignment = Alignment.Center) {
                            Text(
                                if (allOpen) "▴▴ Mind zár" else "▾▾ Mind nyit",
                                color = accent,
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
            shown.forEach { t ->
                TmTicketCard(
                    t, match, draft, colors, accent,
                    expanded = t.key in opened,
                    onToggle = { opened = if (t.key in opened) opened - t.key else opened + t.key }
                ) { row, bookName, odd ->
                    val market = row.market
                    val outcome = row.outcome
                    if (market == null || outcome == null) {
                        Toast.makeText(
                            context,
                            "Ezt a piacot az app még nem tudja automatikusan kiértékelni, ezért szelvényre nem tehető.",
                            Toast.LENGTH_SHORT
                        ).show()
                    } else {
                        val added = addTippmixLeg(context, match, market, outcome, odd)
                        Toast.makeText(
                            context,
                            if (added) "Szelvényre került ($bookName ${oddFmt(odd)}): " +
                                TeamNames.display(match.homeTeam) + " – " + TeamNames.display(match.awayTeam)
                            else "Nem fér a szelvényre",
                            Toast.LENGTH_SHORT
                        ).show()
                        if (added) {
                            draftVersion++
                            onAdded()
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TmNote(text: String, color: Color) {
    Text(text, color = color, fontSize = 12.sp)
}

/** Egy Tippmix-jegy: fejléc (cím + címke), oszlopfejek (Tippmix / PRO), számozott sorok két szorzó-gombbal. */
@Composable
private fun TmTicketCard(
    t: TmTicket,
    match: Match,
    draft: List<SlipLeg>,
    colors: com.example.tippscores.ui.theme.AppColorScheme,
    accent: Color,
    expanded: Boolean,
    onToggle: () -> Unit,
    onPick: (TmTicketRow, String, Double) -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = colors.cardBackground,
        border = BorderStroke(0.8.dp, colors.divider.copy(alpha = 0.55f))
    ) {
        Column {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onToggle() }
                    .background(accent.copy(alpha = 0.18f))
                    .heightIn(min = 48.dp)
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    t.title,
                    modifier = Modifier.weight(1f),
                    color = colors.primaryText,
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp
                )
                Spacer(Modifier.width(8.dp))
                Text(t.tag, color = colors.secondaryText, fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.width(8.dp))
                Text(if (expanded) "▾" else "▸", color = accent, fontSize = 16.sp, fontWeight = FontWeight.Bold)
            }
            if (!expanded) return@Column
            Row(modifier = Modifier.fillMaxWidth().padding(start = 14.dp, end = 14.dp, top = 8.dp)) {
                Spacer(Modifier.weight(1f))
                Text("TIPPMIX", modifier = Modifier.width(66.dp), textAlign = TextAlign.Center, color = colors.secondaryText, fontSize = 9.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.5.sp)
                Spacer(Modifier.width(6.dp))
                Text("PRO", modifier = Modifier.width(66.dp), textAlign = TextAlign.Center, color = colors.secondaryText, fontSize = 9.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.5.sp)
            }
            t.rows.forEachIndexed { i, row ->
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 3.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        String.format(Locale.US, "%02d", i + 1),
                        modifier = Modifier.width(28.dp),
                        color = colors.secondaryText,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp
                    )
                    Text(
                        row.label,
                        modifier = Modifier.weight(1f),
                        color = colors.primaryText,
                        fontSize = 14.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    val selected = row.market != null && draft.any {
                        it.matchId == match.id && it.market == row.market && it.outcome == row.outcome
                    }
                    TmOddCell(row.tippmix, selected, colors, accent) { v -> onPick(row, "Tippmix", v) }
                    Spacer(Modifier.width(6.dp))
                    TmOddCell(row.pro, false, colors, accent) { v -> onPick(row, "PRO", v) }
                }
            }
            Spacer(Modifier.height(6.dp))
        }
    }
}

@Composable
private fun TmOddCell(
    value: Double?,
    selected: Boolean,
    colors: com.example.tippscores.ui.theme.AppColorScheme,
    accent: Color,
    onClick: (Double) -> Unit
) {
    Surface(
        modifier = Modifier
            .width(66.dp)
            .heightIn(min = 44.dp)
            .then(if (value != null) Modifier.clickable { onClick(value) } else Modifier),
        shape = RoundedCornerShape(10.dp),
        color = if (selected) accent else colors.chipBackground
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(
                if (value != null) oddFmt(value) else "–",
                color = if (selected) Color.White else if (value != null) colors.primaryText else colors.secondaryText,
                fontWeight = FontWeight.Bold,
                fontSize = 14.sp
            )
        }
    }
}
