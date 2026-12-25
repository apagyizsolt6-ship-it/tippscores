package com.example.tippscores.ui.components

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.tippscores.data.local.Slip
import com.example.tippscores.data.local.SlipStatus
import com.example.tippscores.data.model.Match
import com.example.tippscores.domain.SlipMood
import com.example.tippscores.domain.SlipNowResult
import com.example.tippscores.domain.SystemBets
import com.example.tippscores.ui.theme.AppColorScheme
import com.example.tippscores.ui.theme.ThemeSettings
import java.util.Locale

private val CGood = Color(0xFF16A34A)
private val CBad = Color(0xFFDC2626)
private val CWarn = Color(0xFFD97706)
private val CWait = Color(0xFF6B7280)

private fun cMoney(v: Double): String =
    String.format(Locale("hu", "HU"), "%,.0f", v) + " Ft"

/** A szelvény hangulatának színe (a jegyfej háttere). */
fun moodColor(mood: SlipMood): Color = when (mood) {
    SlipMood.SAFE, SlipMood.WON -> CGood
    SlipMood.MIXED -> CWarn
    SlipMood.DANGER, SlipMood.LOST -> CBad
    SlipMood.WAITING -> CWait
}

/** Az előre elkészített címkék a szelvény elnevezéséhez. */
val PRESET_TAGS = listOf("Hétvégi", "Biztonságos", "Bomba", "Rendszer", "Élő")

// ============================================================
// Kompakt összegzés a leadott szelvény kártyáján
// ============================================================

