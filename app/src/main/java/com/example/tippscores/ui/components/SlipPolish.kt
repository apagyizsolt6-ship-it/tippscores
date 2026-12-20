package com.example.tippscores.ui.components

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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.tippscores.data.local.Slip
import com.example.tippscores.data.model.Match
import com.example.tippscores.domain.SlipNow
import com.example.tippscores.ui.theme.AppColorScheme
import com.example.tippscores.ui.theme.ThemeSettings
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

private val PGood = Color(0xFF16A34A)
private val PBad = Color(0xFFDC2626)

private fun pMoney(v: Double): String =
    String.format(Locale.US, "%,d", abs(v).roundToInt()).replace(',', ' ') + " Ft"

/** Előjeles összeg: +12 000 Ft / −3 000 Ft. */
fun signedFt(v: Double): String = (if (v >= 0) "+" else "−") + pMoney(v)

// ============================================================
// Gombok
// ============================================================

/** Lekerekített, halványan színezett gomb a szelvénykártyák alsó sorához. */
@Composable
fun SlipPill(text: String, color: Color, modifier: Modifier = Modifier, onClick: () -> Unit) {
    if (skinOn()) {
        val st = com.example.tippscores.data.local.SlipCardStyle.style
        val upper = st == 4 || st == 5 || st == 7
        Surface(
            modifier = modifier.bounceClickable(onClick = onClick),
            shape = skinShape(RoundedCornerShape(50)),
            color = Color.Transparent,
            border = androidx.compose.foundation.BorderStroke(if (st == 5) 2.dp else 1.5.dp, color)
        ) {
            Box(modifier = Modifier.padding(horizontal = 6.dp, vertical = 11.dp), contentAlignment = Alignment.Center) {
                Text(
                    if (upper) text.uppercase() else text,
                    color = color,
                    fontWeight = FontWeight.ExtraBold,
                    fontFamily = slipSkinFont(),
                    fontSize = 12.sp,
                    maxLines = 1,
                    textAlign = TextAlign.Center
                )
            }
        }
        return
    }
    Surface(
        modifier = modifier.bounceClickable(onClick = onClick),
        shape = RoundedCornerShape(50),
        color = color.copy(alpha = 0.12f)
    ) {
        Box(
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 8.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text,
                color = color,
                fontWeight = FontWeight.Bold,
                fontSize = 12.sp,
                maxLines = 1,
                textAlign = TextAlign.Center
            )
        }
    }
}

/** A leadott szelvény műveleti sora: részletek, újra, név, megosztás, törlés. */
@Composable
fun SlipActionRow(
    expanded: Boolean,
    onToggle: () -> Unit,
    onCopy: () -> Unit,
    onEdit: () -> Unit,
    onShare: () -> Unit,
    onDelete: () -> Unit,
    colors: AppColorScheme? = null
) {
    val accent = skinAccent(ThemeSettings.accent, colors)
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        SlipPill(if (expanded) "▴ Kevesebb" else "▾ Részletek", accent, Modifier.weight(2.2f), onToggle)
        SlipPill("🔁 Újra", accent, Modifier.weight(1.6f), onCopy)
        SlipPill("✎", accent, Modifier.weight(1f), onEdit)
        SlipPill("📤", accent, Modifier.weight(1f), onShare)
        SlipPill("🗑", PBad, Modifier.weight(1f), onDelete)
    }
}

// ============================================================
// Szakaszok
// ============================================================

