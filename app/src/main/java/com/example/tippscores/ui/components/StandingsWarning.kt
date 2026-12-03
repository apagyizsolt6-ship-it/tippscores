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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.tippscores.data.local.LeagueCooldown
import com.example.tippscores.data.model.StandingRow

/**
 * Figyelmeztetés, ha a bajnokság tabellája nem érhető el (üres válasz vagy a bajnokság hibák miatt
 * szünetel): ilyenkor a modell az alapértelmezett gólátlagokra épül, ezért bizonytalanabb.
 * null = még töltődik, nem jelzünk semmit.
 */
@Composable
fun StandingsWarning(leagueId: String?, standings: List<StandingRow>?) {
    val context = LocalContext.current
    val missing = standings != null && standings.isEmpty()
    val paused = remember(leagueId, missing) {
        missing && !leagueId.isNullOrBlank() &&
            LeagueCooldown.isPaused(context, LeagueCooldown.STANDINGS, leagueId)
    }

    if (missing) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(12.dp),
            color = Color(0xFFFEF3C7)
        ) {
            Column(modifier = Modifier.padding(12.dp)) {
                Text(
                    "⚠ Ehhez a bajnoksághoz nincs tabella-adat",
                    color = Color(0xFF92400E),
                    fontWeight = FontWeight.Bold,
                    fontSize = 12.sp
                )
                Text(
                    "Az előrejelzés csak az alapértelmezett gólátlagokra épül, ezért bizonytalan, és az " +
                        "értékes tippek közt a megbízhatósága is alacsonyabb." +
                        (if (paused) " A bajnokság lekérdezése ismétlődő hibák miatt átmenetileg szünetel." else ""),
                    color = Color(0xFF92400E),
                    fontSize = 11.sp
                )
            }
        }
        Spacer(Modifier.height(10.dp))
    }
}
