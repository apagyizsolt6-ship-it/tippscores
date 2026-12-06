package com.example.tippscores.ui.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.tippscores.data.local.CalibrationLogStore
import com.example.tippscores.domain.LeagueProfileSet
import com.example.tippscores.ui.theme.LocalAppColors

/** Bajnokságonként tanult korrekciók: gólszint, hazai előny, döntetlenarány. */
@Composable
fun LeagueProfilesCard(version: Int = 0) {
    val colors = LocalAppColors.current
    val context = LocalContext.current
    val profiles = remember(version) {
        try {
            CalibrationLogStore(context).leagueProfiles()
        } catch (_: Exception) {
            LeagueProfileSet.EMPTY
        }
    }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = colors.cardBackground,
        border = androidx.compose.foundation.BorderStroke(0.8.dp, colors.divider.copy(alpha = 0.55f))
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Text(
                "🌍 Liga-profilok",
                color = colors.primaryText,
                fontWeight = FontWeight.Bold,
                fontSize = 14.sp
            )
            Text(
                "Minden bajnokságra külön megtanuljuk a gólszintet, a hazai előnyt és a döntetlenek " +
                    "arányát a lezárt meccsekből. Kevés meccsnél csak kis mértékben érvényesül.",
                color = colors.tertiaryText,
                fontSize = 10.sp
            )
            Spacer(Modifier.height(6.dp))
            if (profiles.isEmpty) {
                Text(
                    "Még nincs elég lezárt meccs bajnokságonként (legalább 15 kell).",
                    color = colors.secondaryText,
                    fontSize = 11.sp
                )
            } else {
                profiles.lines(8).forEach { line ->
                    Text(
                        line,
                        modifier = Modifier.padding(top = 2.dp),
                        color = colors.secondaryText,
                        fontSize = 10.sp
                    )
                }
            }
        }
    }
}