/** Szakaszcím számlálóval és opcionális jobb oldali kiegészítéssel. */
@Composable
fun SlipSectionHeader(
    title: String,
    count: Int?,
    trailing: String?,
    colors: AppColorScheme,
    open: Boolean? = null,
    onToggle: (() -> Unit)? = null
) {
    Row(
        modifier = if (onToggle != null) {
            Modifier.fillMaxWidth().clickable { onToggle() }.padding(vertical = 4.dp)
        } else Modifier,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            title,
            color = colors.primaryText,
            fontWeight = FontWeight.ExtraBold,
            fontSize = 14.sp
        )
        if (count != null) {
            Spacer(Modifier.width(8.dp))
            Surface(shape = RoundedCornerShape(50), color = colors.statusChipBackground) {
                Text(
                    "$count",
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                    color = colors.secondaryText,
                    fontWeight = FontWeight.Bold,
                    fontSize = 12.sp
                )
            }
        }
        if (trailing != null) {
            Spacer(Modifier.weight(1f))
            Text(trailing, color = colors.tertiaryText, fontSize = 12.sp)
        }
        if (open != null) {
            Spacer(Modifier.weight(1f))
            Text(if (open) "▲" else "▼", color = colors.secondaryText, fontSize = 12.sp)
        }
    }
}

/** A nyitott szelvények együttes összegzése. */
data class OpenSummary(
    val stake: Double,
    /** Ha most lenne vége, ennyit fizetnének ki összesen. */
    val current: Double,
    /** A még elérhető legtöbb összesen. */
    val best: Double,
    /** Legalább egy láb elkezdődött vagy eldőlt. */
    val started: Boolean,
    /** Hány szelvény áll nyerésre / vesztésre / vegyesen / vár (a SlipNow hangulata szerint). */
    val slipsGood: Int = 0,
    val slipsBad: Int = 0,
    val slipsMixed: Int = 0,
    val slipsWaiting: Int = 0
)

fun summarizeOpen(slips: List<Slip>, matches: List<Match>): OpenSummary {
    var stake = 0.0
    var current = 0.0
    var best = 0.0
    var started = false
    var good = 0
    var bad = 0
    var mixed = 0
    var waiting = 0
    slips.forEach { slip ->
        val r = SlipNow.evaluate(slip, legNowStates(slip, matches))
        when (r.mood) {
            com.example.tippscores.domain.SlipMood.SAFE, com.example.tippscores.domain.SlipMood.WON -> good++
            com.example.tippscores.domain.SlipMood.DANGER, com.example.tippscores.domain.SlipMood.LOST -> bad++
            com.example.tippscores.domain.SlipMood.MIXED -> mixed++
            com.example.tippscores.domain.SlipMood.WAITING -> waiting++
        }
        stake += slip.stake
        current += r.current
        best += r.best
        if (r.started) started = true
    }
    return OpenSummary(stake, current, best, started, good, bad, mixed, waiting)
}

/** Sáv a nyitott szelvények fölött: játékban lévő tét, jelenlegi állás és a még elérhető legtöbb. */
@Composable
fun OpenSlipsStrip(summary: OpenSummary, colors: AppColorScheme) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = colors.cardBackground,
        border = androidx.compose.foundation.BorderStroke(0.8.dp, colors.divider.copy(alpha = 0.55f))
    ) {
        Column {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            StripCell("Játékban", pMoney(summary.stake), colors.primaryText, colors, Modifier.weight(1f))
            if (summary.started) {
                StripCell(
                    "Most állás szerint",
                    pMoney(summary.current),
                    when {
                        summary.current >= summary.stake - 0.5 -> PGood
                        summary.current > 0.0 -> Color(0xFFD97706)
                        else -> PBad
                    },
                    colors,
                    Modifier.weight(1f)
                )
            }
            StripCell("Még elérhető", pMoney(summary.best), colors.primaryText, colors, Modifier.weight(1f))
        }
        if (summary.started) {
            val bits = ArrayList<String>()
            if (summary.slipsGood > 0) bits += "🟢 ${summary.slipsGood} nyerésre áll"
            if (summary.slipsMixed > 0) bits += "🟠 ${summary.slipsMixed} vegyes"
            if (summary.slipsBad > 0) bits += "🔴 ${summary.slipsBad} vesztésre áll"
            if (summary.slipsWaiting > 0) bits += "⏳ ${summary.slipsWaiting} vár"
            if (bits.isNotEmpty()) {
                Text(
                    bits.joinToString("  ·  "),
                    modifier = Modifier.padding(start = 14.dp, end = 14.dp, bottom = 10.dp),
                    color = colors.secondaryText,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
        }
    }
}

@Composable
private fun StripCell(label: String, value: String, valueColor: Color, colors: AppColorScheme, modifier: Modifier) {
    Column(modifier = modifier) {
        Text(label, color = colors.tertiaryText, fontSize = 12.sp, maxLines = 1)
        Text(
            value,
            modifier = Modifier.padding(top = 2.dp),
            color = valueColor,
            fontWeight = FontWeight.ExtraBold,
            fontSize = 14.sp,
            maxLines = 1
        )
    }
}

// ============================================================
// Üres állapot
// ============================================================

/** Az üres szelvény útmutatója: három lépés a számozott körökkel. */
@Composable
fun EmptyDraftHint(colors: AppColorScheme) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text("🎟", fontSize = 30.sp)
        Text(
            "Még üres a szelvényed",
            modifier = Modifier.padding(top = 4.dp),
            color = colors.primaryText,
            fontWeight = FontWeight.ExtraBold,
            fontSize = 14.sp
        )
        Spacer(Modifier.height(10.dp))
        EmptyStep(1, "Nyisd meg a Tippek fület, vagy az Áttekintőt", colors)
        EmptyStep(2, "Koppints a „+ Szelvényhez” gombra a tippeknél", colors)
        EmptyStep(3, "Itt állítsd be a tétet, és rögzítsd", colors)
    }
}

