package com.example.tippscores.ui.screens

import com.example.tippscores.ui.components.premiumTopBar
import com.example.tippscores.data.localization.TeamNames
import com.example.tippscores.ui.theme.ThemeSettings
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.provider.CalendarContract
import android.widget.Toast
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.tippscores.data.local.FollowStore
import com.example.tippscores.data.local.FollowedPlayer
import com.example.tippscores.data.model.ScheduleEntry
import com.example.tippscores.ui.theme.AppColorScheme
import com.example.tippscores.ui.theme.LocalAppColors
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

private val Accent: Color get() = ThemeSettings.accent
private val LiveRed = Color(0xFFDC2626)
private val Star = Color(0xFFFBBF24)

/**
 * Naptár és kedvenc játékosok:
 *  - Meccsek: a kedvenc csapatok / kedvenc meccsek következő 7 napja, naponként csoportosítva,
 *    egy koppintással hozzáadható a telefon naptárához, és megosztható.
 *  - Játékosok: a követett (★) játékosok listája.
 */
@Composable
fun CalendarScreen(
    loadSchedule: suspend (Boolean) -> List<ScheduleEntry>,
    followStore: FollowStore,
    onMatchClick: (ScheduleEntry) -> Unit,
    onPlayerClick: (String, String) -> Unit,
    onBack: () -> Unit
) {
    val colors = LocalAppColors.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var tab by remember { mutableIntStateOf(0) }
    var entries by remember { mutableStateOf<List<ScheduleEntry>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(true) }

    fun load(force: Boolean) {
        scope.launch {
            loading = true
            error = null
            try {
                entries = loadSchedule(force)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = e.localizedMessage ?: "A meccsnaptár nem tölthető be."
            } finally {
                loading = false
            }
        }
    }

    LaunchedEffect(Unit) { load(false) }

    Scaffold(
        containerColor = colors.screenBackground,
        topBar = {
            Column(modifier = Modifier.premiumTopBar()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "←",
                        color = Color.White,
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .padding(end = 14.dp)
                            .clickable(onClick = onBack)
                    )
                    Text(
                        "📅 Naptár",
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        fontSize = 16.sp,
                        modifier = Modifier.weight(1f)
                    )
                    if (tab == 0) {
                        Text(
                            "📤",
                            fontSize = 18.sp,
                            modifier = Modifier
                                .padding(end = 16.dp)
                                .clickable {
                                    val list = entries.orEmpty()
                                    if (list.isEmpty()) {
                                        Toast.makeText(context, "Nincs megosztható meccs.", Toast.LENGTH_SHORT).show()
                                    } else {
                                        shareSchedule(context, list)
                                    }
                                }
                        )
                        Text(
                            "⟳",
                            color = Color.White,
                            fontSize = 22.sp,
                            modifier = Modifier.clickable { load(true) }
                        )
                    }
                }

                Row(modifier = Modifier.fillMaxWidth()) {
                    TabLabel("Meccsek", tab == 0, Modifier.weight(1f)) { tab = 0 }
                    TabLabel("Játékosok", tab == 1, Modifier.weight(1f)) { tab = 1 }
                }
            }
        }
    ) { paddingValues ->

        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
        ) {
            if (tab == 0) {
                MatchesTab(
                    entries = entries,
                    error = error,
                    loading = loading,
                    colors = colors,
                    context = context,
                    onMatchClick = onMatchClick
                )
            } else {
                PlayersTab(
                    followStore = followStore,
                    colors = colors,
                    onPlayerClick = onPlayerClick
                )
            }
        }
    }
}

@Composable
private fun TabLabel(
    text: String,
    selected: Boolean,
    modifier: Modifier,
    onClick: () -> Unit
) {
    Column(
        modifier = modifier.clickable(onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text,
            color = if (selected) Color.White else Color.White.copy(alpha = 0.65f),
            fontWeight = if (selected) FontWeight.ExtraBold else FontWeight.Normal,
            fontSize = 14.sp,
            modifier = Modifier.padding(vertical = 10.dp)
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(3.dp)
                .background(if (selected) Color.White else Color.Transparent)
        )
    }
}

// ============================================================
// MECCSEK FÜL
// ============================================================

