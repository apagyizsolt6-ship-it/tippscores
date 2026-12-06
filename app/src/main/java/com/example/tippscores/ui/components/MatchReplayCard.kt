package com.example.tippscores.ui.components

import androidx.compose.foundation.background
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
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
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
import com.example.tippscores.data.model.MatchEvent
import com.example.tippscores.ui.theme.AppColorScheme
import com.example.tippscores.ui.theme.LocalAppColors
import kotlinx.coroutines.delay
import kotlin.math.ceil
import kotlin.math.max

private val ReplayColor = Color(0xFF7C3AED)

// perc / másodperc a három sebességfokozaton
private val SPEEDS = listOf(4f to "×1", 10f to "×2", 24f to "×4")

/**
 * Gól-visszajátszás: a meccs menetét percről percre végigpörgeti, az állással és az
 * eseményekkel együtt. A kurzor az idővonalon is látszik (cursorChange).
 *
 * @param finalHome / finalAway a hivatalos végeredmény (az eltérés jelzéséhez)
 * @param onCursorChange a visszajátszás aktuális perce (null = nincs aktív visszajátszás)
 */
@Composable
fun MatchReplayCard(
    events: List<MatchEvent>,
    homeTeam: String,
    awayTeam: String,
    status: String,
    isLive: Boolean,
    finalHome: Int?,
    finalAway: Int?,
    onCursorChange: (Float?) -> Unit
) {
    val colors = LocalAppColors.current

    val marks = remember(events, homeTeam, awayTeam) {
        events.mapNotNull { toMark(it, homeTeam, awayTeam) }.sortedBy { it.minute }
    }

    val lastEvent = marks.maxOfOrNull { it.minute } ?: 0f
    val liveMinute = if (isLive) currentMinuteOf(status)?.toFloat() else null
    val maxMinute: Float =
        liveMinute?.let { max(it, lastEvent).coerceAtLeast(1f) }
            ?: max(90f, ceil(lastEvent / 15f) * 15f)

    // null = nincs elindított visszajátszás (a végállapotot mutatjuk)
    var position by remember { mutableStateOf<Float?>(null) }
    var playing by remember { mutableStateOf(false) }
    var speedIndex by remember { mutableIntStateOf(1) }

    val maxNow by rememberUpdatedState(maxMinute)

    LaunchedEffect(position) { onCursorChange(position) }

    LaunchedEffect(playing, speedIndex) {
        if (playing) {
            var current = position ?: 0f
            while (playing) {
                delay(50)
                current += SPEEDS[speedIndex].first * 0.05f
                if (current >= maxNow) {
                    position = maxNow
                    playing = false
                } else {
                    position = current
                }
            }
        }
    }

    val shown = position ?: maxMinute

    val visible = marks.filter { it.minute <= shown }
    val goals = visible.filter { it.mark == Mark.GOAL || it.mark == Mark.OWN_GOAL }

    // Gól a hazai csapatnak: hazai gól vagy a vendég öngólja (és fordítva)
    val homeGoals = goals.count { (it.mark == Mark.GOAL && it.home) || (it.mark == Mark.OWN_GOAL && !it.home) }
    val awayGoals = goals.size - homeGoals

    val atEnd = position == null || shown >= maxMinute
    val mismatch = atEnd && finalHome != null && finalAway != null &&
        !isLive && (homeGoals != finalHome || awayGoals != finalAway)

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = colors.cardBackground,
        border = androidx.compose.foundation.BorderStroke(0.8.dp, colors.divider.copy(alpha = 0.55f))
    ) {
        Column(modifier = Modifier.padding(14.dp)) {

            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "🎬 Visszajátszás",
                    color = colors.primaryText,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 15.sp,
                    modifier = Modifier.weight(1f)
                )
                if (position != null) {
                    Text(
                        "⏹ Vége",
                        color = colors.secondaryText,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.clickable {
                            playing = false
                            position = null
                        }
                    )
                }
            }

            Spacer(Modifier.height(10.dp))

            // Eredményjelző
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    homeTeam,
                    color = colors.primaryText,
                    fontWeight = FontWeight.Bold,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.End,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    "  $homeGoals – $awayGoals  ",
                    color = ReplayColor,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 24.sp
                )
                Text(
                    awayTeam,
                    color = colors.primaryText,
                    fontWeight = FontWeight.Bold,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
            }

            Text(
                if (position == null) "Végállapot" else "${shown.toInt()}. perc",
                color = colors.tertiaryText,
                fontSize = 11.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(Modifier.height(6.dp))

            // Vezérlők
            Row(verticalAlignment = Alignment.CenterVertically) {
                Surface(
                    shape = RoundedCornerShape(50),
                    color = ReplayColor,
                    modifier = Modifier.clickable {
                        if (playing) {
                            playing = false
                        } else {
                            // Ha a végén állunk (vagy még nem indult), elölről kezdjük
                            if (position == null || (position ?: 0f) >= maxMinute) position = 0f
                            playing = true
                        }
                    }
                ) {
                    Text(
                        if (playing) "⏸ Szünet" else if (position == null) "▶ Indítás" else "▶ Folytatás",
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                    )
                }

                Spacer(Modifier.width(10.dp))

                SPEEDS.forEachIndexed { index, (_, label) ->
                    SpeedChip(label, index == speedIndex, colors) { speedIndex = index }
                    Spacer(Modifier.width(6.dp))
                }
            }

            Slider(
                value = shown.coerceIn(0f, maxMinute),
                onValueChange = {
                    playing = false
                    position = it
                },
                valueRange = 0f..maxMinute
            )

            // Az eddigi legutóbbi események (a legfrissebb elöl)
            val recent = visible
                .filter { it.mark != Mark.SUBSTITUTION }
                .takeLast(4)
                .reversed()

            if (recent.isEmpty()) {
                Text(
                    if (position == null) "Indítsd el a visszajátszást, vagy húzd a csúszkát egy percre."
                    else "Még nem történt esemény.",
                    color = colors.tertiaryText,
                    fontSize = 11.sp
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    recent.forEachIndexed { index, mark ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                "${mark.minute.toInt()}'",
                                color = colors.tertiaryText,
                                fontSize = 11.sp,
                                modifier = Modifier.width(34.dp)
                            )
                            Text(mark.label, fontSize = 13.sp)
                            Spacer(Modifier.width(6.dp))
                            Text(
                                mark.player.ifBlank { if (mark.home) homeTeam else awayTeam } +
                                    "  (" + (if (mark.home) homeTeam else awayTeam) + ")",
                                color = if (index == 0) colors.primaryText else colors.secondaryText,
                                fontWeight = if (index == 0) FontWeight.Bold else FontWeight.Normal,
                                fontSize = 12.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }

            if (mismatch) {
                Spacer(Modifier.height(6.dp))
                Text(
                    "Az állás az események alapján számolt, eltérhet a hivatalos végeredménytől " +
                        "($finalHome – $finalAway).",
                    color = colors.tertiaryText,
                    fontSize = 9.sp
                )
            }
        }
    }
}

@Composable
private fun SpeedChip(label: String, selected: Boolean, colors: AppColorScheme, onClick: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(50),
        color = if (selected) ReplayColor.copy(alpha = 0.18f) else colors.divider,
        modifier = Modifier.clickable(onClick = onClick)
    ) {
        Text(
            label,
            color = if (selected) ReplayColor else colors.secondaryText,
            fontWeight = FontWeight.Bold,
            fontSize = 11.sp,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
        )
    }
}
