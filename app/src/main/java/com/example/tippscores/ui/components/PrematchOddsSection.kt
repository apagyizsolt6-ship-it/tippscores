package com.example.tippscores.ui.components

import com.example.tippscores.ui.theme.ThemeSettings
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.tippscores.data.model.OddsInfo
import com.example.tippscores.data.model.OddsMarket
import com.example.tippscores.ui.theme.AppColorScheme
import com.example.tippscores.ui.theme.LocalAppColors
import java.util.Locale

private val Accent: Color get() = ThemeSettings.accent

/**
 * Meccs előtti szorzók (a fogadóirodák átlaga és legjobb értéke, valószínűséggel).
 * A Szorzók fül ezt mutatja, amíg a meccs el nem kezdődik; utána az élő szorzók látszanak.
 */
@Composable
fun PrematchOddsSection(
    odds: OddsInfo?,
    loading: Boolean,
    finished: Boolean
) {
    val colors = LocalAppColors.current

    Column {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            color = colors.cardBackground
        ) {
            Column(modifier = Modifier.padding(15.dp)) {
                Text(
                    "Meccs előtti szorzók",
                    color = colors.primaryText,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 15.sp
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    when {
                        finished -> "A meccs véget ért – ezek a meccs előtti szorzók voltak."
                        else -> "A meccs kezdetéig ezek látszanak, kezdés után automatikusan az élő szorzók."
                    },
                    color = colors.tertiaryText,
                    fontSize = 10.sp
                )

                Spacer(Modifier.height(10.dp))

                if (loading) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(26.dp), strokeWidth = 3.dp)
                        Spacer(Modifier.height(8.dp))
                        Text("Szorzók betöltése…", color = colors.secondaryText, fontSize = 12.sp)
                    }
                } else if (odds == null || odds.markets.isEmpty()) {
                    Text(
                        "Ehhez a mérkőzéshez nincs elérhető meccs előtti szorzó.",
                        color = colors.tertiaryText,
                        fontSize = 11.sp
                    )
                } else {
                    if (odds.bookmakerCount > 0) {
                        Text(
                            "${odds.bookmakerCount} fogadóiroda átlaga",
                            color = colors.secondaryText,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(Modifier.height(8.dp))
                    }

                    odds.markets.forEachIndexed { index, market ->
                        if (index > 0) Spacer(Modifier.height(14.dp))
                        PrematchMarket(market, colors)
                    }
                }
            }
        }

        Spacer(Modifier.height(10.dp))
        Text(
            "A szorzók tájékoztató jellegűek. Fogadni csak felelősen, 18 éves kor felett!",
            color = colors.tertiaryText,
            fontSize = 9.sp
        )
    }
}

@Composable
private fun PrematchMarket(market: OddsMarket, colors: AppColorScheme) {
    Text(
        market.title,
        color = colors.secondaryText,
        fontWeight = FontWeight.Bold,
        fontSize = 11.sp
    )
    Spacer(Modifier.height(6.dp))

    val top = market.outcomes.maxByOrNull { it.probability }

    market.outcomes.forEach { outcome ->
        val isTop = outcome === top

        Column(modifier = Modifier.padding(vertical = 4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    outcome.label,
                    modifier = Modifier.weight(1f),
                    color = colors.primaryText,
                    fontWeight = if (isTop) FontWeight.ExtraBold else FontWeight.Normal,
                    fontSize = 12.sp
                )
                Text(
                    "${(outcome.probability * 100).toInt()}%",
                    color = colors.primaryText,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 12.sp,
                    modifier = Modifier.width(40.dp),
                    textAlign = TextAlign.End
                )
                Text(
                    String.format(Locale.US, "%.2f", outcome.average),
                    color = colors.secondaryText,
                    fontSize = 11.sp,
                    modifier = Modifier.width(46.dp),
                    textAlign = TextAlign.End
                )
            }

            Spacer(Modifier.height(3.dp))

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(RoundedCornerShape(3.dp))
                    .background(colors.divider)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(outcome.probability.toFloat().coerceIn(0f, 1f))
                        .height(6.dp)
                        .clip(RoundedCornerShape(3.dp))
                        .background(if (isTop) Accent else Color(0xFF94A3B8))
                )
            }

            if (outcome.best > outcome.average + 0.001) {
                Text(
                    "legjobb: ${String.format(Locale.US, "%.2f", outcome.best)}" +
                        (outcome.bestBookmaker?.let { " ($it)" } ?: ""),
                    color = colors.tertiaryText,
                    fontSize = 9.sp
                )
            }
        }
    }
}
