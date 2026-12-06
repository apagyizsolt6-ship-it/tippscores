package com.example.tippscores.ui.components

import com.example.tippscores.ui.theme.ThemeSettings
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.tippscores.data.model.MatchEvent
import com.example.tippscores.ui.theme.LocalAppColors
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min

private val ProgressColor: Color get() = ThemeSettings.accent
private val MarkerSlot = 17.dp
private const val MAX_STACK = 3

internal enum class Mark { GOAL, OWN_GOAL, YELLOW, RED, SUBSTITUTION }

internal class TimelineMark(
    val minute: Float,
    val mark: Mark,
    val home: Boolean,
    val label: String,
    val player: String = ""
)

/**
 * Vízszintes idővonal a meccs menetéről: fent a hazai, lent a vendég csapat
 * eseményei (gól, öngól, lap, csere) a játékperc szerinti helyükön, a félidővel
 * és – élő meccsnél – az aktuális perccel.
 */
@Composable
fun MatchTimelineBar(
    events: List<MatchEvent>,
    homeTeam: String,
    awayTeam: String,
    status: String,
    isLive: Boolean,
    isFinished: Boolean,
    // Visszajátszás kurzora (perc); null = nincs
    cursorMinute: Float? = null
) {
    val colors = LocalAppColors.current

    val marks = events.mapNotNull { toMark(it, homeTeam, awayTeam) }
    val lastEventMinute = marks.maxOfOrNull { it.minute } ?: 0f
    val currentMinute = if (isLive) currentMinuteOf(status) else null

    val axisMax = max(
        90,
        (ceil(max(lastEventMinute, (currentMinute ?: 0).toFloat()) / 15f).toInt()) * 15
    ).toFloat()

    val progressMinute: Float = when {
        isFinished -> axisMax
        currentMinute != null -> currentMinute.toFloat()
        else -> 0f
    }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = colors.cardBackground,
        border = androidx.compose.foundation.BorderStroke(0.8.dp, colors.divider.copy(alpha = 0.55f))
    ) {
        Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 14.dp)) {

            Text(
                "A meccs menete",
                color = colors.primaryText,
                fontWeight = FontWeight.ExtraBold,
                fontSize = 15.sp
            )

            Spacer(Modifier.height(4.dp))

            Row {
                Text(
                    "▲ $homeTeam",
                    color = colors.secondaryText,
                    fontSize = 10.sp,
                    modifier = Modifier.weight(1f),
                    maxLines = 1
                )
                Text(
                    "▼ $awayTeam",
                    color = colors.secondaryText,
                    fontSize = 10.sp,
                    maxLines = 1
                )
            }

            Spacer(Modifier.height(6.dp))

            BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {

                val usable: Dp = maxWidth - 20.dp
                val perMinute: Dp = usable / axisMax

                fun xOf(minute: Float): Dp = 10.dp + perMinute * minute.coerceIn(0f, axisMax)

                val topArea = MarkerSlot * MAX_STACK
                val axisHeight = 6.dp
                val axisTop = topArea + 4.dp
                val bottomStart = axisTop + axisHeight + 4.dp
                val totalHeight = bottomStart + MarkerSlot * MAX_STACK + 18.dp

                Box(modifier = Modifier.fillMaxWidth().height(totalHeight)) {

                    // Tengely
                    Box(
                        modifier = Modifier
                            .offset(x = 10.dp, y = axisTop)
                            .width(usable)
                            .height(axisHeight)
                            .clip(RoundedCornerShape(3.dp))
                            .background(colors.divider)
                    )

                    // Előrehaladás
                    Box(
                        modifier = Modifier
                            .offset(x = 10.dp, y = axisTop)
                            .width(perMinute * progressMinute.coerceIn(0f, axisMax))
                            .height(axisHeight)
                            .clip(RoundedCornerShape(3.dp))
                            .background(ProgressColor.copy(alpha = if (isFinished) 0.45f else 0.9f))
                    )

                    // Félidő jelölő
                    Box(
                        modifier = Modifier
                            .offset(x = xOf(45f) - 1.dp, y = axisTop - 4.dp)
                            .width(2.dp)
                            .height(axisHeight + 8.dp)
                            .background(colors.tertiaryText)
                    )

                    // Skála-feliratok
                    val ticks = buildList {
                        add(0f to "0'")
                        add(45f to "FÉL")
                        add(90f to "90'")
                        if (axisMax > 90f) add(axisMax to "${axisMax.toInt()}'")
                    }
                    ticks.forEach { (minute, label) ->
                        Text(
                            label,
                            color = colors.tertiaryText,
                            fontSize = 9.sp,
                            modifier = Modifier.offset(
                                x = xOf(minute) - 10.dp,
                                y = totalHeight - 14.dp
                            )
                        )
                    }

                    // Aktuális perc jelölő (élő meccs)
                    if (currentMinute != null) {
                        Box(
                            modifier = Modifier
                                .offset(x = xOf(currentMinute.toFloat()) - 1.dp, y = axisTop - 8.dp)
                                .width(2.dp)
                                .height(axisHeight + 16.dp)
                                .background(Color(0xFFDC2626))
                        )
                    }

                    // Visszajátszás kurzora
                    if (cursorMinute != null) {
                        Box(
                            modifier = Modifier
                                .offset(x = xOf(cursorMinute) - 1.dp, y = axisTop - 10.dp)
                                .width(3.dp)
                                .height(axisHeight + 20.dp)
                                .clip(RoundedCornerShape(2.dp))
                                .background(Color(0xFF7C3AED))
                        )
                    }

                    // Események: a közeli jelölők egymás fölé / alá kerülnek
                    listOf(true, false).forEach { homeSide ->
                        val side = marks.filter { it.home == homeSide }.sortedBy { it.minute }
                        val placed = mutableListOf<Pair<Dp, Int>>()

                        side.forEach { mark ->
                            val x = xOf(mark.minute)
                            val level = (0 until MAX_STACK).firstOrNull { candidate ->
                                placed.none { (px, pl) -> pl == candidate && (x - px).value in -15f..15f }
                            } ?: (MAX_STACK - 1)
                            placed += x to level

                            val y = if (homeSide) {
                                axisTop - 4.dp - MarkerSlot * (level + 1)
                            } else {
                                bottomStart + MarkerSlot * level
                            }

                            Text(
                                mark.label,
                                fontSize = if (mark.mark == Mark.SUBSTITUTION) 10.sp else 14.sp,
                                modifier = Modifier.offset(x = x - 8.dp, y = y)
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(4.dp))
            Text(
                "⚽ gól   🟨 sárga   🟥 piros   🔄 csere" +
                    (if (isLive) "   | piros vonal: most" else ""),
                color = colors.tertiaryText,
                fontSize = 9.sp
            )
        }
    }
}

private val minuteRegex = Regex("""(\d{1,3})(?:\s*\+\s*(\d{1,2}))?""")

private fun minuteValue(raw: String): Float? {
    val m = minuteRegex.find(raw) ?: return null
    val base = m.groupValues[1].toIntOrNull() ?: return null
    val extra = m.groupValues[2].toIntOrNull() ?: 0
    return base + min(extra, 8) / 4f
}

internal fun currentMinuteOf(status: String): Int? {
    val s = status.trim().uppercase()
    if (s == "HT" || s.contains("SZÜNET") || s.contains("HALF")) return 45
    return minuteRegex.find(s)?.groupValues?.get(1)?.toIntOrNull()
}

internal fun toMark(event: MatchEvent, homeTeam: String, awayTeam: String): TimelineMark? {
    val text = "${event.type} ${event.detail.orEmpty()}".lowercase()
    val minute = minuteValue(event.minute) ?: return null

    val isPenalty = text.contains("pen") || text.contains("tizenegyes")
    val isMissed = text.contains("miss") || text.contains("kihagy") ||
        text.contains("saved") || text.contains("véd")

    // A VAR által törölt gólt nem számoljuk
    if (text.contains("törölve") && !text.contains("sárga") && !text.contains("piros")) return null

    val (mark, label) = when {
        Regex("""\bvar\b""").containsMatchIn(text) -> return null
        text.contains("own") || text.contains("öngól") -> Mark.OWN_GOAL to "⚽"
        (text.contains("yellow") && text.contains("red")) || text.contains("második sárga") ->
            Mark.RED to "🟥"
        text.contains("sárga") || text.contains("yellow") -> Mark.YELLOW to "🟨"
        text.contains("piros") || text.contains("red") -> Mark.RED to "🟥"
        isPenalty && isMissed -> return null
        text.contains("gól") || text.contains("goal") || isPenalty -> Mark.GOAL to "⚽"
        text.contains("csere") || text.contains("sub") -> Mark.SUBSTITUTION to "🔄"
        else -> return null
    }

    return TimelineMark(minute, mark, isHomeTeam(event.team, homeTeam, awayTeam), label, event.player)
}

private fun isHomeTeam(team: String, homeTeam: String, awayTeam: String): Boolean {
    val t = team.trim().lowercase()
    val home = homeTeam.trim().lowercase()
    val away = awayTeam.trim().lowercase()
    return when {
        t == "home" -> true
        t == "away" -> false
        t == home -> true
        t == away -> false
        home.isNotEmpty() && (t.contains(home) || home.contains(t)) -> true
        away.isNotEmpty() && (t.contains(away) || away.contains(t)) -> false
        else -> true
    }
}
