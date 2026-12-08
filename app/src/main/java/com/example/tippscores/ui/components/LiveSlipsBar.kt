package com.example.tippscores.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.tippscores.data.local.Slip
import com.example.tippscores.data.model.Match
import com.example.tippscores.domain.SlipMood
import com.example.tippscores.domain.SlipNow
import com.example.tippscores.ui.theme.AppColorScheme
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Az Élő fülön a nyitott szelvények élő állása: szelvényenként nyerésre / vesztésre álló lábak.
 * Csak azokat mutatja, aminek legalább egy lába elkezdődött vagy eldőlt. Koppintásra a Szelvény fül nyílik.
 */
@Composable
fun LiveSlipsBar(
    slips: List<Slip>,
    matches: List<Match>,
    colors: AppColorScheme,
    onOpen: () -> Unit
) {
    val context = LocalContext.current
    // Az élő szöglet-/lapszám frissülésekor újraszámolódik
    @Suppress("UNUSED_VARIABLE") val countsVersion = com.example.tippscores.domain.LiveCountsCache.version
    val rows = slips.mapNotNull { slip ->
        val r = SlipNow.evaluate(slip, legNowStates(slip, matches))
        if (r.winning + r.losing + r.won + r.lost == 0) null else slip to r
    }.take(4)
    if (rows.isEmpty()) return

    val good = Color(0xFF16A34A)
    val bad = Color(0xFFDC2626)
    val warn = Color(0xFFD97706)

    Surface(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp).clickable { onOpen() },
        shape = RoundedCornerShape(14.dp),
        color = colors.cardBackground,
        border = BorderStroke(0.8.dp, colors.divider.copy(alpha = 0.55f))
    ) {
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Text("🎟 Nyitott szelvényeim élőben", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = colors.secondaryText)
            rows.forEach { (slip, r) ->
                val moodColor = when (r.mood) {
                    SlipMood.SAFE, SlipMood.WON -> good
                    SlipMood.DANGER, SlipMood.LOST -> bad
                    else -> warn
                }
                val name = slip.name?.takeIf { it.isNotBlank() }
                    ?: slip.legs.firstOrNull()?.let { "${it.homeTeam} – ${it.awayTeam}" }.orEmpty()
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        name + if (slip.legs.size > 1) " +${slip.legs.size - 1}" else "",
                        modifier = Modifier.weight(1f),
                        fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, color = colors.primaryText
                    )
                    Text("✓${r.won + r.winning}", fontSize = 11.sp, color = good, fontWeight = FontWeight.Bold)
                    Text("✗${r.lost + r.losing}", fontSize = 11.sp, color = bad, fontWeight = FontWeight.Bold)
                    Text("${money(r.current)} / ${money(r.best)}", fontSize = 11.sp, color = colors.secondaryText)
                    Text(r.mood.label, fontSize = 10.sp, fontWeight = FontWeight.Bold, color = moodColor)
                    Text(
                        "📋",
                        fontSize = 14.sp,
                        modifier = Modifier.clickable {
                            val store = com.example.tippscores.data.local.SlipStore(context)
                            var added = 0
                            slip.legs.forEach { leg ->
                                if (store.addToDraft(
                                        leg.copy(won = null, voided = false, odd = leg.originalOdd ?: leg.odd, originalOdd = null)
                                    )
                                ) added++
                            }
                            android.widget.Toast.makeText(
                                context, "📋 $added tipp átmásolva az új szelvényre", android.widget.Toast.LENGTH_SHORT
                            ).show()
                            onOpen()
                        }.padding(start = 4.dp)
                    )
                }
            }
        }
    }
}

private fun money(v: Double): String =
    String.format(Locale.US, "%,d", v.roundToInt()).replace(',', ' ')
