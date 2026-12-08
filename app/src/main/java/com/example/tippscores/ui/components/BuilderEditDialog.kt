package com.example.tippscores.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.tippscores.data.local.SlipLeg
import com.example.tippscores.data.local.SlipStore
import com.example.tippscores.data.model.Match
import com.example.tippscores.domain.BetMarkets
import com.example.tippscores.domain.BuilderCheck
import com.example.tippscores.data.localization.TeamNames
import com.example.tippscores.ui.theme.AppColorScheme
import com.example.tippscores.ui.theme.ThemeSettings
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * A szelvényen lévő fogadáskészítő-láb módosítása: részek elvétele / hozzáadása, új szorzó. Mentéskor a láb
 * helyére kerül az új (az azonos meccs lába felülíródik, a láb sorrendje a szelvényen az utolsó lesz).
 */
@Composable
fun BuilderEditDialog(
    leg: SlipLeg,
    match: Match?,
    store: SlipStore,
    colors: AppColorScheme,
    onDismiss: () -> Unit,
    onSaved: () -> Unit
) {
    val context = LocalContext.current
    val accent = ThemeSettings.accent
    val (lh, la) = remember(leg) { BuilderCheck.lambdasOf(leg) }
    val home = TeamNames.display(leg.homeTeam)
    val away = TeamNames.display(leg.awayTeam)

    // Szöglet/lap a letöltött statisztikától függetlenül is számolható (általános átlag, ha nincs adat)
    val counts by produceState<BetMarkets.Counts?>(BetMarkets.Counts.DEFAULT, leg.matchId) {
        value = if (match == null) BetMarkets.Counts.DEFAULT else withContext(Dispatchers.Default) { BuilderModel.counts(context, match) }
    }
    val grid = remember(lh, la) { BetMarkets.scoreGrid(lh, la) }
    val addable = remember(lh, la, counts) { BetMarkets.modelMarkets(lh, la, counts) }

    val parts = remember(leg) { mutableStateListOf<String>().apply { addAll(BetMarkets.parts(leg.outcome)) } }
    var customOdd by remember(leg) { mutableStateOf<String?>(null) }
    var notice by remember(leg) { mutableStateOf<String?>(null) }

    val unchanged = parts.toList() == BetMarkets.parts(leg.outcome)
    val feasible = parts.size < BetMarkets.MIN_PARTS || BetMarkets.feasible(parts)
    val needCounts = parts.any { BetMarkets.isCountPart(it) }
    val probability: Double? = when {
        parts.isEmpty() || !feasible -> null
        unchanged -> leg.modelProb
        needCounts && counts == null -> null
        else -> BetMarkets.jointProbability(parts, grid, counts)
    }
    val estimate = if (unchanged) leg.odd else probability?.let { BetMarkets.estimatedOdd(it) }
    val oddText = customOdd ?: estimate?.let { String.format(Locale.US, "%.2f", it) } ?: ""
    val odd = oddText.replace(',', '.').toDoubleOrNull()?.takeIf { it in 1.01..1000.0 }
    val canSave = parts.size in BetMarkets.MIN_PARTS..BetMarkets.MAX_PARTS && feasible && odd != null &&
        probability != null && probability > 0.0

    fun addPart(part: String) {
        if (part in parts || parts.size >= BetMarkets.MAX_PARTS) return
        customOdd = null
        notice = null
        // Azonos fajtájú, de eltérő egységű szöglet-/lapszám nem keverhető
        BetMarkets.countKindUnit(part)?.let { (kind, unit) ->
            parts.removeAll { p -> BetMarkets.countKindUnit(p)?.let { it.first == kind && it.second != unit } == true }
        }
        parts.add(part)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("🧩 Kombó módosítása", fontWeight = FontWeight.ExtraBold) },
        text = {
            Column(
                modifier = Modifier.heightIn(max = 480.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("$home – $away", color = colors.primaryText, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)

                Text("Részek (koppints a ✕-re az elvételhez)", color = colors.secondaryText, fontWeight = FontWeight.Bold, fontSize = 11.sp)
                parts.toList().forEach { p ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            BetMarkets.describePart(p, home, away),
                            modifier = Modifier.weight(1f),
                            color = colors.primaryText, fontSize = 12.sp
                        )
                        Text(
                            "✕",
                            modifier = Modifier.clickable {
                                customOdd = null
                                notice = null
                                parts.remove(p)
                            }.padding(8.dp),
                            color = Color(0xFFDC2626), fontWeight = FontWeight.Bold, fontSize = 14.sp
                        )
                    }
                }
                if (parts.size < BetMarkets.MIN_PARTS) {
                    Text("Legalább ${BetMarkets.MIN_PARTS} rész kell. Adj hozzá még egyet, vagy töröld az egész lábat a szelvényről.",
                        color = Color(0xFFE53935), fontSize = 11.sp)
                }

                Text("Rész hozzáadása (a modell árazza)", color = colors.secondaryText, fontWeight = FontWeight.Bold, fontSize = 11.sp)
                addable.forEach { market ->
                    val options = market.options.filter { it.part !in parts }
                    if (options.isNotEmpty()) {
                        Text(market.title, color = colors.tertiaryText, fontSize = 10.sp)
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            options.forEach { o ->
                                Surface(
                                    shape = RoundedCornerShape(50),
                                    color = colors.cardBackground,
                                    border = BorderStroke(0.8.dp, colors.divider.copy(alpha = 0.6f)),
                                    modifier = Modifier.clickable { addPart(o.part) }
                                ) {
                                    Text(
                                        "+ " + o.part.substringAfter(": ", o.part) + "  " +
                                            String.format(Locale.US, "%.0f", o.probability * 100) + "%",
                                        color = colors.primaryText, fontSize = 11.sp, fontWeight = FontWeight.SemiBold,
                                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp)
                                    )
                                }
                            }
                        }
                    }
                }
                Text(
                    "A kínálat a modell becslése (szorzó nélkül); a szorzót a fogadóirodád ajánlata szerint add meg.",
                    color = colors.tertiaryText, fontSize = 10.sp
                )

                if (!feasible) {
                    Text("Ez a kombináció nem teljesülhet egyszerre (a részek kizárják egymást).", color = Color(0xFFE53935), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                } else if (needCounts && counts == null && !unchanged) {
                    Text("Szöglet-/lapszámos részhez ehhez a meccshez nincs letöltött statisztika, ezért az esély nem számolható.", color = Color(0xFFE53935), fontSize = 11.sp)
                } else if (probability != null) {
                    Text("Közös esély: " + String.format(Locale.US, "%.1f", probability * 100) + "%", color = colors.primaryText, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Szorzó", color = colors.tertiaryText, fontSize = 12.sp)
                    Spacer(Modifier.width(8.dp))
                    OutlinedTextField(
                        value = oddText,
                        onValueChange = { customOdd = it.replace(',', '.') },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.width(110.dp)
                    )
                }
                OddQuickRow(onPick = { customOdd = it })
                if (!unchanged && probability != null) {
                    Text("A szorzó becslés: írd át a fogadóirodád valós szorzójára!", color = colors.tertiaryText, fontSize = 10.sp)
                }
                if (probability != null && odd != null && probability > 0.0) {
                    val value = probability * odd - 1.0
                    Text(
                        "Fair szorzó: " + String.format(Locale.US, "%.2f", 1.0 / probability) +
                            " · érték: " + (if (value >= 0) "+" else "") + String.format(Locale.US, "%.1f", value * 100) + "%",
                        color = if (value >= 0.0) Color(0xFF16A34A) else colors.tertiaryText,
                        fontSize = 12.sp, fontWeight = FontWeight.SemiBold
                    )
                }
                notice?.let { Text(it, color = Color(0xFFE53935), fontSize = 11.sp) }
            }
        },
        confirmButton = {
            TextButton(
                enabled = canSave,
                onClick = {
                    val p = probability ?: return@TextButton
                    val o = odd ?: return@TextButton
                    val ok = store.addToDraft(
                        leg.copy(
                            outcome = parts.joinToString(BetMarkets.PART_SEP),
                            odd = o,
                            modelProb = p,
                            marketProb = (1.0 / o).coerceIn(0.0, 1.0),
                            manual = true
                        )
                    )
                    if (ok) onSaved() else notice = "A kombót nem sikerült módosítani."
                }
            ) { Text("Mentés", color = accent, fontWeight = FontWeight.Bold) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Mégse") } }
    )
}
