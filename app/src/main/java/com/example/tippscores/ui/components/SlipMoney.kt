package com.example.tippscores.ui.components

import com.example.tippscores.data.localization.TeamNames
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.tippscores.data.local.BankrollTx
import com.example.tippscores.data.local.BankrollTxStore
import com.example.tippscores.data.local.Slip
import com.example.tippscores.data.local.SlipLeg
import com.example.tippscores.domain.SlipBookmakerStat
import com.example.tippscores.ui.theme.AppColorScheme
import com.example.tippscores.ui.theme.ThemeSettings
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

private val MoneyGood = Color(0xFF16A34A)
private val MoneyBad = Color(0xFFDC2626)

private fun moneyText(v: Double): String =
    String.format(Locale.US, "%,d", abs(v).roundToInt()).replace(',', ' ') + " Ft"

// ============================================================
// Kiszállás (cash-out) és érvénytelen láb
// ============================================================

/** A tényleges kiszállás rögzítése: az iroda által kifizetett összeg. */
@Composable
fun CashOutDialog(
    slip: Slip,
    estimate: Double?,
    colors: AppColorScheme,
    onConfirm: (Double) -> Unit,
    onDismiss: () -> Unit
) {
    var text by remember(slip.id) {
        mutableStateOf(estimate?.let { ((it / 10.0).roundToInt() * 10).toString() }.orEmpty())
    }
    val amount = text.toIntOrNull()

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("💰 Kiszálltam", fontWeight = FontWeight.ExtraBold) },
        text = {
            Column {
                Text(
                    "Mennyit ajánl (vagy fizetett ki) az iroda a szelvényért? A beírt összeget összevetjük a becsléssel.",
                    color = colors.secondaryText,
                    fontSize = 12.sp
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it.filter { c -> c.isDigit() }.take(9) },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    label = { Text("Kapott összeg (Ft)", fontSize = 12.sp) }
                )
                if (amount != null) {
                    val diff = (amount - slip.stake).toDouble()
                    Text(
                        "Eredmény: " + signedFt(diff),
                        modifier = Modifier.padding(top = 8.dp),
                        color = if (diff >= 0) MoneyGood else MoneyBad,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 14.sp
                    )
                }
                if (amount != null) {
                    val advice = com.example.tippscores.domain.CashOutAdvice.evaluate(amount.toDouble(), estimate)
                    if (advice != null) {
                        val tone = when (advice.verdict) {
                            com.example.tippscores.domain.CashOutVerdict.TAKE -> MoneyGood
                            com.example.tippscores.domain.CashOutVerdict.HOLD -> MoneyBad
                            com.example.tippscores.domain.CashOutVerdict.FAIR -> colors.secondaryText
                        }
                        Text(
                            "Ajánlat-értékelés: " + advice.verdict.label + " (" +
                                (if (advice.diff >= 0) "+" else "") + advice.diffPercent.roundToInt() +
                                "% a becsülthöz képest)",
                            modifier = Modifier.padding(top = 6.dp),
                            color = tone,
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp
                        )
                    }
                }
                if (estimate != null) {
                    Text(
                        "Az app becslése: " + moneyText(estimate) + " (az iroda tényleges ajánlata eltérhet).",
                        modifier = Modifier.padding(top = 6.dp),
                        color = colors.tertiaryText,
                        fontSize = 12.sp
                    )
                }
                Text(
                    "A szelvény lezárul, és a kapott összeggel számolódik a profitban, a ROI-ban és a keretben. " +
                        "Később visszavonhatod.",
                    modifier = Modifier.padding(top = 6.dp),
                    color = colors.tertiaryText,
                    fontSize = 12.sp
                )
            }
        },
        confirmButton = {
            TextButton(enabled = amount != null, onClick = { amount?.let { onConfirm(it.toDouble()) } }) {
                Text("Rögzítem", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Mégse") } }
    )
}

/** Megerősítés: a láb érvénytelen (elhalasztott vagy törölt meccs). */
@Composable
fun VoidLegDialog(
    leg: SlipLeg,
    colors: AppColorScheme,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("↩ Érvénytelen láb", fontWeight = FontWeight.ExtraBold) },
        text = {
            Column {
                Text(
                    "${TeamNames.display(leg.homeTeam)} – ${TeamNames.display(leg.awayTeam)}",
                    color = colors.primaryText,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 13.sp
                )
                Text(
                    "Ha a meccset elhalasztották vagy törölték, az iroda a lábat 1,00 szorzóval nyertnek számolja. " +
                        "A szelvény a többi lábbal számolódik tovább. Később visszavonhatod.",
                    modifier = Modifier.padding(top = 6.dp),
                    color = colors.secondaryText,
                    fontSize = 12.sp
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onConfirm) { Text("Érvénytelen", fontWeight = FontWeight.Bold) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Mégse") } }
    )
}

@Composable
private fun OutcomeButton(text: String, color: Color, modifier: Modifier, onClick: () -> Unit) {
    Text(
        text, modifier = modifier.clip(RoundedCornerShape(8.dp)).background(color).clickable(onClick = onClick).padding(vertical = 13.dp), color = Color.White,
        fontSize = 15.sp, fontWeight = FontWeight.ExtraBold, textAlign = androidx.compose.ui.text.style.TextAlign.Center
    )
}

/** Kézi végeredmény megadása egy laphoz (ha a szolgáltató adata késik). */
@Composable
fun ManualResultDialog(
    leg: SlipLeg,
    colors: AppColorScheme,
    onConfirm: (Int, Int, Int?, Int?, Int?, Int?, Int?, Int?) -> Unit,
    /** Lezárás eredmény nélkül: bejött vagy nem. */
    onOutcome: (Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    var home by remember { mutableStateOf("") }
    var away by remember { mutableStateOf("") }
    var hCornerText by remember { mutableStateOf("") }
    var aCornerText by remember { mutableStateOf("") }
    var hCardText by remember { mutableStateOf("") }
    var aCardText by remember { mutableStateOf("") }
    val h = home.toIntOrNull()
    val a = away.toIntOrNull()
    val bm = com.example.tippscores.domain.BetMarkets
    val parts = if (leg.market == bm.BUILDER || leg.market == bm.PART_SINGLE) bm.parts(leg.outcome) else emptyList()
    val needCorners = parts.any { bm.countKindUnit(it)?.first == bm.CORNER } || leg.market == bm.CORNER_MARKET
    val needCards = parts.any { bm.countKindUnit(it)?.first == bm.CARD } || bm.isCardMarket(leg.market)
    val needHalf = parts.any { bm.isHalfPart(it) }
    // A végeredményből ezek nem dönthetők el (szabálytalanság, gólszerző, gólok sorrendje)
    val hand = parts.any { com.example.tippscores.domain.MoreMarkets.mine(it) && !it.startsWith(com.example.tippscores.domain.MoreMarkets.ANY) }
    var hHalfText by remember { mutableStateOf("") }
    var aHalfText by remember { mutableStateOf("") }
    val hh = hHalfText.toIntOrNull()
    val ah = aHalfText.toIntOrNull()
    val hc = hCornerText.toIntOrNull()
    val ac = aCornerText.toIntOrNull()
    val hp = hCardText.toIntOrNull()
    val ap = aCardText.toIntOrNull()
    val complete = h != null && a != null && (!needHalf || (hh != null && ah != null)) &&
        (!needCorners || (hc != null && ac != null)) && (!needCards || (hp != null && ap != null))
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("✎ Eredmény megadása", fontWeight = FontWeight.ExtraBold) },
        text = {
            Column {
                Text(
                    "${TeamNames.display(leg.homeTeam)} – ${TeamNames.display(leg.awayTeam)}",
                    color = colors.primaryText,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 13.sp
                )
                Text(leg.label, modifier = Modifier.padding(top = 6.dp), color = colors.primaryText, fontSize = 14.sp, lineHeight = 19.sp)
                Row(modifier = Modifier.fillMaxWidth().padding(top = 10.dp)) {
                    OutcomeButton("Bejött", Color(0xFF12805C), Modifier.weight(1f)) { onOutcome(true) }
                    Spacer(Modifier.width(8.dp))
                    OutcomeButton("Nem jött be", Color(0xFFB8242C), Modifier.weight(1f)) { onOutcome(false) }
                }
                if (hand) Text(
                    "Ehhez a tipphez nem érkezik adat, ezért te zárod le. Ha a játékos nem lépett pályára, vagy a tét visszajár, jelöld a lábat érvénytelennek. Később visszavonhatod.",
                    modifier = Modifier.padding(top = 10.dp), color = colors.secondaryText, fontSize = 13.sp, lineHeight = 18.sp
                ) else Text(
                    "Vagy add meg a mérkőzés végeredményét (rendes játékidő), és a tipp ebből értékelődik ki. " +
                        "Később visszavonhatod, és akkor újra a szolgáltató adata dönt.",
                    modifier = Modifier.padding(top = 10.dp),
                    color = colors.secondaryText,
                    fontSize = 13.sp, lineHeight = 18.sp
                )
                if (!hand) {
                Row(
                    modifier = Modifier.padding(top = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = home,
                        onValueChange = { v -> home = v.filter { it.isDigit() }.take(2) },
                        modifier = Modifier.width(80.dp),
                        singleLine = true,
                        label = { Text("Hazai") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
                    )
                    Text("  –  ", color = colors.secondaryText, fontWeight = FontWeight.Bold)
                    OutlinedTextField(
                        value = away,
                        onValueChange = { v -> away = v.filter { it.isDigit() }.take(2) },
                        modifier = Modifier.width(80.dp),
                        singleLine = true,
                        label = { Text("Vendég") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
                    )
                }
                if (needHalf) {
                    Row(modifier = Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(
                            value = hHalfText,
                            onValueChange = { v -> hHalfText = v.filter { it.isDigit() }.take(2) },
                            modifier = Modifier.width(100.dp),
                            singleLine = true,
                            label = { Text("Hazai félidő") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
                        )
                        Text("  ", color = colors.secondaryText)
                        OutlinedTextField(
                            value = aHalfText,
                            onValueChange = { v -> aHalfText = v.filter { it.isDigit() }.take(2) },
                            modifier = Modifier.width(100.dp),
                            singleLine = true,
                            label = { Text("Vendég félidő") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
                        )
                    }
                    Text("Félidei állás (gólok az első félidő végén).", modifier = Modifier.padding(top = 4.dp), color = colors.tertiaryText, fontSize = 12.sp)
                }
                if (needCorners) {
                    Row(modifier = Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(
                            value = hCornerText,
                            onValueChange = { v -> hCornerText = v.filter { it.isDigit() }.take(2) },
                            modifier = Modifier.width(100.dp),
                            singleLine = true,
                            label = { Text("Hazai szögl.") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
                        )
                        Text("  ", color = colors.secondaryText)
                        OutlinedTextField(
                            value = aCornerText,
                            onValueChange = { v -> aCornerText = v.filter { it.isDigit() }.take(2) },
                            modifier = Modifier.width(100.dp),
                            singleLine = true,
                            label = { Text("Vendég szögl.") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
                        )
                    }
                }
                if (needCards) {
                    Row(modifier = Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(
                            value = hCardText,
                            onValueChange = { v -> hCardText = v.filter { it.isDigit() }.take(2) },
                            modifier = Modifier.width(100.dp),
                            singleLine = true,
                            label = { Text("Hazai büntp.") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
                        )
                        Text("  ", color = colors.secondaryText)
                        OutlinedTextField(
                            value = aCardText,
                            onValueChange = { v -> aCardText = v.filter { it.isDigit() }.take(2) },
                            modifier = Modifier.width(100.dp),
                            singleLine = true,
                            label = { Text("Vendég büntp.") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
                        )
                    }
                }
                if (needCorners || needCards) {
                    Text(
                        "Szögletek és büntetőpontok csapatonként a mérkőzésen. Büntetőpont: sárga 1, piros 2, sárga majd piros 3.",
                        modifier = Modifier.padding(top = 4.dp),
                        color = colors.tertiaryText,
                        fontSize = 12.sp
                    )
                }
                }
            }
        },
        confirmButton = {
            if (!hand) TextButton(
                onClick = {
                    if (h != null && a != null && complete) {
                        onConfirm(
                            h, a,
                            if (needCorners) hc else null, if (needCorners) ac else null,
                            if (needCards) hp else null, if (needCards) ap else null,
                            if (needHalf) hh else null, if (needHalf) ah else null
                        )
                    }
                },
                enabled = complete
            ) { Text("Mentés", fontWeight = FontWeight.Bold) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Mégse") } }
    )
}

// ============================================================
// Iroda
// ============================================================

/** Irodaválasztó chipek; a kiválasztott újra megkoppintva törlődik. */
@Composable
fun BookmakerChipRow(
    selected: String,
    choices: List<String>,
    colors: AppColorScheme,
    onSelect: (String) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 4.dp)
            .horizontalScroll(rememberScrollState())
    ) {
        choices.forEach { name ->
            val on = name.equals(selected, ignoreCase = true)
            Surface(
                modifier = Modifier
                    .padding(end = 6.dp)
                    .clickable { onSelect(if (on) "" else name) },
                shape = skinShape(RoundedCornerShape(10.dp)),
                color = if (on) skinAccent(ThemeSettings.accent, colors) else if (skinOn()) Color.Transparent else colors.chipBackground,
                border = if (skinOn() && !on) androidx.compose.foundation.BorderStroke(1.dp, colors.secondaryText.copy(alpha = 0.5f)) else null
            ) {
                Text(
                    name,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                    color = if (on) skinOnAccent(colors) else colors.primaryText,
                    fontFamily = slipSkinFont(),
                    fontWeight = FontWeight.Bold,
                    fontSize = 12.sp
                )
            }
        }
    }
}

/** A rögzített szelvények valódi eredménye irodánként. */
@Composable
fun SlipBookmakerCard(stats: List<SlipBookmakerStat>, missing: Int, colors: AppColorScheme) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = colors.cardBackground,
        border = androidx.compose.foundation.BorderStroke(0.8.dp, colors.divider.copy(alpha = 0.55f))
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Text(
                "IRODÁK SZERINT",
                color = colors.tertiaryText,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.5.sp
            )
            Text(
                "A rögzített szelvényeid tényleges eredménye (kiszállással együtt).",
                modifier = Modifier.padding(top = 2.dp),
                color = colors.tertiaryText,
                fontSize = 11.sp
            )
            stats.take(6).forEach { b ->
                val tone = if (b.profit >= 0) MoneyGood else MoneyBad
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(b.name, color = colors.primaryText, fontWeight = FontWeight.SemiBold, fontSize = 12.sp, maxLines = 1)
                        Text(
                            "${b.slips} szelvény • ${b.hitRatePercent.roundToInt()}% nyert • tét ${moneyText(b.staked)}",
                            color = colors.secondaryText,
                            fontSize = 12.sp
                        )
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text(signedFt(b.profit), color = tone, fontWeight = FontWeight.ExtraBold, fontSize = 12.sp)
                        Text(
                            "ROI " + (if (b.roiPercent >= 0) "+" else "") + b.roiPercent.roundToInt() + "%",
                            color = tone,
                            fontSize = 12.sp
                        )
                    }
                }
            }
            if (missing > 0) {
                Text(
                    "$missing lezárt szelvényhez nincs iroda megadva (✎ gomb a szelvényen).",
                    modifier = Modifier.padding(top = 8.dp),
                    color = colors.tertiaryText,
                    fontSize = 12.sp
                )
            }
        }
    }
}

// ============================================================
// Befizetések és kivétek
// ============================================================

/** A Bankroll kártya része: befizetések és kivétek naplója. */
@Composable
fun BankrollTxSection(colors: AppColorScheme, onChanged: () -> Unit) {
    val context = LocalContext.current
    var version by remember { mutableStateOf(0) }
    val list = remember(version) { BankrollTxStore.all(context) }
    var dialogDeposit by remember { mutableStateOf<Boolean?>(null) }
    var removed by remember { mutableStateOf<BankrollTx?>(null) }

    val deposits = BankrollTxStore.deposits(list)
    val withdrawals = BankrollTxStore.withdrawals(list)

    Column(modifier = Modifier.fillMaxWidth()) {
        Text("Befizetések és kivétek", color = colors.primaryText, fontWeight = FontWeight.Bold, fontSize = 12.sp)
        Text(
            if (list.isEmpty()) {
                "Ha pénzt teszel be az irodánál vagy kiveszel, itt rögzítsd: így a keret és a tétjavaslat a valós pénzzel számol."
            } else {
                "Befizetve: ${moneyText(deposits.toDouble())} • Kivéve: ${moneyText(withdrawals.toDouble())}"
            },
            color = colors.secondaryText,
            fontSize = 12.sp
        )
        Spacer(Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            SlipPill("＋ Befizetés", MoneyGood, Modifier.weight(1f)) { dialogDeposit = true }
            SlipPill("− Kivét", MoneyBad, Modifier.weight(1f)) { dialogDeposit = false }
        }

        val df = SimpleDateFormat("yyyy.MM.dd.", Locale.getDefault())
        list.take(4).forEach { tx ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        if (tx.isDeposit) "Befizetés" else "Kivét",
                        color = colors.primaryText,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        df.format(Date(tx.at)) + if (tx.note.isNotEmpty()) "  •  ${tx.note}" else "",
                        color = colors.tertiaryText,
                        fontSize = 11.sp,
                        maxLines = 1
                    )
                }
                Text(
                    signedFt(tx.amount.toDouble()),
                    color = if (tx.isDeposit) MoneyGood else MoneyBad,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 12.sp
                )
                Spacer(Modifier.width(10.dp))
                Text(
                    "✕",
                    modifier = Modifier.clickable {
                        BankrollTxStore.remove(context, tx.id)
                        removed = tx
                        version++
                        onChanged()
                    },
                    color = colors.tertiaryText,
                    fontSize = 12.sp
                )
            }
        }
        if (list.size > 4) {
            Text(
                "… és még ${list.size - 4} korábbi mozgás",
                modifier = Modifier.padding(top = 4.dp),
                color = colors.tertiaryText,
                fontSize = 11.sp
            )
        }
        removed?.let { gone ->
            Row(modifier = Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Mozgás törölve.", color = colors.secondaryText, fontSize = 12.sp)
                Spacer(Modifier.width(8.dp))
                Text(
                    "Visszavonás",
                    modifier = Modifier.clickable {
                        BankrollTxStore.restore(context, gone)
                        removed = null
                        version++
                        onChanged()
                    },
                    color = ThemeSettings.accent,
                    fontWeight = FontWeight.Bold,
                    fontSize = 12.sp
                )
            }
        }
    }

    dialogDeposit?.let { deposit ->
        BankrollTxDialog(
            deposit = deposit,
            colors = colors,
            onConfirm = { amount, note ->
                BankrollTxStore.add(context, if (deposit) amount else -amount, note)
                removed = null
                dialogDeposit = null
                version++
                onChanged()
            },
            onDismiss = { dialogDeposit = null }
        )
    }
}

@Composable
private fun BankrollTxDialog(
    deposit: Boolean,
    colors: AppColorScheme,
    onConfirm: (Int, String) -> Unit,
    onDismiss: () -> Unit
) {
    var amountText by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    val amount = amountText.toIntOrNull() ?: 0

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (deposit) "＋ Befizetés" else "− Kivét", fontWeight = FontWeight.ExtraBold) },
        text = {
            Column {
                OutlinedTextField(
                    value = amountText,
                    onValueChange = { amountText = it.filter { c -> c.isDigit() }.take(9) },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    label = { Text("Összeg (Ft)", fontSize = 12.sp) }
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it.take(40) },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    label = { Text("Megjegyzés (nem kötelező)", fontSize = 12.sp) }
                )
                Text(
                    if (deposit) "A keret ezzel az összeggel nő." else "A keret ezzel az összeggel csökken.",
                    modifier = Modifier.padding(top = 6.dp),
                    color = colors.tertiaryText,
                    fontSize = 12.sp
                )
            }
        },
        confirmButton = {
            TextButton(enabled = amount > 0, onClick = { onConfirm(amount, note) }) {
                Text("Mentés", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Mégse") } }
    )
}
