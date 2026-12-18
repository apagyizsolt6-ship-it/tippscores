package com.example.tippscores.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.tippscores.data.model.Match
import com.example.tippscores.domain.TipWhy

/**
 * Egy tipp arca: mit tippel, melyik meccsen, mennyit ad, mekkora az esélye, és miért.
 * [price]: a szorzó; null, ha nincs mérés, ekkor a „+” kéri be. [onPrice] null: a tipp nem tehető szelvényre.
 */
@Composable
internal fun TipFace(
    match: Match?, title: String, sub: String, price: Double?, onSlip: Boolean, onPrice: (() -> Unit)?, chance: Double, why: String,
    tag: String = "", tagColor: Color = SettingOn
) {
    val tone = PageTone.now()
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (match != null) {
                val (h, a) = teamColors(match)
                TeamPair(h, a)
            }
            Column(modifier = Modifier.weight(1f).padding(start = if (match != null) 11.dp else 0.dp, end = 10.dp)) {
                Text(title, color = tone.ink, fontSize = 18.sp, lineHeight = 21.sp, fontWeight = FontWeight.ExtraBold, maxLines = 3, overflow = TextOverflow.Ellipsis)
                Text(sub, color = tone.soft, fontSize = 14.sp, lineHeight = 17.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            if (price != null || onPrice != null) Text(
                price?.let { oddShort(it) } ?: "+",
                modifier = Modifier.width(78.dp).clip(RoundedCornerShape(8.dp)).background(if (onSlip) PageTone.GOLD else tone.pick)
                    .clickable(enabled = onPrice != null) { onPrice?.invoke() }.padding(vertical = 11.dp)
                    .semantics { contentDescription = (price?.let { "Szorzó ${oddShort(it)}" } ?: "Szorzó beírása") + if (onSlip) ", a szelvényen van" else if (onPrice != null) ", szelvényre teszem" else "" },
                color = if (onSlip) PageTone.NIGHT else tone.onPick, fontSize = 22.sp, lineHeight = 26.sp, fontWeight = FontWeight.Black, textAlign = TextAlign.Center, maxLines = 1
            )
        }
        val need = price?.takeIf { it > 1.0 }?.let { (1.0 / it).toFloat() }
        Box(
            Modifier.padding(top = 15.dp, bottom = 8.dp).fillMaxWidth().height(12.dp).drawBehind {
                // A jel kilóg a sávból, ezért azt a vágáson kívül rajzoljuk
                if (need != null) drawRect(tone.ink, Offset(size.width * need - 1.5.dp.toPx(), -5.dp.toPx()), Size(3.dp.toPx(), size.height + 10.dp.toPx()))
            }.semantics { contentDescription = "A modell esélye ${Math.round(chance * 100)}%" }
        ) {
            Box(Modifier.fillMaxWidth().height(12.dp).clip(Skewed(3.dp)).background(tone.line)) {
                Box(Modifier.fillMaxWidth(chance.toFloat().coerceIn(0.02f, 1f)).height(12.dp).background(if (need == null || chance >= need) SettingOn else Color(0xFFC9404B)))
            }
            if (need != null) Box(Modifier.fillMaxWidth().height(12.dp).drawBehind {
                drawRect(tone.ink, Offset(size.width * need - 1.5.dp.toPx(), 0f), Size(3.dp.toPx(), size.height))
            })
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("${Math.round(chance * 100)}% esély", color = tone.ink, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1)
            Text(
                TipWhy.gap(chance, price), modifier = Modifier.weight(1f).padding(start = 10.dp), color = tone.soft, fontSize = 13.sp, lineHeight = 16.sp,
                textAlign = TextAlign.End, maxLines = 2
            )
        }
        if (why.isNotEmpty()) Text(why, modifier = Modifier.padding(top = 7.dp), color = tone.ink, fontSize = 15.sp, lineHeight = 20.sp)
        if (tag.isNotEmpty()) Row(modifier = Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.width(11.dp).height(16.dp).clip(Skewed(4.dp)).background(tagColor))
            Text(tag, modifier = Modifier.padding(start = 7.dp), color = tone.soft, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 2)
        }
    }
}

/** A kártya részleteit nyitó sor. */
@Composable
internal fun TipMore(open: Boolean, onClick: () -> Unit) {
    val tone = PageTone.now()
    Text(
        if (open) "Kevesebb" else "Részletek", modifier = Modifier.clickable(onClick = onClick).padding(top = 10.dp, bottom = 4.dp, end = 20.dp),
        color = tone.ink, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold
    )
}
