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
import com.example.tippscores.data.local.BankrollStore
import com.example.tippscores.data.local.SlipStore
import com.example.tippscores.domain.RiskGuard
import com.example.tippscores.ui.theme.LocalAppColors
import java.util.Locale

/** Kockázati kép: nyitott kitettség, heti eredmény, vesztes széria, figyelmeztetések. */
@Composable
fun RiskCard(version: Int = 0) {
    val colors = LocalAppColors.current
    val context = LocalContext.current
    val snapshot = remember(version) {
        RiskGuard.snapshot(SlipStore(context).slips(), BankrollStore(context).effectiveInitial)
    }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = colors.cardBackground,
        border = androidx.compose.foundation.BorderStroke(0.8.dp, colors.divider.copy(alpha = 0.55f))
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Text(
                "🛡 Kockázatkezelő",
                color = colors.primaryText,
                fontWeight = FontWeight.Bold,
                fontSize = 14.sp
            )
            Spacer(Modifier.height(6.dp))

            Line("Nyitott szelvények", "${snapshot.openCount} db, " + money(snapshot.openStake.toDouble()) + " Ft")
            Line(
                "Kitettség a kerethez",
                snapshot.exposureShare?.let { String.format(Locale.US, "%.0f%%", it * 100) }
                    ?: "nincs keret beállítva"
            )
            Line("Utolsó 7 nap (lezárt)", signedMoney(snapshot.weekProfit) + " Ft")
            Line("Vesztes széria", "${snapshot.losingStreak} szelvény")

            Spacer(Modifier.height(6.dp))
            if (snapshot.warnings.isEmpty()) {
                Text("✅ Nincs aggasztó jel.", color = Color(0xFF16A34A), fontSize = 11.sp)
            } else {
                snapshot.warnings.forEach {
                    Text(
                        (if (it.severity >= 2) "⚠ " else "ℹ️ ") + it.text,
                        modifier = Modifier.padding(top = 2.dp),
                        color = if (it.severity >= 2) Color(0xFFDC2626) else colors.secondaryText,
                        fontSize = 11.sp,
                        fontWeight = if (it.severity >= 2) FontWeight.SemiBold else FontWeight.Normal
                    )
                }
            }
            Text(
                "Irányelvek: egy szelvény legfeljebb a keret 5%-a, a nyitott tétek együtt legfeljebb 20%-a.",
                modifier = Modifier.padding(top = 6.dp),
                color = colors.tertiaryText,
                fontSize = 9.sp
            )
        }
    }
}

@Composable
private fun Line(label: String, value: String) {
    val colors = LocalAppColors.current
    androidx.compose.foundation.layout.Row(modifier = Modifier.fillMaxWidth().padding(vertical = 1.dp)) {
        Text(label, color = colors.secondaryText, fontSize = 11.sp, modifier = Modifier.weight(1f))
        Text(value, color = colors.primaryText, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
    }
}

private fun money(v: Double): String = String.format(Locale.US, "%,.0f", v).replace(',', ' ')

private fun signedMoney(v: Double): String = (if (v >= 0) "+" else "") + money(v)
