package com.example.tippscores.ui.components

import com.example.tippscores.data.localization.TeamNames
import com.example.tippscores.ui.theme.ThemeSettings
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.Star
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.tippscores.data.model.Match
import com.example.tippscores.ui.theme.LocalAppColors
import kotlinx.coroutines.launch

@Composable
fun MatchRow(
    match: Match,
    onMatchClick: (String) -> Unit,
    onToggleFavorite: (String) -> Unit,
    onToggleFollowTeam: (String) -> Unit,
    extras: RowExtras = RowExtras(),
    actions: RowActions = RowActions()
) {
    StyleFx(match, "classic") { MatchRowBody(match, onMatchClick, onToggleFavorite, onToggleFollowTeam, extras, actions) }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MatchRowBody(
    match: Match,
    onMatchClick: (String) -> Unit,
    onToggleFavorite: (String) -> Unit,
    onToggleFollowTeam: (String) -> Unit,
    extras: RowExtras,
    actions: RowActions
) {

    val colors = LocalAppColors.current
    var menuOpen by remember { mutableStateOf(false) }
    var slipOpen by remember { mutableStateOf(false) }
    val liveColor = ThemeSettings.liveColor
    // Gól utáni zöld pulzálás: 0 = most esett, 1 = vége. Ha a sor görgetéssel visszatér, folytatja.
    val goalPulse = remember(match.id) {
        val elapsed = GoalPulseMemory.elapsedMs(match.id)
        Animatable(if (elapsed < GOAL_PULSE_MS) elapsed / GOAL_PULSE_MS.toFloat() else 1f)
    }
    // Ki szerzett gólt (1 = hazai, 2 = vendég): a „GÓL" jelzés a pulzálás teljes ideje alatt látszik
    var scorerSide by remember(match.id) {
        mutableStateOf(if (GoalPulseMemory.elapsedMs(match.id) < GOAL_PULSE_MS) GoalPulseMemory.side(match.id) else 0)
    }
    LaunchedEffect(match.id) {
        val v = goalPulse.value
        if (v < 1f) {
            goalPulse.animateTo(1f, tween(((1f - v) * GOAL_PULSE_MS).toInt().coerceAtLeast(1), easing = LinearEasing))
        }
        scorerSide = 0
    }
    val compact = extras.compact
    val finishedNow = !match.isLive && match.status.trim().uppercase() in setOf("FT", "AET", "PEN", "AP", "FINISHED")
    val showOdds = extras.odds != null && !match.isLive && !finishedNow
    val hasIcons = match.hasVideoHighlight || (match.tipPrediction != null && match.tipConfidence != null)

    val status =
        translateStatus(
            match.status,
            match.isLive
        )

    val statusColor =
        when {

            match.isLive ->
                Color.White

            match.status.uppercase() == "FT" ->
                Color(0xFF16A34A)

            match.status.uppercase() == "AET" ->
                Color(0xFFEA580C)

            else ->
                colors.secondaryText
        }

    Surface(
        modifier =
            Modifier
                .fillMaxWidth()
                .combinedClickable(
                    onClick = { onMatchClick(match.id) },
                    onLongClick = { menuOpen = true }
                ),

        color =
            if (match.isLive && ThemeSettings.liveFrameColor != null)
                liveColor.copy(alpha = if (colors.cardBackground.luminance() < 0.5f) 0.16f else 0.07f)
                    .compositeOver(colors.cardBackground)
            else
                colors.cardBackground
    ) {

        Column(modifier = Modifier.liveRowAccent(match.isLive && ThemeSettings.liveFrameColor != null, liveColor).frameRowAccent(if (match.isLive && ThemeSettings.liveFrameColor != null) null else ThemeSettings.frameColor).goalPulseFrame(goalPulse.asState())) {

            Row(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .padding(
                            horizontal = 12.dp,
                            vertical = if (compact) 3.dp else 8.dp
                        ),

                verticalAlignment =
                    Alignment.CenterVertically
            ) {

                // ==================================================
                // CSILLAG + STÁTUSZ
                // ==================================================

                Column(
                    modifier =
                        Modifier.width(48.dp),

                    horizontalAlignment =
                        Alignment.CenterHorizontally
                ) {

                    val starScale = remember { Animatable(1f) }
                    val bounceScope = rememberCoroutineScope()

                    Box(
                        modifier =
                            Modifier
                                .size(32.dp)
                                .clickable {
                                    onToggleFavorite(match.id)
                                    bounceScope.launch {
                                        starScale.snapTo(1f)
                                        starScale.animateTo(
                                            1.4f,
                                            animationSpec = spring(
                                                dampingRatio = Spring.DampingRatioMediumBouncy,
                                                stiffness = Spring.StiffnessHigh
                                            )
                                        )
                                        starScale.animateTo(
                                            1f,
                                            animationSpec = spring(
                                                dampingRatio = Spring.DampingRatioMediumBouncy,
                                                stiffness = Spring.StiffnessMedium
                                            )
                                        )
                                    }
                                },

                        contentAlignment =
                            Alignment.Center
                    ) {

                        Icon(
                            imageVector =
                                if (match.isFavorite)
                                    Icons.Filled.Star
                                else
                                    Icons.Outlined.Star,

                            contentDescription =
                                "Kedvenc",

                            tint =
                                if (match.isFavorite)
                                    Color(0xFFF59E0B)
                                else
                                    colors.tertiaryText,

                            modifier =
                                Modifier
                                    .size(18.dp)
                                    .scale(starScale.value)
                        )
                    }

                    Spacer(
                        modifier =
                            Modifier.height(3.dp)
                    )

                    Surface(
                        shape =
                            RoundedCornerShape(9.dp),

                        color =
                            if (match.isLive)
                                liveColor
                            else
                                colors.statusChipBackground
                    ) {

                        Text(
                            text = status,

                            color =
                                statusColor,

                            fontSize = 10.sp,

                            fontWeight =
                                if (match.isLive)
                                    FontWeight.Bold
                                else
                                    FontWeight.Medium,

                            modifier =
                                Modifier.padding(
                                    horizontal = 5.dp,
                                    vertical = 2.dp
                                )
                        )
                    }

                    extras.minutesToStart?.let { minutes ->
                        RowCountdown(minutes, colors)
                    }
                    if (extras.marks.any && !compact) {
                        Spacer(modifier = Modifier.height(2.dp))
                        RowBadges(
                            extras.marks,
                            onSlipClick = if (extras.marks.legs.isNotEmpty()) {
                                { slipOpen = true }
                            } else {
                                null
                            }
                        )
                    }
                }

                Spacer(
                    modifier =
                        Modifier.width(8.dp)
                )

                // ==================================================
                // CSAPATOK
                // ==================================================

                Column(
                    modifier =
                        Modifier.weight(1f)
                ) {

                    extras.leagueLabel?.let { label ->
                        Text(
                            text = label,
                            color = colors.tertiaryText,
                            fontSize = 9.sp,
                            maxLines = 1
                        )
                    }

                    TeamItem(
                        name =
                            match.homeTeam,

                        country =
                            match.leagueCountry,

                        teamId =
                            match.homeTeamId,

                        logoUrl =
                            match.homeTeamLogo,

                        justScored =
                            scorerSide == 1,

                        isFollowed =
                            match.isHomeTeamFollowed,

                        showForm = !compact,

                        textColor =
                            colors.primaryText,

                        onToggleFollow = {
                            onToggleFollowTeam(match.homeTeam)
                        }
                    )

                    Spacer(
                        modifier =
                            Modifier.height(if (compact) 2.dp else 5.dp)
                    )

                    TeamItem(
                        name =
                            match.awayTeam,

                        country =
                            match.leagueCountry,

                        teamId =
                            match.awayTeamId,

                        logoUrl =
                            match.awayTeamLogo,

                        justScored =
                            scorerSide == 2,

                        isFollowed =
                            match.isAwayTeamFollowed,

                        showForm = !compact,

                        textColor =
                            colors.primaryText,

                        onToggleFollow = {
                            onToggleFollowTeam(match.awayTeam)
                        }
                    )

                    // Várható szöglet / lap (a letöltött bajnoki statisztikából) a még el nem kezdődött meccseknél
                    if (!compact && !match.isLive && !finishedNow &&
                        com.example.tippscores.data.local.UiLayout.visible(com.example.tippscores.data.local.UiLayout.ROW_FORECAST)
                    ) {
                        val forecast = remember(match.id, com.example.tippscores.domain.TeamStatPriors.loaded) {
                            com.example.tippscores.domain.CountForecast.text(match)
                        }
                        if (forecast != null) {
                            Text(
                                text = forecast,
                                modifier = Modifier.padding(top = 3.dp),
                                color = colors.tertiaryText,
                                fontSize = 10.sp,
                                maxLines = 1
                            )
                        }
                    }
                }

                Spacer(
                    modifier =
                        Modifier.width(8.dp)
                )

                // ==================================================
                // EREDMÉNY
                // ==================================================

                val hs = match.homeScore
                val aws = match.awayScore
                val settled = finishedNow && hs != null && aws != null && hs != aws
                val homeColor =
                    if (match.isLive) liveColor
                    else if (settled && hs!! < aws!!) colors.tertiaryText
                    else colors.primaryText
                val awayColor =
                    if (match.isLive) liveColor
                    else if (settled && aws!! < hs!!) colors.tertiaryText
                    else colors.primaryText

                // Gól-pillanat: csak élő meccsnél, és csak ha az állás a megjelenés után változik.
                val scorePop = remember { Animatable(1f) }
                val seenScore = remember { intArrayOf(hs ?: -1, aws ?: -1) }
                LaunchedEffect(hs, aws) {
                    val h = hs ?: -1
                    val a2 = aws ?: -1
                    val homeUp = h > seenScore[0] && seenScore[0] >= 0
                    val changed = h != seenScore[0] || a2 != seenScore[1]
                    val scored = h.coerceAtLeast(0) + a2.coerceAtLeast(0) >
                        seenScore[0].coerceAtLeast(0) + seenScore[1].coerceAtLeast(0)
                    seenScore[0] = h
                    seenScore[1] = a2
                    if (changed && match.isLive) {
                        scorePop.snapTo(1f)
                        if (scored) {
                            val side = if (homeUp) 1 else 2
                            GoalPulseMemory.mark(match.id, side)
                            scorerSide = side
                            goalPulse.snapTo(0f)
                        }
                        scorePop.animateTo(1.4f, tween(120))
                        scorePop.animateTo(1f, spring(dampingRatio = Spring.DampingRatioMediumBouncy))
                        if (scored) {
                            goalPulse.animateTo(1f, tween(GOAL_PULSE_MS.toInt(), easing = LinearEasing))
                            scorerSide = 0
                        }
                    }
                }
                val popModifier = Modifier.graphicsLayer {
                    scaleX = scorePop.value
                    scaleY = scorePop.value
                    transformOrigin = TransformOrigin(1f, 0.5f)
                }

                Column(
                    modifier =
                        Modifier.width(30.dp),

                    horizontalAlignment =
                        Alignment.End
                ) {

                    Text(
                        text =
                            match.homeScore
                                ?.toString()
                                ?: "-",

                        modifier = popModifier,

                        color = homeColor,

                        fontSize = 15.sp,

                        fontWeight =
                            FontWeight.ExtraBold
                    )

                    Spacer(
                        modifier =
                            Modifier.height(4.dp)
                    )

                    Text(
                        text =
                            match.awayScore
                                ?.toString()
                                ?: "-",

                        modifier = popModifier,

                        color = awayColor,

                        fontSize = 15.sp,

                        fontWeight =
                            FontWeight.ExtraBold
                    )
                }

                if (showOdds) {
                    Spacer(modifier = Modifier.width(8.dp))
                    extras.odds?.let { o ->
                        val rowContext = androidx.compose.ui.platform.LocalContext.current
                        val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current
                        // Koppintás: a meccs Szorzók füle; hosszú nyomás egy szorzón: egyből a szelvényre
                        RowOddsCells(
                            odds = o,
                            colors = colors,
                            move = extras.oddsMove,
                            edge = extras.edge,
                            onClick = {
                                com.example.tippscores.ui.screens.DetailTabRequest.pending =
                                    com.example.tippscores.ui.screens.DetailTabRequest.ODDS
                                onMatchClick(match.id)
                            },
                            onLongClick = { index ->
                                val name = listOf("Hazai", "Döntetlen", "Vendég")[index]
                                val value = listOf(o.home, o.draw, o.away)[index]
                                actions.onAddLeg(match, name, value)
                                haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress)
                                android.widget.Toast.makeText(
                                    rowContext,
                                    "🎟 $name ${String.format(java.util.Locale.US, "%.2f", value)} a szelvényre került",
                                    android.widget.Toast.LENGTH_SHORT
                                ).show()
                            }
                        )
                    }
                }

                if (hasIcons) {
                Spacer(
                    modifier =
                        Modifier.width(10.dp)
                )

                // ==================================================
                // EXTRA IKONOK
                // ==================================================

                Column(
                    modifier =
                        Modifier.width(28.dp),

                    horizontalAlignment =
                        Alignment.CenterHorizontally,

                    verticalArrangement =
                        Arrangement.Center
                ) {

                    if (match.hasVideoHighlight) {

                        Icon(
                            imageVector =
                                Icons.Filled.PlayArrow,

                            contentDescription =
                                "Videó",

                            tint =
                                ThemeSettings.accent,

                            modifier =
                                Modifier.size(20.dp)
                        )
                    }

                    if (
                        match.tipPrediction != null &&
                        match.tipConfidence != null
                    ) {

                        Surface(
                            modifier =
                                Modifier.padding(
                                    top = 3.dp
                                ),

                            shape =
                                RoundedCornerShape(8.dp),

                            color =
                                Color(0xFFDCFCE7)
                        ) {

                            Text(
                                text =
                                    "${match.tipConfidence}%",

                                color =
                                    Color(0xFF166534),

                                fontSize = 8.sp,

                                fontWeight =
                                    FontWeight.Bold,

                                modifier =
                                    Modifier.padding(
                                        horizontal = 3.dp,
                                        vertical = 1.dp
                                    )
                            )
                        }
                    }
                }
                }
            }

            if (slipOpen) {
                RowSlipDialog(
                    match = match,
                    marks = extras.marks,
                    colors = colors,
                    onDismiss = { slipOpen = false }
                )
            }

            MatchQuickMenu(
                expanded = menuOpen,
                onDismiss = { menuOpen = false },
                match = match,
                extras = extras,
                actions = actions,
                onOpen = { onMatchClick(match.id) },
                onToggleFavorite = { onToggleFavorite(match.id) }
            )

            HorizontalDivider(
                modifier =
                    Modifier.padding(
                        horizontal = 10.dp
                    ),

                thickness = 0.5.dp,

                color =
                    colors.divider
            )
        }
    }
}

