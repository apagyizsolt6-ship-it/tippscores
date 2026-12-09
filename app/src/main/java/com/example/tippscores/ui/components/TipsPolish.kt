package com.example.tippscores.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.tippscores.ui.theme.LocalAppColors
import com.example.tippscores.ui.theme.ThemeSettings

/**
 * A Tippek fül prémium elemei: animált szegmens-választó, szint-csík a kártyákon, egyszer lefutó
 * sáv-kitöltés (görgetéskor nem játssza le újra), összegző sáv és keresési folyamatjelző.
 * Minden animáció rajzolási fázisban fut (graphicsLayer / drawBehind), így a lista görgetése nem lassul.
 */

/** Azokat a kulcsokat tárolja, amelyekre a kitöltő animáció már lefutott (a lista újra-belépésekor nem ismétlődik). */
object TipsRevealMemory {
    private val seen = HashSet<String>()

    /** true, ha a kulcs már szerepelt; különben felveszi és false-t ad. */
    fun markSeen(key: String): Boolean = synchronized(seen) {
        if (seen.size > 4000) seen.clear()
        !seen.add(key)
    }
}

/** 0 → 1 kitöltődés, kulcsonként csak egyszer; ha már láttuk, azonnal 1. */
@Composable
fun rememberRevealOnce(key: String, durationMs: Int = 650): State<Float> {
    val already = remember(key) { TipsRevealMemory.markSeen(key) }
    val progress = remember(key) { Animatable(if (already) 1f else 0f) }
    LaunchedEffect(key) {
        if (!already) progress.animateTo(1f, tween(durationMs, easing = FastOutSlowInEasing))
    }
    return progress.asState()
}

/** Kártya bal oldali szint-csíkja és halvány színes fénye (csak rajzolás). */
fun Modifier.tierStripe(color: Color): Modifier = drawBehind {
    drawRect(Brush.horizontalGradient(listOf(color.copy(alpha = 0.13f), Color.Transparent), endX = size.width * 0.45f))
    drawRect(color, size = Size(3.dp.toPx(), size.height))
}

/** Animáltan kitöltődő sáv (megbízhatóság, esély). */
@Composable
fun TipsRevealBar(
    fraction: Float,
    color: Color,
    track: Color,
    key: String,
    modifier: Modifier = Modifier,
    height: Dp = 5.dp
) {
    val reveal = rememberRevealOnce(key)
    val shape = RoundedCornerShape(50)
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .clip(shape)
            .background(track)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth(fraction.coerceIn(0.03f, 1f))
                .fillMaxHeight()
                .revealFromStart(reveal)
                .clip(shape)
                .background(color)
        )
    }
}

/** Szegmens-választó: a kiválasztott elem színe finoman átúszik, lenyomáskor rugalmasan összehúzódik. */
@Composable
fun PremiumSegmentedTabs(
    titles: List<String>,
    selected: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = LocalAppColors.current
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        titles.forEachIndexed { index, title ->
            val isSel = index == selected
            val bg = animateColorAsState(
                if (isSel) ThemeSettings.accent else colors.cardBackground,
                tween(220),
                label = "segBg"
            )
            val fg = animateColorAsState(
                if (isSel) Color.White else colors.primaryText,
                tween(220),
                label = "segFg"
            )
            Box(
                modifier = Modifier
                    .weight(1f)
                    .bounceClickable { onSelect(index) }
                    .clip(RoundedCornerShape(10.dp))
                    .background(bg.value)
                    .padding(vertical = 9.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    title,
                    color = fg.value,
                    fontWeight = FontWeight.Bold,
                    fontSize = 11.sp,
                    textAlign = TextAlign.Center,
                    maxLines = 1
                )
            }
        }
    }
}

/** Összegző sáv az értékes tippek tetején: erős / közepes darabszám színes jelvényekkel. */
@Composable
fun TipsSummaryStrip(total: Int, strong: Int, medium: Int, shown: Int, suspicious: Int) {
    val colors = LocalAppColors.current
    val good = Color(0xFF16A34A)
    val warn = Color(0xFFD97706)
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text("💎 $total tipp", color = colors.primaryText, fontWeight = FontWeight.Bold, fontSize = 12.sp)
        SummaryPill("$strong erős", good)
        SummaryPill("$medium közepes", warn)
        if (shown < total) SummaryPill("$shown látszik", colors.secondaryText)
        if (suspicious > 0) SummaryPill("$suspicious gyanús", Color(0xFFDC2626))
    }
}

@Composable
private fun SummaryPill(text: String, tone: Color) {
    Surface(shape = RoundedCornerShape(50), color = tone.copy(alpha = 0.15f)) {
        Text(
            text,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
            color = tone,
            fontWeight = FontWeight.Bold,
            fontSize = 10.sp,
            maxLines = 1
        )
    }
}

/** Keresési folyamatjelző: a sáv simán csúszik előre a bajnokságonkénti lépések szerint. */
@Composable
fun TipsScanProgress(done: Int, total: Int) {
    val colors = LocalAppColors.current
    val target = if (total > 0) (done.toFloat() / total).coerceIn(0f, 1f) else 0f
    val frac = animateFloatAsState(target, tween(350, easing = FastOutSlowInEasing), label = "scanProgress")
    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp)) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(4.dp)
                .clip(RoundedCornerShape(50))
                .background(colors.chipBackground)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(frac.value.coerceAtLeast(0.02f))
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(50))
                    .background(ThemeSettings.accent)
            )
        }
    }
}
