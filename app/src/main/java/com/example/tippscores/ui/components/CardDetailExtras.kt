package com.example.tippscores.ui.components

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import com.example.tippscores.ui.theme.SportStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.tippscores.data.local.SlipStore
import com.example.tippscores.data.localization.TeamNames
import com.example.tippscores.data.model.Match
import com.example.tippscores.ui.theme.CardHomeSettings
import com.example.tippscores.ui.theme.LocalAppColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.util.Locale

private const val X12_MARKET = "Mérkőzés kimenetele (1X2)"

private fun fmt(v: Double): String =
    if (v >= 10.0) String.format(Locale.US, "%.1f", v) else String.format(Locale.US, "%.2f", v)

// ============================================================
// Fejléc és fülek (kártyás stílus)
// ============================================================

/** A kártyás stílusú meccs-részletek fejléce: vissza, bajnokság + időpont, csapatok, állás / kezdés, kedvenc. */
@Composable
internal fun CardDetailHeader(
    match: Match?,
    finished: Boolean,
    onBack: () -> Unit,
    onToggleFavorite: (String) -> Unit,
    onColor: () -> Unit,
    skin: SkinLook? = null
) {
    val pal = CardHomeSettings.palette
    val upcoming = match != null && !match.isLive && !finished
    val sport = SportStyle.on
    if (skin != null && match != null) TeamHeader(match, finished, skin, onBack, onToggleFavorite, onColor)
    else Column(
        modifier = Modifier.fillMaxWidth().background(pal.dark)
            .then(if (sport) Modifier.drawBehind { drawRect(pal.accent, topLeft = Offset(0f, size.height - 3.dp.toPx()), size = Size(size.width, 3.dp.toPx())) } else Modifier)
            .padding(start = 14.dp, end = 10.dp, top = 12.dp, bottom = 14.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "←",
                color = Color.White,
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(end = 12.dp).clickable(onClick = onBack)
            )
            Text(
                if (match == null) "Mérkőzés részletei" else buildString {
                    if (match.leagueCountry.isNotBlank()) append(match.leagueCountry).append(" · ")
                    append(match.leagueName)
                    if (upcoming) append(" · ").append(match.status)
                },
                modifier = Modifier.weight(1f),
                color = Color.White.copy(alpha = 0.85f),
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (match != null) {
                Text(
                    if (match.isFavorite) "★" else "☆",
                    color = Color(0xFFFBBF24),
                    fontSize = 22.sp,
                    modifier = Modifier.padding(horizontal = 8.dp).clickable { onToggleFavorite(match.id) }
                )
            }
            Text("🎨", fontSize = 18.sp, modifier = Modifier.padding(horizontal = 6.dp).clickable(onClick = onColor))
        }
        if (match != null) {
            Text(
                SportStyle.caps(TeamNames.display(match.homeTeam) + " – " + TeamNames.display(match.awayTeam)),
                color = Color.White,
                fontSize = 20.sp,
                fontWeight = FontWeight.ExtraBold,
                fontStyle = SportStyle.fontStyle(),
                modifier = Modifier.padding(top = 6.dp),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            val h = match.homeScore
            val a = match.awayScore
            val sub = when {
                match.isLive && h != null && a != null -> "$h – $a · ${match.status}"
                finished && h != null && a != null -> "Végeredmény: $h – $a"
                else -> "Kezdés: ${match.status}"
            }
            if (sport && (match.isLive || finished) && h != null && a != null) {
                // sportos témánál óriás eredményjelző
                Text("$h : $a", color = pal.accent, fontSize = 38.sp, fontWeight = FontWeight.ExtraBold, fontStyle = FontStyle.Italic, modifier = Modifier.padding(top = 4.dp))
                Text(if (match.isLive) "● ${match.status}" else "Végeredmény", color = Color.White.copy(alpha = 0.85f), fontSize = 12.sp, fontWeight = FontWeight.ExtraBold)
            } else {
                Text(sub, color = Color.White.copy(alpha = 0.85f), fontSize = 12.sp, modifier = Modifier.padding(top = 2.dp))
            }
        }
    }
}

/** A két csapat valódi színével: két ferde mező, középen a kezdés vagy az állás, alatta a bajnokság. */
@Composable
private fun TeamHeader(
    match: Match, finished: Boolean, skin: SkinLook, onBack: () -> Unit, onToggleFavorite: (String) -> Unit, onColor: () -> Unit
) {
    val h = match.homeScore
    val a = match.awayScore
    val started = (match.isLive || finished) && h != null && a != null
    Column(modifier = Modifier.fillMaxWidth().background(Color(0xFF0B2119))) {
        Box(modifier = Modifier.fillMaxWidth().height(76.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth().height(76.dp).drawBehind {
                    drawRect(skin.away)
                    val lean = 9.dp.toPx()
                    val p = Path().apply {
                        moveTo(0f, 0f)
                        lineTo(size.width / 2 + lean, 0f)
                        lineTo(size.width / 2 - lean, size.height)
                        lineTo(0f, size.height)
                        close()
                    }
                    drawPath(p, skin.home)
                },
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "‹", modifier = Modifier.clickable(onClick = onBack).padding(start = 16.dp, end = 12.dp, top = 16.dp, bottom = 18.dp)
                        .semantics { contentDescription = "Vissza" },
                    color = onTeam(skin.home), fontSize = 28.sp, fontWeight = FontWeight.Bold
                )
                HeaderName(TeamNames.display(match.homeTeam), onTeam(skin.home), TextAlign.Start, Modifier.weight(1f).padding(end = 4.dp))
                Spacer(Modifier.width(94.dp))
                HeaderName(TeamNames.display(match.awayTeam), onTeam(skin.away), TextAlign.End, Modifier.weight(1f).padding(start = 4.dp, end = 14.dp))
            }
            Box(
                modifier = Modifier.align(Alignment.Center).width(92.dp).height(48.dp).clip(Skewed(10.dp)).background(Color.White),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    if (started) "$h : $a" else match.status, color = Color(0xFF0B1A14), fontSize = if (started) 27.sp else if (match.status.length > 5) 14.sp else 24.sp,
                    fontWeight = FontWeight.Black, maxLines = 1
                )
            }
        }
        Row(modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                listOf(if (match.isLive) match.status else if (finished) "Vége" else "", match.leagueCountry, match.leagueName).filter { it.isNotBlank() }.joinToString(", "),
                modifier = Modifier.weight(1f), color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis
            )
            Text(
                if (match.isFavorite) "★" else "☆", color = Color(0xFFFFB020), fontSize = 21.sp,
                modifier = Modifier.clickable { onToggleFavorite(match.id) }.padding(horizontal = 11.dp, vertical = 5.dp)
                    .semantics { contentDescription = if (match.isFavorite) "Kedvenc, levétel" else "Kedvencnek jelölés" }
            )
            Text(
                "🎨", fontSize = 16.sp, modifier = Modifier.clickable(onClick = onColor).padding(horizontal = 11.dp, vertical = 7.dp)
                    .semantics { contentDescription = "Az oldal színe" }
            )
        }
    }
}

