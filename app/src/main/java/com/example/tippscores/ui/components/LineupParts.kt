package com.example.tippscores.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.tippscores.data.model.LineupPlayer
import com.example.tippscores.data.remote.StatpalImages
import com.example.tippscores.domain.LineupBoard

private val Grass = Color(0xFF1D7F4C)
private val NightTab = Color(0xFF1F4A39)

/** Fülek sötét sávon, a kiválasztott arany. */
@Composable
internal fun NightTabs(names: List<String>, selected: String, onSelect: (String) -> Unit) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        names.forEach { n ->
            Text(
                n, modifier = Modifier.weight(0.6f + n.length * 0.07f).clip(Skewed(9.dp)).background(if (n == selected) PageTone.GOLD else NightTab).clickable { onSelect(n) }.padding(vertical = 12.dp),
                color = if (n == selected) PageTone.NIGHT else Color.White, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold, textAlign = TextAlign.Center, maxLines = 1
            )
        }
    }
}

// ================================================================ a játékos képe

/** Ferde keretű fotó, alul a csapat színével. Fotó híján a mezszám látszik a csapat színén. */
@Composable
internal fun PlayerPhoto(p: LineupPlayer, color: Color, width: Dp, height: Dp) {
    Box(modifier = Modifier.width(width).height(height).clip(Skewed(width * 0.17f)).background(Color(0xFFDCE7E1))) {
        RemoteImage(
            url = p.photoUrl?.takeIf { it.isNotBlank() } ?: StatpalImages.player(p.id), contentDescription = null, modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Crop,
            fallback = {
                Box(modifier = Modifier.fillMaxSize().background(color), contentAlignment = Alignment.Center) {
                    Text(
                        p.number?.takeIf { it.isNotBlank() } ?: p.name.take(1), color = if (color.luminance() > 0.4f) PageTone.NIGHT else Color.White,
                        fontSize = (width.value * 0.42f).sp, fontWeight = FontWeight.Black, maxLines = 1
                    )
                }
            }
        )
        Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(5.dp).background(color))
    }
}

@Composable
private fun TagChip(t: LineupBoard.Tag, modifier: Modifier) {
    val (back, ink) = when (t.kind) {
        LineupBoard.TagKind.GOLD -> PageTone.GOLD to PageTone.NIGHT
        LineupBoard.TagKind.PLAIN -> Color.White to PageTone.NIGHT
        LineupBoard.TagKind.DARK -> PageTone.NIGHT to Color.White
        LineupBoard.TagKind.YELLOW -> Color(0xFFF5E03A) to PageTone.NIGHT
        LineupBoard.TagKind.RED -> Color(0xFFC62832) to Color.White
    }
    Text(t.text, modifier = modifier.clip(Skewed(4.dp)).background(back).padding(horizontal = 7.dp, vertical = 1.dp), color = ink, fontSize = 13.sp, lineHeight = 17.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1)
}

/** Egy játékos: fotó, rajta a jelzések, alatta a neve. */
@Composable
internal fun PlayerTile(
    p: LineupPlayer, color: Color, size: Dp, slot: Dp, nameSize: Int, ink: Color, tags: List<LineupBoard.Tag>, off: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit
) {
    val name = LineupBoard.lastName(p.name)
    Column(
        modifier = modifier.width(slot).clickable(onClick = onClick).alpha(if (off) 0.45f else 1f)
            .semantics { contentDescription = (listOf(p.name) + tags.map { it.text }).joinToString(", ") },
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(modifier = Modifier.width(slot.coerceAtMost(size + 34.dp)).height(size * 1.09f + 8.dp), contentAlignment = Alignment.BottomCenter) {
            PlayerPhoto(p, color, size, size * 1.09f)
            // Az első jelzés jobbra fent, a második alatta, hogy az arc szabadon maradjon
            Column(modifier = Modifier.align(Alignment.TopEnd), horizontalAlignment = Alignment.End) {
                tags.forEach { TagChip(it, Modifier.padding(bottom = 2.dp)) }
            }
        }
        Text(
            if (p.isCaptain) "$name (c)" else name, modifier = Modifier.padding(top = 2.dp), color = ink, fontSize = nameSize.sp, lineHeight = (nameSize + 3).sp, fontWeight = FontWeight.Bold,
            maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center
        )
    }
}

