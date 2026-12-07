package com.example.tippscores.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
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
import com.example.tippscores.data.localization.TeamNames
import com.example.tippscores.data.local.BuilderCombo
import com.example.tippscores.data.local.BuilderComboStore
import com.example.tippscores.data.local.SlipLeg
import com.example.tippscores.data.local.SlipStore
import com.example.tippscores.data.local.TipStore
import com.example.tippscores.data.model.Match
import com.example.tippscores.domain.BetMarkets
import com.example.tippscores.ui.theme.AppColorScheme
import com.example.tippscores.ui.theme.ThemeSettings
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Egy meccs, amelyre a mentett kombó felvehető (a modell szerint árazva). */
private class ComboCandidate(val match: Match, val lh: Double, val la: Double, val probability: Double)

/**
 * Mentett fogadáskészítő-kombók: egy kattintással több meccsre is felvehetők (legfeljebb 4 fogadáskészítős
 * meccs lehet egy szelvényen, mint a Tippmixnél). Meccsenként a modell számolja az esélyt; a szorzót te adod meg.
 */
@Composable
fun SavedComboCard(
    matches: List<Match>,
    slipStore: SlipStore,
    colors: AppColorScheme,
    onChanged: () -> Unit
) {
    val context = LocalContext.current
    val comboStore = remember { BuilderComboStore(context) }
    var version by remember { mutableStateOf(0) }
    val combos = remember(version) { comboStore.all() }
    var applying by remember { mutableStateOf<BuilderCombo?>(null) }
    if (combos.isEmpty()) return

    val accent = ThemeSettings.accent
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = colors.cardBackground,
        border = BorderStroke(0.8.dp, colors.divider.copy(alpha = 0.55f))
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("🧩 Mentett fogadáskészítő-kombók", color = colors.primaryText, fontWeight = FontWeight.ExtraBold, fontSize = 15.sp)
            Text(
                "Egy kombót több meccsre is ráteheted (szelvényenként legfeljebb ${BetMarkets.MAX_BUILDER_LEGS} fogadáskészítős meccs). " +
                    "Egy meccsre a meccs-adatlap Fogadáskészítőjéből is felveheted.",
                color = colors.tertiaryText, fontSize = 10.sp
            )
            combos.forEach { combo ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        combo.parts.joinToString(" + "),
                        modifier = Modifier.weight(1f),
                        color = colors.primaryText, fontSize = 13.sp, fontWeight = FontWeight.SemiBold
                    )
                    TextButton(onClick = { applying = combo }) { Text("Meccsekre…", color = accent, fontWeight = FontWeight.Bold) }
                    TextButton(onClick = {
                        comboStore.delete(combo.id)
                        version++
                    }) { Text("🗑", fontSize = 14.sp) }
                }
            }
        }
    }

    applying?.let { combo ->
        ApplyComboDialog(
            combo = combo,
            matches = matches,
            slipStore = slipStore,
            colors = colors,
            onDone = {
                applying = null
                onChanged()
            },
            onDismiss = { applying = null }
        )
    }
}

