package com.example.tippscores.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.tippscores.data.remote.StatpalLogoCache
import com.example.tippscores.data.remote.TeamLogoResolver

/**
 * Csapatlogó mindenhová. Sorrend:
 *  1. a StatPal saját logója a csapat azonosítója alapján (egyszer letöltve, a telefonon tárolva),
 *  2. a meccsadatban kapott logó (SVG nélkül),
 *  3. TheSportsDB keresés név és ország alapján (mentve),
 *  4. a csapat kezdőbetűi színes körben.
 */
@Composable
fun TeamBadge(
    name: String,
    logoUrl: String?,
    size: Dp,
    modifier: Modifier = Modifier,
    circle: Boolean = false,
    /** A bajnokság országa (azonos nevű csapatok megkülönböztetésére). */
    country: String? = null,
    /** A StatPal csapatazonosítója (a saját logóhoz). */
    teamId: String? = null
) {
    val context = LocalContext.current
    val given = logoUrl?.takeIf { it.isNotBlank() && !isSvg(it) }.orEmpty()

    var statpalFile by remember(teamId) { mutableStateOf(StatpalLogoCache.cachedFile(context, teamId)) }
    var statpalGone by remember(teamId) {
        mutableStateOf(teamId.isNullOrBlank() || StatpalLogoCache.isMissing(context, teamId))
    }

    LaunchedEffect(teamId) {
        if (statpalFile == null && !statpalGone) {
            var attempt = 0
            while (attempt < 4 && statpalFile == null && !statpalGone) {
                val f = StatpalLogoCache.fetch(context, teamId)
                if (f != null) {
                    statpalFile = f
                } else if (StatpalLogoCache.isMissing(context, teamId)) {
                    statpalGone = true
                } else {
                    attempt++
                    kotlinx.coroutines.delay(8_000L)
                }
            }
            // Többszöri sikertelen próbálkozás után a többi forrásra esünk vissza.
            if (statpalFile == null) statpalGone = true
        }
    }

    var resolved by remember(name, country) {
        mutableStateOf(TeamLogoResolver.cached(context, name, country).orEmpty())
    }
    var givenFailed by remember(given) { mutableStateOf(false) }

    val needsLookup = statpalFile == null && statpalGone && (given.isEmpty() || givenFailed)
    LaunchedEffect(name, country, needsLookup) {
        if (needsLookup && resolved.isEmpty()) {
            // Átmeneti hiba (túl sok kérés, hálózat) esetén néhányszor újrapróbáljuk.
            var attempt = 0
            while (attempt < 4) {
                val found = TeamLogoResolver.resolve(context, name, country)
                if (found != null) {
                    if (found.isNotEmpty()) resolved = found
                    break
                }
                attempt++
                kotlinx.coroutines.delay(12_000L)
            }
        }
    }

    val model: Any? = when {
        statpalFile != null -> statpalFile
        given.isNotEmpty() && !givenFailed -> given
        resolved.isNotEmpty() -> resolved
        else -> null
    }
    val shape = if (circle) CircleShape else RoundedCornerShape(5.dp)

    if (model == null) {
        Initials(name, size, modifier)
        return
    }

    // SubcomposeAsyncImage helyett sima AsyncImage: soronként két részkompozíció sokat lassított a görgetésen.
    var loaded by remember(model) { mutableStateOf(false) }
    Box(modifier = modifier.size(size).clip(shape)) {
        if (!loaded) Initials(name, size, Modifier)
        coil.compose.AsyncImage(
            model = model,
            contentDescription = name,
            modifier = Modifier.size(size),
            contentScale = ContentScale.Fit,
            onSuccess = { loaded = true },
            onError = {
                loaded = false
                if (statpalFile != null) {
                    statpalFile?.delete()
                    statpalFile = null
                    statpalGone = true
                } else if (given.isNotEmpty()) {
                    givenFailed = true
                }
            }
        )
    }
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