// ================================================================ pályák

/** Egy csapat az esti, távlatba döntött pályán: alul a kapus, fent a csatár. */
@Composable
internal fun TeamPitch(
    t: LineupTeam, shape: LineupBoard.Shape, now: Boolean, onNow: (Boolean) -> Unit, tags: (LineupPlayer) -> List<LineupBoard.Tag>, onOpen: (LineupPlayer) -> Unit
) {
    BoxWithConstraints(modifier = Modifier.fillMaxWidth().clipToBounds().background(Color(0xFF06140F))) {
        val w = maxWidth
        val rows = shape.rows
        val step = 88.dp
        val h = 64.dp + step * rows.size.coerceAtLeast(4)
        Canvas(modifier = Modifier.fillMaxWidth().height(h)) { nightPitch() }
        // Bevonulás: színes kinézetben a játékosok egyenként befutnak a helyükre (kapustól a csatárig)
        val walk = com.example.tippscores.ui.theme.CardHomeSettings.isColor &&
            com.example.tippscores.data.local.UiLayout.visible(com.example.tippscores.data.local.UiLayout.PR_WALK)
        val total = rows.sumOf { it.size }.coerceAtLeast(1)
        val walkIn = androidx.compose.runtime.remember(t.name, total) { androidx.compose.animation.core.Animatable(if (walk) 0f else 1f) }
        androidx.compose.runtime.LaunchedEffect(t.name, total) {
            if (walk) walkIn.animateTo(1f, androidx.compose.animation.core.tween(600 + total * 150, easing = androidx.compose.animation.core.LinearEasing))
        }
        var order = 0
        Box(modifier = Modifier.fillMaxWidth().height(h)) {
            rows.forEachIndexed { i, row ->
                // 0: a kapus elöl, 1: a legtávolabbi sor
                val far = if (rows.size < 2) 0f else i / (rows.size - 1f)
                val scale = 1.06f - far * 0.2f
                val y = h - step * (i + 1) - 2.dp
                val span = w * (0.97f - far * 0.2f)
                val slot = if (row.size == 1) w * 0.4f else span / row.size * (if (row.size == 2) 0.84f else 1f)
                row.forEachIndexed { k, p ->
                    val x = w / 2 + slot * (k + 0.5f - row.size / 2f) - slot / 2
                    val me = order++
                    val span2 = (600f + total * 150f)
                    val raw = ((walkIn.value * span2 - me * 150f) / 600f).coerceIn(0f, 1f)
                    val e = 1f - (1f - raw) * (1f - raw) * (1f - raw)
                    val px = (w / 2 - slot / 2) + (x - (w / 2 - slot / 2)) * e
                    val py = h + (y - h) * e
                    PlayerTile(p, t.color, 48.dp * scale, slot, 14, Color.White, tags(p), p in t.side.off, Modifier.offset(x = px, y = py).graphicsLayer { alpha = if (raw <= 0f) 0f else 1f }) { onOpen(p) }
                }
            }
            Row(modifier = Modifier.fillMaxWidth().padding(start = 14.dp, end = 10.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(if (shape.sure) t.formation else "", modifier = Modifier.weight(1f), color = Color.White, fontSize = 23.sp, lineHeight = 27.sp, fontWeight = FontWeight.Black, maxLines = 1)
                if (t.side.subs > 0) listOf("Kezdő" to false, "Most" to true).forEach { (n, v) ->
                    Text(
                        n, modifier = Modifier.padding(start = 2.dp).clip(Skewed(8.dp)).background(if (now == v) PageTone.GOLD else NightTab).clickable { onNow(v) }.padding(horizontal = 18.dp, vertical = 9.dp),
                        color = if (now == v) PageTone.NIGHT else Color.White, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold
                    )
                }
            }
            if (rows.isEmpty()) Text("${t.name}: még nincs kezdőcsapat.", modifier = Modifier.align(Alignment.Center), color = Color.White, fontSize = 16.sp)
        }
    }
}

private fun DrawScope.nightPitch() {
    val w = size.width
    val h = size.height
    val top = 44.dp.toPx()
    val inset = w * 0.12f
    // A pálya bal széle a magasság függvényében; lent túllóg a képen
    fun edge(y: Float) = inset - (inset + w * 0.10f) * ((y - top) / (h - top))
    fun band(a: Float, b: Float): Path = Path().apply {
        moveTo(edge(a), a)
        lineTo(w - edge(a), a)
        lineTo(w - edge(b), b)
        lineTo(edge(b), b)
        close()
    }
    drawPath(band(top, h), Brush.verticalGradient(listOf(Color(0xFF14603A), Color(0xFF23925A)), top, h))
    var y = top
    var tall = (h - top) * 0.085f
    var on = false
    while (y < h) {
        val end = (y + tall).coerceAtMost(h)
        if (on) drawPath(band(y, end), Color.White.copy(alpha = 0.055f))
        on = !on
        y = end
        tall *= 1.18f
    }
    val pen = 2.dp.toPx()
    val line = Color.White.copy(alpha = 0.5f)
    val t = top + 8.dp.toPx()
    val m = 10.dp.toPx()
    drawPath(Path().apply { moveTo(edge(h) + m, h); lineTo(edge(t) + m, t); lineTo(w - edge(t) - m, t); lineTo(w - edge(h) - m, h) }, line, style = Stroke(pen))
    drawArc(line, 0f, 180f, false, Offset(w * 0.38f, t - h * 0.045f), Size(w * 0.24f, h * 0.09f), style = Stroke(pen))
    drawPath(Path().apply { moveTo(w * 0.19f, h); lineTo(w * 0.225f, h * 0.83f); lineTo(w * 0.775f, h * 0.83f); lineTo(w * 0.81f, h) }, line, style = Stroke(pen))
    drawPath(Path().apply { moveTo(w * 0.345f, h); lineTo(w * 0.36f, h * 0.93f); lineTo(w * 0.64f, h * 0.93f); lineTo(w * 0.655f, h) }, line, style = Stroke(pen))
    listOf(w * 0.15f, w * 0.85f).forEach { x ->
        val c = Offset(x, 6.dp.toPx())
        drawCircle(Brush.radialGradient(listOf(Color.White.copy(alpha = 0.42f), Color.Transparent), c, w * 0.3f), w * 0.3f, c)
    }
}

/** A két csapat szemben: a hazai fent, lefelé támad, ezért a bal oldala a kép jobb szélén van. */
@Composable
internal fun BothPitch(
    home: LineupTeam, away: LineupTeam, h: LineupBoard.Shape, a: LineupBoard.Shape, tags: (LineupPlayer, LineupTeam) -> List<LineupBoard.Tag>, open: (LineupPlayer, LineupTeam) -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth().background(Grass)) {
        HalfPitch(home, h.rows.map { it.reversed() }, true, tags, open)
        HalfPitch(away, a.rows.reversed(), false, tags, open)
    }
}

