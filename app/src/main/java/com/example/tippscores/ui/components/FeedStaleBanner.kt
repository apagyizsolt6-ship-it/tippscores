package com.example.tippscores.ui.components

import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.tippscores.data.remote.FeedStatus
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

private const val STALE_AFTER_MS = 60 * 60 * 1000L

/** Figyelmeztetés, ha a StatPal napi feedje régóta nem frissült (a hiba náluk van). */
@Composable
fun FeedStaleBanner(modifier: Modifier = Modifier) {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(30_000)
            now = System.currentTimeMillis()
        }
    }

    val updated = FeedStatus.updatedAtMillis
    val age = now - updated

    if (updated > 0 && age > STALE_AFTER_MS) {
        val hours = age / 3_600_000L
        val minutes = (age / 60_000L) % 60
        val fmt = SimpleDateFormat("MM.dd. HH:mm", Locale.getDefault())
        fmt.timeZone = TimeZone.getTimeZone("UTC")
        Surface(
            modifier = modifier.padding(horizontal = 12.dp, vertical = 4.dp),
            shape = RoundedCornerShape(14.dp),
            color = Color(0xEEB45309)
        ) {
            Text(
                "⚠ A StatPal adatai ${if (hours > 0) "${hours} órája " else ""}${minutes} perce " +
                    "nem frissültek (utolsó: ${fmt.format(Date(updated))} UTC). A hiba a szolgáltatónál van.",
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                color = Color.White,
                fontWeight = FontWeight.SemiBold,
                fontSize = 11.sp
            )
        }
    }
}