@Composable
fun SlipSummaryBlock(
    slip: Slip,
    matches: List<Match>,
    now: SlipNowResult,
    next: NextEvent,
    colors: AppColorScheme
) {
    val status = slip.status
    val cash = if (status == SlipStatus.OPEN) {
        com.example.tippscores.domain.CashOut.estimate(slip, legNowStates(slip, matches))
    } else null

    SegmentedLegBar(slip.legs, matches, Modifier.padding(top = 4.dp, bottom = 6.dp))

    // Lábak állapota röviden: csak a nem nulla darabszámok
    val parts = buildList {
        if (now.won > 0) add("✅ ${now.won}")
        if (now.winning > 0) add("🟢 ${now.winning}")
        if (now.losing > 0) add("🔴 ${now.losing}")
        if (now.lost > 0) add("❌ ${now.lost}")
        if (now.pending > 0) add("⏳ ${now.pending}")
    }
    Text(
        parts.joinToString("   ") + "   •   ${slip.legs.size} tipp" +
            if (slip.isSystem) "   •   ${slip.system}" else "",
        color = colors.primaryText,
        fontWeight = FontWeight.SemiBold,
        fontSize = 12.sp
    )

    if (status == SlipStatus.OPEN) {
        if (next.liveCount > 0) {
            Text(
                "🔴 ${next.liveCount} láb élőben",
                modifier = Modifier.padding(top = 3.dp),
                color = CBad,
                fontWeight = FontWeight.SemiBold,
                fontSize = 12.sp
            )
        }
        next.nextText?.let {
            Text("⏱ $it", modifier = Modifier.padding(top = 2.dp), color = colors.secondaryText, fontSize = 12.sp)
        }
        next.endText?.let {
            Text("🏁 $it", modifier = Modifier.padding(top = 2.dp), color = colors.secondaryText, fontSize = 12.sp)
        }
        next.overdueText?.let {
            Text("⏳ $it", modifier = Modifier.padding(top = 2.dp), color = colors.secondaryText, fontSize = 12.sp)
        }

        if (slip.isSystem) {
            val alive = SystemBets.aliveBets(slip.legs.map { it.won == false }, slip.systemSizes, slip.bankerMask)
            Text(
                "Életben lévő fogadások: $alive / ${slip.betCount}",
                modifier = Modifier.padding(top = 2.dp),
                color = if (alive > 0) CGood else CBad,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold
            )
        }
    }

    // Cash-out figyelmeztetés: csak nyitott, hagyományos szelvényen, ha a becslés érdemi
    if (status == SlipStatus.OPEN && cash != null && !slip.isSystem) {
        val states = legNowStates(slip, matches)
        val wonLegs = states.count { it == com.example.tippscores.domain.LegNow.WON }
        val losingLegs = states.count { it == com.example.tippscores.domain.LegNow.LOSING }
        val full = slip.stake * slip.combinedOdd
        val hint: Pair<String, Color>? = when {
            wonLegs >= 1 && losingLegs == 0 && cash >= slip.stake * 1.2 && cash >= full * 0.45 ->
                "💰 Megfontolható a kiszállás: becsült ${cMoney(cash)} (tét: ${cMoney(slip.stake.toDouble())}). " +
                    "Nézd meg az iroda ajánlatát!" to CGood
            wonLegs >= 1 && losingLegs >= 1 && cash >= slip.stake * 0.5 ->
                "⚠ $losingLegs láb vesztésre áll: becsült kiszállás ${cMoney(cash)}. " +
                    "Ha az iroda ennyit ad, érdemes mérlegelni." to CWarn
            else -> null
        }
        hint?.let { (text, color) ->
            Spacer(Modifier.height(8.dp))
            Surface(shape = RoundedCornerShape(10.dp), color = color.copy(alpha = 0.12f)) {
                Text(
                    text,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp),
                    color = color,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 12.sp
                )
            }
        }
        // Élő szelvénynél: a kiszállás-tanácsadó (a „Szelvényed élőben” képernyőn számol és értékeli a beírt ajánlatot)
        if (states.any { it != com.example.tippscores.domain.LegNow.PENDING }) {
            Spacer(Modifier.height(6.dp))
            Text(
                "💰 Kiszállás-tanácsadó: mennyit ér most, és megéri-e az ajánlat ›",
                modifier = Modifier.fillMaxWidth().clickable { SlipStageRequest.show(slip.id) }.padding(vertical = 4.dp),
                color = CGood, fontWeight = FontWeight.Bold, fontSize = 13.sp
            )
        }
    }

    Spacer(Modifier.height(8.dp))

    // Pénz: tét, lehetséges nyeremény, és az élő „ha most lenne vége” érték
    Surface(shape = RoundedCornerShape(12.dp), color = colors.statusChipBackground) {
        Column(modifier = Modifier.fillMaxWidth().padding(10.dp)) {
            MoneyLine("Tét", cMoney(slip.stake.toDouble()), colors)
            if (slip.isCashedOut) {
                MoneyLine("Kiszálláskor kifizetve", cMoney(slip.cashOut ?: 0.0), colors, bold = true)
            }
            when (status) {
                SlipStatus.OPEN -> {
                    MoneyLine("Lehetséges nyeremény", cMoney(slip.stake * slip.combinedOdd), colors, bold = true)
                    if (now.started) {
                        MoneyLine(
                            "Jelenlegi állás szerint",
                            cMoney(now.current),
                            colors,
                            valueColor = when {
                                now.current >= slip.stake - 0.5 -> CGood
                                now.current > 0.0 -> CWarn
                                else -> CBad
                            }
                        )
                        MoneyLine("Még elérhető legtöbb", cMoney(now.best), colors)
                        Text(
                            "A jelenlegi állás azt mutatja, mennyit fizetne a szelvény, ha most lenne vége: " +
                                "a nyerésre álló lábak nyernek, a vesztésre állók és a még nem kezdődöttek buknak. " +
                                "Becslés, nem iroda által adott ajánlat.",
                            modifier = Modifier.padding(top = 4.dp),
                            color = colors.tertiaryText,
                            fontSize = 11.sp
                        )
                    }
                    if (cash != null) {
                        MoneyLine("Becsült cash-out", cMoney(cash), colors, valueColor = CWarn, bold = true)
                        Text(
                            "Az esélyekből és az élő állásból számolt becslés iroda-szerű levonással; " +
                                "az iroda tényleges ajánlata eltérhet.",
                            modifier = Modifier.padding(top = 2.dp),
                            color = colors.tertiaryText,
                            fontSize = 11.sp
                        )
                    }
                }
                SlipStatus.WON -> MoneyLine(
                    "Nyeremény", "+" + cMoney(slip.profit ?: 0.0), colors, valueColor = CGood, bold = true
                )
                SlipStatus.LOST -> MoneyLine(
                    "Veszteség", "−" + cMoney(-(slip.profit ?: -slip.stake.toDouble())), colors, valueColor = CBad, bold = true
                )
            }
        }
    }
}