@Composable
private fun HalfPitch(
    t: LineupTeam, rows: List<List<LineupPlayer>>, top: Boolean, tags: (LineupPlayer, LineupTeam) -> List<LineupBoard.Tag>, open: (LineupPlayer, LineupTeam) -> Unit
) {
    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
        val w = maxWidth
        val step = 78.dp
        val h = step * rows.size.coerceAtLeast(4) + 14.dp
        Canvas(modifier = Modifier.fillMaxWidth().height(h)) {
            val pen = Stroke(2.dp.toPx())
            val line = Color.White.copy(alpha = 0.5f)
            val m = 8.dp.toPx()
            for (i in 0..5 step 2) drawRect(Color.White.copy(alpha = 0.05f), Offset(0f, size.height / 6 * (if (top) i else i + 1)), Size(size.width, size.height / 6))
            // A vonalak a hazai térfélre vannak mérve, a vendégét tükrözzük
            fun y(v: Float) = if (top) v else size.height - v
            fun box(x: Float, d: Float) = drawPath(Path().apply { moveTo(x, y(m)); lineTo(x, y(d)); lineTo(size.width - x, y(d)); lineTo(size.width - x, y(m)) }, line, style = pen)
            box(m, size.height)
            box(size.width * 0.23f, size.height * 0.29f)
            box(size.width * 0.37f, size.height * 0.12f)
            drawLine(line, Offset(m, y(m)), Offset(size.width - m, y(m)), pen.width)
            val r = size.width * 0.14f
            drawArc(line, if (top) 180f else 0f, 180f, false, Offset(size.width / 2 - r, y(size.height) - r), Size(r * 2, r * 2), style = pen)
        }
        Column(modifier = Modifier.padding(top = if (top) 4.dp else 10.dp)) {
            if (rows.isEmpty()) Text("${t.name}: még nincs kezdőcsapat.", modifier = Modifier.padding(40.dp), color = Color.White, fontSize = 16.sp)
            rows.forEach { row ->
                Row(modifier = Modifier.fillMaxWidth().height(step), horizontalArrangement = Arrangement.Center) {
                    val slot = if (row.size == 1) w * 0.4f else w * 0.98f / row.size * (if (row.size == 2) 0.8f else 1f)
                    row.forEach { p -> PlayerTile(p, t.color, 38.dp, slot, 13, Color.White, tags(p, t), p in t.side.off) { open(p, t) } }
                }
            }
        }
    }
}

