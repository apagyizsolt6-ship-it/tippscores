package com.example.tippscores.ui.components

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.tippscores.data.local.ApiPreferences
import com.example.tippscores.data.local.DailyTipLogStore
import com.example.tippscores.data.localization.TeamNames
import com.example.tippscores.data.model.Match
import com.example.tippscores.data.repository.AdvisorService
import com.example.tippscores.data.repository.DailyOddsRefresher
import com.example.tippscores.data.repository.DailyTipsService
import com.example.tippscores.domain.AdvisorSettle
import com.example.tippscores.domain.DtBucket
import com.example.tippscores.domain.DtCombo
import com.example.tippscores.domain.DtLevel
import com.example.tippscores.domain.DtLogged
import com.example.tippscores.domain.DtResult
import com.example.tippscores.domain.DtTip
import com.example.tippscores.domain.DtTrack
import com.example.tippscores.domain.DtTuner
import com.example.tippscores.domain.ListFilter
import com.example.tippscores.domain.QualityTier
import com.example.tippscores.notifications.OddsAlertChecker
import com.example.tippscores.ui.theme.LocalAppColors
import com.example.tippscores.ui.theme.ThemeSettings
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

private val DtGood = Color(0xFF16A34A)
private val DtWarn = Color(0xFFD97706)
private val DtBad = Color(0xFFDC2626)
private val DtInfo = Color(0xFF2563EB)

private val DtTimeRegex = Regex("^\\d{1,2}:\\d{2}$")

private fun dtPct(v: Double): String = String.format(Locale.US, "%.0f%%", v * 100.0)
private fun dtOdd(v: Double): String = String.format(Locale.US, "%.2f", v).replace('.', ',')

private fun dtSigned(v: Double): String =
    (if (v >= 0) "+" else "") + String.format(Locale.US, "%.0f%%", v * 100.0)

/** A fül egy képe: a lista, az „új” tippek kulcsai és a szint mért teljesítménye. */
private class DtView(
    val result: DtResult,
    val newKeys: Set<String>,
    val track: DtTrack,
    val buckets: List<DtBucket>,
    /** A mai napon kiajánlott, de már elkezdődött meccsek tippjei (élő állapothoz és eredményhez). */
    val started: List<DtLogged>
)

/** A még el nem kezdődött meccsek azonosítói (a mai napon a kezdési idő is számít). */
private fun dtUpcomingIds(matches: List<Match>, dayOffset: Int): Set<String> {
    val cal = Calendar.getInstance()
    return matches.filter {
        ListFilter.isUpcoming(it) && run {
            val mins = ListFilter.minutesToStart(it, cal, dayOffset == 0)
            mins == null || mins > 0
        }
    }.map { it.id }.toSet()
}

private fun dtStartOfToday(): Long =
    Calendar.getInstance().apply {
        set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }.timeInMillis

/**
 * Napi tippek: a nap összes meccsének összes piacából három kockázati szinten szűrt, folyamatosan frissülő lista.
 * Az „Értékes” tipphez mért piaci szorzó és várható hozam tartozik; a „Csak esély” tippnél nincs szorzó, értéket
 * nem állítunk róla. A lista nyugodtan frissül: a megjelent tipp csak akkor tűnik el, ha a meccs elkezdődött,
 * vagy a szorzó/esély egyértelműen kilépett a szint sávjából.
 */