@Composable
private fun MoneyLine(
    label: String,
    value: String,
    colors: AppColorScheme,
    valueColor: Color? = null,
    bold: Boolean = false
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, color = colors.secondaryText, fontSize = 12.sp)
        Text(
            value,
            color = valueColor ?: colors.primaryText,
            fontWeight = if (bold) FontWeight.ExtraBold else FontWeight.Bold,
            fontSize = if (bold) 14.sp else 12.sp
        )
    }
}

// ============================================================
// Eszközök sáv (összecsukható)
// ============================================================

@Composable
fun CollapsibleTools(
    expanded: Boolean,
    onToggle: () -> Unit,
    colors: AppColorScheme,
    content: @Composable () -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .bounceClickable(onClick = onToggle),
            shape = RoundedCornerShape(14.dp),
            color = colors.cardBackground,
        border = androidx.compose.foundation.BorderStroke(0.8.dp, colors.divider.copy(alpha = 0.55f))
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "🛠 Eszközök",
                    modifier = Modifier.weight(1f),
                    color = colors.primaryText,
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp
                )
                Text(
                    "Élő követés, összehasonlítás, szimulátor",
                    color = colors.tertiaryText,
                    fontSize = 12.sp
                )
                val arrowRot = androidx.compose.animation.core.animateFloatAsState(
                    if (expanded) 180f else 0f,
                    tween(250),
                    label = "toolsArrow"
                )
                Text(
                    "  ▾",
                    modifier = Modifier.graphicsLayer { rotationZ = arrowRot.value },
                    color = colors.secondaryText,
                    fontSize = 14.sp
                )
            }
        }
        androidx.compose.animation.AnimatedVisibility(
            visible = expanded,
            enter = androidx.compose.animation.expandVertically(tween(250)) + androidx.compose.animation.fadeIn(tween(250)),
            exit = androidx.compose.animation.shrinkVertically(tween(200)) + androidx.compose.animation.fadeOut(tween(150))
        ) {
            Column {
                Spacer(Modifier.height(10.dp))
                content()
            }
        }
    }
}

// ============================================================
// Címke-szűrő
// ============================================================

@Composable
fun SlipTagFilterRow(
    tags: List<String>,
    selected: String,
    colors: AppColorScheme,
    onSelect: (String) -> Unit
) {
    if (tags.isEmpty()) return
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text("Címke:", color = colors.tertiaryText, fontSize = 12.sp, modifier = Modifier.padding(end = 8.dp))
        (listOf("") + tags).forEach { tag ->
            val chosen = selected == tag
            Surface(
                modifier = Modifier
                    .padding(end = 6.dp)
                    .bounceClickable { onSelect(tag) },
                shape = RoundedCornerShape(10.dp),
                color = androidx.compose.animation.animateColorAsState(
                    if (chosen) ThemeSettings.accent else colors.cardBackground,
                    tween(200),
                    label = "tagChip"
                ).value
            ) {
                Text(
                    if (tag.isEmpty()) "Mind" else "#$tag",
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                    color = if (chosen) Color.White else colors.primaryText,
                    fontWeight = FontWeight.Bold,
                    fontSize = 12.sp,
                    maxLines = 1
                )
            }
        }
    }
}

// ============================================================
// Név és címkék szerkesztése
// ============================================================

