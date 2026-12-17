package com.example.tippscores.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.tippscores.data.local.Slip
import com.example.tippscores.data.local.SlipStore
import com.example.tippscores.data.localization.TeamNames
import com.example.tippscores.data.model.Match
import com.example.tippscores.data.model.PitchResult
import com.example.tippscores.domain.LiveCountsCache
import com.example.tippscores.domain.LivePitch
import com.example.tippscores.ui.components.LivePitchCard
import com.example.tippscores.ui.components.PitchBoard
import com.example.tippscores.ui.components.PitchWatch
import com.example.tippscores.ui.components.clockText
import com.example.tippscores.ui.components.trackTone
import com.example.tippscores.ui.theme.AppColorScheme
import com.example.tippscores.ui.theme.CardHomeSettings
import com.example.tippscores.ui.theme.LocalAppColors
import com.example.tippscores.ui.theme.SportStyle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs

/** Az "Élő pályák" képernyő megnyitása az Élő fülről; a MainActivity jeleníti meg. */
object LivePitchesRequest {
    var open: Boolean by mutableStateOf(false)

    /** true: az összes élő meccsből tölti fel a helyeket, false: csak a saját meccsek. */
    var all: Boolean by mutableStateOf(false)
        private set

    fun show(all: Boolean) {
        this.all = all
        open = true
    }
}

private val AlertColor = Color(0xFFFFD91A)
private val AlertBorder = Color(0xFFE08600)

@Composable
private fun chosenMatches(matches: List<Match>, all: Boolean): List<Match> {
    val context = LocalContext.current
    val slips by produceState(initialValue = emptyList<Slip>(), matches) {
        value = try {
            withContext(Dispatchers.IO) { SlipStore(context).slips() }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            emptyList()
        }
    }
    return remember(matches, slips, all) { LivePitch.choose(matches, slips, all) }
}

/** Gomb az Élő fül tetején; csak akkor látszik, ha van mit követni. */
@Composable
fun LivePitchesButton(matches: List<Match>, all: Boolean) {
    val count = chosenMatches(matches, all).size
    if (count > 0) {
        val pal = CardHomeSettings.palette
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, end = 12.dp, top = 8.dp)
                .clickable { LivePitchesRequest.show(all) },
            shape = RoundedCornerShape(12.dp),
            color = pal.selected
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    SportStyle.caps("Élő pályák"),
                    modifier = Modifier.weight(1f),
                    color = pal.onSelected,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.ExtraBold,
                    fontStyle = SportStyle.fontStyle()
                )
                Text("$count meccs  ›", color = pal.onSelected, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

/**
 * Több élő meccs egyszerre: kis pályák egymás alatt; koppintásra az egyik nagyban, ahonnan húzással vagy a felső
 * sávval lehet a többire váltani. Amíg látszik, minden itt lévő meccs frissül.
 */
@Composable
fun LivePitchesScreen(
    matches: List<Match>,
    /** false, ha egy másik képernyő takarja (ilyenkor a Vissza gomb nem ide szól). */
    active: Boolean,
    fetch: suspend (Match) -> PitchResult,
    onOpenMatch: (Match) -> Unit,
    onBack: () -> Unit
) {
    val colors = LocalAppColors.current
    val context = LocalContext.current
    val chosen = chosenMatches(matches, LivePitchesRequest.all)

    var ids by remember { mutableStateOf<List<String>>(emptyList()) }
    LaunchedEffect(chosen, matches) { ids = LivePitch.keep(ids, chosen, matches) }
    val shown = remember(ids, matches) { ids.mapNotNull { id -> matches.firstOrNull { it.id == id } } }

    val watches = remember { HashMap<String, PitchWatch>() }
    shown.forEachIndexed { i, m ->
        key(m.id) {
            val watch = watches.getOrPut(m.id) { PitchWatch(m) }
            // Eltolt indulás, hogy a lekérések ne egyszerre menjenek ki
            LaunchedEffect(watch, active) { if (active) watch.run(context, fetch, i * 500L) }
        }
    }

    var selected by remember { mutableStateOf<String?>(null) }
    val current = shown.firstOrNull { it.id == selected }
    BackHandler(enabled = active) { if (current != null) selected = null else onBack() }

    // Surface: a koppintás nem megy át az alatta élő meccslistára
    Surface(modifier = Modifier.fillMaxSize(), color = pageColor(colors)) {
    Column(modifier = Modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxWidth().background(CardHomeSettings.palette.dark)) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(end = 14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier.size(52.dp).clickable { if (current != null) selected = null else onBack() },
                    contentAlignment = Alignment.Center
                ) {
                    Text("←", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                }
                Text(
                    SportStyle.caps(if (current != null) title(current) else "Élő pályák"),
                    modifier = Modifier.weight(1f),
                    color = Color.White,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.ExtraBold,
                    fontStyle = SportStyle.fontStyle(),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (current == null) {
                    Text("${shown.size} meccs", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                }
            }
            if (current != null && shown.size > 1) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(start = 12.dp, end = 12.dp, bottom = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    shown.forEach { m ->
                        SwitchChip(m, watches[m.id], on = m.id == current.id) { selected = m.id }
                    }
                }
            }
            Spacer(Modifier.fillMaxWidth().height(3.dp).background(CardHomeSettings.palette.accent))
        }

        if (current == null) {
            Column(
                modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (shown.isEmpty()) {
                    Text(
                        "Most nincs követhető élő meccs.",
                        modifier = Modifier.fillMaxWidth().padding(top = 40.dp),
                        color = colors.secondaryText,
                        fontSize = 14.sp,
                        textAlign = TextAlign.Center
                    )
                }
                shown.forEach { m ->
                    key(m.id) {
                        watches[m.id]?.let { SmallPitch(m, it, colors) { selected = m.id } }
                    }
                }
            }
        } else {
            BigPitch(
                shown, current, watches[current.id], colors,
                onSelect = { selected = it.id },
                onOpenMatch = { onOpenMatch(current) }
            )
        }
    }
    }
}

