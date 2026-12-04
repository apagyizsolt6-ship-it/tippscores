package com.example.tippscores.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.tippscores.data.model.Match
import com.example.tippscores.data.repository.ListOdds
import com.example.tippscores.domain.LegTone
import com.example.tippscores.domain.ListStatus
import com.example.tippscores.domain.LiveSort
import com.example.tippscores.domain.LiveSummary
import com.example.tippscores.domain.RowMarks
import com.example.tippscores.ui.theme.AppColorScheme
import com.example.tippscores.ui.theme.ThemeSettings
import java.util.Locale

private val RowGood = Color(0xFF16A34A)
private val RowBad = Color(0xFFDC2626)
private val RowWarn = Color(0xFFD97706)

/** Egy meccssor kiegészítő adatai a listában. */
data class RowExtras(
    val marks: RowMarks = RowMarks(),
    val odds: ListOdds? = null,
    /** Hány perc a kezdésig (csak a mai, még nem kezdődött meccsnél). */
    val minutesToStart: Int? = null,
    val compact: Boolean = false,
    /** Ha nem null, a sor fölött kis bajnokság-felirat látszik (bajnokság szerint nem csoportosított nézetben). */
    val leagueLabel: String? = null
)

/** A hosszú nyomás menü műveletei. */
data class RowActions(
    val onTogglePin: (Match) -> Unit = {},
    /** Meccs, kimenetel neve (Hazai / Döntetlen / Vendég), szorzó. */
    val onAddLeg: (Match, String, Double) -> Unit = { _, _, _ -> }
)

// ============================================================
// Jelvények és szorzók a soron
// ============================================================

/** Apró jelvények: szelvényen van (élőben színezve az állás szerint), értékes tipp, kitűzött. */
@Composable
fun RowBadges(marks: RowMarks) {
    Row(horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.CenterVertically) {
        if (marks.onSlip) {
            val tint = when (marks.legTone) {
                LegTone.GOOD -> RowGood
                LegTone.BAD -> RowBad
                LegTone.MIXED -> RowWarn
                LegTone.NONE -> null
            }
            Text(
                "🎟",
                modifier = Modifier
                    .background(tint?.copy(alpha = 0.22f) ?: Color.Transparent, RoundedCornerShape(4.dp))
                    .padding(horizontal = 2.dp),
                fontSize = 10.sp
            )
        }
        if (marks.valueTip) Text("💎", fontSize = 10.sp)
        if (marks.pinned) Text("📌", fontSize = 10.sp)
    }
}

private fun oddText(v: Double): String =
    if (v >= 10.0) String.format(Locale.US, "%.1f", v) else String.format(Locale.US, "%.2f", v)