@Composable
fun DailyTipsTab(
    matches: List<Match>,
    dayOffset: Int,
    slipVersion: Int,
    onSlipChanged: () -> Unit
) {
    val colors = LocalAppColors.current
    val context = LocalContext.current
    val prefs = remember { ApiPreferences(context.applicationContext) }

    var levelIndex by rememberSaveable { mutableIntStateOf(prefs.dailyTipsLevel) }
    val level = DtLevel.of(levelIndex)

    var result by remember { mutableStateOf(AdvisorService.lastResult) }
    var loading by remember { mutableStateOf(false) }
    var reload by remember { mutableIntStateOf(0) }
    var tick by remember { mutableIntStateOf(0) }
    var updatedAt by remember { mutableLongStateOf(0L) }
    var view by remember { mutableStateOf<DtView?>(null) }
    var notifyOn by remember { mutableStateOf(prefs.dailyTipsNotify) }
    var expanded by remember { mutableStateOf(setOf<String>()) }

    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }

    // Csak a még nem kezdődött meccsek azonosítói: az élő frissítés ne indítsa újra a számítást
    val cacheKey = remember(matches) {
        matches.filter { !it.leagueId.isNullOrBlank() && ListFilter.isUpcoming(it) }
            .map { it.id }.sorted().joinToString(",")
    }

    // Folyamatos frissítés: percenként újraszűrjük a tárolt adatokból (szorzók, kezdési idők), 10 percenként a motort
    LaunchedEffect(Unit) {
        var n = 0
        while (true) {
            delay(60_000L)
            n++
            tick++
            if (n % 10 == 0) reload++
        }
    }

    LaunchedEffect(cacheKey, reload) {
        if (matches.isEmpty()) return@LaunchedEffect
        loading = true
        try {
            val r = AdvisorService.run(context, matches, force = false)
            result = r
            tick++
            // A jelöltek szorzóinak mérése (bajnokságonként egy kérés): ettől több tipp kap mért szorzót
            val measured = withContext(Dispatchers.IO) {
                DailyOddsRefresher.run(context, r.picks, dtUpcomingIds(matches, dayOffset))
            }
            if (measured > 0) tick++
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
        } finally {
            loading = false
        }
        tick++
    }

    LaunchedEffect(result, levelIndex, tick, matches) {
        val r = result ?: return@LaunchedEffect
        val out = withContext(Dispatchers.Default) {
            val ids = dtUpcomingIds(matches, dayOffset)
            val res = DailyTipsService.compute(context, r.picks, ids, level)
            val store = DailyTipLogStore(context)
            val now = System.currentTimeMillis()
            val firstBefore = store.firstToday(level, now)
            store.logShown(level, res.tips, now) { DailyTipsService.oddKey(it) }
            // Zárószorzó-követés: a kezdés előtti legutóbbi mért szorzó eltárolása
            store.updateClosing(ids, { id, k -> DailyTipsService.latestOdd(context, id, k) }, now)
            store.settle(matches)
            // „Új”: a nap első kiajánlása után megjelent, legfeljebb 3 órája látott tipp
            val first = if (firstBefore > 0L) firstBefore else now
            val fresh = store.recent(level, 1, now)
                .filter { it.createdAt > first + 5 * 60_000L && now - it.createdAt < 3 * 3_600_000L }
                .map { it.key.substringAfter('|') }
                .toSet()
            val levelEntries = store.recent(level, 30, now)
            val dayStart = dtStartOfToday()
            val started = if (dayOffset != 0) emptyList<DtLogged>() else
                levelEntries.filter { it.createdAt >= dayStart && it.matchId !in ids }
                    .sortedWith(compareBy<DtLogged> { it.isSettled }.thenByDescending { it.prob })
            DtView(res, fresh, DtTrack.of(levelEntries), DtTuner.buckets(levelEntries), started)
        }
        view = out
        updatedAt = System.currentTimeMillis()
    }

    val v = view
    val tips: List<DtTip> = v?.result?.tips ?: emptyList()

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 10.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item(key = "head") {
            DtCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "Napi tippek",
                        color = colors.primaryText,
                        fontWeight = FontWeight.Bold,
                        fontSize = 17.sp,
                        modifier = Modifier.weight(1f)
                    )
                    if (loading) {
                        CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(6.dp))
                    }
                    Text(
                        if (updatedAt > 0L) "frissítve " + SimpleDateFormat("HH:mm", Locale.US).format(Date(updatedAt)) else "betöltés…",
                        color = colors.tertiaryText,
                        fontSize = 11.sp
                    )
                }
                Spacer(Modifier.height(8.dp))
                PremiumSegmentedTabs(
                    titles = DtLevel.values().map { it.label },
                    selected = levelIndex,
                    onSelect = {
                        levelIndex = it
                        prefs.dailyTipsLevel = it
                    }
                )
                Spacer(Modifier.height(8.dp))
                Text(level.icon + " " + level.rule, color = colors.secondaryText, fontSize = 11.sp, lineHeight = 15.sp)
            }
        }

        item(key = "track") {
            DtTrackCard(v?.track, v?.buckets.orEmpty(), v?.result?.notes.orEmpty())
        }

        val combo = v?.result?.combo
        if (combo != null) {
            item(key = "combo") {
                DtComboCard(combo) {
                    val odds = combo.legs.map { it.odd }
                    if (odds.all { it != null }) {
                        combo.legs.forEachIndexed { i, t -> advAddLeg(context, t.pick, odds[i]!!) }
                        onSlipChanged()
                        android.widget.Toast.makeText(context, "A napi hármas a szelvényvázlatra került", android.widget.Toast.LENGTH_SHORT).show()
                    } else {
                        android.widget.Toast.makeText(context, "Nincs mért szorzó mindhárom lábhoz, ezért nem tehető szelvényre", android.widget.Toast.LENGTH_LONG).show()
                    }
                }
            }
        }

        item(key = "listhead") {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 4.dp)) {
                Text("Mai ajánlások", color = colors.primaryText, fontWeight = FontWeight.Bold, fontSize = 14.sp, modifier = Modifier.weight(1f))
                Text(tips.size.toString() + " tipp", color = colors.tertiaryText, fontSize = 11.sp)
            }
        }

        if (v == null) {
            item(key = "wait") {
                DtCard {
                    Text(
                        if (matches.isEmpty()) "Nincs meccs a kiválasztott napon." else "A tippek számítása folyamatban: a tabellákat bajnokságonként töltjük le.",
                        color = colors.secondaryText,
                        fontSize = 12.sp
                    )
                }
            }
        } else if (tips.isEmpty()) {
            item(key = "empty") {
                DtCard {
                    Text("Ezen a szinten most nincs megfelelő tipp.", color = colors.primaryText, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "A szint szigorú: csak az kerül a listára, ami a sávjába esik. Próbáld a másik szintet, vagy várj: a lista " +
                            "a szorzók mérésével és újabb meccsekkel bővül. Mért Tippmix szorzó a Meccsek és az Értékes fül lekérdezéseiből gyűlik.",
                        color = colors.secondaryText,
                        fontSize = 11.sp,
                        lineHeight = 15.sp
                    )
                }
            }
        } else {
            items(tips, key = { it.key }) { tip ->
                val open = tip.key in expanded
                DtTipCard(
                    tip = tip,
                    isNew = tip.key in (v.newKeys),
                    open = open,
                    onToggle = { expanded = if (open) expanded - tip.key else expanded + tip.key },
                    onSlip = {
                        val odd = tip.odd
                        if (odd != null) {
                            advAddLeg(context, tip.pick, odd)
                            onSlipChanged()
                            android.widget.Toast.makeText(
                                context,
                                "Szelvényvázlatra került @ " + dtOdd(odd),
                                android.widget.Toast.LENGTH_SHORT
                            ).show()
                        } else {
                            android.widget.Toast.makeText(context, "Ehhez a tipphez nincs mért szorzó", android.widget.Toast.LENGTH_SHORT).show()
                        }
                    }
                )
            }
        }

        val started = v?.started.orEmpty()
        if (started.isNotEmpty()) {
            item(key = "started") {
                DtStartedCard(started, matches)
            }
        }

        item(key = "notify") {
            DtCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Értesítés új tippről", color = colors.primaryText, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                        Text(
                            "A kiválasztott szint új tippjeiről, napközben (9 és 21 óra között), legfeljebb másfél óránként.",
                            color = colors.secondaryText,
                            fontSize = 11.sp,
                            lineHeight = 15.sp
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    Switch(
                        checked = notifyOn,
                        onCheckedChange = {
                            notifyOn = it
                            prefs.dailyTipsNotify = it
                            if (it) {
                                prefs.dailyTipsLevel = levelIndex
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                    permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                }
                                OddsAlertChecker.ensureScheduled(context)
                            }
                        }
                    )
                }
            }
        }

        item(key = "foot") {
            Text(
                "A lista statisztikai becslés, nem garancia. A Tippmix árrése a szorzókban benne van; " +
                    "a „Csak esély” tippnél nincs mért szorzó, ott értéket nem állítunk. Az „eltér a piactól” jelzés azt mutatja, hogy a modell sokkal jobbnak látja a tippet a piacnál: ilyenkor óvatosan. Csak annyit játssz, amennyit megengedhetsz magadnak.",
                color = colors.tertiaryText,
                fontSize = 10.sp,
                lineHeight = 14.sp,
                modifier = Modifier.padding(horizontal = 6.dp)
            )
        }
    }
}

