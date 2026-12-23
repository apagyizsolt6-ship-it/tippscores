package com.example.tippscores.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.tippscores.data.local.UiLayout
import com.example.tippscores.data.localization.TeamNames
import com.example.tippscores.data.model.Match
import com.example.tippscores.ui.theme.ColorLook

/** Sötétebb árnyalat, hogy a fehér betű mindig olvasható legyen a csapatszínen. */
private fun deep(c: Color): Color = Color(c.red * 0.78f, c.green * 0.78f, c.blue * 0.78f, 1f)

/**
 * A színes meccsoldal fejléce: a két csapat színéből átmenet, fent vissza, bajnokság-kapszula, ☆ és ✎,
 * középen a két csapat mezkarikával, köztük a kezdés vagy az állás. Minden része kikapcsolható (✎).
 */
@Composable
internal fun ColorMatchHead(
    match: Match,
    finished: Boolean,
    onBack: () -> Unit,
    onToggleFavorite: (String) -> Unit,
    onEdit: () -> Unit,
    onTeam: (String, String) -> Unit
) {
    val context = LocalContext.current
    var tints by remember { mutableIntStateOf(0) }
    LaunchedEffect(match.id) {
        listOfNotNull(match.homeTeamId, match.awayTeamId).forEach { id ->
            if (TeamTints.known(id) == null) try { TeamTints.load(context, id); tints++ } catch (_: Exception) { }
        }
    }
    val home = remember(match.id, tints) { ColorLook.home(match) }
    val away = remember(match.id, tints) { ColorLook.away(match) }
    val teamColors = UiLayout.visible(UiLayout.CD_TEAMCOLORS)
    val brush = if (teamColors) Brush.linearGradient(listOf(deep(home), deep(away))) else Brush.linearGradient(ColorLook.HEAD)
    val h = match.homeScore
    val a = match.awayScore
    val started = (match.isLive || finished) && h != null && a != null
    Column(modifier = Modifier.fillMaxWidth().background(brush).statusBarsPadding().padding(start = 6.dp, end = 10.dp, top = 6.dp, bottom = 16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "‹", modifier = Modifier.clickable(onClick = onBack).padding(horizontal = 12.dp, vertical = 4.dp),
                color = Color.White, fontSize = 30.sp, fontWeight = FontWeight.Bold
            )
            Box(modifier = Modifier.weight(1f)) {
                if (UiLayout.visible(UiLayout.CD_LEAGUE)) Text(
                    match.leagueName, modifier = Modifier.clip(RoundedCornerShape(50)).background(Color.White.copy(alpha = 0.2f)).padding(horizontal = 12.dp, vertical = 5.dp),
                    color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1, overflow = TextOverflow.Ellipsis
                )
            }
            if (UiLayout.visible(UiLayout.CD_FAV)) ColorHeadButton(if (match.isFavorite) "★" else "☆") { onToggleFavorite(match.id) }
            if (UiLayout.visible(UiLayout.CD_EDIT)) ColorHeadButton("✎", onEdit)
        }
        Spacer(Modifier.height(12.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            HeadTeam(match.homeTeam, home, Modifier.weight(1f)) { onTeam(match.homeTeam, match.homeTeamLogo) }
            Column(modifier = Modifier.width(104.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    if (started) "$h – $a" else match.status.trim(),
                    modifier = Modifier.clip(RoundedCornerShape(50)).background(Color.White).padding(horizontal = 14.dp, vertical = 6.dp),
                    color = ColorLook.tone(false).ink, fontSize = if (started) 24.sp else 20.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1
                )
                val note = when {
                    match.isLive -> "● " + match.status.trim()
                    finished -> "Vége"
                    else -> "Kezdés"
                }
                Text(
                    note, modifier = Modifier.padding(top = 5.dp).clip(RoundedCornerShape(50))
                        .background(if (match.isLive) Color(0xFFFF3B5C) else Color.White.copy(alpha = 0.18f)).padding(horizontal = 9.dp, vertical = 2.dp),
                    color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1
                )
            }
            HeadTeam(match.awayTeam, away, Modifier.weight(1f)) { onTeam(match.awayTeam, match.awayTeamLogo) }
        }
    }
}

