package com.example.tippscores.ui.components

import com.example.tippscores.data.localization.TeamNames
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.tippscores.data.model.StandingRow
import com.example.tippscores.domain.StandingGroups
import com.example.tippscores.ui.theme.AppColorScheme
import com.example.tippscores.ui.theme.LocalAppColors

private val HomeHighlight = Color(0xFF2563EB)
private val AwayHighlight = Color(0xFFDC2626)

/**
 * A meccs bajnokságának tabellája, a két csapat kiemelésével
 * (a hazai kék, a vendég piros).
 *
 * @param rows null = még töltődik; üres lista = nincs tabella ehhez a bajnoksághoz
 */
@Composable
fun MatchStandingsSection(
    rows: List<StandingRow>?,
    homeTeam: String,
    awayTeam: String,
    homeTeamId: String?,
    awayTeamId: String?,
    leagueName: String
) {
    val colors = LocalAppColors.current
    val groups = remember(rows) { StandingGroups.names(rows) }
    var picked by remember(groups, homeTeam, awayTeam) {
        mutableStateOf(StandingGroups.ofTeam(rows, leagueName, homeTeam, homeTeamId) ?: StandingGroups.ofTeam(rows, leagueName, awayTeam, awayTeamId) ?: groups.firstOrNull())
    }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = colors.cardBackground,
        border = androidx.compose.foundation.BorderStroke(0.8.dp, colors.divider.copy(alpha = 0.55f))
    ) {
        Column(modifier = Modifier.padding(vertical = 14.dp, horizontal = 10.dp)) {

            Text(
                "Tabella, " + if (groups.isEmpty()) leagueName else StandingGroups.baseName(leagueName),
                color = colors.primaryText,
                fontWeight = FontWeight.ExtraBold,
                fontSize = 15.sp,
                modifier = Modifier.padding(horizontal = 4.dp)
            )

            Spacer(Modifier.height(10.dp))

            if (rows == null) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(26.dp), strokeWidth = 3.dp)
                    Spacer(Modifier.height(8.dp))
                    Text("Tabella betöltése…", color = colors.secondaryText, fontSize = 12.sp)
                }
            } else if (rows.isEmpty()) {
                Text(
                    "Ehhez a bajnoksághoz nincs elérhető tabella (pl. kupasorozat vagy újonnan induló szezon).",
                    color = colors.tertiaryText,
                    fontSize = 11.sp,
                    modifier = Modifier.padding(horizontal = 4.dp)
                )
            } else {
                if (groups.isNotEmpty()) GroupChips(groups, picked) { picked = it }
                HeaderRow(colors)

                StandingGroups.only(rows, picked).forEach { row ->
                    val isHome = isSameTeam(row, homeTeam, homeTeamId)
                    val isAway = !isHome && isSameTeam(row, awayTeam, awayTeamId)
                    StandingLine(row, isHome, isAway, colors)
                }

                Spacer(Modifier.height(8.dp))
                Text(
                    "M: meccs • GY/D/V: győzelem/döntetlen/vereség • Gól: lőtt–kapott • P: pont",
                    color = colors.tertiaryText,
                    fontSize = 9.sp,
                    modifier = Modifier.padding(horizontal = 4.dp)
                )
            }
        }
    }
}

private fun isSameTeam(row: StandingRow, name: String, id: String?): Boolean {
    if (!id.isNullOrBlank() && row.teamId == id) return true
    val a = row.team.trim().lowercase()
    val b = name.trim().lowercase()
    return a.isNotEmpty() && b.isNotEmpty() && (a == b || a.contains(b) || b.contains(a))
}

@Composable
private fun HeaderRow(colors: AppColorScheme) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Spacer(Modifier.width(4.dp + 6.dp))
        Cell("#", 22.dp, colors.tertiaryText, FontWeight.Bold, TextAlign.Start)
        Text(
            "Csapat",
            color = colors.tertiaryText,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.weight(1f)
        )
        Cell("M", 22.dp, colors.tertiaryText, FontWeight.Bold)
        Cell("GY", 22.dp, colors.tertiaryText, FontWeight.Bold)
        Cell("D", 22.dp, colors.tertiaryText, FontWeight.Bold)
        Cell("V", 22.dp, colors.tertiaryText, FontWeight.Bold)
        Cell("Gól", 44.dp, colors.tertiaryText, FontWeight.Bold)
        Cell("P", 28.dp, colors.tertiaryText, FontWeight.Bold)
    }
}

@Composable
private fun StandingLine(
    row: StandingRow,
    isHome: Boolean,
    isAway: Boolean,
    colors: AppColorScheme
) {
    val highlight = when {
        isHome -> HomeHighlight
        isAway -> AwayHighlight
        else -> null
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(highlight?.copy(alpha = 0.12f) ?: Color.Transparent)
            .padding(vertical = 6.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .width(4.dp)
                .height(18.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(zoneColor(row.description))
        )
        Spacer(Modifier.width(6.dp))

        val textColor = highlight ?: colors.primaryText
        val weight = if (highlight != null) FontWeight.ExtraBold else FontWeight.Normal

        Cell(row.position.toString(), 22.dp, textColor, weight, TextAlign.Start)
        Text(
            TeamNames.display(row.team),
            color = textColor,
            fontWeight = weight,
            fontSize = 12.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        Cell(row.played.toString(), 22.dp, textColor, weight)
        Cell(row.won.toString(), 22.dp, textColor, weight)
        Cell(row.drawn.toString(), 22.dp, textColor, weight)
        Cell(row.lost.toString(), 22.dp, textColor, weight)
        Cell("${row.goalsFor}-${row.goalsAgainst}", 44.dp, textColor, weight)
        Cell(row.points.toString(), 28.dp, textColor, FontWeight.ExtraBold)
    }
}

@Composable
private fun Cell(
    text: String,
    width: androidx.compose.ui.unit.Dp,
    color: Color,
    weight: FontWeight,
    align: TextAlign = TextAlign.Center
) {
    Text(
        text,
        color = color,
        fontWeight = weight,
        fontSize = 11.sp,
        textAlign = align,
        maxLines = 1,
        modifier = Modifier.width(width)
    )
}

/** Feljutás / európai kupa = zöld-kék, kiesés = piros. */
private fun zoneColor(description: String?): Color {
    val d = description?.lowercase().orEmpty()
    return when {
        d.contains("relegation") || d.contains("kiesés") -> Color(0xFFDC2626)
        d.contains("champions") || d.contains("promotion") || d.contains("feljut") -> Color(0xFF16A34A)
        d.contains("europa") || d.contains("conference") || d.contains("playoff") ||
            d.contains("play-off") -> Color(0xFF2563EB)
        else -> Color.Transparent
    }
}