@Composable
private fun MatchesTab(
    entries: List<ScheduleEntry>?,
    error: String?,
    loading: Boolean,
    colors: AppColorScheme,
    context: Context,
    onMatchClick: (ScheduleEntry) -> Unit
) {
    val groups = remember(entries) { groupByDay(entries.orEmpty()) }

    if (loading && entries == null) {
        Column(
            modifier = Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            CircularProgressIndicator()
            Spacer(Modifier.height(12.dp))
            Text("A következő 7 nap meccseinek betöltése…", color = colors.secondaryText, fontSize = 12.sp)
        }
    } else if (entries == null) {
        MessageCard(
            error ?: "A meccsnaptár nem tölthető be.",
            colors
        )
    } else if (entries.isEmpty()) {
        MessageCard(
            "A következő 7 napban nincs meccs a kedvenc meccseid és a követett csapataid között.\n\n" +
                "Kövess csapatokat, vagy jelölj meg kedvenc meccseket (★), és itt megjelennek.",
            colors
        )
    } else {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (error != null) {
                item { Text(error, color = LiveRed, fontSize = 11.sp) }
            }

            groups.forEach { (title, dayEntries) ->
                item(key = "h_$title") {
                    Text(
                        title,
                        color = colors.primaryText,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 14.sp,
                        modifier = Modifier.padding(top = 8.dp, start = 4.dp)
                    )
                }

                items(dayEntries, key = { it.match.id }) { entry ->
                    ScheduleRow(entry, colors, context, onMatchClick)
                }
            }

            item {
                Text(
                    "A 📅 gombbal a telefon naptárába is felveheted a meccset. " +
                        "Az időpontok a telefon időzónája szerintiek.",
                    color = colors.tertiaryText,
                    fontSize = 9.sp,
                    modifier = Modifier.padding(top = 8.dp)
                )
            }
        }
    }
}

@Composable
private fun ScheduleRow(
    entry: ScheduleEntry,
    colors: AppColorScheme,
    context: Context,
    onMatchClick: (ScheduleEntry) -> Unit
) {
    val match = entry.match
    val time = entry.kickoffMillis?.let { timeFormat().format(Date(it)) }
        ?: match.status

    val why = when {
        match.isFavorite -> "★ kedvenc meccs"
        match.isHomeTeamFollowed || match.isAwayTeamFollowed -> "követett csapat"
        else -> ""
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onMatchClick(entry) },
        shape = RoundedCornerShape(14.dp),
        color = colors.cardBackground,
        border = androidx.compose.foundation.BorderStroke(0.8.dp, colors.divider.copy(alpha = 0.55f))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = if (match.isLive) LiveRed.copy(alpha = 0.12f) else Accent.copy(alpha = 0.12f)
            ) {
                Text(
                    if (match.isLive) "ÉLŐ" else time,
                    color = if (match.isLive) LiveRed else Accent,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 13.sp,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .width(54.dp)
                        .padding(vertical = 8.dp)
                )
            }

            Spacer(Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    TeamNames.display(match.homeTeam),
                    color = colors.primaryText,
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    TeamNames.display(match.awayTeam),
                    color = colors.primaryText,
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    listOf(match.leagueName, why).filter { it.isNotBlank() }.joinToString(" • "),
                    color = colors.tertiaryText,
                    fontSize = 10.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            if (entry.kickoffMillis != null && !match.isLive) {
                Text(
                    "📅",
                    fontSize = 22.sp,
                    modifier = Modifier
                        .padding(start = 8.dp)
                        .clickable { addToPhoneCalendar(context, entry) }
                )
            }
        }
    }
}

// ============================================================
// JÁTÉKOSOK FÜL
// ============================================================

@Composable
private fun PlayersTab(
    followStore: FollowStore,
    colors: AppColorScheme,
    onPlayerClick: (String, String) -> Unit
) {
    var players by remember { mutableStateOf<List<FollowedPlayer>>(followStore.all()) }

    if (players.isEmpty()) {
        MessageCard(
            "Még nem követsz játékosokat.\n\n" +
                "Nyiss meg egy játékosprofilt (meccs → összeállítás, vagy csapatprofil → keret), " +
                "és koppints a ☆ csillagra. A követett játékosokról értesítést kapsz, ha gólt lőnek, " +
                "gólpasszt adnak, lapot kapnak (Beállítások → Értesítések részletesen).",
            colors
        )
    } else {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            item {
                Text(
                    "${players.size} követett játékos • értesítést kapsz róluk gólnál, gólpassznál, lapnál " +
                        "(Beállítások → Értesítések részletesen).",
                    color = colors.tertiaryText,
                    fontSize = 10.sp
                )
            }

            items(players, key = { it.id }) { player ->
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onPlayerClick(player.id, player.name) },
                    shape = RoundedCornerShape(14.dp),
                    color = colors.cardBackground,
        border = androidx.compose.foundation.BorderStroke(0.8.dp, colors.divider.copy(alpha = 0.55f))
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                player.name,
                                color = colors.primaryText,
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (player.team != null) {
                                Text(
                                    player.team,
                                    color = colors.tertiaryText,
                                    fontSize = 11.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        Text(
                            "★",
                            color = Star,
                            fontSize = 26.sp,
                            modifier = Modifier
                                .padding(start = 8.dp)
                                .clickable {
                                    followStore.toggle(player.id)
                                    players = followStore.all()
                                }
                        )
                    }
                }
            }

            item {
                Text(
                    "A csillagra koppintva kiveheted a játékost a követettek közül.",
                    color = colors.tertiaryText,
                    fontSize = 9.sp
                )
            }
        }
    }
}

