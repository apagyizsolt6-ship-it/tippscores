package com.example.tippscores.ui.components

import com.example.tippscores.ui.theme.ThemeSettings
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.tippscores.data.model.MatchPreview
import com.example.tippscores.data.model.Storyline
import com.example.tippscores.ui.theme.AppColorScheme
import com.example.tippscores.ui.theme.LocalAppColors

private val Accent: Color get() = ThemeSettings.accent
private val QuoteColor = Color(0xFF7C3AED)
private val DerbyColor = Color(0xFFEA580C)

/**
 * "Történetek" fül: a StatPal élő storyline-jai külön, olvasmányos kártyákon:
 * mérkőzés-háttér, a két csapat története, idézetek (játékos / edző), derbi-jelzés.
 * A szövegek automatikusan magyarra fordítódnak.
 */
@Composable
fun StoriesSection(
    preview: MatchPreview?,
    loading: Boolean,
    homeTeam: String,
    awayTeam: String
) {
    val colors = LocalAppColors.current

    val stories = preview?.storylines.orEmpty()
    val rivalry = preview?.rivalry

    // FIGYELEM: itt nincs korai return - a Compose (1.5.x) összeomlik tőle.
    Column {
        if (loading) {
            StoryCard(colors) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(26.dp), strokeWidth = 3.dp)
                    Spacer(Modifier.height(8.dp))
                    Text("Történetek betöltése…", color = colors.secondaryText, fontSize = 12.sp)
                }
            }
        } else if (stories.isEmpty() && rivalry == null) {
            StoryCard(colors) {
                Text(
                    "Ehhez a mérkőzéshez jelenleg nincsenek történetek. " +
                        "A StatPal főként a nagyobb ligák meccseihez készít háttérelemzéseket és idézeteket.",
                    color = colors.tertiaryText,
                    fontSize = 11.sp
                )
            }
        } else {
            if (rivalry != null) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    color = DerbyColor.copy(alpha = 0.14f)
                ) {
                    Text(
                        "🔥 $rivalry",
                        color = DerbyColor,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 14.sp,
                        modifier = Modifier.padding(14.dp)
                    )
                }
                Spacer(Modifier.height(10.dp))
            }

            // Szakaszok sorrendje: Mérkőzés, hazai, vendég
            val sections = stories.groupBy { it.section }
            val ordered = sections.keys.sortedBy {
                when (it) {
                    "Mérkőzés" -> 0
                    homeTeam -> 1
                    awayTeam -> 2
                    else -> 3
                }
            }

            ordered.forEachIndexed { sectionIndex, section ->
                val items = sections[section].orEmpty()
                if (sectionIndex > 0) Spacer(Modifier.height(10.dp))

                StoryCard(colors) {
                    Text(
                        sectionTitle(section, homeTeam, awayTeam),
                        color = Accent,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 14.sp
                    )
                    Spacer(Modifier.height(8.dp))

                    items.forEachIndexed { index, story ->
                        if (index > 0) Spacer(Modifier.height(12.dp))
                        StoryItem(story, colors)
                    }
                }
            }

            Spacer(Modifier.height(8.dp))
            Text(
                "Forrás: StatPal • a szövegek gépi fordítással készülnek.",
                color = colors.tertiaryText,
                fontSize = 9.sp
            )
        }
    }
}

private fun sectionTitle(section: String, home: String, away: String): String =
    when (section) {
        "Mérkőzés" -> "📰 A mérkőzésről"
        home -> "🏠 $section"
        away -> "🚌 $section"
        else -> section
    }

@Composable
private fun StoryItem(story: Storyline, colors: AppColorScheme) {
    val textHu = rememberHu(story.text) ?: story.text

    if (story.isQuote) {
        val speakerHu = rememberHu(story.speaker)
        val contextHu = rememberHu(story.context)

        Row(modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
            Box(
                modifier = Modifier
                    .width(3.dp)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(2.dp))
                    .background(QuoteColor)
            )
            Spacer(Modifier.width(10.dp))
            Column {
                Text(
                    "„$textHu”",
                    color = colors.primaryText,
                    fontStyle = FontStyle.Italic,
                    fontSize = 13.sp
                )
                val who = listOfNotNull(speakerHu, contextHu).joinToString(" • ")
                if (who.isNotBlank()) {
                    Spacer(Modifier.height(3.dp))
                    Text("— $who", color = colors.tertiaryText, fontSize = 10.sp)
                }
            }
        }
    } else {
        Text(textHu, color = colors.secondaryText, fontSize = 13.sp)
    }
}

@Composable
private fun StoryCard(colors: AppColorScheme, content: @Composable () -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = colors.cardBackground,
        border = androidx.compose.foundation.BorderStroke(0.8.dp, colors.divider.copy(alpha = 0.55f))
    ) {
        Column(modifier = Modifier.padding(15.dp)) {
            content()
        }
    }
}