@Composable
private fun pageColor(colors: AppColorScheme): Color =
    if (CardHomeSettings.isCard) CardHomeSettings.palette.page else colors.screenBackground

private fun title(m: Match) = TeamNames.display(m.homeTeam) + " – " + TeamNames.display(m.awayTeam)

private fun score(m: Match, watch: PitchWatch?): String {
    val f = watch?.result?.frame
    return if (f != null) "${f.homeGoals} : ${f.awayGoals}" else "${m.homeScore ?: 0} : ${m.awayScore ?: 0}"
}

/** Váltógomb a nagy nézet tetején; gólnál, szögletnél egy ideig sárga. */
@Composable
private fun SwitchChip(m: Match, watch: PitchWatch?, on: Boolean, onClick: () -> Unit) {
    val alert = watch?.alert
    val bg = when {
        on -> Color.White
        alert != null -> AlertColor
        else -> Color.White.copy(alpha = 0.14f)
    }
    val fg = if (on || alert != null) Color(0xFF0A1838) else Color.White
    Column(
        modifier = Modifier
            .width(86.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(bg)
            .clickable(onClick = onClick)
            .padding(vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            if (alert != null && !on) alert
            else LivePitch.code(TeamNames.display(m.homeTeam)) + "–" + LivePitch.code(TeamNames.display(m.awayTeam)),
            color = fg, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, maxLines = 1
        )
        Text(score(m, watch), color = fg, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1)
    }
}

@Composable
private fun SmallPitch(m: Match, watch: PitchWatch, colors: AppColorScheme, onClick: () -> Unit) {
    val result = watch.result
    val frame = result?.frame
    val alert = watch.alert
    Surface(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick),
        shape = RoundedCornerShape(16.dp),
        color = colors.cardBackground,
        border = if (alert != null) BorderStroke(2.dp, AlertBorder) else BorderStroke(0.8.dp, colors.divider.copy(alpha = 0.55f))
    ) {
        Column(modifier = Modifier.padding(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(start = 2.dp, end = 2.dp, bottom = 5.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    if (frame != null) clockText(frame) else m.status,
                    modifier = Modifier.width(50.dp),
                    color = if (colors.isDark) Color(0xFFFBBF24) else Color(0xFFB45309),
                    fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1
                )
                Text(
                    title(m),
                    modifier = Modifier.weight(1f),
                    color = colors.primaryText,
                    fontSize = 14.sp, fontWeight = FontWeight.Bold,
                    maxLines = 1, overflow = TextOverflow.Ellipsis
                )
                Text(score(m, watch), color = colors.primaryText, fontSize = 17.sp, fontWeight = FontWeight.ExtraBold)
            }

            if (frame == null) {
                Text(
                    when {
                        result == null -> "Élő pálya betöltése…"
                        result.error != null -> result.error
                        else -> "Ehhez a meccshez most nincs élő pályaadat."
                    },
                    modifier = Modifier.fillMaxWidth().padding(vertical = 18.dp),
                    color = colors.secondaryText, fontSize = 12.sp, textAlign = TextAlign.Center
                )
            } else {
                Box(modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp))) {
                    PitchBoard(frame, 3.6f) {}
                }
                val record = LivePitch.merge(frame.record, LiveCountsCache.get(m.id))
                val tracks = LivePitch.tracks(watch.slips, m.id, frame.homeGoals, frame.awayGoals, record)
                val brief = LivePitch.brief(tracks)
                Row(
                    modifier = Modifier.fillMaxWidth().padding(start = 2.dp, end = 2.dp, top = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val team = when (frame.homeSide) {
                        true -> Color(LivePitch.onCard(frame.homeColor, colors.isDark))
                        false -> Color(LivePitch.onCard(frame.awayColor, colors.isDark))
                        null -> colors.divider
                    }
                    Spacer(Modifier.size(9.dp).clip(CircleShape).background(team))
                    Spacer(Modifier.width(6.dp))
                    Text(
                        alert ?: frame.title,
                        modifier = Modifier.weight(1f),
                        color = colors.primaryText, fontSize = 12.sp, fontWeight = FontWeight.Bold,
                        maxLines = 1, overflow = TextOverflow.Ellipsis
                    )
                    if (brief != null) {
                        Text(
                            brief.label + ": " + brief.status,
                            color = trackTone(brief, colors), fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1
                        )
                    } else if (m.isFavorite) {
                        Text("★", color = Color(0xFFD97706), fontSize = 14.sp)
                    }
                }
            }
        }
    }
}

