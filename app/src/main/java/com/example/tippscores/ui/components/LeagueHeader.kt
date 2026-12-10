package com.example.tippscores.ui.components

import com.example.tippscores.ui.theme.ThemeSettings
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.draw.drawBehind
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.lerp
import androidx.compose.runtime.remember
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Animatable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.tippscores.ui.theme.LocalAppColors

@Composable
fun LeagueHeader(
    country: String,
    leagueName: String,
    flag: String = "",
    isCollapsed: Boolean = false,
    isFeatured: Boolean = false,
    onToggleCollapse: () -> Unit = {},
    onToggleFeatured: () -> Unit = {},
    onOpenLeague: (() -> Unit)? = null,
    liveCount: Int = 0,
    matchIds: List<String> = emptyList()
) {

    val colors = LocalAppColors.current
    val isHot = liveCount > 0
    // „Alap” élő szín: a fejléc élő meccsnél sem kap külön erős színt (csak az élő darabszám jelzi)
    val hotStyle = isHot && ThemeSettings.liveFrameColor != null
    val onStrong = isFeatured || hotStyle
    val liveColor = ThemeSettings.liveColor

    // Gól utáni zöld pulzálás a fejlécen is (a liga bármelyik meccsén esett gól, 15 mp).
    val goalMark =
        if (matchIds.isEmpty()) 0L
        else {
            GoalPulseMemory.version.intValue
            GoalPulseMemory.latestMark(matchIds)
        }
    val goalPulse = remember(goalMark) {
        val elapsed = System.currentTimeMillis() - goalMark
        Animatable(if (goalMark > 0L && elapsed < GOAL_PULSE_MS) elapsed / GOAL_PULSE_MS.toFloat() else 1f)
    }
    LaunchedEffect(goalMark) {
        val v = goalPulse.value
        if (v < 1f) {
            goalPulse.animateTo(1f, tween(((1f - v) * GOAL_PULSE_MS).toInt().coerceAtLeast(1), easing = LinearEasing))
        }
    }

    // Világos módban országonként eltérő pasztell háttér, sötét
    // módban egyetlen egységes sötét kártyaszín - így nem kell 5
    // külön sötét pasztell változatot is karbantartani.
    val fallbackColor =
        when (
            country.uppercase()
        ) {

            "ENGLAND", "ANGLIA" ->
                Color(0xFFEFF6FF)

            "SPAIN", "SPANYOLORSZÁG" ->
                Color(0xFFFFF7ED)

            "ITALY", "OLASZORSZÁG" ->
                Color(0xFFF0FDF4)

            "GERMANY", "NÉMETORSZÁG" ->
                Color(0xFFFEF2F2)

            "FRANCE", "FRANCIAORSZÁG" ->
                Color(0xFFF5F3FF)

            else ->
                Color(0xFFFFFBEB)
        }.let { light ->
            if (colors.isDark) {
                colors.headerFallback
            } else {
                light
            }
        }

    // "Üveghatás": áttetsző kék színátmenet, sötétebb kékkel a
    // jobb alsó sarok felé - ettől tűnik üvegesnek/rétegesnek.
    val customColor = ThemeSettings.headerColor
    val featuredBrush =
        if (customColor != null) {
            Brush.horizontalGradient(
                colors = listOf(customColor, lerp(customColor, Color.Black, 0.30f))
            )
        } else {
            Brush.horizontalGradient(
                colors = listOf(
                    Color(0xFF2563EB),
                    Color(0xFF1D4ED8),
                    Color(0xFF1E3A8A)
                )
            )
        }

    // Prémium: a háttér balról jobbra elhalványul, bal szélén vékony akcentus-sáv ül
    val plainBrush =
        if (customColor != null) {
            Brush.horizontalGradient(
                colors = listOf(
                    customColor.copy(alpha = if (colors.isDark) 0.38f else 0.22f),
                    customColor.copy(alpha = 0.06f)
                )
            )
        } else {
            Brush.horizontalGradient(
                colors = listOf(
                    fallbackColor,
                    fallbackColor.copy(alpha = if (colors.isDark) 0.45f else 0.35f)
                )
            )
        }
    // Élő meccs van a ligában: erős, a választott élő színű fejléc (a kedvenc-kék helyett).
    val liveBrush =
        Brush.horizontalGradient(
            colors = listOf(liveColor, lerp(liveColor, Color.Black, 0.30f))
        )
    val accentBar =
        when {
            hotStyle -> Color.White.copy(alpha = 0.9f)
            isFeatured -> Color(0xFFFBBF24)
            customColor != null -> customColor
            else -> ThemeSettings.accent
        }

    val backgroundModifier =
        (when {
            hotStyle -> Modifier.background(liveBrush)
            isFeatured -> Modifier.background(featuredBrush)
            else -> Modifier.background(plainBrush)
        })
            .drawBehind {
                drawRect(accentBar, size = Size(3.dp.toPx(), size.height))
            }
            .goalPulseFrame(goalPulse.asState())

    val textColor =
        if (onStrong) Color.White else colors.primaryText

    val countryTextColor =
        when {
            hotStyle -> Color.White.copy(alpha = 0.92f)
            isFeatured -> Color(0xFFDCEBFF)
            else -> colors.secondaryText
        }

    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .then(backgroundModifier)
                .clickable(onClick = onToggleCollapse)
                .padding(
                    horizontal = 12.dp,
                    vertical = 6.dp
                ),

        verticalAlignment =
            Alignment.CenterVertically,

        horizontalArrangement =
            Arrangement.Start
    ) {

        Text(
            text =
                (flag.ifBlank { "🏆" }) + " ",

            fontSize = 11.sp
        )

        Text(
            text =
                country,

            color =
                countryTextColor,

            fontSize = 11.sp,

            fontWeight =
                FontWeight.Bold
        )

        Text(
            text =
                "  •  ",

            color =
                if (hotStyle) Color.White.copy(alpha = 0.6f)
                else if (isFeatured) Color(0xFFBFDBFE) else colors.tertiaryText,

            fontSize = 10.sp
        )

        Text(
            text =
                leagueName,

            color =
                textColor,

            fontSize = 11.sp,

            fontWeight =
                FontWeight.Bold,

            maxLines = 1,

            modifier =
                Modifier.weight(1f)
        )

        if (isHot) {
            LivePulseDot(color = if (hotStyle) Color.White else liveColor, size = 7.dp)
            Text(
                text = " $liveCount",
                color = if (hotStyle) Color.White else liveColor,
                fontSize = 11.sp,
                fontWeight = FontWeight.ExtraBold,
                modifier = Modifier.padding(end = 4.dp)
            )
        }

        if (onOpenLeague != null) {
            Text(
                text = "📊",

                fontSize = 14.sp,

                modifier =
                    Modifier
                        .padding(horizontal = 4.dp)
                        .clickable(onClick = onOpenLeague)
            )
        }

        Text(
            text =
                if (isFeatured) "★" else "☆",

            color =
                if (isFeatured) Color(0xFFFBBF24)
                else if (hotStyle) Color.White.copy(alpha = 0.85f)
                else colors.tertiaryText,

            fontSize = 15.sp,

            fontWeight =
                FontWeight.Bold,

            modifier =
                Modifier
                    .padding(horizontal = 4.dp)
                    .clickable(onClick = onToggleFeatured)
        )

        val chevronRotation by animateFloatAsState(
            targetValue = if (isCollapsed) -90f else 0f,
            animationSpec = tween(220, easing = FastOutSlowInEasing),
            label = "chevronRotation"
        )

        Text(
            text = "▾",

            color =
                if (onStrong) Color(0xFFDCEBFF) else colors.tertiaryText,

            fontSize = 12.sp,

            fontWeight =
                FontWeight.Bold,

            modifier =
                Modifier
                    .padding(start = 4.dp)
                    .rotate(chevronRotation)
        )
    }
}
