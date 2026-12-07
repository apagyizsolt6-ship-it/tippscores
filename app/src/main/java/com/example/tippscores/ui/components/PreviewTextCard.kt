package com.example.tippscores.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.tippscores.domain.PreviewParagraph
import com.example.tippscores.ui.theme.LocalAppColors

/** Szöveges meccs-előnézet: rövid, olvasható bekezdések a modell becsléséből. */
@Composable
fun PreviewTextCard(paragraphs: List<PreviewParagraph>) {
    if (paragraphs.isEmpty()) return
    val colors = LocalAppColors.current
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = colors.cardBackground,
        border = BorderStroke(0.8.dp, colors.divider.copy(alpha = 0.55f))
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Text("📝 Meccs-előnézet", color = colors.primaryText, fontWeight = FontWeight.ExtraBold, fontSize = 15.sp)
            Text("A modell és a tabella adataiból, röviden.", color = colors.secondaryText, fontSize = 11.sp)
            paragraphs.forEach { p ->
                Spacer(Modifier.height(10.dp))
                Row {
                    Text(p.icon, fontSize = 16.sp)
                    Spacer(Modifier.width(8.dp))
                    Column {
                        Text(p.title, color = colors.primaryText, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                        Text(
                            p.text,
                            color = colors.secondaryText,
                            fontSize = 12.sp,
                            lineHeight = 17.sp,
                            modifier = Modifier.padding(top = 1.dp)
                        )
                    }
                }
            }
        }
    }
}