@Composable
private fun EmptyStep(number: Int, text: String, colors: AppColorScheme) {
    val accent = ThemeSettings.accent
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(20.dp)
                .background(accent.copy(alpha = 0.14f), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Text("$number", color = accent, fontWeight = FontWeight.ExtraBold, fontSize = 12.sp)
        }
        Spacer(Modifier.width(10.dp))
        Text(text, color = colors.secondaryText, fontSize = 12.sp)
    }
}

// ============================================================
// Előzmények csoportosítása
// ============================================================

private val ACCENT_MARKS = Regex("\\p{M}+")

private fun foldText(s: String): String =
    java.text.Normalizer.normalize(s.lowercase(Locale.ROOT), java.text.Normalizer.Form.NFD).replace(ACCENT_MARKS, "")

/** Igaz, ha a szelvény neve, címkéi, azonosítója, iroda-neve vagy valamelyik tippje (csapat, bajnokság, piac) tartalmazza a keresett szöveget (ékezet nélkül, kis/nagybetű nélkül; több szó mind kell). */
fun slipMatchesQuery(slip: Slip, query: String): Boolean {
    val words = foldText(query).split(' ', ',').filter { it.isNotBlank() }
    if (words.isEmpty()) return true
    val hay = foldText(
        buildString {
            append(slip.name.orEmpty()).append(' ')
            append(slip.id).append(' ')
            append(slip.bookmaker.orEmpty()).append(' ')
            slip.tags.forEach { append(it).append(' ') }
            slip.legs.forEach {
                append(it.homeTeam).append(' ').append(it.awayTeam).append(' ')
                append(it.leagueName).append(' ').append(it.market).append(' ').append(it.outcome).append(' ')
            }
        }
    )
    return words.all { it in hay }
}

/** Az előzmények csoportosítási módjai. */
val HISTORY_GROUP_MODES = listOf("Napok", "Hetek", "Hónapok")

private fun histDayStart(t: Long): Calendar {
    val c = Calendar.getInstance()
    c.timeInMillis = t
    c.set(Calendar.HOUR_OF_DAY, 0)
    c.set(Calendar.MINUTE, 0)
    c.set(Calendar.SECOND, 0)
    c.set(Calendar.MILLISECOND, 0)
    return c
}

/**
 * A lezárt szelvény csoportja a kiválasztott mód szerint (0 = nap, 1 = hét, 2 = hónap).
 * A címke egyben a csoport azonosítója is, ezért minden időszaknál egyedi.
 */
