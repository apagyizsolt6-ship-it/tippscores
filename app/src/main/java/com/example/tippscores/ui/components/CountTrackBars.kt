package com.example.tippscores.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.tippscores.domain.CountTrack
import com.example.tippscores.ui.theme.AppColorScheme

/** Élő számlálók egy szelvénylábhoz: a sáv a vonalig tart, a függőleges jel azt mutatja, hol kellene most állnia. */
@Composable
internal fun CountTrackBars(tracks: List<CountTrack>, colors: AppColorScheme) {
    // Színes kinézetben gyűrűs darabszám-mérő
    if (com.example.tippscores.ui.theme.CardHomeSettings.isColor && com.example.tippscores.data.local.UiLayout.visible(com.example.tippscores.data.local.UiLayout.PR_COUNT)) {
        CountRings(tracks)
        return
    }
    tracks.forEach { t ->
        val color = when (t.state) {
            CountTrack.State.DONE, CountTrack.State.GOOD -> Color(0xFF1E9A63)
            CountTrack.State.BEHIND -> Color(0xFFD98200)
            CountTrack.State.LOST -> Color(0xFFC2303A)
            CountTrack.State.UNKNOWN -> colors.secondaryText
        }
        Column(modifier = Modifier.fillMaxWidth().padding(start = 24.dp, top = 6.dp, bottom = 6.dp)) {
            Row(modifier = Modifier.fillMaxWidth()) {
                Text(t.label, modifier = Modifier.weight(1f), color = colors.primaryText, fontSize = 14.sp, lineHeight = 18.sp, fontWeight = FontWeight.SemiBold)
                if (t.value != null) Text("${t.value}", modifier = Modifier.padding(start = 10.dp), color = color, fontSize = 20.sp, lineHeight = 22.sp, fontWeight = FontWeight.ExtraBold)
            }
            if (t.value != null) Canvas(modifier = Modifier.fillMaxWidth().padding(vertical = 5.dp).height(12.dp)) {
                drawRect(colors.secondaryText.copy(alpha = 0.22f), Offset(0f, 2.dp.toPx()), Size(size.width, size.height - 4.dp.toPx()))
                drawRect(color, Offset(0f, 2.dp.toPx()), Size(size.width * t.fill, size.height - 4.dp.toPx()))
                t.pace?.let { drawRect(colors.primaryText, Offset((size.width - 3.dp.toPx()) * it, 0f), Size(3.dp.toPx(), size.height)) }
            }
            Text(t.text, color = colors.secondaryText, fontSize = 14.sp, lineHeight = 18.sp)
        }
    }
}
