package com.example.tippscores.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.tippscores.domain.MatchIntro
import com.example.tippscores.ui.theme.LocalAppColors

/** A Szorzók, a Felvezető, a Meccs és az Egyenleg oldal közös, semleges színei. */
internal class PageTone(
    val dark: Boolean, val page: Color, val box: Color, val ink: Color, val soft: Color, val line: Color, val mute: Color,
    pickColor: Color? = null, onPickColor: Color? = null
) {
    /** A kiválasztott fül és a felirata. */
    val pick = pickColor ?: if (dark) Color.White else NIGHT
    val onPick = onPickColor ?: if (dark) NIGHT else Color.White

    companion object {
        /** Éjzöld; színes kinézetben (színes fejléceknél) mélyindigó, hogy a régi sötét elemek is illeszkedjenek. */
        val NIGHT: Color get() = if (colorHeads) Color(0xFF241A6B) else Color(0xFF0B2119)
        val GOLD = Color(0xFFFFB020)
        val PALE = Color(0xFFC9DAD1)
        private val LIGHT = PageTone(false, Color(0xFFEDF3F0), Color.White, Color(0xFF0B1A14), Color(0xFF4A6157), Color(0xFFD8E4DE), Color(0xFF8FA79B))
        private val DARK = PageTone(true, Color(0xFF06140F), Color(0xFF12301F), Color.White, Color(0xFFB4C7BC), Color(0xFF1B3F31), Color(0xFF6F8A7D))

        @Composable
        fun now(): PageTone {
            val dark = LocalAppColors.current.isDark
            if (!com.example.tippscores.ui.theme.CardHomeSettings.colorPages) return if (dark) DARK else LIGHT
            return if (dark) COLOR_DARK else COLOR_LIGHT
        }

        // A színes kinézet tónusai: a kiválasztott elem lila
        private val COLOR_LIGHT = com.example.tippscores.ui.theme.ColorLook.LIGHT.let {
            PageTone(false, it.bg, it.box, it.ink, it.soft, it.line, Color(0xFF9AA0B8), it.accent, it.onAccent)
        }
        private val COLOR_DARK = com.example.tippscores.ui.theme.ColorLook.DARK.let {
            PageTone(true, it.bg, it.box, it.ink, it.soft, it.line, Color(0xFF6E7499), it.accent, it.onAccent)
        }
    }
}

@Composable
internal fun PagePanel(tone: PageTone, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(tone.page).padding(horizontal = 14.dp, vertical = 14.dp),
        content = content
    )
}

@Composable
internal fun PageTitle(text: String, note: String, tone: PageTone, first: Boolean = false) {
    Row(modifier = Modifier.fillMaxWidth().padding(top = if (first) 0.dp else 20.dp, bottom = 8.dp), verticalAlignment = Alignment.Bottom) {
        Text(text, color = tone.ink, fontSize = 17.sp, fontWeight = FontWeight.Black, maxLines = 1)
        Text(
            note, modifier = Modifier.weight(1f).padding(start = 10.dp), color = tone.soft, fontSize = 13.sp, textAlign = TextAlign.End,
            maxLines = 1, overflow = TextOverflow.Ellipsis
        )
    }
}

/** Színes kinézetben (és ha a ✎-ben be van kapcsolva) a fejlécek lila–rózsaszín átmenetet kapnak az éjzöld helyett. */
internal val colorHeads: Boolean
    get() = com.example.tippscores.ui.theme.CardHomeSettings.isColor &&
        com.example.tippscores.data.local.UiLayout.visible(com.example.tippscores.data.local.UiLayout.CS_HEADS)

/** Fejléc-háttér: színesben átmenet, különben éjzöld. */
internal fun Modifier.headBackground(): Modifier =
    if (colorHeads) background(androidx.compose.ui.graphics.Brush.linearGradient(com.example.tippscores.ui.theme.ColorLook.HEAD)) else background(PageTone.NIGHT)

/** A fejléc kiemelt szövege (Kész, Mégse): színesben fehér, különben arany. */
internal val headLink: Color get() = if (colorHeads) Color.White else PageTone.GOLD

/** Halvány szöveg a fejlécen. */
internal val headSoft: Color get() = if (colorHeads) Color.White.copy(alpha = 0.85f) else PageTone.PALE

