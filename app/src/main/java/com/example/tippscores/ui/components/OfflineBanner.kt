package com.example.tippscores.ui.components

import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.tippscores.data.remote.OfflineState
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Kis sáv a képernyő alján, ha az adatok a mentett (offline) másolatból jönnek. */
@Composable
fun OfflineBanner(modifier: Modifier = Modifier) {
    if (OfflineState.offline) {
        val saved = OfflineState.savedAt
        val whenText = if (saved > 0) {
            SimpleDateFormat("MM.dd. HH:mm", Locale.getDefault()).format(Date(saved))
        } else {
            "korábbi"
        }
        Surface(
            modifier = modifier.padding(12.dp),
            shape = RoundedCornerShape(20.dp),
            color = Color(0xE6334155)
        ) {
            Text(
                "📴 Offline – mentett adatok (mentve: $whenText)",
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                color = Color.White,
                fontWeight = FontWeight.SemiBold,
                fontSize = 11.sp
            )
        }
    }
}
