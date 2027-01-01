package com.example.tippscores.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.tippscores.data.local.Slip
import com.example.tippscores.domain.SystemBets
import java.text.NumberFormat
import java.util.Locale

// ===================================================================== szelvénytípus a fejlécen

/** A szelvény típusa röviden: „KÖTÉS 8/8”, „RENDSZER 3/8”, „TRIXIE”, „SZIMPLA”. */
fun slipTypeTag(s: Slip): String {
    val n = s.legs.size
    if (!s.isSystem) return if (n <= 1) "SZIMPLA" else "KÖTÉS $n/$n"
    val name = s.system.orEmpty()
    val named = name.isNotBlank() && name.none { it == '/' || it == '+' } && !name.startsWith("Kötés")
    return if (named) name.uppercase(Locale("hu")) else "RENDSZER " + SystemBets.label(n, s.systemSizes, s.systemBankers.orEmptySafe()).uppercase(Locale("hu"))
}

/** A típus színe: zöld = kötés, kék = k/n rendszer, narancs = névvel ellátott rendszer. */
fun slipTypeColor(s: Slip): Color = when {
    !s.isSystem -> Color(0xFF12A36A)
    slipTypeTag(s).startsWith("RENDSZER") -> Color(0xFF2463EB)
    else -> Color(0xFFF08A00)
}

/** Alcím: rendszernél „56 kombi × 20 Ft = 1 120 Ft”, kötésnél „mind a 8 tippnek be kell jönnie”. */
fun slipTypeSub(s: Slip): String {
    val n = s.legs.size
    return if (s.isSystem) {
        val bets = s.betCount.coerceAtLeast(1)
        "$bets kombi × ${ftText(s.unitStake)} = ${ftText(s.stake.toDouble())}"
    } else if (n <= 1) "egy tipp" else "1 fogadás · mind a $n tippnek be kell jönnie"
}

private fun ftText(v: Double): String {
    val r = if (v >= 10 || v == Math.floor(v)) Math.round(v).toDouble() else v
    val f = NumberFormat.getInstance(Locale("hu", "HU"))
    f.maximumFractionDigits = if (r == Math.floor(r)) 0 else 1
    return f.format(r).replace('\u00a0', ' ') + " Ft"
}

@Suppress("USELESS_ELVIS", "SENSELESS_COMPARISON")
private fun List<Int>?.orEmptySafe(): List<Int> = this ?: emptyList()

/** A fejléc típus-jelvényre koppintáskor ennek a szelvénynek a típusát állítjuk át (a Szelvény fül kezeli). */
object SlipTypeEdit {
    var target by mutableStateOf<Slip?>(null)
}

/** Színes típus-jelvény; koppintva átállítható (▾), ha a szelvény még nyitott és legalább 3 tippes. */
@Composable
fun SlipTypeBadge(slip: Slip, modifier: Modifier = Modifier, small: Boolean = false) {
    val editable = slip.legs.size >= SystemBets.MIN_LEGS && slip.legs.size <= SystemBets.MAX_LEGS &&
        slip.status == com.example.tippscores.data.local.SlipStatus.OPEN && !slip.isCashedOut
    Text(
        slipTypeTag(slip) + if (editable) " ▾" else "",
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(slipTypeColor(slip))
            .then(if (editable) Modifier.clickable { SlipTypeEdit.target = slip } else Modifier)
            .padding(horizontal = if (small) 7.dp else 9.dp, vertical = if (small) 2.dp else 4.dp),
        color = Color.White, fontSize = if (small) 11.sp else 12.5.sp, fontWeight = FontWeight.Black, maxLines = 1
    )
}

/** Jelvény + a cím többi része egy sorban (a stílusok fejlécében). */
@Composable
fun SlipTypeTitle(slip: Slip, rest: String, ink: Color, sizeSp: Int = 13, modifier: Modifier = Modifier) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        SlipTypeBadge(slip, small = true)
        if (rest.isNotBlank()) {
            Spacer(Modifier.width(6.dp))
            Text(rest, color = ink, fontSize = sizeSp.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** A cím a jelvény mellé: „8 tipp · @30382,96”. */
fun slipTypeRest(s: Slip): String = "${s.legs.size} tipp · @" + String.format(Locale("hu"), "%.2f", s.combinedOdd)

// ===================================================================== kombirács

/**
 * Rendszerszelvény kombijai kis négyzetekben: zöld = nyert, piros = elbukott, halvány = még él.
 * Alatta: hány kombi nyert már, és hány lehet még nyerő. Legfeljebb 120 kombi.
 */
@Composable
fun SystemComboGrid(slip: Slip, ink: Color, modifier: Modifier = Modifier) {
    if (slip.isSystem) {
        val n = slip.legs.size
        @Suppress("USELESS_ELVIS", "SENSELESS_COMPARISON")
        val masks = remember(slip) { SystemBets.bets(n, slip.systemSizes, slip.bankerMask) }
        if (masks.isNotEmpty() && masks.size <= 120) {
            val states = masks.map { m ->
                val idx = (0 until n).filter { (m shr it) and 1 == 1 }
                when {
                    idx.any { slip.legs[it].won == false && !slip.legs[it].voided } -> -1
                    idx.all { slip.legs[it].won == true || slip.legs[it].voided } -> 1
                    else -> 0
                }
            }
            val won = states.count { it == 1 }
            val alive = states.count { it == 0 }
            val perRow = when {
                masks.size <= 8 -> masks.size
                masks.size <= 28 -> 14
                else -> 20
            }
            Column(modifier.fillMaxWidth()) {
                states.chunked(perRow).forEach { row ->
                    Row(Modifier.fillMaxWidth().padding(top = 3.dp), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                        row.forEach { st ->
                            val k by animateFloatAsState(if (st == 0) 0.3f else 1f, tween(500), label = "combo")
                            Box(
                                Modifier.weight(1f).height(8.dp).clip(RoundedCornerShape(2.dp)).background(
                                    when (st) {
                                        1 -> Color(0xFF5BE3A0).copy(alpha = k)
                                        -1 -> Color(0xFFFF6B6B).copy(alpha = 0.55f)
                                        else -> ink.copy(alpha = k)
                                    }
                                )
                            )
                        }
                        repeat(perRow - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
                Text(
                    "✔ $won kombi nyert · még $alive lehet nyerő · ${masks.size - won - alive} elbukott",
                    color = ink, fontSize = 11.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 5.dp), maxLines = 1
                )
            }
        }
    }
}

// ===================================================================== egységtét

/** Egységtét-választó (gyors gombok + saját összeg), rendszerszelvényhez. */
@Composable
fun UnitStakeChips(unit: Int, onPick: (Int) -> Unit, ink: Color, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        listOf(10, 20, 30, 50, 100).forEach { v ->
            val on = v == unit
            Text(
                "$v Ft",
                modifier = Modifier.clip(RoundedCornerShape(10.dp))
                    .background(if (on) ink else ink.copy(alpha = 0.08f))
                    .clickable { onPick(v) }
                    .padding(horizontal = 10.dp, vertical = 7.dp),
                color = if (on) Color.White else ink, fontSize = 13.sp, fontWeight = FontWeight.ExtraBold
            )
        }
    }
}