@Composable
fun SlipMetaDialog(
    slip: Slip,
    knownTags: List<String>,
    colors: AppColorScheme,
    onSave: (String?, List<String>, String, Int?) -> Unit,
    onDismiss: () -> Unit,
    bookmakers: List<String> = emptyList()
) {
    var name by remember(slip.id) { mutableStateOf(slip.name.orEmpty()) }
    var bookmaker by remember(slip.id) { mutableStateOf(slip.bookmaker.orEmpty()) }
    var tags by remember(slip.id) { mutableStateOf(slip.tags) }
    var custom by remember(slip.id) { mutableStateOf("") }
    var headerColor by remember(slip.id) { mutableStateOf(slip.headerColor) }

    val choices = (PRESET_TAGS + knownTags + slip.tags).distinct()

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Név, iroda és címkék", fontWeight = FontWeight.ExtraBold) },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it.take(40) },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    label = { Text("Név (pl. Hétvégi Canadian)", fontSize = 12.sp) }
                )
                Spacer(Modifier.height(10.dp))
                Text("Iroda (hol adtad fel)", color = colors.secondaryText, fontSize = 12.sp)
                BookmakerChipRow(
                    selected = bookmaker,
                    choices = (bookmakers + slip.bookmaker.orEmpty()).filter { it.isNotBlank() }.distinct(),
                    colors = colors,
                    onSelect = { bookmaker = it }
                )
                OutlinedTextField(
                    value = bookmaker,
                    onValueChange = { bookmaker = it.take(24) },
                    modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                    singleLine = true,
                    label = { Text("Más iroda neve", fontSize = 12.sp) }
                )
                Spacer(Modifier.height(10.dp))
                Text("Címkék", color = colors.secondaryText, fontSize = 12.sp)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp)
                        .horizontalScroll(rememberScrollState())
                ) {
                    choices.forEach { tag ->
                        val on = tag in tags
                        Surface(
                            modifier = Modifier
                                .padding(end = 6.dp)
                                .clickable { tags = if (on) tags - tag else tags + tag },
                            shape = RoundedCornerShape(10.dp),
                            color = if (on) ThemeSettings.accent else colors.chipBackground
                        ) {
                            Text(
                                "#$tag",
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                color = if (on) Color.White else colors.primaryText,
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp
                            )
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = custom,
                        onValueChange = { custom = it.filter { c -> c.isLetterOrDigit() }.take(16) },
                        modifier = Modifier.weight(1f),
                        singleLine = true,
                        label = { Text("Új címke", fontSize = 12.sp) }
                    )
                    TextButton(
                        onClick = {
                            val t = custom.trim()
                            if (t.isNotEmpty() && t !in tags) tags = tags + t
                            custom = ""
                        }
                    ) { Text("Hozzáad") }
                }
                Spacer(Modifier.height(10.dp))
                SlipColorRow(selected = headerColor, colors = colors, onSelect = { headerColor = it })
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(name.trim().ifEmpty { null }, tags, bookmaker.trim(), headerColor) }) {
                Text("Mentés", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Mégse") }
        }
    )
}

// ============================================================
// Visszavonás sáv
// ============================================================

@Composable
fun UndoBar(message: String, onUndo: () -> Unit, modifier: Modifier = Modifier) {
    val reveal = rememberReveal(280)
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .padding(14.dp)
            .graphicsLayer {
                alpha = reveal.value
                translationY = (1f - reveal.value) * 48f
            },
        shape = RoundedCornerShape(14.dp),
        color = Color(0xFF1F2937),
        shadowElevation = 6.dp
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(message, modifier = Modifier.weight(1f), color = Color.White, fontSize = 12.sp)
            Text(
                "VISSZAVONÁS",
                modifier = Modifier
                    .clickable(onClick = onUndo)
                    .padding(start = 12.dp, top = 4.dp, bottom = 4.dp),
                color = Color(0xFF93C5FD),
                fontWeight = FontWeight.ExtraBold,
                fontSize = 12.sp
            )
        }
    }
}

// ============================================================
// Győztes pillanat
// ============================================================

@Composable
fun CelebrationDialog(
    slip: Slip,
    onShare: () -> Unit,
    onDismiss: () -> Unit
) {
    val transition = rememberInfiniteTransition(label = "celebrate")
    val scale by transition.animateFloat(
        initialValue = 0.92f,
        targetValue = 1.18f,
        animationSpec = infiniteRepeatable(tween(700), RepeatMode.Reverse),
        label = "trophy"
    )
    val profit = slip.profit ?: 0.0
    val title = slip.name ?: ("Szelvény #" + slip.id.takeLast(5).uppercase())

    AlertDialog(
        onDismissRequest = onDismiss,
        title = null,
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text("🎉   ✨   🎊", fontSize = 22.sp)
                Box(
                    modifier = Modifier
                        .padding(vertical = 10.dp)
                        .graphicsLayer(scaleX = scale, scaleY = scale)
                ) {
                    Text("🏆", fontSize = 56.sp)
                }
                Text("NYERT!", color = CGood, fontWeight = FontWeight.ExtraBold, fontSize = 26.sp)
                Text(
                    "+" + cMoney(profit),
                    color = CGood,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 22.sp,
                    textAlign = TextAlign.Center
                )
                Text(
                    "$title • ${slip.legs.size} tipp • szorzó ${String.format(Locale.US, "%.2f", slip.combinedOdd)}",
                    modifier = Modifier.padding(top = 6.dp),
                    fontSize = 12.sp,
                    textAlign = TextAlign.Center
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onShare) { Text("📤 Megosztás", fontWeight = FontWeight.Bold) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Rendben") }
        }
    )
}