/** A párharcok kis pályája: a támadó csapat balról jobbra játszik. */
@Composable
internal fun ZonePitch(zones: List<LineupBoard.Zone>, selected: LineupBoard.Zone, modifier: Modifier, onSelect: (LineupBoard.Zone) -> Unit) {
    BoxWithConstraints(modifier = modifier.fillMaxWidth().height(168.dp).background(Grass)) {
        val w = maxWidth
        Canvas(modifier = Modifier.fillMaxSize()) {
            val pen = Stroke(2.dp.toPx())
            val line = Color.White.copy(alpha = 0.45f)
            val m = 6.dp.toPx()
            drawRect(line, Offset(m, m), Size(size.width - 2 * m, size.height - 2 * m), style = pen)
            drawLine(line, Offset(size.width / 2, m), Offset(size.width / 2, size.height - m), pen.width)
            drawCircle(line, 28.dp.toPx(), Offset(size.width / 2, size.height / 2), style = pen)
            val bh = size.height * 0.5f
            val bw = 44.dp.toPx()
            drawRect(line, Offset(m, (size.height - bh) / 2), Size(bw, bh), style = pen)
            drawRect(line, Offset(size.width - m - bw, (size.height - bh) / 2), Size(bw, bh), style = pen)
        }
        zones.forEach { z ->
            val (x, y) = when (z) {
                LineupBoard.Zone.LEFT -> w * 0.60f to 14.dp
                LineupBoard.Zone.BOX -> w * 0.60f to 63.dp
                LineupBoard.Zone.MIDDLE -> w * 0.16f to 63.dp
                LineupBoard.Zone.RIGHT -> w * 0.60f to 112.dp
            }
            Box(
                modifier = Modifier.offset(x = x, y = y).size(116.dp, 43.dp).clip(Skewed(9.dp)).background(if (z == selected) PageTone.GOLD else PageTone.NIGHT).clickable { onSelect(z) },
                contentAlignment = Alignment.Center
            ) { Text(z.label, color = if (z == selected) PageTone.NIGHT else Color.White, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1) }
        }
    }
}
