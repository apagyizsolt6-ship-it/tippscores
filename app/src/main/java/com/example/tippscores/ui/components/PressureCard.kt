package com.example.tippscores.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.tippscores.data.local.PressureSample
import com.example.tippscores.data.local.PressureStore
import com.example.tippscores.data.model.MatchStatistic
import com.example.tippscores.ui.theme.LocalAppColors
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

private val HomeColor = Color(0xFF2563EB)
private val AwayColor = Color(0xFFDC2626)

/**
 * Élő nyomásgörbe: melyik csapat mennyire uralja a meccset. Fent (kék) a hazai,
 * lent (piros) a vendég nyomása szerepel; az oszlopok az egyes időszakokat mutatják.
 */
@Composable
fun PressureCard(
    matchId: String,
    status: String,
    stats: List<MatchStatistic>,
    homeTeam: String,
    awayTeam: String,
    isLive: Boolean
) {
    val colors = LocalAppColors.current
    val context = LocalContext.current

    val minute = currentMinuteOf(status) ?: 90

    var samples by remember(matchId) {
        mutableStateOf(PressureStore.samples(context, matchId))
    }

    // Minden frissülő statisztikánál új pillanatfelvétel (csak élő meccsnél gyűjtünk)
    LaunchedEffect(stats, isLive) {
        if (isLive) {
            samples = PressureStore.record(context, matchId, minute, stats)
        }
    }

    val latest = samples.lastOrNull() ?: PressureStore.indexOf(stats)?.let {
        PressureSample(minute, it.first, it.second)
    }

    if (latest != null && (latest.home + latest.away) > 0f) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            color = colors.cardBackground,
        border = androidx.compose.foundation.BorderStroke(0.8.dp, colors.divider.copy(alpha = 0.55f))
        ) {
            Column(modifier = Modifier.padding(14.dp)) {
                Text(
                    "🌊 Nyomásgörbe",
                    color = colors.primaryText,
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp
                )
                Text(
                    "Lövésekből, szögletekből és támadásokból számolva. Az app megnyitott " +
                        "állapotában gyűjt adatot, ezért a megnyitás előtti rész egyetlen átlagoszlop.",
                    color = colors.secondaryText,
                    fontSize = 10.sp
                )

                Spacer(Modifier.height(10.dp))

                val total = latest.home + latest.away
                val homeShare = (latest.home / total * 100f).roundToInt()

                Row(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        "$homeTeam $homeShare%",
                        modifier = Modifier.weight(1f),
                        color = HomeColor,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp,
                        maxLines = 1
                    )
                    Text(
                        "${100 - homeShare}% $awayTeam",
                        color = AwayColor,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp,
                        maxLines = 1
                    )
                }

                Spacer(Modifier.height(4.dp))

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .weight(max(0.01f, latest.home))
                            .height(8.dp)
                            .background(HomeColor)
                    )
                    Box(
                        modifier = Modifier
                            .weight(max(0.01f, latest.away))
                            .height(8.dp)
                            .background(AwayColor)
                    )
                }

                Spacer(Modifier.height(12.dp))

                val bars = intervalBars(samples)

                if (bars.isEmpty()) {
                    Text(
                        if (isLive) "Az idővonal a következő frissítések után rajzolódik ki."
                        else "A meccs közbeni idővonal nem áll rendelkezésre (a görbét csak élő meccs közben gyűjti az app).",
                        color = colors.tertiaryText,
                        fontSize = 11.sp
                    )
                } else {
                    val axis = colors.divider
                    val maxMinute = max(90, bars.maxOf { it.endMinute })

                    Canvas(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(110.dp)
                    ) {
                        val mid = size.height / 2f
                        val half = mid - 4f

                        bars.forEach { bar ->
                            val x0 = bar.startMinute / maxMinute.toFloat() * size.width
                            val x1 = bar.endMinute / maxMinute.toFloat() * size.width
                            val width = max(2f, x1 - x0 - 1.5f)
                            val h = abs(bar.value) * half

                            if (bar.value >= 0f) {
                                drawRect(
                                    HomeColor.copy(alpha = 0.85f),
                                    topLeft = Offset(x0, mid - h),
                                    size = Size(width, h)
                                )
                            } else {
                                drawRect(
                                    AwayColor.copy(alpha = 0.85f),
                                    topLeft = Offset(x0, mid),
                                    size = Size(width, h)
                                )
                            }
                        }

                        // Középvonal és félidő
                        drawLine(axis, Offset(0f, mid), Offset(size.width, mid), strokeWidth = 2f)
                        val ht = 45f / maxMinute * size.width
                        drawLine(axis, Offset(ht, 0f), Offset(ht, size.height), strokeWidth = 1.5f)
                    }

                    Spacer(Modifier.height(4.dp))

                    Row(modifier = Modifier.fillMaxWidth()) {
                        Text("0'", color = colors.tertiaryText, fontSize = 10.sp, modifier = Modifier.weight(1f))
                        Text("45'", color = colors.tertiaryText, fontSize = 10.sp, modifier = Modifier.weight(1f))
                        Text("${maxMinute}'", color = colors.tertiaryText, fontSize = 10.sp)
                    }
                }
            }
        }
    }
}

internal class PressureBar(
    val startMinute: Int,
    val endMinute: Int,
    /** -1..1: pozitív = hazai nyomás, negatív = vendég nyomás */
    val value: Float
)

internal fun intervalBars(samples: List<PressureSample>): List<PressureBar> {
    if (samples.isEmpty()) return emptyList()

    val bars = mutableListOf<PressureBar>()
    var prev = PressureSample(0, 0f, 0f)

    samples.forEach { sample ->
        val dh = max(0f, sample.home - prev.home)
        val da = max(0f, sample.away - prev.away)
        val activity = dh + da

        if (sample.minute > prev.minute && activity > 0f) {
            // Kevés aktivitásnál a görbe visszafogott marad (nem ugrál zajra)
            val value = (dh - da) / max(activity, 3f)
            bars += PressureBar(prev.minute, sample.minute, value.coerceIn(-1f, 1f))
        }
        prev = sample
    }

    return bars
}