@Composable
private fun BigPitch(
    shown: List<Match>,
    current: Match,
    watch: PitchWatch?,
    colors: AppColorScheme,
    onSelect: (Match) -> Unit,
    onOpenMatch: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val slide = remember { Animatable(0f) }
    val list by rememberUpdatedState(shown)
    val now by rememberUpdatedState(current)
    val select by rememberUpdatedState(onSelect)

    // step: +1 a következő, -1 az előző meccs (körbe jár)
    fun turn(step: Int, width: Float) {
        val i = list.indexOfFirst { it.id == now.id }
        if (i >= 0 && list.size > 1) {
            val next = list[(i + step + list.size) % list.size]
            scope.launch {
                slide.animateTo(-step * width, tween(130))
                select(next)
                slide.snapTo(step * width)
                slide.animateTo(0f, tween(180))
            }
        } else {
            scope.launch { slide.animateTo(0f, tween(150)) }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                detectHorizontalDragGestures(
                    onDragEnd = {
                        val w = size.width.toFloat()
                        if (abs(slide.value) > w * 0.18f) turn(if (slide.value < 0f) 1 else -1, w)
                        else scope.launch { slide.animateTo(0f, tween(150)) }
                    },
                    onDragCancel = { scope.launch { slide.animateTo(0f, tween(150)) } }
                ) { change, amount ->
                    change.consume()
                    scope.launch { slide.snapTo(slide.value + amount) }
                }
            }
            .verticalScroll(rememberScrollState())
            .padding(12.dp)
    ) {
        Box(modifier = Modifier.fillMaxWidth().graphicsLayer { translationX = slide.value }) {
            key(current.id) {
                if (watch != null) LivePitchCard(current, watch)
            }
        }
        if (shown.size > 1) {
            Text(
                "Húzd oldalra a következő meccshez (${shown.indexOfFirst { it.id == current.id } + 1}/${shown.size})",
                modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                color = colors.secondaryText, fontSize = 12.sp, textAlign = TextAlign.Center
            )
        }
        Text(
            "Meccs részletei",
            modifier = Modifier
                .align(Alignment.CenterHorizontally)
                .padding(top = 6.dp)
                .clip(RoundedCornerShape(10.dp))
                .clickable(onClick = onOpenMatch)
                .padding(horizontal = 20.dp, vertical = 14.dp),
            color = colors.primaryText, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold
        )
    }
}