/** Ferde fülek egyenlő szélességben. */
@Composable
internal fun SlantTabs(names: List<String>, selected: Int, tone: PageTone, modifier: Modifier = Modifier, onSelect: (Int) -> Unit) {
    // Színes kinézetben kerek kapszulák (kikapcsolható: ferde fülek)
    val round = com.example.tippscores.ui.theme.CardHomeSettings.isColor &&
        com.example.tippscores.data.local.UiLayout.visible(com.example.tippscores.data.local.UiLayout.CS_PILLS)
    Row(modifier = modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(if (round) 5.dp else 2.dp)) {
        names.forEachIndexed { i, n ->
            val on = i == selected
            Text(
                n,
                modifier = Modifier.weight(0.6f + n.length * 0.07f).clip(if (round) RoundedCornerShape(50) else Skewed(9.dp)).background(if (on) tone.pick else tone.line).clickable { onSelect(i) }
                    .padding(horizontal = 5.dp, vertical = 12.dp),
                color = if (on) tone.onPick else tone.ink, fontSize = if (names.size > 4) 13.sp else 15.sp, fontWeight = FontWeight.ExtraBold,
                textAlign = TextAlign.Center, maxLines = 1, overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/** Két csapat egy mutatója: középről kifelé nyúló sávok. */
@Composable
internal fun TugRow(row: MatchIntro.Compare, home: Color, away: Color, tone: PageTone) {
    Column(modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(row.home, modifier = Modifier.width(64.dp), color = tone.ink, fontSize = 17.sp, fontWeight = FontWeight.Black, maxLines = 1)
            Text(row.label, modifier = Modifier.weight(1f), color = tone.ink, fontSize = 14.sp, textAlign = TextAlign.Center, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(row.away, modifier = Modifier.width(64.dp), color = tone.ink, fontSize = 17.sp, fontWeight = FontWeight.Black, textAlign = TextAlign.End, maxLines = 1)
        }
        Row(modifier = Modifier.padding(top = 3.dp), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            TugBar(row.a, home, true, tone, Modifier.weight(1f))
            TugBar(row.b, away, false, tone, Modifier.weight(1f))
        }
    }
}

@Composable
private fun TugBar(value: Float, color: Color, left: Boolean, tone: PageTone, modifier: Modifier) {
    val v = value.coerceIn(0f, 1f)
    Box(
        modifier = modifier.height(9.dp).clip(Skewed(2.dp)).background(tone.line),
        contentAlignment = if (left) Alignment.CenterEnd else Alignment.CenterStart
    ) {
        if (v > 0.005f) Box(Modifier.fillMaxWidth(v).height(9.dp).background(color))
    }
}

/** Egy további oldalra vezető gomb. */
internal class PageLink(val tab: Int, val title: String, val note: String)

@Composable
internal fun PageLinks(links: List<PageLink>, tone: PageTone, onOpen: (Int) -> Unit) {
    Spacer(Modifier.height(14.dp))
    links.chunked(2).forEach { pair ->
        Row(modifier = Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            pair.forEach { l ->
                Column(
                    modifier = Modifier.weight(1f).clip(RoundedCornerShape(8.dp)).background(tone.box).clickable { onOpen(l.tab) }.padding(horizontal = 12.dp, vertical = 9.dp)
                ) {
                    Text(l.title, color = tone.ink, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(l.note, color = tone.soft, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            if (pair.size == 1) Spacer(Modifier.weight(1f))
        }
    }
}

/** A részletoldal teteje: melyik oldalra lehet visszalépni. */
@Composable
internal fun PageBack(title: String, to: String, onBack: () -> Unit) {
    val tone = PageTone.now()
    Row(
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(tone.page).clickable(onClick = onBack).padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text("‹  $to", color = tone.ink, fontSize = 15.sp, fontWeight = FontWeight.Bold, maxLines = 1)
        Text(
            title, modifier = Modifier.weight(1f).padding(start = 12.dp), color = tone.soft, fontSize = 14.sp, textAlign = TextAlign.End,
            maxLines = 1, overflow = TextOverflow.Ellipsis
        )
    }
}