@Composable
private fun DtCard(content: @Composable () -> Unit) {
    val colors = LocalAppColors.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(colors.cardBackground)
            .padding(horizontal = 14.dp, vertical = 12.dp)
    ) {
        content()
    }
}

@Composable
private fun DtPill(text: String, fg: Color, bg: Color) {
    Text(
        text,
        color = fg,
        fontSize = 10.sp,
        fontWeight = FontWeight.SemiBold,
        maxLines = 1,
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(bg)
            .padding(horizontal = 7.dp, vertical = 2.dp)
    )
}

@Composable
private fun DtMetric(value: String, label: String, tint: Color, modifier: Modifier = Modifier) {
    val colors = LocalAppColors.current
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(colors.chipBackground)
            .padding(horizontal = 10.dp, vertical = 8.dp)
    ) {
        Text(value, color = tint, fontWeight = FontWeight.Bold, fontSize = 18.sp, maxLines = 1)
        Text(label, color = colors.secondaryText, fontSize = 10.sp, maxLines = 1)
    }
}

@Composable
private fun DtTrackCard(track: DtTrack?, buckets: List<DtBucket>, notes: List<String>) {
    val colors = LocalAppColors.current
    DtCard {
        Text("Eredménykövetés, utolsó 30 nap", color = colors.secondaryText, fontSize = 11.sp)
        Spacer(Modifier.height(8.dp))
        if (track == null || track.settled == 0) {
            Text(
                "Még nincs lezárt tipp ezen a szinten. Minden megjelent tippet automatikusan kiértékelünk, ahogy a meccsek véget érnek; " +
                    "ebből látszik majd, tényleg annyi jön-e be, amennyit ígérünk.",
                color = colors.secondaryText,
                fontSize = 11.sp,
                lineHeight = 15.sp
            )
        } else {
            val gap = track.hitPercent - track.avgProb * 100.0
            val tint = when {
                track.settled < 20 -> colors.primaryText
                gap < -8.0 -> DtBad
                gap < -4.0 -> DtWarn
                else -> DtGood
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                DtMetric(String.format(Locale.US, "%.0f%%", track.hitPercent), "találati arány", tint, Modifier.weight(1f))
                DtMetric(dtPct(track.avgProb), "ígért esély", colors.primaryText, Modifier.weight(1f))
                DtMetric(track.settled.toString(), "kiértékelt tipp", colors.primaryText, Modifier.weight(1f))
            }
            Spacer(Modifier.height(8.dp))
            Text(track.verdict, color = tint, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
            val y = track.yieldPercent
            if (y != null && track.oddsCount >= 5) {
                Spacer(Modifier.height(2.dp))
                Text(
                    "Mért szorzós tippek hozama egységtéttel: " + (if (y >= 0) "+" else "") + String.format(Locale.US, "%.1f", y) +
                        "% (" + track.oddsCount + " tipp)",
                    color = colors.secondaryText,
                    fontSize = 11.sp
                )
            }
            if (buckets.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                Text("Esélysávonként (találat / ígért)", color = colors.secondaryText, fontSize = 11.sp)
                buckets.forEach { b ->
                    val off = b.hitPercent - b.promisedPercent
                    val c = when {
                        b.n < 15 -> colors.primaryText
                        off < -8.0 -> DtBad
                        off < -4.0 -> DtWarn
                        else -> colors.primaryText
                    }
                    Row(modifier = Modifier.fillMaxWidth().padding(top = 2.dp)) {
                        Text(b.label, color = colors.primaryText, fontSize = 11.sp, modifier = Modifier.weight(1f))
                        Text(
                            String.format(Locale.US, "%.0f%% / %.0f%%", b.hitPercent, b.promisedPercent) + "  (" + b.n + " db)",
                            color = c,
                            fontSize = 11.sp
                        )
                    }
                }
            }
        }
        val clv = track?.clvText
        if (clv != null) {
            Spacer(Modifier.height(8.dp))
            Text(clv, color = colors.secondaryText, fontSize = 11.sp, lineHeight = 15.sp)
        }
        notes.forEach { n ->
            Spacer(Modifier.height(6.dp))
            Text("Önhangolás: $n", color = DtWarn, fontSize = 11.sp, lineHeight = 15.sp)
        }
    }
}

@Composable
private fun DtStartedCard(entries: List<DtLogged>, matches: List<Match>) {
    val colors = LocalAppColors.current
    val byId = remember(matches) { matches.associateBy { it.id } }
    DtCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Már elkezdődött", color = colors.primaryText, fontWeight = FontWeight.Bold, fontSize = 14.sp, modifier = Modifier.weight(1f))
            val won = entries.count { it.result == true }
            val lost = entries.count { it.result == false }
            Text(
                (if (won > 0) "$won bejött" else "") + (if (won > 0 && lost > 0) " • " else "") + (if (lost > 0) "$lost elbukott" else ""),
                color = colors.secondaryText,
                fontSize = 11.sp
            )
        }
        Spacer(Modifier.height(6.dp))
        entries.forEach { e ->
            val m = byId[e.matchId]
            val h = m?.homeScore
            val a = m?.awayScore
            val pickKey = e.key.split('|', limit = 3).getOrNull(2)
            val nowState: Boolean? =
                if (h != null && a != null && pickKey != null) AdvisorSettle.evaluate(pickKey, h, a, null) else null
            val (stateText, stateColor) = when {
                e.result == true -> "✓ bejött" to DtGood
                e.result == false -> "✗ elbukott" to DtBad
                m != null && ListFilter.isFinished(m) -> "kiértékelés alatt" to colors.secondaryText
                nowState == true -> "most áll" to DtGood
                nowState == false -> "most nem áll" to DtWarn
                else -> "folyamatban" to colors.secondaryText
            }
            Row(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(e.label, color = colors.primaryText, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                    Text(
                        TeamNames.display(e.home) + " – " + TeamNames.display(e.away) +
                            (if (h != null && a != null) "  $h–$a" else "") +
                            (if (m != null && m.isLive && e.result == null) "  " + m.status else ""),
                        color = colors.secondaryText,
                        fontSize = 11.sp,
                        maxLines = 1
                    )
                }
                Spacer(Modifier.width(8.dp))
                DtPill(stateText, stateColor, stateColor.copy(alpha = 0.14f))
            }
        }
        Spacer(Modifier.height(4.dp))
        Text(
            "A „most áll” az aktuális állás szerinti helyzet, a meccs végéig változhat.",
            color = colors.tertiaryText,
            fontSize = 10.sp
        )
    }
}

