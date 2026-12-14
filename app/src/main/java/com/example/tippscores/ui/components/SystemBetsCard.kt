package com.example.tippscores.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.tippscores.data.local.SlipLeg
import com.example.tippscores.domain.SystemBets
import com.example.tippscores.domain.SystemType
import com.example.tippscores.ui.theme.AppColorScheme
import com.example.tippscores.ui.theme.ThemeSettings
import java.util.Locale

private val SysGood = Color(0xFF16A34A)
private val SysBad = Color(0xFFDC2626)

private fun sysMoney(v: Double): String =
    String.format(Locale.US, "%,d", Math.round(v).toInt()).replace(',', ' ') + " Ft"

private fun sysSigned(v: Double): String =
    (if (v >= 0) "+" else "") + String.format(Locale.US, "%.1f", v) + "%"

/**
 * Rendszerszelvények a készülő szelvény tippjeiből (Trixie, Patent, Yankee, Lucky 15/31/63, Heinz,
 * "k az n-ből" rendszerek). Nem kell minden tippnek bejönnie: a tét egyenlően oszlik el a
 * kombinációk között. Egy típust kiválasztva a szelvény rendszerként kerül rögzítésre.
 */
@Composable
fun SystemBetsCard(
    legs: List<SlipLeg>,
    totalStake: Int,
    selected: String?,
    colors: AppColorScheme,
    onSelect: (String?) -> Unit
) {
    val accent = slipSkinLink(colors, ThemeSettings.accent)
    val types = remember(legs.size) { SystemBets.available(legs.size) }
    var open by rememberSaveable { mutableStateOf(false) }

    SlipSkinPanel(colors, RoundedCornerShape(12.dp), colors.statusChipBackground) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth().clickable { open = !open },
                verticalAlignment = androidx.compose.ui.Alignment.CenterVertically
            ) {
                Text(
                    "🧮 Rendszerszelvények",
                    modifier = Modifier.weight(1f),
                    color = colors.primaryText, fontWeight = FontWeight.Bold, fontSize = 13.sp
                )
                if (!open && selected != null) {
                    Text("✓ $selected  ", color = SysGood, fontWeight = FontWeight.Bold, fontSize = 11.sp)
                }
                Text(if (open) "▾" else "▸", color = accent, fontWeight = FontWeight.Bold, fontSize = 14.sp)
            }
            if (!open) return@Column
            Text(
                "Nem kell minden tippnek bejönnie: a tét egyenlően oszlik el a kombinációk között, és már " +
                    "néhány nyerő láb is fizethet. Egy típust kiválasztva a szelvény rendszerként kerül rögzítésre.",
                color = colors.tertiaryText,
                fontSize = 10.sp
            )

            if (types.isEmpty()) {
                Spacer(Modifier.height(6.dp))
                Text(
                    "Rendszerhez ${SystemBets.MIN_LEGS}–${SystemBets.MAX_LEGS} tipp kell a szelvényen " +
                        "(most ${legs.size} van).",
                    color = colors.secondaryText,
                    fontSize = 11.sp
                )
            } else {
                types.forEach { type ->
                    Spacer(Modifier.height(8.dp))
                    SystemItem(
                        type = type,
                        legs = legs,
                        totalStake = totalStake,
                        isSelected = type.name == selected,
                        colors = colors,
                        accent = accent,
                        onClick = { onSelect(if (type.name == selected) null else type.name) }
                    )
                }
            }
        }
    }
}

@Composable
private fun SystemItem(
    type: SystemType,
    legs: List<SlipLeg>,
    totalStake: Int,
    isSelected: Boolean,
    colors: AppColorScheme,
    accent: Color,
    onClick: () -> Unit
) {
    val calc = remember(legs, type, totalStake) {
        SystemBets.calc(legs, type.sizes, totalStake.toDouble())
    }

    SlipSkinPanel(
        colors, RoundedCornerShape(10.dp), colors.cardBackground,
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick),
        classicBorder = if (isSelected) BorderStroke(2.dp, accent) else null
    ) {
        Column(modifier = Modifier.padding(10.dp)) {
            Row {
                Text(
                    type.name,
                    modifier = Modifier.weight(1f),
                    color = colors.primaryText,
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp
                )
                Text(
                    if (isSelected) "✓ Kiválasztva" else "Kiválaszt",
                    color = if (isSelected) SysGood else accent,
                    fontWeight = FontWeight.Bold,
                    fontSize = 11.sp
                )
            }
            Text(type.description, color = colors.secondaryText, fontSize = 10.sp)

            Spacer(Modifier.height(4.dp))
            if (totalStake > 0) {
                Text(
                    "${calc.bets} fogadás × ${sysMoney(calc.unitStake)} = ${sysMoney(calc.totalStake)}",
                    color = colors.primaryText,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    "Legnagyobb nyeremény (minden tipp bejön): ${sysMoney(calc.maxReturn)}",
                    color = colors.secondaryText,
                    fontSize = 10.sp
                )
                Text(
                    "Várható hozam ${sysSigned(calc.expectedProfitPercent)} • esély a nyereségre " +
                        String.format(Locale.US, "%.0f", calc.profitChance * 100) + "% • esély, hogy legalább " +
                        "egy fogadás nyer: " + String.format(Locale.US, "%.0f", calc.anyWinChance * 100) + "%",
                    color = if (calc.expectedProfitPercent >= 0) SysGood else colors.secondaryText,
                    fontSize = 10.sp
                )
                calc.breakEvenWins?.let { wins ->
                    Text(
                        "A tét visszajön, ha legalább $wins tipp bejön (a legrosszabb esetben is).",
                        color = colors.tertiaryText,
                        fontSize = 10.sp
                    )
                } ?: Text(
                    "Nincs olyan nyerő-lábszám, amely mellett a tét biztosan visszajönne.",
                    color = colors.tertiaryText,
                    fontSize = 10.sp
                )
            } else {
                Text(
                    "${calc.bets} fogadás: add meg a tétet a számításhoz.",
                    color = colors.secondaryText,
                    fontSize = 10.sp
                )
            }

            if (isSelected && totalStake > 0 && calc.worstReturnByWins.isNotEmpty()) {
                Spacer(Modifier.height(6.dp))
                Text(
                    "Legrosszabb eset a nyerő lábak száma szerint:",
                    color = colors.primaryText,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 10.sp
                )
                calc.worstReturnByWins.forEachIndexed { wins, ret ->
                    Row(modifier = Modifier.fillMaxWidth().padding(top = 1.dp)) {
                        Text("$wins nyerő tipp", modifier = Modifier.weight(1f), color = colors.secondaryText, fontSize = 10.sp)
                        Text(
                            sysMoney(ret) + " (" + (if (ret - calc.totalStake >= 0) "+" else "−") +
                                sysMoney(kotlin.math.abs(ret - calc.totalStake)) + ")",
                            color = if (ret >= calc.totalStake) SysGood else SysBad,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
                Text(
                    "Az esélyek a modell és a piac súlyozott becslései, függetlenséget feltételezve; nem garantált értékek.",
                    modifier = Modifier.padding(top = 4.dp),
                    color = colors.tertiaryText,
                    fontSize = 9.sp
                )
            }
        }
    }
}