@Composable
private fun HeadTeam(name: String, color: Color, modifier: Modifier, onClick: () -> Unit) {
    Column(modifier = modifier.clip(RoundedCornerShape(16.dp)).clickable(onClick = onClick).padding(vertical = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        if (UiLayout.visible(UiLayout.CD_KITS)) {
            Box(modifier = Modifier.size(44.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.25f)), contentAlignment = Alignment.Center) {
                KitDot(color, 30)
            }
            Spacer(Modifier.height(6.dp))
        }
        Text(
            TeamNames.display(name), color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.ExtraBold, textAlign = TextAlign.Center,
            maxLines = 2, overflow = TextOverflow.Ellipsis, lineHeight = 19.sp
        )
    }
}

/** Görgethető, kerek fülsor (a meccs- és a csapatoldalon). */
@Composable
internal fun ColorTabs(titles: List<String>, selected: Int, onPick: (Int) -> Unit) {
    val t = colorTone()
    Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(vertical = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        titles.forEachIndexed { i, title ->
            val on = i == selected
            Text(
                title, modifier = Modifier.clip(RoundedCornerShape(50)).background(if (on) t.accent else t.box)
                    .border(1.dp, if (on) t.accent else t.line, RoundedCornerShape(50)).clickable { onPick(i) }
                    .padding(horizontal = 16.dp, vertical = 9.dp),
                color = if (on) t.onAccent else t.ink, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1
            )
        }
    }
}

/** A színes csapatoldal fejléce: a csapat színe, nagy mezkarika, név, ország és bajnokság. */
@Composable
internal fun ColorTeamHead(teamId: String?, name: String, country: String?, league: String?, onBack: () -> Unit, onEdit: () -> Unit) {
    val context = LocalContext.current
    var tints by remember { mutableIntStateOf(0) }
    LaunchedEffect(teamId) {
        if (teamId != null && TeamTints.known(teamId) == null) try { TeamTints.load(context, teamId); tints++ } catch (_: Exception) { }
    }
    val c = remember(teamId, name, tints) { ColorLook.team(teamId, name) }
    val brush = if (UiLayout.visible(UiLayout.CT_TEAMCOLOR)) Brush.linearGradient(listOf(deep(c), Color(c.red * 0.45f, c.green * 0.45f, c.blue * 0.6f, 1f)))
    else Brush.linearGradient(ColorLook.HEAD)
    Column(modifier = Modifier.fillMaxWidth().background(brush).statusBarsPadding().padding(start = 6.dp, end = 10.dp, top = 6.dp, bottom = 16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "‹", modifier = Modifier.clickable(onClick = onBack).padding(horizontal = 12.dp, vertical = 4.dp),
                color = Color.White, fontSize = 30.sp, fontWeight = FontWeight.Bold
            )
            Text("Csapat", modifier = Modifier.weight(1f), color = Color.White.copy(alpha = 0.85f), fontSize = 14.sp, fontWeight = FontWeight.Bold)
            if (UiLayout.visible(UiLayout.CT_EDIT)) ColorHeadButton("✎", onEdit)
        }
        Row(modifier = Modifier.padding(start = 12.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            if (UiLayout.visible(UiLayout.CT_KIT)) {
                Box(modifier = Modifier.size(58.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.25f)), contentAlignment = Alignment.Center) {
                    KitDot(c, 40)
                }
                Spacer(Modifier.width(14.dp))
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(TeamNames.display(name), color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.ExtraBold, maxLines = 2, overflow = TextOverflow.Ellipsis, lineHeight = 27.sp)
                val sub = listOfNotNull(country?.takeIf { it.isNotBlank() }, league?.takeIf { it.isNotBlank() }).joinToString(" · ")
                if (sub.isNotEmpty() && UiLayout.visible(UiLayout.CT_LEAGUE)) Text(
                    sub, modifier = Modifier.padding(top = 4.dp).clip(RoundedCornerShape(50)).background(Color.White.copy(alpha = 0.2f)).padding(horizontal = 10.dp, vertical = 3.dp),
                    color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}
