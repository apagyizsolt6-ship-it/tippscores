package com.example.tippscores.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.tippscores.data.model.Match
import com.example.tippscores.data.model.MatchDetails
import com.example.tippscores.domain.AddedTime
import com.example.tippscores.domain.LiveModel

private val AT_AMBER = Color(0xFFF59E0B)

/** A státuszból: „90+3” → 3 eltelt ráadásperc, különben null. */
private fun elapsedExtra(status: String): Int? = status.trim().removeSuffix("'").substringAfter('+', "").toIntOrNull()

/** A félidők vége felé (40–45+, 85–90+) érdemes mutatni. */
fun addedTimeRelevant(match: Match): Boolean {
    val m = LiveModel.parseMinute(match.status) ?: return false
    return m in 40..60 && (m <= 45 || AddedTime.inStoppage(match.status)) || m >= 85
}

/** Sáv a meccsoldal tetején: a kiírt hosszabbítás és hogy mennyi van hátra, vagy becslés a félidő eseményeiből. */
@Composable
fun AddedTimeBanner(match: Match, details: MatchDetails?) {
    val minute = LiveModel.parseMinute(match.status)
    val half = AddedTime.halfOf(if (minute != null && minute > 45 && !match.status.trim().startsWith("45")) minute else 45)
    val official = AddedTime.get(match.id, if (half == 2) 90 else 45)
    val extra = elapsedExtra(match.status)
    val title: String
    val sub: String
    var progress: Float? = null
    if (official != null) {
        title = "⏱ Hosszabbítás: +${official.minutes} perc"
        sub = if (extra != null) {
            val left = (official.minutes - extra).coerceAtLeast(0)
            progress = (extra.toFloat() / official.minutes).coerceIn(0f, 1f)
            "Eltelt $extra perc · " + if (left > 0) "kb. $left perc van hátra" else "bármikor lefújhatják"
        } else "A játékvezető kiírta, a félidő végén jön."
    } else {
        // becslés a félidő eseményeiből
        var goals = 0; var subs = 0; var cards = 0; var reds = 0; var vars = 0
        details?.events?.forEach { e ->
            val mk = toMark(e, match.homeTeam, match.awayTeam)
            val txt = "${e.type} ${e.detail.orEmpty()}".lowercase()
            val min = mk?.minute ?: e.minute.substringBefore('+').filter { it.isDigit() }.toFloatOrNull() ?: return@forEach
            val inHalf = if (half == 1) min <= 45.99f else min > 45.99f
            if (!inHalf) return@forEach
            if (Regex("""\bvar\b""").containsMatchIn(txt)) vars++
            when (mk?.mark) {
                Mark.GOAL, Mark.OWN_GOAL -> goals++
                Mark.SUBSTITUTION -> subs++
                Mark.YELLOW -> cards++
                Mark.RED -> reds++
                else -> {}
            }
        }
        val (a, b) = AddedTime.estimate(half, goals, subs, cards, reds, vars)
        title = "⏱ Várható hosszabbítás: ≈ +$a–$b perc"
        val parts = listOfNotNull(
            goals.takeIf { it > 0 }?.let { "$it gól" }, subs.takeIf { it > 0 }?.let { "$it csere" },
            (cards + reds).takeIf { it > 0 }?.let { "${cards + reds} lap" }, vars.takeIf { it > 0 }?.let { "$it VAR" }
        )
        sub = "Becslés, még nincs kiírva" + (if (parts.isEmpty()) "" else ": " + parts.joinToString(", ") + " ebben a félidőben") +
            (if (extra != null) " · eltelt $extra perc" else "")
        if (extra != null) progress = (extra.toFloat() / b).coerceIn(0f, 1f)
    }
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp).clip(RoundedCornerShape(16.dp))
            .background(AT_AMBER.copy(alpha = 0.14f)).padding(horizontal = 14.dp, vertical = 10.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, color = AT_AMBER, fontSize = 15.sp, fontWeight = FontWeight.Black, modifier = Modifier.weight(1f))
            Text(if (official != null) "hivatalos" else "becslés", color = AT_AMBER.copy(alpha = 0.8f), fontSize = 10.sp, fontWeight = FontWeight.Bold)
        }
        Text(sub, color = AT_AMBER.copy(alpha = 0.9f), fontSize = 12.sp)
        progress?.let { p ->
            Spacer(Modifier.height(6.dp))
            Box(Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)).background(AT_AMBER.copy(alpha = 0.2f))) {
                Box(Modifier.fillMaxWidth(p).fillMaxHeight().background(AT_AMBER))
            }
        }
    }
}
