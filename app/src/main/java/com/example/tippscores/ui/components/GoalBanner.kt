package com.example.tippscores.ui.components

import com.example.tippscores.data.localization.TeamNames
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.tippscores.data.model.GoalEvent
import com.example.tippscores.notifications.GoalFeedback
import com.example.tippscores.notifications.SpeechCommentator
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collectLatest

/**
 * Az app tetején megjelenő, animált "GÓÓÓL!" sáv. Megjelenéskor a telefon
 * rezeg is. Koppintásra megnyitja az adott meccset, 6 mp után magától eltűnik.
 */
@Composable
fun GoalBannerHost(
    events: Flow<GoalEvent>,
    onOpenMatch: (GoalEvent) -> Unit
) {
    val context = LocalContext.current
    var current by remember { mutableStateOf<GoalEvent?>(null) }
    var visible by remember { mutableStateOf(false) }

    LaunchedEffect(events) {
        events.collectLatest { event ->
            // Visszavont gól: a beállítás szerint (alapból be van kapcsolva)
            if (event.cancelled && !com.example.tippscores.data.local.ApiPreferences(context).notifyGoalCancelled) {
                return@collectLatest
            }
            current = event
            visible = true
            GoalFeedback.vibrate(context)
            SpeechCommentator.speakIfEnabled(
                context,
                if (event.cancelled) {
                    "Az állás módosult! " + TeamNames.display(event.homeTeam) + " " + TeamNames.display(event.awayTeam) +
                        " " + event.homeScore + "-" + event.awayScore
                } else SpeechCommentator.goalSpeech(
                    minute = SpeechCommentator.minuteOf(event.status),
                    home = TeamNames.display(event.homeTeam),
                    away = TeamNames.display(event.awayTeam),
                    homeScore = event.homeScore,
                    awayScore = event.awayScore
                ),
                background = false
            )
            delay(6000)
            visible = false
        }
    }

    Box(modifier = Modifier.fillMaxWidth()) {
        AnimatedVisibility(
            visible = visible,
            enter = slideInVertically(initialOffsetY = { -it }, animationSpec = tween(350)) + fadeIn(tween(250)),
            exit = slideOutVertically(targetOffsetY = { -it }, animationSpec = tween(300)) + fadeOut(tween(250)),
            modifier = Modifier.align(Alignment.TopCenter)
        ) {
            current?.let { event ->
                GoalBannerCard(event) {
                    visible = false
                    onOpenMatch(event)
                }
            }
        }
    }
}

@Composable
private fun GoalBannerCard(
    event: GoalEvent,
    onClick: () -> Unit
) {
    val pulse = rememberInfiniteTransition(label = "goalPulse")
    val scale by pulse.animateFloat(
        initialValue = 1f,
        targetValue = 1.4f,
        animationSpec = infiniteRepeatable(
            animation = tween(450),
            repeatMode = RepeatMode.Reverse
        ),
        label = "goalBall"
    )

    Row(
        modifier = Modifier
            .statusBarsPadding()
            .padding(horizontal = 10.dp, vertical = 8.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(
                Brush.horizontalGradient(
                    if (event.cancelled) listOf(Color(0xFFB91C1C), Color(0xFFEF4444))
                    else listOf(Color(0xFF15803D), Color(0xFF22C55E))
                )
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            if (event.cancelled) "❌" else "⚽",
            fontSize = 30.sp,
            modifier = Modifier.scale(scale)
        )

        Spacer(Modifier.width(12.dp))

        Column(modifier = Modifier.weight(1f)) {
            Text(
                if (event.cancelled) "Állás módosult: ${TeamNames.display(event.scorerTeam)} (gól visszavonva vagy javítva)"
                else "GÓÓÓL! ${TeamNames.display(event.scorerTeam)}",
                color = Color.White,
                fontWeight = FontWeight.ExtraBold,
                fontSize = 16.sp,
                maxLines = 1
            )
            Text(
                "${TeamNames.display(event.homeTeam)} ${event.homeScore} – ${event.awayScore} ${TeamNames.display(event.awayTeam)}" +
                    event.status.takeIf { it.isNotBlank() }?.let { "  •  $it" }.orEmpty(),
                color = Color.White.copy(alpha = 0.92f),
                fontSize = 12.sp,
                maxLines = 1
            )
        }
    }
}