/** A csapat utolsó 5 meccsének formája apró színes pontokkal, és a 3+ meccses sorozat jelzése. */
@Composable
private fun FormDots(team: String) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val form = com.example.tippscores.data.local.TeamFormStore.formOf(context, team)
    if (form.isEmpty()) return

    Spacer(modifier = Modifier.width(6.dp))

    form.forEach { letter ->
        val color = when (letter) {
            'W' -> Color(0xFF16A34A)
            'L' -> Color(0xFFDC2626)
            else -> Color(0xFF94A3B8)
        }
        Surface(
            modifier = Modifier.size(6.dp),
            shape = androidx.compose.foundation.shape.CircleShape,
            color = color
        ) {}
        Spacer(modifier = Modifier.width(2.dp))
    }

    val streak = com.example.tippscores.data.local.TeamFormStore.streak(form)
    if (streak >= 3) {
        Text(text = "🔥$streak", fontSize = 9.sp)
    } else if (streak <= -3) {
        Text(text = "❄${-streak}", fontSize = 9.sp)
    }
}

@Composable
private fun TeamItem(
    name: String,
    logoUrl: String,
    country: String = "",
    teamId: String? = null,
    textColor: Color,
    justScored: Boolean = false,
    isFollowed: Boolean = false,
    showForm: Boolean = true,
    onToggleFollow: () -> Unit = {}
) {

    Row(
        verticalAlignment =
            Alignment.CenterVertically,

        modifier =
            Modifier.clickable(onClick = onToggleFollow)
    ) {

        TeamBadge(name = name, logoUrl = logoUrl, size = 22.dp, country = country, teamId = teamId)

        Spacer(
            modifier =
                Modifier.width(8.dp)
        )

        if (isFollowed) {

            Text(
                text = "● ",
                color = ThemeSettings.accent,
                fontSize = 10.sp
            )
        }

        Text(
            text = TeamNames.display(name),

            color =
                if (isFollowed) ThemeSettings.accent else textColor,

            fontSize = 13.sp,

            fontWeight =
                FontWeight.SemiBold,

            maxLines = 1
        )

        if (showForm) {
            FormDots(name)
        }

        if (justScored) {

            Spacer(
                modifier =
                    Modifier.width(6.dp)
            )

            GoalFlashBadge()
        }
    }
}