@Composable
private fun MessageCard(text: String, colors: AppColorScheme) {
    Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(14.dp),
            color = colors.cardBackground,
        border = androidx.compose.foundation.BorderStroke(0.8.dp, colors.divider.copy(alpha = 0.55f))
        ) {
            Text(
                text,
                modifier = Modifier.padding(16.dp),
                color = colors.secondaryText,
                fontSize = 12.sp
            )
        }
    }
}

// ============================================================
// SEGÉDFÜGGVÉNYEK
// ============================================================

private fun timeFormat() = SimpleDateFormat("HH:mm", Locale.getDefault())

private fun dayKey(millis: Long?): String =
    if (millis == null) "?" else SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(millis))

/** Naponként csoportosít, a napfejléc magyarul: "Ma", "Holnap", "csütörtök • nov. 5.". */
private fun groupByDay(entries: List<ScheduleEntry>): List<Pair<String, List<ScheduleEntry>>> {
    val today = dayKey(System.currentTimeMillis())
    val tomorrow = dayKey(
        Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, 1) }.timeInMillis
    )
    val dayFormat = SimpleDateFormat("EEEE • MMM d.", Locale("hu", "HU"))

    return entries
        .groupBy { dayKey(it.kickoffMillis) }
        .map { (key, list) ->
            val first = list.first().kickoffMillis
            val title = when {
                key == "?" -> "Időpont ismeretlen"
                key == today -> "Ma"
                key == tomorrow -> "Holnap"
                else -> dayFormat.format(Date(first ?: 0L))
            }
            title to list
        }
}

/** Megnyitja a telefon naptár-appját előre kitöltött eseménnyel (nem kell hozzá engedély). */
private fun addToPhoneCalendar(context: Context, entry: ScheduleEntry) {
    val begin = entry.kickoffMillis ?: return
    val match = entry.match

    val intent = Intent(Intent.ACTION_INSERT).apply {
        data = CalendarContract.Events.CONTENT_URI
        putExtra(CalendarContract.Events.TITLE, "⚽ ${TeamNames.display(match.homeTeam)} – ${TeamNames.display(match.awayTeam)}")
        putExtra(CalendarContract.Events.DESCRIPTION, match.leagueName)
        putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, begin)
        putExtra(CalendarContract.EXTRA_EVENT_END_TIME, begin + 2 * 60 * 60 * 1000L)
        putExtra(CalendarContract.Events.AVAILABILITY, CalendarContract.Events.AVAILABILITY_FREE)
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    try {
        context.startActivity(intent)
    } catch (e: ActivityNotFoundException) {
        Toast.makeText(context, "Nem található naptár alkalmazás a telefonon.", Toast.LENGTH_LONG).show()
    }
}

/** A heti meccsnaptár megosztása szövegként. */
private fun shareSchedule(context: Context, entries: List<ScheduleEntry>) {
    val text = buildString {
        append("📅 Meccsnaptár – a következő napok\n")
        groupByDay(entries).forEach { (title, list) ->
            append("\n").append(title).append("\n")
            list.forEach { entry ->
                val time = entry.kickoffMillis?.let { timeFormat().format(Date(it)) } ?: entry.match.status
                append("  ").append(time).append("  ")
                    .append(entry.match.homeTeam).append(" – ").append(entry.match.awayTeam)
                    .append(" (").append(entry.match.leagueName).append(")\n")
            }
        }
    }

    val send = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_TEXT, text)
    }
    context.startActivity(Intent.createChooser(send, "Naptár megosztása").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}
