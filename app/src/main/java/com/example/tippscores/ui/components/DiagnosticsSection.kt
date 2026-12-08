package com.example.tippscores.ui.components

import com.example.tippscores.ui.theme.ThemeSettings
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.tippscores.data.local.ApiCallBreakdown
import com.example.tippscores.data.local.ApiErrorLog
import com.example.tippscores.data.local.ApiPreferences
import com.example.tippscores.data.local.LeagueCooldown
import com.example.tippscores.data.local.ApiUsageStats
import com.example.tippscores.data.remote.FeedStatus
import com.example.tippscores.data.remote.OddsFeedStatus
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Hibanapló és diagnosztika: API-hívások, hibák, a szorzó-feed állapota, problémás bajnokságok. */
@Composable
fun DiagnosticsSection() {
    val context = LocalContext.current
    val prefs = remember { ApiPreferences(context) }
    var version by remember { mutableIntStateOf(0) }
    var showAll by remember { mutableStateOf(false) }

    val errors = remember(version) { ApiErrorLog.all(context) }
    val today = remember(version) { ApiErrorLog.todayCount(context) }
    val endpoints = remember(version) { ApiErrorLog.byEndpoint(context) }
    val calls = remember(version) { ApiUsageStats.today(context) }
    val budget = prefs.dailyApiBudget
    val problems = remember(version) { OddsFeedStatus.problemLeagues() }
    val feedLine = remember(version) { OddsFeedStatus.summary() }

    Text("🩺 Hibanapló és diagnosztika", fontWeight = FontWeight.SemiBold, fontSize = 14.sp)

    val crashes = remember(version) { com.example.tippscores.data.local.CrashLog.all(context) }
    Spacer(Modifier.height(6.dp))
    Text("💥 Összeomlások és ANR-ok (az app naplózza)", fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
    if (crashes.isEmpty()) {
        Text("Nincs rögzített összeomlás.", fontSize = 11.sp)
    } else {
        Text(
            crashes.first().lineSequence().first(),
            fontSize = 10.sp
        )
        Text(
            crashes.first().lineSequence().drop(1).take(3).joinToString("\n"),
            fontSize = 10.sp,
            color = Color(0xFF6B7280)
        )
        Text(
            "📤 Napló megosztása (${crashes.size} tétel)",
            modifier = Modifier
                .padding(top = 6.dp)
                .clickable {
                    val send = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(android.content.Intent.EXTRA_SUBJECT, "TippScores összeomlás-napló")
                        putExtra(android.content.Intent.EXTRA_TEXT, com.example.tippscores.data.local.CrashLog.asText(context))
                    }
                    context.startActivity(
                        android.content.Intent.createChooser(send, "Napló megosztása")
                            .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                    )
                },
            color = ThemeSettings.accent,
            fontWeight = FontWeight.Bold,
            fontSize = 11.sp
        )
        Text(
            "🗑 Napló törlése",
            modifier = Modifier
                .padding(top = 4.dp)
                .clickable {
                    com.example.tippscores.data.local.CrashLog.clear(context)
                    version++
                },
            color = Color(0xFFDC2626),
            fontWeight = FontWeight.Bold,
            fontSize = 11.sp
        )
    }
    Text(com.example.tippscores.data.local.CrashLog.memoryLine(), fontSize = 10.sp, color = Color(0xFF6B7280))
    Spacer(Modifier.height(8.dp))

    // Csendben elnyelt hibák (az app nem állt meg, de valami nem sikerült)
    val silent = remember(version) { com.example.tippscores.data.local.AppLog.all() }
    Text("⚠ Elnyelt hibák (nem okoztak leállást)", fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
    if (silent.isEmpty()) {
        Text("Nincs rögzített elnyelt hiba.", fontSize = 11.sp)
    } else {
        silent.take(12).forEach { Text("• " + it.describe(), fontSize = 10.sp) }
        if (silent.size > 12) Text("… és még ${silent.size - 12} tétel", fontSize = 10.sp, color = Color(0xFF6B7280))
        Text(
            "📤 Elnyelt hibák megosztása",
            modifier = Modifier.padding(top = 6.dp).clickable {
                val send = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(android.content.Intent.EXTRA_SUBJECT, "TippScores elnyelt hibák")
                    putExtra(android.content.Intent.EXTRA_TEXT, com.example.tippscores.data.local.AppLog.asText())
                }
                context.startActivity(
                    android.content.Intent.createChooser(send, "Napló megosztása")
                        .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            },
            color = ThemeSettings.accent,
            fontWeight = FontWeight.Bold,
            fontSize = 11.sp
        )
        Text(
            "🗑 Elnyelt hibák törlése",
            modifier = Modifier.padding(top = 4.dp).clickable {
                com.example.tippscores.data.local.AppLog.clear()
                version++
            },
            color = Color(0xFFDC2626),
            fontWeight = FontWeight.Bold,
            fontSize = 11.sp
        )
    }
    Spacer(Modifier.height(8.dp))

    Text(
        "API-hívás ma: $calls" + (if (budget > 0) " / $budget" else "") +
            "  •  hiba ma: $today  •  napló: ${errors.size} tétel",
        fontSize = 11.sp
    )

    val bySource = remember(version) { ApiCallBreakdown.todayBySource(context) }
    val byCall = remember(version) { ApiCallBreakdown.todayByEndpoint(context) }
    val counted = bySource.sumOf { it.second }

    if (bySource.isNotEmpty()) {
        Spacer(Modifier.height(6.dp))
        Text("Mai hívások funkciónként", fontWeight = FontWeight.SemiBold, fontSize = 11.sp)
        bySource.forEach { (source, count) ->
            val share = if (counted > 0) count * 100 / counted else 0
            Text("• $source: $count ($share%)", fontSize = 10.sp)
        }
        Text("Végpontonként (a legtöbbet hívott)", modifier = Modifier.padding(top = 6.dp), fontWeight = FontWeight.SemiBold, fontSize = 11.sp)
        byCall.take(8).forEach { (endpoint, count) ->
            Text("• $endpoint: $count", fontSize = 10.sp)
        }
        Text(
            "A számlálás az app ezen verziójának telepítése óta gyűlik, a felületi hívások közelítők.",
            modifier = Modifier.padding(top = 2.dp),
            color = Color(0xFF6B7280),
            fontSize = 9.sp
        )
    } else {
        Text(
            "Funkciónkénti számlálás: a telepítés óta még nem volt hívás.",
            modifier = Modifier.padding(top = 4.dp),
            fontSize = 10.sp
        )
    }

    val feedUpdated = FeedStatus.updatedAtMillis
    Text(
        if (feedUpdated > 0L) {
            "Az adatfeed utolsó frissítése: " +
                SimpleDateFormat("MM.dd. HH:mm", Locale.getDefault()).format(Date(feedUpdated))
        } else {
            "Az adatfeed frissítési ideje még ismeretlen."
        },
        fontSize = 11.sp
    )

    Text(
        feedLine ?: "Szorzó-feed: még nem volt értékes tipp keresés ebben a munkamenetben.",
        modifier = Modifier.padding(top = 2.dp),
        fontSize = 11.sp
    )

    val paused = remember(version) { LeagueCooldown.paused(context) }
    if (paused.isNotEmpty()) {
        Spacer(Modifier.height(6.dp))
        Text(
            "⏸ Átmenetileg kihagyott bajnokságok (hiba után, az API-keret védelmére)",
            fontWeight = FontWeight.SemiBold,
            fontSize = 11.sp
        )
        paused.take(15).forEach { (kind, id, minutes) ->
            val what = if (kind == LeagueCooldown.ODDS) "szorzó" else "tabella"
            Text("• $id ($what): még ~$minutes perc", fontSize = 10.sp)
        }
        if (paused.size > 15) Text("… +${paused.size - 15} további", fontSize = 10.sp)
        Text(
            "🔄 Újrapróbálás most",
            modifier = Modifier
                .clickable {
                    LeagueCooldown.clearAll(context)
                    version++
                }
                .padding(top = 6.dp),
            color = ThemeSettings.accent,
            fontWeight = FontWeight.SemiBold,
            fontSize = 11.sp
        )
    }

    // Tartós kizárás: a hibás bajnokságok kikapcsolása a háttérkeresésből
    val blocked = remember(version) { com.example.tippscores.data.local.LeagueBlocklist.ids(context).sorted() }
    val candidates = remember(version, paused.size, problems.first.size) {
        (paused.map { it.second } + problems.first).distinct()
            .filter { it !in com.example.tippscores.data.local.LeagueBlocklist.ids(context) }
    }
    if (candidates.isNotEmpty()) {
        Text(
            "🚫 A hibás bajnokságok tiltása a háttérből (${candidates.size} db)",
            modifier = Modifier
                .clickable {
                    com.example.tippscores.data.local.LeagueBlocklist.block(context, candidates)
                    version++
                }
                .padding(top = 6.dp),
            color = Color(0xFFDC2626),
            fontWeight = FontWeight.SemiBold,
            fontSize = 11.sp
        )
        Text(
            "Ezeket a háttérkeresés, a tabella-előtöltés és az élő értékkereső többé nem kéri le, így " +
                "kevesebb az API-hívás. A meccslistában és a meccsoldalon továbbra is látszanak.",
            fontSize = 9.sp
        )
    }
    if (blocked.isNotEmpty()) {
        Text(
            "Kizárt bajnokságok: " + blocked.take(20).joinToString(", ") +
                if (blocked.size > 20) " … +${blocked.size - 20}" else "",
            modifier = Modifier.padding(top = 4.dp),
            fontSize = 10.sp
        )
        Text(
            "♻ Összes engedélyezése",
            modifier = Modifier
                .clickable {
                    com.example.tippscores.data.local.LeagueBlocklist.clear(context)
                    version++
                }
                .padding(top = 2.dp),
            color = ThemeSettings.accent,
            fontWeight = FontWeight.SemiBold,
            fontSize = 11.sp
        )
    }

    val (failing, empty) = problems
    if (failing.isNotEmpty()) {
        Text(
            "Hibás szorzó-feedű bajnokságok (azonosító): ${failing.take(12).joinToString(", ")}" +
                if (failing.size > 12) " … +${failing.size - 12}" else "",
            modifier = Modifier.padding(top = 2.dp),
            color = Color(0xFFDC2626),
            fontSize = 10.sp
        )
    }
    if (empty.isNotEmpty()) {
        Text(
            "Üres szorzó-feedű bajnokságok: ${empty.take(12).joinToString(", ")}" +
                if (empty.size > 12) " … +${empty.size - 12}" else "",
            modifier = Modifier.padding(top = 2.dp),
            color = Color(0xFFD97706),
            fontSize = 10.sp
        )
    }

    if (endpoints.isNotEmpty()) {
        Spacer(Modifier.height(6.dp))
        Text("Hibák végpontonként", fontWeight = FontWeight.SemiBold, fontSize = 11.sp)
        endpoints.take(6).forEach { (endpoint, count) ->
            Text("• $endpoint: $count", fontSize = 10.sp)
        }
    }

    Spacer(Modifier.height(6.dp))
    if (errors.isEmpty()) {
        Text("Nincs rögzített hiba. 👍", fontSize = 11.sp)
    } else {
        Text("Utolsó hibák", fontWeight = FontWeight.SemiBold, fontSize = 11.sp)
        val shown = if (showAll) errors.asReversed().take(40) else errors.asReversed().take(8)
        shown.forEach { error ->
            Text(
                error.describe(),
                modifier = Modifier.padding(top = 2.dp),
                fontSize = 10.sp
            )
        }
        Row2(
            showAll = showAll,
            total = errors.size,
            onToggle = { showAll = !showAll },
            onClear = {
                ApiErrorLog.clear(context)
                version++
            }
        )
    }
}

@Composable
private fun Row2(showAll: Boolean, total: Int, onToggle: () -> Unit, onClear: () -> Unit) {
    Column(modifier = Modifier.fillMaxWidth()) {
        if (total > 8) {
            Text(
                if (showAll) "▲ Kevesebb" else "▼ Több hiba mutatása",
                modifier = Modifier
                    .clickable { onToggle() }
                    .padding(top = 6.dp),
                color = ThemeSettings.accent,
                fontWeight = FontWeight.SemiBold,
                fontSize = 11.sp
            )
        }
        Text(
            "🗑 Hibanapló törlése",
            modifier = Modifier
                .clickable { onClear() }
                .padding(top = 6.dp),
            color = ThemeSettings.accent,
            fontWeight = FontWeight.SemiBold,
            fontSize = 11.sp
        )
    }
}