@Composable
private fun DtComboCard(combo: DtCombo, onSlip: () -> Unit) {
    val colors = LocalAppColors.current
    DtCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Napi hármas", color = colors.primaryText, fontWeight = FontWeight.Bold, fontSize = 14.sp, modifier = Modifier.weight(1f))
            Text("együttes esély ", color = colors.secondaryText, fontSize = 11.sp)
            Text(dtPct(combo.prob), color = colors.primaryText, fontWeight = FontWeight.Bold, fontSize = 13.sp)
        }
        Spacer(Modifier.height(6.dp))
        combo.legs.forEach { t ->
            val p = t.pick
            Row(modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        TeamNames.display(p.home) + " – " + TeamNames.display(p.away),
                        color = colors.primaryText,
                        fontSize = 12.sp,
                        maxLines = 1
                    )
                    Text(p.label, color = colors.secondaryText, fontSize = 11.sp, maxLines = 1)
                }
                Text(
                    if (t.odd != null) dtOdd(t.odd) else "–",
                    color = colors.primaryText,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 13.sp
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            val odd = combo.odd
            Text(
                if (odd != null) "Eredő szorzó " + dtOdd(odd) else "Reális eredő szorzó " + dtOdd(combo.fairOdd) + " (nem minden lábhoz van mért szorzó)",
                color = colors.secondaryText,
                fontSize = 11.sp,
                modifier = Modifier.weight(1f)
            )
            if (odd != null) {
                Spacer(Modifier.width(8.dp))
                DtActionButton("Mind a szelvényre", onSlip)
            }
        }
    }
}

