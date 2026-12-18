package com.example.tippscores.ui.components

import android.content.Context
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.example.tippscores.data.model.Match
import com.example.tippscores.data.model.PitchFrame
import com.example.tippscores.domain.TeamSkin

/** Élő csapatszínek: a meccs oldala a két csapat színébe öltözik, és együtt él a meccsel. */
object TeamSkinSetting {
    private const val PREFS = "tippscores_team_skin"

    var on by mutableStateOf(true)
        private set

    fun load(context: Context) {
        on = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean("on", true)
    }

    fun choose(context: Context, value: Boolean) {
        on = value
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean("on", value).apply()
    }
}

/** A meccsek pillanatnyi hangulata; bármelyik élő figyelő frissíti, ezért az oldalnak nem kell külön kérdeznie. */
internal object SkinPulse {
    private val moods = mutableStateMapOf<String, TeamSkin.Mood>()

    fun of(match: Match): TeamSkin.Mood = moods[match.id + match.homeTeam] ?: TeamSkin.Mood.CALM

    fun put(match: Match, frame: PitchFrame, heat: Int) {
        moods[match.id + match.homeTeam] = TeamSkin.mood(frame, heat)
    }
}

internal class SkinLook(
    val home: Color, val away: Color, val strength: Float,
    /** Melyik oldal izzik (-1 vendég, 1 hazai) és mennyire. */
    val glow: State<Float>,
    /** Gól utáni felvillanás 1 → 0. */
    val flash: State<Float>,
    val scorer: State<Boolean>
)

/** null, ha ki van kapcsolva. [poll]: az oldal maga is kérdezze az élő képet (a Pálya fülön erre nincs szükség). */
@Composable
internal fun rememberTeamSkin(match: Match?, finished: Boolean, poll: Boolean): SkinLook? =
    if (match != null && TeamSkinSetting.on) teamSkin(match, finished, poll) else null

@Composable
private fun teamSkin(match: Match, finished: Boolean, poll: Boolean): SkinLook {
    val context = LocalContext.current
    val (home, away) = teamColors(match)
    val fetch = PitchSource.fetch
    val watch = remember(match.id, match.homeTeam) { PitchWatch(match, quiet = true) }
    val ask = poll && match.isLive
    LaunchedEffect(watch, ask) { if (ask && fetch != null) watch.run(context, fetch) }

    val mood = if (match.isLive) SkinPulse.of(match) else TeamSkin.Mood.CALM
    val glow = animateFloatAsState(mood.side * mood.power, tween(1_400), label = "skin")
    val flash = remember(match.id) { Animatable(0f) }
    val scorer = remember(match.id) { mutableStateOf(true) }
    val goals = remember(match.id) { mutableStateOf<Pair<Int, Int>?>(null) }
    LaunchedEffect(match.id, match.homeScore, match.awayScore) {
        val now = (match.homeScore ?: 0) to (match.awayScore ?: 0)
        val old = goals.value
        goals.value = now
        if (old != null && match.isLive && now.first + now.second > old.first + old.second) {
            scorer.value = now.first > old.first
            flash.snapTo(1f)
            flash.animateTo(0f, tween(5_000))
        }
    }
    return SkinLook(Color(home), Color(away), if (finished) 0.5f else 1f, glow, flash.asState(), scorer)
}

/** Az oldal háttere a kártyák mögött. Csak változáskor rajzolódik újra, nem fut folyamatos animáció. */
internal fun Modifier.teamBackdrop(skin: SkinLook, page: Color, dark: Boolean): Modifier = drawBehind {
    drawRect(page)
    val a = (if (dark) 0.42f else 0.30f) * skin.strength
    val w = size.width
    val h = size.height
    drawRect(
        Brush.linearGradient(
            listOf(skin.home.copy(alpha = a), skin.home.copy(alpha = a * 0.45f), skin.away.copy(alpha = a * 0.45f), skin.away.copy(alpha = a)),
            start = Offset(0f, h * 0.15f), end = Offset(w, h * 0.85f)
        )
    )
    val g = skin.glow.value
    val power = if (g < 0f) -g else g
    if (power > 0.02f) {
        val team = if (g > 0f) skin.home else skin.away
        val at = Offset(if (g > 0f) 0f else w, h * 0.45f)
        drawRect(
            Brush.radialGradient(
                listOf(team.copy(alpha = power * (if (dark) 0.75f else 0.6f)), team.copy(alpha = 0f)), center = at, radius = w * (0.7f + 0.5f * power)
            )
        )
    }
    val f = skin.flash.value
    if (f > 0.01f) drawRect((if (skin.scorer.value) skin.home else skin.away).copy(alpha = f * 0.85f))
}

/** A fejléc a két csapat színeivel, ferde határral; a szín annyira sötét, hogy a fehér felirat olvasható. */
internal fun Modifier.teamHeader(skin: SkinLook): Modifier {
    val home = Color(TeamSkin.header(skin.home.argb()))
    val away = Color(TeamSkin.header(skin.away.argb()))
    return drawBehind {
        drawRect(away)
        val lean = 26.dp.toPx()
        val mid = size.width * 0.62f
        val p = Path().apply {
            moveTo(0f, 0f)
            lineTo(mid + lean, 0f)
            lineTo(mid - lean, size.height)
            lineTo(0f, size.height)
            close()
        }
        drawPath(p, home)
        drawRect(Color.White.copy(alpha = 0.35f), topLeft = Offset(0f, size.height - 2.dp.toPx()), size = Size(size.width, 2.dp.toPx()))
    }
}

private fun Color.argb(): Int {
    fun ch(v: Float) = Math.round(v * 255f).coerceIn(0, 255)
    return (0xFF shl 24) or (ch(red) shl 16) or (ch(green) shl 8) or ch(blue)
}