@Composable
private fun HeaderName(name: String, ink: Color, align: TextAlign, modifier: Modifier) {
    val longest = name.split(" ").maxOf { it.length }
    Text(
        name, modifier = modifier, color = ink, fontSize = if (longest > 11) 14.sp else if (longest > 8 || name.length > 16) 17.sp else 20.sp,
        lineHeight = 22.sp, fontWeight = FontWeight.Black, textAlign = align, maxLines = 2, overflow = TextOverflow.Ellipsis
    )
}

/** Görgethető fül-pirulák a kártyás részletekben: (a fül sorszáma a részletek oldalon, felirat). */
@Composable
fun CardDetailTabs(selected: Int, tabs: List<Pair<Int, String>>, /** A csapatszínek mellett semleges kiemelés. */ plain: Boolean = false, onSelect: (Int) -> Unit) {
    val pal = CardHomeSettings.palette
    val colors = LocalAppColors.current
    val night = Color(0xFF0B2119)
    val pick = if (!plain) pal.selected else if (colors.isDark) Color.White else night
    val onPick = if (!plain) pal.onSelected else if (colors.isDark) night else Color.White
    Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        tabs.forEach { (index, title) ->
            val on = index == selected
            Surface(
                modifier = Modifier.clickable { onSelect(index) },
                shape = SportStyle.shape(RoundedCornerShape(999.dp)),
                color = if (on) pick else colors.cardBackground,
                shadowElevation = 1.dp
            ) {
                Text(
                    SportStyle.caps(title),
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                    color = if (on) onPick else colors.primaryText,
                    fontSize = 12.sp,
                    fontWeight = SportStyle.weight(FontWeight.SemiBold),
                    fontStyle = SportStyle.fontStyle(),
                    maxLines = 1
                )
            }
        }
    }
}

// ============================================================
// Alsó sáv
// ============================================================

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
                color = pal.card,
                border = BorderStroke(1.dp, pal.accent)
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