@Composable
private fun DtActionButton(text: String, onClick: () -> Unit) {
    val accent = ThemeSettings.accent
    Text(
        text,
        color = accent,
        fontSize = 12.sp,
        fontWeight = FontWeight.SemiBold,
        maxLines = 1,
        textAlign = TextAlign.Center,
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(accent.copy(alpha = 0.14f))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp)
    )
}

@Composable
private fun DtTipCard(tip: DtTip, isNew: Boolean, open: Boolean, onToggle: () -> Unit, onSlip: () -> Unit) {
    val colors = LocalAppColors.current
    val p = tip.pick
    val time = p.status.trim().takeIf { DtTimeRegex.matches(it) }
    val tierColor = when (p.tier) {
        QualityTier.GOOD -> DtGood
        QualityTier.MEDIUM -> DtWarn
        QualityTier.WEAK -> colors.tertiaryText
    }
    DtCard {
        Column(modifier = Modifier.clickable(onClick = onToggle).animateContentSize()) {
            Row(verticalAlignment = Alignment.Top) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(p.label, color = colors.primaryText, fontWeight = FontWeight.Bold, fontSize = 14.sp, maxLines = 2)
                    Spacer(Modifier.height(2.dp))
                    Text(
                        (if (time != null) "$time • " else "") + TeamNames.display(p.home) + " – " + TeamNames.display(p.away),
                        color = colors.secondaryText,
                        fontSize = 11.sp,
                        maxLines = 1
                    )
                }
                Spacer(Modifier.width(8.dp))
                Column(horizontalAlignment = Alignment.End) {
                    Text(dtPct(p.prob), color = colors.primaryText, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                    if (tip.odd != null) {
                        Text("szorzó " + dtOdd(tip.odd), color = colors.secondaryText, fontSize = 11.sp)
                    } else if (tip.estOdd != null) {
                        Text("≈ " + dtOdd(tip.estOdd) + " becsült", color = colors.tertiaryText, fontSize = 11.sp)
                    }
                }
            }
            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.weight(1f)) {
                    if (tip.valued && tip.ev != null) {
                        DtPill("Értékes " + dtSigned(tip.ev), DtGood, DtGood.copy(alpha = 0.14f))
                    } else {
                        DtPill("Csak esély", colors.secondaryText, colors.chipBackground)
                    }
                    if (tip.suspicious) DtPill("eltér a piactól", DtWarn, DtWarn.copy(alpha = 0.14f))
                    DtPill(p.tier.label, tierColor, tierColor.copy(alpha = 0.14f))
                    DtPill(p.group.label, colors.secondaryText, colors.chipBackground)
                    if (isNew) DtPill("új", DtBad, DtBad.copy(alpha = 0.14f))
                }
                if (tip.odd != null) {
                    Spacer(Modifier.width(6.dp))
                    DtActionButton("Szelvényre", onSlip)
                }
            }
            if (open) {
                Spacer(Modifier.height(8.dp))
                Box(modifier = Modifier.fillMaxWidth().height(1.dp).background(colors.divider))
                Spacer(Modifier.height(6.dp))
                Text(
                    "Reális szorzó a modell szerint: " + dtOdd(p.fairOdds) +
                        (if (tip.odd != null) ", a piacon: " + dtOdd(tip.odd) else ", mért szorzó nincs"),
                    color = colors.primaryText,
                    fontSize = 11.sp
                )
                if (tip.marketProb != null) {
                    Text(
                        "A piac szerint: " + dtPct(tip.marketProb) + ", a modell szerint: " + dtPct(p.prob) +
                            (if (tip.ev != null) ". A hozam a kettő átlagából számolt" +
                                (if (tip.rawEv != null) " (csak a modellel: " + dtSigned(tip.rawEv) + ")" else "") else ""),
                        color = if (tip.suspicious) DtWarn else colors.secondaryText,
                        fontSize = 11.sp,
                        lineHeight = 15.sp
                    )
                }
                if (tip.estOdd != null) {
                    Text(
                        "A szorzó becsült (az 1X2 szorzókból), mért kétesély-szorzó nincs: értéket nem állítunk.",
                        color = colors.secondaryText,
                        fontSize = 11.sp,
                        lineHeight = 15.sp
                    )
                }
                p.reasons.take(4).forEach { r ->
                    Text("• $r", color = colors.secondaryText, fontSize = 11.sp, lineHeight = 15.sp)
                }
                if (p.detail != null) Text(p.detail, color = colors.secondaryText, fontSize = 11.sp)
            }
        }
    }
}