/** Az 1 / X / 2 szorzók három kis cellában, a favorit kiemelve. */
@Composable
fun RowOddsCells(odds: ListOdds, colors: AppColorScheme) {
    val values = listOf("1" to odds.home, "X" to odds.draw, "2" to odds.away)
    Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        values.forEachIndexed { index, (label, value) ->
            val fav = index == odds.favourite
            Column(
                modifier = Modifier.width(32.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(label, color = colors.tertiaryText, fontSize = 8.sp)
                Text(
                    oddText(value),
                    color = if (fav) ThemeSettings.accent else colors.primaryText,
                    fontSize = 10.sp,
                    fontWeight = if (fav) FontWeight.ExtraBold else FontWeight.Medium,
                    maxLines = 1,
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}

/** Visszaszámláló a kezdésig, 3 órán belül; egy órán belül kiemelve. */
@Composable
fun RowCountdown(minutes: Int, colors: AppColorScheme) {
    if (minutes in 0..180) {
        Text(
            when {
                minutes <= 0 -> "most"
                minutes < 60 -> "$minutes p"
                minutes % 60 == 0 -> "${minutes / 60} ó"
                else -> "${minutes / 60} ó ${minutes % 60} p"
            },
            color = if (minutes <= 60) RowWarn else colors.tertiaryText,
            fontSize = 8.sp,
            fontWeight = if (minutes <= 60) FontWeight.Bold else FontWeight.Medium,
            maxLines = 1
        )
    }
}

// ============================================================
// Hosszú nyomás menü
// ============================================================

@Composable
fun MatchQuickMenu(
    expanded: Boolean,
    onDismiss: () -> Unit,
    match: Match,
    extras: RowExtras,
    actions: RowActions,
    onOpen: () -> Unit,
    onToggleFavorite: () -> Unit
) {
    DropdownMenu(expanded = expanded, onDismissRequest = onDismiss) {
        DropdownMenuItem(text = { Text("Meccs megnyitása") }, onClick = { onDismiss(); onOpen() })
        DropdownMenuItem(
            text = { Text(if (match.isFavorite) "★ Levétel a kedvencekből" else "☆ Kedvencnek jelölés") },
            onClick = { onDismiss(); onToggleFavorite() }
        )
        DropdownMenuItem(
            text = { Text(if (extras.marks.pinned) "📌 Kitűzés megszüntetése" else "📌 Kitűzés az értesítési sávba") },
            onClick = { onDismiss(); actions.onTogglePin(match) }
        )
        val odds = extras.odds
        if (odds != null && !match.isLive) {
            listOf(
                Triple("Hazai", odds.home, "1"),
                Triple("Döntetlen", odds.draw, "X"),
                Triple("Vendég", odds.away, "2")
            ).forEach { (outcome, odd, label) ->
                DropdownMenuItem(
                    text = { Text("＋ Szelvényhez: $label @" + oddText(odd)) },
                    onClick = { onDismiss(); actions.onAddLeg(match, outcome, odd) }
                )
            }
        }
    }
}

// ============================================================
// Szűrő- és rendezősor, élő összefoglaló
// ============================================================

@Composable
private fun RowChip(text: String, selected: Boolean, colors: AppColorScheme, onClick: () -> Unit) {
    Surface(
        modifier = Modifier.clickable(onClick = onClick),
        shape = RoundedCornerShape(50),
        color = if (selected) ThemeSettings.accent else colors.cardBackground
    ) {
        Text(
            text,
            modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp),
            color = if (selected) Color.White else colors.primaryText,
            fontWeight = FontWeight.Bold,
            fontSize = 11.sp,
            maxLines = 1
        )
    }
}

/** Állapot-szűrő chipek (számlálóval) és a „Következő” ugrás gomb. */
@Composable
fun ListStatusChips(
    selected: ListStatus,
    counts: Map<ListStatus, Int>,
    colors: AppColorScheme,
    onSelect: (ListStatus) -> Unit,
    onJump: (() -> Unit)?,
    showOdds: Boolean,
    compact: Boolean,
    onToggleOdds: () -> Unit,
    onToggleCompact: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 10.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        ListStatus.values().forEach { s ->
            val n = counts[s] ?: 0
            RowChip(
                text = if (s == ListStatus.ALL) s.label else "${s.label} $n",
                selected = selected == s,
                colors = colors,
                onClick = { onSelect(s) }
            )
        }
        if (onJump != null) {
            RowChip(text = "⏭ Következő", selected = false, colors = colors, onClick = onJump)
        }
        RowChip(text = "📊 Szorzók", selected = showOdds, colors = colors, onClick = onToggleOdds)
        RowChip(text = "☰ Kompakt", selected = compact, colors = colors, onClick = onToggleCompact)
    }
}

/** Az Élő fül rendezése. */
@Composable
fun LiveSortChips(selected: LiveSort, colors: AppColorScheme, onSelect: (LiveSort) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 10.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text("Rendezés:", color = colors.tertiaryText, fontSize = 11.sp)
        LiveSort.values().forEach { s ->
            RowChip(text = s.label, selected = selected == s, colors = colors, onClick = { onSelect(s) })
        }
    }
}

/** Az Élő fül összefoglalója: élő meccsek, mai gólok és a szelvényeid állása. */
@Composable
fun LiveSummaryBar(summary: LiveSummary, open: OpenSummary?, colors: AppColorScheme) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 10.dp, vertical = 4.dp),
        shape = RoundedCornerShape(14.dp),
        color = colors.cardBackground
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            SummaryCell("🔴 Élő meccs", "${summary.live}", colors.primaryText, colors, Modifier.weight(1f))
            SummaryCell("⚽ Mai gól", "${summary.goals}", colors.primaryText, colors, Modifier.weight(1f))
            if (open != null && open.stake > 0.0) {
                SummaryCell("🎟 Játékban", signedlessFt(open.stake), colors.primaryText, colors, Modifier.weight(1.3f))
                if (open.started) {
                    val tone = when {
                        open.current >= open.stake - 0.5 -> RowGood
                        open.current > 0.0 -> RowWarn
                        else -> RowBad
                    }
                    SummaryCell("Most állás", signedlessFt(open.current), tone, colors, Modifier.weight(1.3f))
                }
            }
        }
    }
}

private fun signedlessFt(v: Double): String =
    String.format(Locale.US, "%,d", Math.round(v)).replace(',', ' ') + " Ft"

@Composable
private fun SummaryCell(label: String, value: String, valueColor: Color, colors: AppColorScheme, modifier: Modifier) {
    Column(modifier = modifier) {
        Text(label, color = colors.tertiaryText, fontSize = 10.sp, maxLines = 1)
        Text(
            value,
            modifier = Modifier.padding(top = 2.dp),
            color = valueColor,
            fontWeight = FontWeight.ExtraBold,
            fontSize = 14.sp,
            maxLines = 1
        )
    }
}
