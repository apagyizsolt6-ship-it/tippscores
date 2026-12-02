package com.example.tippscores.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.tippscores.data.remote.TeamLogoResolver

/**
 * Csapatlogó mindenhová. Sorrend: a megadott (StatPal) logó → a mentett / keresett logó
 * (TheSportsDB) → a csapat kezdőbetűi színes körben.
 *
 * Az SVG képeket nem tudja a képbetöltő, ezért azokat kihagyjuk.
 */
@Composable
fun TeamBadge(
    name: String,
    logoUrl: String?,
    size: Dp,
    modifier: Modifier = Modifier,
    circle: Boolean = false
) {
    val context = LocalContext.current
    val given = logoUrl?.takeIf { it.isNotBlank() && !isSvg(it) }.orEmpty()

    var resolved by remember(name) { mutableStateOf(TeamLogoResolver.cached(context, name).orEmpty()) }
    var givenFailed by remember(given) { mutableStateOf(false) }

    val needsLookup = given.isEmpty() || givenFailed
    LaunchedEffect(name, needsLookup) {
        if (needsLookup && resolved.isEmpty()) {
            val found = TeamLogoResolver.resolve(context, name)
            if (!found.isNullOrEmpty()) resolved = found
        }
    }

    val url = if (given.isNotEmpty() && !givenFailed) given else resolved
    val shape = if (circle) CircleShape else androidx.compose.foundation.shape.RoundedCornerShape(5.dp)

    if (url.isEmpty()) {
        Initials(name, size, modifier)
        return
    }

    coil.compose.SubcomposeAsyncImage(
        model = url,
        contentDescription = name,
        modifier = modifier.size(size).clip(shape),
        contentScale = ContentScale.Fit,
        loading = { Initials(name, size, Modifier) },
        error = { Initials(name, size, Modifier) },
        onError = { if (given.isNotEmpty()) givenFailed = true }
    )
}

private fun isSvg(url: String): Boolean =
    url.substringBefore('?').endsWith(".svg", ignoreCase = true)

@Composable
private fun Initials(name: String, size: Dp, modifier: Modifier) {
    val words = name.trim().split(' ', '-', '.').filter { it.isNotEmpty() }
    val letters = when {
        words.isEmpty() -> "?"
        words.size == 1 -> words[0].take(2)
        else -> words[0].take(1) + words[1].take(1)
    }.uppercase()

    val palette = listOf(
        0xFF2563EB, 0xFF16A34A, 0xFFD97706, 0xFFDC2626,
        0xFF7C3AED, 0xFF0891B2, 0xFFDB2777, 0xFF4B5563
    )
    val color = Color(palette[(name.lowercase().hashCode() and 0x7fffffff) % palette.size])

    Surface(
        modifier = modifier.size(size),
        shape = CircleShape,
        color = color.copy(alpha = 0.16f)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(
                letters,
                color = color,
                fontWeight = FontWeight.Bold,
                fontSize = (size.value * 0.38f).sp
            )
        }
    }
}