fun historyGroupLabel(createdAt: Long, mode: Int = 0, now: Long = System.currentTimeMillis()): String {
    val hu = Locale("hu", "HU")
    val day = histDayStart(createdAt)
    val today = histDayStart(now)
    val days = Math.round((today.timeInMillis - day.timeInMillis) / 86_400_000.0).toInt()

    return when (mode) {
        1 -> {
            // Hétfőtől vasárnapig
            fun monday(c: Calendar): Calendar {
                val m = c.clone() as Calendar
                val back = (m.get(Calendar.DAY_OF_WEEK) + 5) % 7 // hétfő = 0
                m.add(Calendar.DAY_OF_MONTH, -back)
                return m
            }
            val start = monday(day)
            val end = start.clone() as Calendar
            end.add(Calendar.DAY_OF_MONTH, 6)
            val weeksAgo = Math.round((monday(today).timeInMillis - start.timeInMillis) / (7 * 86_400_000.0)).toInt()
            val range = SimpleDateFormat("yyyy.MM.dd.", hu).format(start.time) + " – " +
                SimpleDateFormat("MM.dd.", hu).format(end.time)
            when {
                weeksAgo <= 0 -> "Ez a hét  •  $range"
                weeksAgo == 1 -> "Múlt hét  •  $range"
                else -> range
            }
        }
        2 -> SimpleDateFormat("yyyy. MMMM", hu).format(day.time).replaceFirstChar { it.uppercase() }
        else -> {
            val text = SimpleDateFormat("yyyy.MM.dd. EEEE", hu).format(day.time)
            when {
                days <= 0 -> "Ma  •  $text"
                days == 1 -> "Tegnap  •  $text"
                else -> text
            }
        }
    }
}

/** Csoportosítás-választó az előzményekhez (Napok / Hetek / Hónapok). */
@Composable
fun HistoryGroupModeRow(selected: Int, colors: AppColorScheme, onSelect: (Int) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text("Csoportosítás:", color = colors.tertiaryText, fontSize = 12.sp)
        Spacer(Modifier.width(8.dp))
        HISTORY_GROUP_MODES.forEachIndexed { index, label ->
            val chosen = selected == index
            Surface(
                modifier = Modifier
                    .padding(end = 6.dp)
                    .clickable { onSelect(index) },
                shape = RoundedCornerShape(10.dp),
                color = if (chosen) ThemeSettings.accent else colors.cardBackground
            ) {
                Text(
                    label,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    color = if (chosen) Color.White else colors.primaryText,
                    fontWeight = FontWeight.Bold,
                    fontSize = 12.sp,
                    maxLines = 1
                )
            }
        }
    }
}

/** Nyitható/csukható csoportfejléc az előzményekben: név, darabszám, a csoport eredménye és nyíl. */
@Composable
fun HistoryGroupHeader(
    label: String,
    count: Int,
    profit: Double,
    colors: AppColorScheme,
    open: Boolean = true,
    onToggle: (() -> Unit)? = null,
    won: Int = 0,
    lost: Int = 0,
    staked: Double = 0.0
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 4.dp)
            .then(if (onToggle != null) Modifier.clickable { onToggle() } else Modifier),
        shape = RoundedCornerShape(12.dp),
        color = colors.cardBackground
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    label,
                    color = colors.primaryText,
                    fontWeight = FontWeight.Bold,
                    fontSize = 12.sp
                )
                val decided = won + lost
                val stats = buildString {
                    append("$count szelvény")
                    if (decided > 0) {
                        append("  •  $won nyert / $lost vesztes")
                        append("  •  találat ").append((won * 100.0 / decided).roundToInt()).append("%")
                    }
                    if (staked > 0) {
                        val roi = profit / staked * 100.0
                        append("  •  ROI ").append(if (roi >= 0) "+" else "−").append(abs(roi).roundToInt()).append("%")
                    }
                }
                Text(
                    stats,
                    color = colors.tertiaryText,
                    fontSize = 12.sp
                )
            }
            Text(
                signedFt(profit),
                color = if (profit >= 0) PGood else PBad,
                fontWeight = FontWeight.ExtraBold,
                fontSize = 12.sp
            )
            if (onToggle != null) {
                Spacer(Modifier.width(10.dp))
                Text(if (open) "▲" else "▼", color = colors.secondaryText, fontSize = 12.sp)
            }
        }
    }
}