@Composable
private fun ApplyComboDialog(
    combo: BuilderCombo,
    matches: List<Match>,
    slipStore: SlipStore,
    colors: AppColorScheme,
    onDone: () -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val accent = ThemeSettings.accent
    val needsCounts = combo.parts.any { BetMarkets.isCountPart(it) }

    val candidates by produceState<List<ComboCandidate>?>(null, combo.id, matches) {
        value = withContext(Dispatchers.Default) {
            val out = ArrayList<ComboCandidate>()
            for (m in matches) {
                if (m.isLive || TipStore.isFinishedStatus(m.status)) continue
                val lam = BuilderModel.modelLambdas(context, m) ?: continue
                var counts: BetMarkets.Counts? = null
                if (needsCounts) {
                    counts = BuilderModel.counts(context, m)
                    if (counts == null) continue
                }
                val p = BetMarkets.jointProbability(combo.parts, lam.home, lam.away, counts)
                if (p > 0.0) out += ComboCandidate(m, lam.home, lam.away, p)
            }
            out
        }
    }

    var query by remember { mutableStateOf("") }
    val selected = remember { mutableStateListOf<String>() }
    val oddTexts = remember { mutableStateMapOf<String, String>() }
    val alreadyBuilder = remember { slipStore.builderLegsExcept("") }
    val slots = (BetMarkets.MAX_BUILDER_LEGS - alreadyBuilder).coerceAtLeast(0)
    var message by remember { mutableStateOf<String?>(null) }

    val q = normText(query)
    val shown = candidates.orEmpty().filter {
        q.isBlank() || normText(
            TeamNames.display(it.match.homeTeam) + " " + TeamNames.display(it.match.awayTeam)
        ).contains(q)
    }

    fun oddFor(c: ComboCandidate): Double? {
        val t = oddTexts[c.match.id] ?: String.format(Locale.US, "%.2f", BetMarkets.estimatedOdd(c.probability))
        return t.replace(',', '.').toDoubleOrNull()?.takeIf { it in 1.01..1000.0 }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Kombó felvétele meccsekre", fontWeight = FontWeight.ExtraBold) },
        text = {
            Column {
                Text(
                    combo.parts.joinToString(" + "),
                    color = colors.primaryText, fontSize = 12.sp, fontWeight = FontWeight.SemiBold
                )
                Text(
                    "Válassz legfeljebb $slots meccset" +
                        (if (alreadyBuilder > 0) " (a szelvényen már $alreadyBuilder fogadáskészítős meccs van)" else "") +
                        ". Csak a letöltött tabellával rendelkező, még el nem kezdődött meccsek jelennek meg. " +
                        "A szorzó becslés: írd át az irodád valós szorzójára!",
                    color = colors.tertiaryText, fontSize = 10.sp,
                    modifier = Modifier.padding(top = 4.dp)
                )
                OutlinedTextField(
                    value = query, onValueChange = { query = it },
                    singleLine = true, placeholder = { Text("Csapat neve…") },
                    modifier = Modifier.fillMaxWidth().padding(top = 6.dp)
                )
                when {
                    candidates == null -> Text("Betöltés…", color = colors.tertiaryText, fontSize = 12.sp, modifier = Modifier.padding(top = 8.dp))
                    shown.isEmpty() -> Text(
                        "Nincs a kombóhoz árazható meccs (tabella" + (if (needsCounts) " és szöglet-/lapstatisztika" else "") + " kell hozzá).",
                        color = colors.tertiaryText, fontSize = 12.sp, modifier = Modifier.padding(top = 8.dp)
                    )
                    else -> LazyColumn(Modifier.heightIn(max = 340.dp).padding(top = 6.dp)) {
                        items(shown.take(60), key = { it.match.id }) { c ->
                            val on = c.match.id in selected
                            Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.fillMaxWidth().clickable {
                                        if (on) selected.remove(c.match.id)
                                        else if (selected.size < slots) selected.add(c.match.id)
                                    }
                                ) {
                                    Checkbox(checked = on, onCheckedChange = null)
                                    Spacer(Modifier.width(6.dp))
                                    Column(Modifier.weight(1f)) {
                                        Text(
                                            "${TeamNames.display(c.match.homeTeam)} – ${TeamNames.display(c.match.awayTeam)}",
                                            color = colors.primaryText, fontSize = 13.sp, fontWeight = FontWeight.SemiBold
                                        )
                                        Text(c.match.leagueName, color = colors.tertiaryText, fontSize = 10.sp)
                                    }
                                    Text(
                                        String.format(Locale.US, "%.0f", c.probability * 100) + "%",
                                        color = accent, fontSize = 13.sp, fontWeight = FontWeight.Bold
                                    )
                                }
                                if (on) {
                                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = 40.dp)) {
                                        Text("Szorzó", color = colors.tertiaryText, fontSize = 11.sp)
                                        Spacer(Modifier.width(8.dp))
                                        OutlinedTextField(
                                            value = oddTexts[c.match.id]
                                                ?: String.format(Locale.US, "%.2f", BetMarkets.estimatedOdd(c.probability)),
                                            onValueChange = { oddTexts[c.match.id] = it.replace(',', '.') },
                                            singleLine = true,
                                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                            modifier = Modifier.width(100.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                message?.let { Text(it, color = Color(0xFFE53935), fontSize = 11.sp, modifier = Modifier.padding(top = 6.dp)) }
            }
        },
        confirmButton = {
            val chosen = candidates.orEmpty().filter { it.match.id in selected }
            TextButton(
                enabled = chosen.isNotEmpty() && chosen.all { oddFor(it) != null },
                onClick = {
                    var added = 0
                    chosen.forEach { c ->
                        val odd = oddFor(c) ?: return@forEach
                        val ok = slipStore.addToDraft(
                            SlipLeg(
                                matchId = c.match.id,
                                homeTeam = c.match.homeTeam,
                                awayTeam = c.match.awayTeam,
                                leagueName = c.match.leagueName,
                                market = BetMarkets.BUILDER,
                                outcome = combo.parts.joinToString(BetMarkets.PART_SEP),
                                odd = odd,
                                modelProb = c.probability,
                                marketProb = (1.0 / odd).coerceIn(0.0, 1.0),
                                allOdds = "λh=" + String.format(Locale.US, "%.3f", c.lh) +
                                    ";λa=" + String.format(Locale.US, "%.3f", c.la),
                                manual = false
                            )
                        )
                        if (ok) added++
                    }
                    if (added == 0) message = "Nem fér több fogadáskészítős meccs a szelvényre." else onDone()
                }
            ) { Text("Szelvényre (${chosen.size})", fontWeight = FontWeight.Bold) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Mégse") } }
    )
}

/** Ékezet- és kisbetű-független összehasonlításhoz (keresés). */
private fun normText(s: String): String =
    java.text.Normalizer.normalize(s.lowercase(Locale.ROOT), java.text.Normalizer.Form.NFD)
        .replace(Regex("\\p{M}+"), "")
        .trim()