// ================================================================
// „GÓL" VILLOGÓ JELZÉS (a gól utáni ~25 másodpercben, a zöld pulzálással együtt)
// ================================================================

@Composable
private fun GoalFlashBadge() {

    val infiniteTransition =
        rememberInfiniteTransition(
            label = "goalFlash"
        )

    val flashAlpha by
        infiniteTransition.animateFloat(
            initialValue = 1f,
            targetValue = 0.3f,
            animationSpec =
                infiniteRepeatable(
                    animation =
                        tween(
                            durationMillis = 550,
                            easing = LinearEasing
                        ),
                    repeatMode =
                        RepeatMode.Reverse
                ),
            label = "goalFlashAlpha"
        )

    Surface(
        shape =
            RoundedCornerShape(5.dp),

        color =
            Color(0xFF16A34A).copy(
                alpha = flashAlpha
            )
    ) {

        Text(
            text =
                "GÓL",

            color =
                Color.White.copy(
                    alpha = flashAlpha
                ),

            fontSize = 8.sp,

            fontWeight =
                FontWeight.ExtraBold,

            modifier =
                Modifier.padding(
                    horizontal = 5.dp,
                    vertical = 2.dp
                )
        )
    }
}

private val LIVE_MINUTE_REGEX = Regex("^\\d{1,3}'$")

private fun translateStatus(
    rawStatus: String,
    isLive: Boolean
): String {

    if (isLive) {

        return when {

            rawStatus.matches(LIVE_MINUTE_REGEX) ->
                rawStatus

            rawStatus.equals(
                "HT",
                ignoreCase = true
            ) ->
                "SZÜNET"

            rawStatus.equals(
                "1H",
                ignoreCase = true
            ) ->
                "ÉLŐ"

            rawStatus.equals(
                "2H",
                ignoreCase = true
            ) ->
                "ÉLŐ"

            else ->
                "ÉLŐ"
        }
    }

    return when (
        rawStatus.trim().uppercase()
    ) {

        "FT" ->
            "Vége"

        "AET" ->
            "Hossz."

        "PEN" ->
            "11-esek"

        "POSTP." ->
            "Elhalasztva"

        "POSTP" ->
            "Elhalasztva"

        "POSTPONED" ->
            "Elhalasztva"

        "CANCELLED" ->
            "Törölve"

        "CANC" ->
            "Törölve"

        "ABD" ->
            "Félbeszakadt"

        "NS" ->
            "Még nem kezdődött"

        else ->
            rawStatus
    }
}
