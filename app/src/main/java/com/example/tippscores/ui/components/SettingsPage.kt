package com.example.tippscores.ui.components

import com.example.tippscores.data.local.AppLock
import android.Manifest
import android.app.AlarmManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import com.example.tippscores.data.local.ApiPreferences
import com.example.tippscores.data.local.ApiUsageStats
import com.example.tippscores.data.local.AppLog
import com.example.tippscores.data.local.FibStore
import com.example.tippscores.data.local.ListViewPrefs
import com.example.tippscores.data.local.QuickStake
import com.example.tippscores.data.local.QuietHours
import com.example.tippscores.data.local.SlipCardStyle
import com.example.tippscores.data.local.TabOrder
import com.example.tippscores.data.local.UiGroup
import com.example.tippscores.data.local.UiLayout
import com.example.tippscores.data.remote.NetworkModule
import com.example.tippscores.data.repository.TippmixLocal
import com.example.tippscores.data.update.UpdateChecker
import com.example.tippscores.domain.FibBrake
import com.example.tippscores.domain.LiveComfort
import com.example.tippscores.domain.SettingFind
import com.example.tippscores.notifications.KeepAlive
import com.example.tippscores.notifications.OddsAlertChecker
import com.example.tippscores.notifications.ReminderScheduler
import com.example.tippscores.notifications.SpeechCommentator
import com.example.tippscores.push.PushPrefs
import com.example.tippscores.ui.theme.CardHomeSettings
import com.example.tippscores.ui.theme.LocalAppColors
import com.example.tippscores.ui.theme.ThemeSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Szóljon-e az app, ha ugyanaz a meccs több nyitott szelvényen is rajta van. */
object SharedWarning {
    private const val PREFS = "tippscores_shared_warning"

    var on by mutableStateOf(true)
        private set

    fun load(context: Context) {
        on = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean("on", true)
    }

    fun choose(context: Context, value: Boolean) {
        on = value
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean("on", value).apply()
    }
}

/** A Beállítások oldalai. [parent]: ahová a Vissza visz. */
private enum class SettingTopic(val title: String, val note: String, val color: Color, val parent: SettingTopic? = null) {
    LOOK("Megjelenés", "Téma, színek, betűméret, logók", Color(0xFFFFB020)),
    NOTIFY("Értesítések", "Gól, lap, kezdőcsapat, csendes órák", Color(0xFFE0503C)),
    LIVE("Élő meccs és pálya", "Közvetítés, gólrobbanás, akkukímélő", Color(0xFF1E9A63)),
    SLIP("Szelvény és Fibonacci", "Kártyastílus, alap tét, fék", Color(0xFF2F6FD0)),
    PAGES("Oldalak és alsó sáv", "Mi látszik és milyen sorrendben", Color(0xFF7A4FC0)),
    DATA("Adatok és szerver", "Frissítés, forgalom, kulcsok", Color(0xFF2A9DB0)),
    SECURE("Biztonság", "Belépési zár ujjlenyomattal, rejtés", Color(0xFF5B3DF5)),
    SAVE("Mentés és hibák", "Biztonsági mentés, export, hibanapló", Color(0xFF7C8B84)),
    COLORS("Színek részletesen", "", Color.Gray, LOOK),
    CARD("Kártyás nézet", "", Color.Gray, LOOK),
    SOUND("Hang és csend", "", Color.Gray, NOTIFY)
}

/** Egy beállítás: hol van, mi a neve, és hogyan rajzolódik. A kereső is ugyanezt a sort mutatja. */
private class SettingEntry(val topic: SettingTopic, val group: String, val name: String, val words: String, val body: @Composable () -> Unit)

private class SettingBook {
    val entries = ArrayList<SettingEntry>()
    var topic = SettingTopic.LOOK
    var group = ""

    fun at(topic: SettingTopic, group: String) {
        this.topic = topic
        this.group = group
    }

    fun add(name: String, words: String = "", body: @Composable () -> Unit) {
        entries.add(SettingEntry(topic, group, name, words, body))
    }

    fun switch(name: String, note: String, get: () -> Boolean, enabled: Boolean = true, words: String = "", set: (Boolean) -> Unit) =
        add(name, "$note $words") { SettingSwitch(name, note, get, enabled, set) }

    /** Olyan kapcsoló, amelynek állapotát a hívó tartja. */
    fun held(name: String, note: String, on: Boolean, enabled: Boolean = true, words: String = "", set: (Boolean) -> Unit) =
        add(name, "$note $words") { SettingSwitchRow(name, note, on, enabled, set) }

    fun choice(name: String, note: String, options: List<String>, get: () -> Int, words: String = "", set: (Int) -> Unit) =
        add(name, "$note $words ${options.joinToString(" ")}") { SettingChoice(name, note, options, get, set) }

    fun link(name: String, note: String, value: String = "", words: String = "", onClick: () -> Unit) =
        add(name, "$note $words") { SettingLink(name, note, value = value, onClick = onClick) }
}

@Composable
fun SettingsPage(
    statpalKey: String,
    onSaveKey: (String) -> Unit,
    goalNotificationsEnabled: Boolean,
    onGoalNotificationsChange: (Boolean) -> Unit,
    realtimeGoalEnabled: Boolean,
    onRealtimeGoalChange: (Boolean) -> Unit,
    showOdds: Boolean,
    onShowOdds: (Boolean) -> Unit,
    compactRows: Boolean,
    onCompactRows: (Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    var topic by remember { mutableStateOf<SettingTopic?>(null) }
    var pageGroup by remember { mutableStateOf<Int?>(null) }
    var query by remember { mutableStateOf("") }

    fun back() {
        when {
            pageGroup != null -> pageGroup = null
            topic != null -> topic = topic?.parent
            query.isNotEmpty() -> query = ""
            else -> onDismiss()
        }
    }

    Dialog(onDismissRequest = { back() }, properties = DialogProperties(dismissOnClickOutside = false, usePlatformDefaultWidth = false)) {
        val density = LocalDensity.current
        val system = LocalContext.current.resources.configuration.fontScale
        CompositionLocalProvider(LocalDensity provides Density(density.density, system * ThemeSettings.fontScale)) {
            val tone = PageTone.now()
            Surface(modifier = Modifier.fillMaxSize(), color = tone.page, contentColor = tone.ink) {
                Column {
                    val group = pageGroup?.let { UiLayout.groups.getOrNull(it) }
                    Head(
                        title = group?.let { SettingFind.title(it.title) } ?: topic?.title ?: "Beállítások",
                        strip = topic?.let { (it.parent ?: it).color }, onBack = { back() }, onClose = onDismiss
                    )
                    val book = settingsBook(
                        statpalKey, onSaveKey, goalNotificationsEnabled, onGoalNotificationsChange, realtimeGoalEnabled, onRealtimeGoalChange,
                        showOdds, onShowOdds, compactRows, onCompactRows, open = { topic = it }, openGroup = { pageGroup = it }
                    )
                    key(topic, pageGroup) {
                        Column(modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 18.dp)) {
                            val t = topic
                            when {
                                group != null -> GroupPage(group)
                                t != null -> TopicPage(t, book)
                                else -> StartPage(book, query, statpalKey, goalNotificationsEnabled, onQuery = { query = it }, open = {
                                    query = ""
                                    topic = it
                                })
                            }
                            Spacer(Modifier.height(30.dp))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Head(title: String, strip: Color?, onBack: () -> Unit, onClose: () -> Unit) {
    Column(modifier = Modifier.headBackground()) {
        Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(48.dp).clickable(onClick = onBack).semantics { contentDescription = "Vissza" }, contentAlignment = Alignment.Center) {
                Text("‹", color = Color.White, fontSize = 32.sp)
            }
            Text(
                title, modifier = Modifier.weight(1f), color = Color.White, fontSize = 23.sp, fontWeight = FontWeight.Black,
                maxLines = 1, overflow = TextOverflow.Ellipsis
            )
            Text(
                "Kész", modifier = Modifier.clickable(onClick = onClose).padding(horizontal = 12.dp, vertical = 14.dp),
                color = headLink, fontSize = 16.sp, fontWeight = FontWeight.ExtraBold
            )
        }
        if (!colorHeads) Box(Modifier.fillMaxWidth().height(5.dp).background(strip ?: PageTone.GOLD))
    }
}

@Composable
private fun StartPage(book: SettingBook, query: String, key: String, goals: Boolean, onQuery: (String) -> Unit, open: (SettingTopic) -> Unit) {
    val context = LocalContext.current
    val tone = PageTone.now()
    OutlinedTextField(
        value = query, onValueChange = onQuery, singleLine = true, modifier = Modifier.fillMaxWidth().padding(top = 14.dp),
        placeholder = { Text("Keresés a beállítások között", fontSize = 16.sp) }
    )
    if (query.isBlank()) {
        val phone = phoneState()
        val bad = SettingFind.problems(key.isNotBlank(), goals, phone.allowed, phone.batteryFree)
        Column(modifier = Modifier.clickable(enabled = bad.isNotEmpty()) { open(if (key.isBlank()) SettingTopic.DATA else SettingTopic.NOTIFY) }) {
            SettingStatus(
                bad.isEmpty(), if (bad.isEmpty()) "Minden rendben" else "Teendő: ${bad.size}",
                if (bad.isEmpty()) "Ma ${ApiUsageStats.today(context)} adatlekérés ment, verzió: ${UpdateChecker.currentVersion(context).second}"
                else bad.joinToString(" ") + " Koppints a javításhoz."
            )
        }
        SettingTopic.values().filter { it.parent == null }.forEach { t -> SettingLink(t.title, t.note, t.color) { open(t) } }
        SettingLine(tone)
    } else {
        val hits = book.entries.filter { SettingFind.matches(query, "${it.name} ${it.group} ${it.topic.title} ${it.words}") }
            .sortedByDescending { SettingFind.matches(query, it.name) }
        // Az oldalak be- és kikapcsolható elemei is kereshetők
        val parts = UiLayout.groups.flatMap { g -> g.items.filter { it.key !in g.fixed }.map { g to it } }
            .filter { (g, i) -> SettingFind.matches(query, "${i.label} ${g.title}") }
        hits.take(20).groupBy { it.topic }.forEach { (t, list) ->
            SettingTitle((t.parent?.let { it.title + ", " } ?: "") + t.title, tone)
            list.forEach { e -> key(e.topic, e.group, e.name) { e.body() } }
        }
        parts.take(20).groupBy({ it.first }, { it.second }).forEach { (g, items) ->
            SettingTitle(SettingFind.title(g.title), tone)
            items.forEach { i ->
                SettingOrderRow(i.label, UiLayout.visible(i.key), false, null, null, false) { UiLayout.set(context, i.key, it) }
            }
        }
        if (hits.isEmpty() && parts.isEmpty()) SettingText("Erre nincs beállítás. Próbáld egyetlen szóval, például: gól, szín, tét, mentés.", tone)
        if (hits.size > 20 || parts.size > 20) SettingText("Ennél több találat van, írj be még egy szót.", tone)
    }
}

@Composable
private fun TopicPage(topic: SettingTopic, book: SettingBook) {
    val tone = PageTone.now()
    book.entries.filter { it.topic == topic }.groupBy { it.group }.forEach { (group, list) ->
        if (group.isEmpty()) Spacer(Modifier.height(8.dp)) else SettingTitle(group, tone)
        list.forEach { e -> key(e.group, e.name) { e.body() } }
    }
}

@Composable
private fun GroupPage(group: UiGroup) {
    val context = LocalContext.current
    val tone = PageTone.now()
    val scope = group.scope
    val defaults = group.items.map { it.key }
    val order = if (scope != null) UiLayout.ordered(scope) else defaults
    val labels = group.items.associate { it.key to it.label }
    SettingText(if (scope != null) "A nyilakkal rendezed, a kapcsolóval elrejted." else "Kapcsold ki, amire nincs szükséged.", tone)
    order.forEachIndexed { i, k ->
        val fixed = k in group.fixed
        SettingOrderRow(
            labels[k] ?: k, fixed || UiLayout.visible(k), fixed,
            up = if (scope != null && i > 0) ({ TabOrder.move(context, scope, defaults, k, -1) }) else null,
            down = if (scope != null && i < order.lastIndex) ({ TabOrder.move(context, scope, defaults, k, 1) }) else null,
            movable = scope != null
        ) { UiLayout.set(context, k, it) }
    }
    SettingLine(tone)
    Spacer(Modifier.height(10.dp))
    SettingButton(if (scope != null) "Alapsorrend, minden látszik" else "Minden látszik") {
        if (scope != null) TabOrder.reset(context, scope)
        UiLayout.replace(context, UiLayout.hidden - defaults.toSet())
    }
}

private class PhoneState(val allowed: Boolean, val batteryFree: Boolean, val exact: Boolean)

/** A telefon engedélyei; a telefon beállításaiból visszatérve újra megnézi. */
@Composable
private fun phoneState(): PhoneState {
    val context = LocalContext.current
    fun read() = PhoneState(
        NotificationManagerCompat.from(context).areNotificationsEnabled(), KeepAlive.isIgnoringBatteryOptimizations(context), canScheduleExact(context)
    )
    var state by remember { mutableStateOf(read()) }
    DisposableEffect(Unit) {
        val owner = activityOf(context)
        val watch = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_RESUME) state = read() }
        owner?.lifecycle?.addObserver(watch)
        onDispose { owner?.lifecycle?.removeObserver(watch) }
    }
    return state
}

/** Az ablak környezete csomagolt, ezért a mögötte lévő képernyőt meg kell keresni. */
private fun activityOf(context: Context): LifecycleOwner? {
    var c: Context? = context
    while (c != null && c !is LifecycleOwner) c = (c as? android.content.ContextWrapper)?.baseContext
    return c as? LifecycleOwner
}

private fun canScheduleExact(context: Context): Boolean =
    Build.VERSION.SDK_INT < Build.VERSION_CODES.S || (context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager)?.canScheduleExactAlarms() ?: true

private fun openSystem(context: Context, intent: Intent) {
    try {
        context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (e: Exception) {
        AppLog.warn("SettingsPage", e)
    }
}

@Composable
private fun settingsBook(
    statpalKey: String, onSaveKey: (String) -> Unit,
    goals: Boolean, onGoals: (Boolean) -> Unit, realtime: Boolean, onRealtime: (Boolean) -> Unit,
    showOdds: Boolean, onShowOdds: (Boolean) -> Unit, compactRows: Boolean, onCompactRows: (Boolean) -> Unit,
    open: (SettingTopic) -> Unit, openGroup: (Int) -> Unit
): SettingBook {
    val context = LocalContext.current
    val prefs = remember { ApiPreferences(context) }
    val fib = remember { FibStore(context) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    val phone = phoneState()
    remember {
        CardHomeSettings.ensureLoaded(context)
        SlipCardStyle.load(context)
        0
    }

    var names by remember { mutableStateOf(false) }
    var splashPick by remember { mutableStateOf(false) }
    var server by remember { mutableStateOf(false) }
    var update by remember { mutableStateOf(false) }
    if (names) TeamNameEditorDialog(onDismiss = { names = false })
    if (splashPick) SplashPickerDialog(onDismiss = { splashPick = false }) { id ->
        // Kipróbálás: a beállítások bezárulnak, és lejátszódik az animáció
        splashPick = false
        com.example.tippscores.data.local.SplashChoice.tryOut(id)
    }
    if (server) ServerSettingsDialog(onDismiss = { server = false })
    if (update) UpdateDialog(onDismiss = { update = false })

    var voice by remember { mutableStateOf(prefs.voiceCommentary) }
    var remind by remember { mutableStateOf(prefs.reminderEnabled) }
    var goalOn by remember { mutableStateOf(prefs.notifyGoal) }
    var quiet by remember { mutableStateOf(QuietHours.enabled(context)) }
    var from by remember { mutableStateOf(QuietHours.startHour(context)) }
    var to by remember { mutableStateOf(QuietHours.endHour(context)) }

    fun ask() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) permission.launch(Manifest.permission.POST_NOTIFICATIONS)
    }

    /** Bekapcsoláskor engedélyt kér, és elindítja a háttérfigyelőt. */
    fun watch(on: Boolean) {
        if (on) {
            ask()
            OddsAlertChecker.ensureScheduled(context)
        }
    }

    val card = CardHomeSettings.style == CardHomeSettings.STYLE_CARD
    val b = SettingBook()

    // ---- Megjelenés
    b.at(SettingTopic.LOOK, "Világos vagy sötét")
    b.add("Téma", "világos sötét mód telefon szerint") { ThemePicker(ThemeSettings.mode) { ThemeSettings.updateMode(it) } }

    b.at(SettingTopic.LOOK, "Az app külseje")
    b.add("Stílus", "új kártyás klasszikus főképernyő kinézet") {
        val styles = listOf(CardHomeSettings.STYLE_COLOR, CardHomeSettings.STYLE_NEW, CardHomeSettings.STYLE_CARD, CardHomeSettings.STYLE_CLASSIC)
        SettingChoiceRow(
            "Stílus", when (CardHomeSettings.style) {
                CardHomeSettings.STYLE_COLOR -> "Kerek, színes csempék, időrendi lista, Több menü"
                CardHomeSettings.STYLE_NEW -> "Ma oldal csapatszínekkel, Meccsek bajnokságonként, új alsó sáv"
                CardHomeSettings.STYLE_CARD -> "Egy folyamatos lista fülekkel, választható színekkel"
                else -> "Az eredeti lista bajnokságonként"
            }, listOf("Színes", "Új", "Kártyás", "Klasszikus"), styles.indexOf(CardHomeSettings.style)
        ) { CardHomeSettings.updateStyle(context, styles[it]) }
    }
    b.add("Betűméret", "kicsi normál nagy") {
        val scales = ThemeSettings.FONT_SCALES
        SettingChoiceRow(
            "Betűméret", "", scales.map { it.first.replace("Extra nagy", "Óriás") },
            scales.indexOfFirst { kotlin.math.abs(it.second - ThemeSettings.fontScale) < 0.01f }.let { if (it < 0) 1 else it }
        ) { ThemeSettings.updateFontScale(scales[it].second) }
    }
    b.add("Kiemelőszín", "akcentszín gombok fülek színe") {
        SettingColors("Kiemelőszín", "Gombok és kiemelések", ThemeSettings.ACCENTS, ThemeSettings.accentIndex) { ThemeSettings.updateAccent(it) }
    }
    if (card) b.link("Kártyás nézet részletei", "Sportos téma, színek, üveghatás, háttérkép", words = "üveg stúdió pálya eredményjelző csúszka") { open(SettingTopic.CARD) }
    b.link("Színek részletesen", "Élő keret, meccssorok, fejlécek, fülek színe") { open(SettingTopic.COLORS) }

    b.at(SettingTopic.LOOK, "Meccsek")
    b.held("Csapatszínek", "A meccs oldala és a kártyák a két csapat színében", TeamSkinSetting.on, words = "csapatszínes") { TeamSkinSetting.choose(context, it) }
    if (card) {
        b.held("Csapatlogók a listában", "Logó a csapatnevek mellett", CardHomeSettings.showLogos, words = "címer") { CardHomeSettings.updateLogos(context, it) }
        b.held("Tömör meccslista", "Több meccs fér egy képernyőre", CardHomeSettings.compact, words = "kompakt sűrű") { CardHomeSettings.updateCompact(context, it) }
    } else if (!CardHomeSettings.isNew) {
        b.held("Szorzók a sorokban", "1, X és 2 a meccs mellett", showOdds) {
            ListViewPrefs.setShowOdds(context, it)
            onShowOdds(it)
        }
        b.held("Tömör meccslista", "Több meccs fér egy képernyőre", compactRows, words = "kompakt sűrű") {
            ListViewPrefs.setCompact(context, it)
            onCompactRows(it)
        }
    }
    b.link("Csapatnevek átírása", "Bármelyik csapat nevét átírhatod", words = "név") { names = true }

    b.at(SettingTopic.LOOK, "Indulás")
    b.switch("Indító animáció", "Nyitókép induláskor, koppintásra átugorható", { prefs.startupAnimation }, words = "splash") { prefs.startupAnimation = it }
    b.link("Melyik animáció", "30 közül: egy kiválasztott, vagy véletlenszerűen", value = splashChoiceLabel(), words = "splash indító animáció véletlen stadion csempék") { splashPick = true }

    b.at(SettingTopic.CARD, "")
    b.add("Kártyás nézet", "sportos téma szín árnyalat telítettség világosság üveghatás áttetszőség háttér kép lebegő sáv") { CardHomeStyleSection() }

    b.at(SettingTopic.COLORS, "Meccsek és listák")
    val base = listOf("Alap" to Color(0xFF9AB3A7))
    b.add("Élő meccs kerete", "szín piros") {
        SettingColors("Élő meccs kerete", "Az első mező az alapszín. Gólnál a keret zölden villan.", base + ThemeSettings.LIVE_COLORS, ThemeSettings.liveColorIndex + 1) {
            ThemeSettings.updateLiveColor(it - 1)
        }
    }
    b.add("Meccssorok színe", "keret háttér") {
        SettingColors("Meccssorok színe", "A nem élő meccsek bal sávja és halvány háttere", base + ThemeSettings.FRAME_COLORS, ThemeSettings.frameColorIndex + 1) {
            ThemeSettings.updateFrameColor(it - 1)
        }
    }
    b.add("Bajnokságok fejléce", "liga szín") {
        SettingColors("Bajnokságok fejléce", "A bajnokságok sora a listában", base + ThemeSettings.FRAME_COLORS, ThemeSettings.headerColorIndex + 1) {
            ThemeSettings.updateHeaderColor(it - 1)
        }
    }
    b.at(SettingTopic.COLORS, "Minden fülnek saját szín")
    b.add("Háttér erőssége", "fülek színe árnyalat") {
        SettingChoiceRow("Háttér erőssége", "", listOf("Halvány", "Közepes", "Erős"), ThemeSettings.tabTintLevel) { ThemeSettings.updateTabTintLevel(it) }
    }
    b.held("Kiemelőszín a fül színéből", "A gombok is a fül színét veszik fel", ThemeSettings.tabAccentFollow) { ThemeSettings.updateTabAccentFollow(it) }
    ThemeSettings.TAB_COLOR_TABS.forEach { (k, label) ->
        b.add(label, "fül színe") {
            SettingColors(label, "", base + ThemeSettings.FRAME_COLORS, ThemeSettings.tabColorIndex(k) + 1) { ThemeSettings.updateTabColor(k, it - 1) }
        }
    }

    // ---- Értesítések
    b.at(SettingTopic.NOTIFY, "")
    b.add("A telefon engedélyei", "engedély akkumulátor optimalizálás alvó mód") {
        val bad = SettingFind.problems(true, goals, phone.allowed, phone.batteryFree)
        SettingStatus(bad.isEmpty(), if (bad.isEmpty()) "A telefon átengedi az értesítéseket" else "A telefon gátolja az értesítéseket",
            if (bad.isEmpty()) "Az engedély megvan." else bad.joinToString(" "))
        if (!phone.allowed) SettingButton("Értesítések engedélyezése", strong = true) {
            ask()
            if (Build.VERSION.SDK_INT >= 26) openSystem(context, Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName))
        }
        if (!phone.batteryFree) SettingButton("Akkumulátor-korlátozás kikapcsolása az appnál") { openSystem(context, KeepAlive.requestIntent(context)) }
    }
    b.held("Értesítés a meccsekről", "Kedvenc meccseid és követett csapataid. Ez a főkapcsoló.", goals, words = "push gól") { onGoals(it) }
    b.held("Azonnali gólértesítés", "Folyamatosan figyel, kb. 20 másodpercenként. Többet fogyaszt.", realtime && goals, goals, "valós idejű") { onRealtime(it) }
    b.link("Hang és csend", "Melyik esemény szóljon, csendes órák, hangos kommentár", words = "rezgés néma") { open(SettingTopic.SOUND) }

    b.at(SettingTopic.NOTIFY, "Meccs közben")
    b.held("Gól", "Az új állással", goalOn && goals, goals) {
        goalOn = it
        prefs.notifyGoal = it
        if (it) ask()
    }
    b.switch("Gólszerző neve", "Ki lőtte a gólt", { prefs.goalShowScorer }, goals && goalOn) { prefs.goalShowScorer = it }
    b.switch("Gól perce", "Hányadik percben esett", { prefs.goalShowMinute }, goals && goalOn) { prefs.goalShowMinute = it }
    GoalVoice.load(context)
    b.switch("🎙 Gólkommentátor", "Gólnál felolvassa az állást és a tipped helyzetét (nyitott appnál)", { GoalVoice.on }, words = "hang felolvasás beszéd tts") { GoalVoice.setOn(context, it) }
    b.switch("Minden élő meccsnél", "Kikapcsolva csak a szelvényes és kedvenc meccseknél szól", { GoalVoice.all }, GoalVoice.on, words = "kommentátor") { GoalVoice.setAll(context, it) }
    b.switch("Visszavont gól", "Ha a VAR elveszi", { prefs.notifyGoalCancelled }, goals) { prefs.notifyGoalCancelled = it; if (it) ask() }
    b.switch("Piros lap", "A kiállított játékos nevével", { prefs.notifyRedCard }, goals) { prefs.notifyRedCard = it; if (it) ask() }
    b.switch("Gól utáni új esélyek", "Naponta legfeljebb 8, adatforgalmat használ", { prefs.goalRecalcNotify }, words = "újraszámolás 1X2") { prefs.goalRecalcNotify = it; if (it) ask() }

    b.at(SettingTopic.NOTIFY, "Meccs körül")
    b.switch("Kezdőcsapat", "Amikor megjelenik az összeállítás", { prefs.notifyLineup }, goals) { prefs.notifyLineup = it }
    b.switch("Kezdés", "Amikor elindul a meccs", { prefs.notifyKickoff }, goals) { prefs.notifyKickoff = it }
    b.switch("Félidő", "A félidei állással", { prefs.notifyHalfTime }, goals) { prefs.notifyHalfTime = it }
    b.switch("Végeredmény", "Amikor vége a meccsnek", { prefs.notifyFullTime }, goals) { prefs.notifyFullTime = it }
    b.held("Emlékeztető kezdés előtt", "A kedvenc és követett meccsekre", remind) {
        remind = it
        prefs.reminderEnabled = it
        if (it) ask() else ReminderScheduler.cancelAll(context)
    }
    if (remind) {
        val minutes = listOf(5, 15, 30, 60)
        b.choice("Mennyivel előtte", "", listOf("5 perc", "15 perc", "30 perc", "1 óra"), { minutes.indexOf(prefs.reminderMinutes) }, "emlékeztető") { prefs.reminderMinutes = minutes[it] }
        if (!phone.exact) b.link("Pontos időzítés engedélyezése", "Enélkül az emlékeztető néhány percet késhet", words = "ébresztő") {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                openSystem(context, Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM).setData(Uri.parse("package:${context.packageName}")))
            }
        }
    }

    b.at(SettingTopic.NOTIFY, "Kedvenc játékosok")
    b.switch("Játékos gólja és gólpassza", "A csillagozott játékosokról", { prefs.notifyPlayerGoals }) { prefs.notifyPlayerGoals = it }
    b.switch("Játékos lapjai", "Sárga és piros", { prefs.notifyPlayerCards }) { prefs.notifyPlayerCards = it }
    b.switch("Játékos cseréje", "Beáll vagy lecserélik", { prefs.notifyPlayerSubs }) { prefs.notifyPlayerSubs = it }

    b.at(SettingTopic.NOTIFY, "Szelvényeim")
    b.switch("Bejött vagy elbukott egy tipp", "És ha a szelvény lezárult", { prefs.slipNotify }, words = "szelvénykövető") { prefs.slipNotify = it; watch(it) }
    b.switch("Szöglet és lap a szelvényen", "Bejött, elbukott, vagy már csak egy kell", { prefs.notifyCountMilestones }, goals) { prefs.notifyCountMilestones = it; if (it) ask() }
    b.switch("Változik a szorzóm", "Legalább 8% eltérés a kezdésig", { prefs.slipOddsNotify }, words = "szelvény szorzó figyelő") { prefs.slipOddsNotify = it; watch(it) }
    b.switch("Kezdők hatása a tippjeimre", "Ha a kezdőcsapat miatt egy tipped esélye legalább 3%-ot változik", { prefs.lineupImpactNotify }, words = "kezdőcsapat összeállítás") { prefs.lineupImpactNotify = it; watch(it) }

    b.at(SettingTopic.NOTIFY, "Tippek")
    b.switch("Esélyes tippek reggel", "A nap 3 legerősebb tippje, 8 és 11 óra között", { prefs.advisorMorningNotify }) { prefs.advisorMorningNotify = it; watch(it) }
    b.switch("Értékes tippek reggel", "Ha a modell talált ilyet a napi meccsekre", { prefs.valueTipNotify }) { prefs.valueTipNotify = it; watch(it) }
    b.switch("Erős tipp napközben", "Kétóránként keres, egy tippről egyszer szól", { prefs.strongTipNotify }) { prefs.strongTipNotify = it; watch(it) }
    b.switch("Értékes élő szorzó", "Naponta legfeljebb 6, adatforgalmat használ", { prefs.liveValueNotify }) { prefs.liveValueNotify = it; watch(it) }
    b.switch("Élő tempó-jelzés", "Ha egy követett meccsen a szabálytalanság, szöglet, les vagy lap tempója egy „felett” tipp felé mutat", { prefs.livePaceNotify }, goals, words = "élő érték tempó") { prefs.livePaceNotify = it; if (it) ask() }
    b.switch("Eső szorzó", "Ha legalább 10%-ot esett", { prefs.oddsDropNotify }, words = "szorzóesés") { prefs.oddsDropNotify = it; watch(it) }
    b.switch("Jóslatok automatikus naplózása", "Magától végignézi a napi meccseket, adatforgalmat használ", { prefs.autoPredictionLog }) {
        prefs.autoPredictionLog = it
        if (it) OddsAlertChecker.ensureScheduled(context)
    }
    b.switch("Esti összefoglaló", "21 óra után, ha van mit jelenteni", { prefs.dailySummaryNotify }, words = "napi") { prefs.dailySummaryNotify = it; watch(it) }

    b.at(SettingTopic.SOUND, "Mi hogyan szóljon")
    val ways = listOf("Néma", "Rezeg", "Mindkettő", "Hang")
    b.choice("Gól", "", ways, { prefs.goalSoundProfile }, "hang rezgés") { prefs.goalSoundProfile = it }
    b.choice("Piros lap", "", ways, { prefs.redCardSoundProfile }, "hang rezgés") { prefs.redCardSoundProfile = it }
    b.choice("Kezdés, félidő, vége", "", ways, { prefs.infoSoundProfile }, "hang rezgés") { prefs.infoSoundProfile = it }
    b.choice("Kedvenc csapat", "Gól, piros lap, végeredmény", ways, { prefs.favSoundProfile }, "hang rezgés") { prefs.favSoundProfile = it }
    b.choice(
        "Meccs a szelvényemen", "Rövid, emelkedő rezgés: jó hír. Lassú, kettős: rossz hír. Hosszú, hármas: piros lap, vagy nem egyértelmű.",
        ways, { prefs.slipSoundProfile }, "hang rezgés"
    ) { prefs.slipSoundProfile = it }

    b.at(SettingTopic.SOUND, "Csendes órák")
    b.held("Csendes órák", "Ilyenkor nem jön értesítés, és később sem pótlódik", quiet, words = "éjszaka néma") {
        quiet = it
        QuietHours.setEnabled(context, it)
    }
    if (quiet) {
        b.add("Mettől meddig", "csendes órák") {
            QuietBar(from, to, {
                from = it
                QuietHours.setStartHour(context, it)
            }) {
                to = it
                QuietHours.setEndHour(context, it)
            }
        }
        b.switch("A gól akkor is átjön", "Gól, lap, kezdés és vége csendes órában is", { QuietHours.allowGoals(context) }) { QuietHours.setAllowGoals(context, it) }
    }

    b.at(SettingTopic.SOUND, "Hangos kommentár")
    b.held("Gólok és lapok felolvasása", "A telefon bemondja, mi történt", voice, words = "beszéd") {
        voice = it
        prefs.voiceCommentary = it
    }
    if (voice) {
        b.switch("Akkor is, ha az app nincs nyitva", "A gólértesítéssel együtt", { prefs.voiceInBackground }) { prefs.voiceInBackground = it }
        b.add("Kommentár meghallgatása", "próba") {
            SettingButton("Meghallgatom") { SpeechCommentator.speak(context, "Gól! 75. perc. Kyoto Cerezo Osaka 3-1") }
            SettingText("Ha nem magyarul szól, a telefon Szövegfelolvasó beállításában telepítsd a magyar hangot.", PageTone.now())
        }
    }

    // ---- Élő meccs és pálya
    b.at(SettingTopic.LIVE, "Így látod a meccset")
    b.add("Élő kép", "közvetítés tévés rajzolt pálya") {
        SettingChoiceRow("Élő kép", "", listOf("Közvetítés", "Rajzolt pálya"), if (PitchStyle.broadcast) 0 else 1) { PitchStyle.choose(context, it == 0) }
    }
    b.held("Közönség hangja", "Az élő képnél, a médiahangerővel", CrowdSoundSetting.on, words = "stadion hang szurkolók") { if (it != CrowdSoundSetting.on) CrowdSoundSetting.toggle(context) }
    b.at(SettingTopic.LIVE, "Ha gól esik")
    b.held("Gólrobbanás", "A csapat színe elönti a képernyőt", GoalBlast.on) { GoalBlast.choose(context, it) }
    b.held("Rezgés", "Amíg a meccset nézed", GoalBuzz.on, words = "gól rezgés") { GoalBuzz.choose(context, it) }
    b.at(SettingTopic.LIVE, "Akkumulátor")
    b.add("Akkukímélő", "takarékos automatikus") {
        val modes = listOf(LiveComfort.Saver.OFF, LiveComfort.Saver.AUTO, LiveComfort.Saver.ON)
        SettingChoiceRow(
            "Akkukímélő", when (BatterySaver.mode) {
                LiveComfort.Saver.AUTO -> "Magától bekapcsol ${LiveComfort.LOW}% alatt, vagy ha a telefon energiatakarékos."
                LiveComfort.Saver.ON -> "Kevesebb képkocka, ritkább frissítés, a meccsnyitó nem indul magától."
                LiveComfort.Saver.OFF -> "Mindig a legsimább mozgás, 5 másodperces frissítéssel."
            }, listOf("Ki", "Magától", "Be"), modes.indexOf(BatterySaver.mode)
        ) { BatterySaver.choose(context, modes[it]) }
    }

    // ---- Szelvény és Fibonacci
    b.at(SettingTopic.SLIP, "Szelvények")
    b.add("Kártyastílus", "szelvény kinézet jegy csapatszínes fejléc színe ${SlipCardStyle.NAMES.joinToString(" ")}") {
        val tone = PageTone.now()
        SettingLine(tone)
        Text("Kártyastílus", modifier = Modifier.padding(top = 11.dp, bottom = 9.dp), color = tone.ink, fontSize = 16.sp, fontWeight = FontWeight.Bold)
        SlipCardStylePicker(LocalAppColors.current)
        Spacer(Modifier.height(12.dp))
    }
    b.choice("Alap tét", "Ezzel indul az új szelvény", QuickStake.CHOICES.map { forint(it) }, { QuickStake.CHOICES.indexOf(QuickStake.last(context)) }) {
        QuickStake.setPending(context, QuickStake.CHOICES[it])
    }
    b.held("Közös meccs figyelmeztetés", "Ha ugyanaz a meccs több nyitott szelvényen is rajta van", SharedWarning.on, words = "kockázat") { SharedWarning.choose(context, it) }

    b.at(SettingTopic.SLIP, "Látvány")
    b.held("Ma neked sáv", "A Meccslista tetején: élő szelvény, a nap meccse, heti mérleg", com.example.tippscores.data.local.LookPrefs.forYou, words = "kezdőlap kártyák") {
        com.example.tippscores.data.local.LookPrefs.set(context, com.example.tippscores.data.local.LookPrefs.FOR_YOU, it)
    }
    b.held("Lebegő mini-meccs", "Amíg él egy tipped, a sarokban látszik az állás", com.example.tippscores.data.local.LookPrefs.bubble, words = "buborék élő") {
        com.example.tippscores.data.local.LookPrefs.set(context, com.example.tippscores.data.local.LookPrefs.BUBBLE, it)
    }
    b.held("Gól-animáció", "Gólnál labda repül a szelvény sorába", com.example.tippscores.data.local.LookPrefs.goalFx, words = "gól labda háló") {
        com.example.tippscores.data.local.LookPrefs.set(context, com.example.tippscores.data.local.LookPrefs.GOAL_FX, it)
    }
    b.held("Húzd a szelvényre", "A meccssort jobbra húzva gyors tipp", com.example.tippscores.data.local.LookPrefs.swipe, words = "húzás gyors tipp") {
        com.example.tippscores.data.local.LookPrefs.set(context, com.example.tippscores.data.local.LookPrefs.SWIPE, it)
    }

    b.at(SettingTopic.SLIP, "Fibonacci")
    b.choice("Fék", "Efölött a tét fölött nem ajánl folytatást", FibBrake.CHOICES.map { if (it == 0) "Nincs" else "${it / 1000} ezer" }, { FibBrake.CHOICES.indexOf(fib.brake()) }, "tét forint") {
        fib.setBrake(FibBrake.CHOICES[it])
    }
    val levels = listOf(0, 8, 10, 12, 15)
    b.choice("Legmagasabb szint", "Rögzítés előtt szól, ha túllépnéd", levels.map { if (it == 0) "Nincs" else "$it" }, { levels.indexOf(fib.maxLevel()) }, "korlát fibonacci") {
        fib.setMaxLevel(levels[it])
    }
    val shares = listOf(0, 10, 20, 30, 50)
    b.choice("Legnagyobb együttes tét", "A kereted ennyi százaléka lehet kint egyszerre", shares.map { if (it == 0) "Nincs" else "$it%" }, { shares.indexOf(fib.maxExposurePct()) }, "korlát keret fibonacci kitettség") {
        fib.setMaxExposure(shares[it])
    }

    // ---- Oldalak és alsó sáv
    b.at(SettingTopic.PAGES, "Kész összeállítások")
    b.add("Nézet", "alap minimalista csak a lista meccsnap saját nézet mentése") { ViewPicker() }
    b.at(SettingTopic.PAGES, "Oldalanként")
    UiLayout.groups.forEachIndexed { i, g ->
        val t = SettingFind.title(g.title).replace("(sorrend és láthatóság)", "").replace("(sorrend)", "").trim()
        val seen = g.items.count { it.key in g.fixed || UiLayout.visible(it.key) }
        b.link(t, if (g.scope != null) "Sorrend és láthatóság" else "Láthatóság", "$seen / ${g.items.size}", "oldal fül rendezés") { openGroup(i) }
    }

    // ---- Adatok és szerver
    b.at(SettingTopic.DATA, "Frissítés")
    val ticks = listOf(0, 30, 60, -1)
    b.choice(
        "A meccslista frissül", "Magától: élő meccsnél 30 másodpercenként, kezdés előtt percenként, máskor 3 percenként.",
        listOf("Nem", "30 mp", "60 mp", "Magától"), { ticks.indexOf(prefs.listRefreshSeconds).let { if (it < 0) 1 else it } }, "automatikus"
    ) { prefs.listRefreshSeconds = ticks[it] }
    b.link("Új verzió keresése", "Telepített: ${remember { UpdateChecker.currentVersion(context).second }}", words = "frissítés app") { update = true }

    b.at(SettingTopic.DATA, "Adatforgalom")
    b.add("Mai lekérések", "api használat forgalom statpal tippmix") { Traffic(prefs, statpalKey) }
    val caps = listOf(0, 300, 1000, 2000)
    b.choice(
        "Napi keret", "Ha elfogy, a háttérkeresés aznapra leáll, a kézi tovább működik", listOf("Nincs", "300", "1000", "2000"),
        { caps.indexOf(prefs.dailyApiBudget).coerceAtLeast(0) }, "api korlát"
    ) { prefs.dailyApiBudget = caps[it] }

    b.at(SettingTopic.DATA, "Kulcsok és szerver")
    b.add("StatPal-kulcs", "api kulcs meccsek hozzáférés") { KeyBox(statpalKey, onSaveKey) }
    val push = remember(server) { PushPrefs(context) }
    val tippmix = remember(server) { TippmixLocal.hasKey(context) }
    b.link("Tippmix-kulcs", "Az odds-api.io kulcsa a magyar szorzókhoz", if (tippmix) "Megvan" else "Nincs", "szorzó") { server = true }
    b.link(
        "Családi szerver", "Push-értesítés zárolt telefonra, közös adatok",
        if (!push.enabled) "Ki" else if (push.paused) "Szünetel" else "Be", "push cím kód"
    ) { server = true }

    // ---- Mentés és hibák
    b.at(SettingTopic.SAVE, "Biztonsági mentés")
    b.add("Mentés és visszaállítás", "backup fájl új telefon") { BackupSection() }
    b.switch("Heti mentés emlékeztető", "Elkészíti a fájlt, neked csak el kell mentened", { prefs.weeklyBackupNotify }, words = "drive") { prefs.weeklyBackupNotify = it; watch(it) }
    b.at(SettingTopic.SAVE, "Export")
    b.add("Export", "csv excel pdf táblázat") { ExportSection() }
    b.at(SettingTopic.SAVE, "Ha valami nem működik")
    b.add("Hibanapló", "összeomlás diagnosztika hiba megosztás") { DiagnosticsSection() }
    // Biztonság: belépési zár
    b.at(SettingTopic.SECURE, "Belépési zár")
    AppLock.load(context)
    b.switch("Belépési zár", "Induláskor és visszatéréskor ujjlenyomat, arc vagy a telefon PIN-kódja", { AppLock.on }, words = "ujjlenyomat zár biztonság pin arc") { want ->
        if (!canLock(context)) {
            android.widget.Toast.makeText(context, "Ehhez a telefonon be kell állítani képernyőzárat (PIN, minta vagy ujjlenyomat).", android.widget.Toast.LENGTH_LONG).show()
        } else {
            askIdentity(context, if (want) "Belépési zár bekapcsolása" else "Belépési zár kikapcsolása", onOk = {
                AppLock.setOn(context, want)
                applyLockSecure(context)
                android.widget.Toast.makeText(context, if (want) "✓ Belépési zár bekapcsolva" else "Belépési zár kikapcsolva", android.widget.Toast.LENGTH_SHORT).show()
            })
        }
    }
    b.choice(
        "Újrazárás a háttérből", "Mennyi idő után kérje újra", AppLock.RELOCK_OPTIONS.map { it.second },
        { AppLock.RELOCK_OPTIONS.indexOfFirst { it.first == AppLock.relockMs }.coerceAtLeast(0) }, words = "zár perc"
    ) { AppLock.setRelock(context, AppLock.RELOCK_OPTIONS[it].first) }
    b.switch("Rejtés a legutóbbi appokban", "Az appváltóban üres kép, képernyőkép tiltva (bekapcsolt zárnál)", { AppLock.hideRecents }, AppLock.on, words = "képernyőkép appváltó") {
        AppLock.setHideRecents(null, context, it)
        applyLockSecure(context)
    }
    b.switch("Összegek rejtése az értesítésekben", "Zárolt telefonon csak általános szöveg látszik", { AppLock.hideAmounts }, words = "értesítés lezárt képernyő") { AppLock.setHideAmounts(context, it) }

    return b
}

private fun forint(v: Int): String = if (v >= 1000) "${v / 1000} ${"%03d".format(v % 1000)} Ft" else "$v Ft"

/** Előre elkészített és saját nézetek. */
@Composable
private fun ViewPicker() {
    val context = LocalContext.current
    val tone = PageTone.now()
    var name by remember { mutableStateOf("") }
    val own = UiLayout.profiles.map { it.first }
    (UiLayout.presets + UiLayout.profiles).forEachIndexed { i, (title, set) ->
        val on = UiLayout.isPreset(UiLayout.hidden, set)
        SettingLine(tone)
        Row(modifier = Modifier.fillMaxWidth().clickable { UiLayout.replace(context, set) }.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.width(20.dp).height(26.dp).clip(Skewed(6.dp)).background(if (on) (if (colorHeads) SettingOn else PageTone.GOLD) else tone.line))
            Text(
                title, modifier = Modifier.weight(1f).padding(horizontal = 12.dp, vertical = 10.dp), color = tone.ink, fontSize = 16.sp,
                fontWeight = if (on) FontWeight.ExtraBold else FontWeight.Medium
            )
            if (i >= UiLayout.presets.size && title in own) {
                Text("Törlés", modifier = Modifier.clickable { UiLayout.deleteProfile(context, title) }.padding(10.dp), color = tone.soft, fontSize = 14.sp)
            }
        }
    }
    OutlinedTextField(
        value = name, onValueChange = { name = it }, singleLine = true, modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
        label = { Text("A mostani állás neve, pl. Meccsnap") }
    )
    if (name.isNotBlank()) SettingButton("Mentés saját nézetként", strong = true) {
        UiLayout.saveProfile(context, name)
        name = ""
    }
}

@Composable
private fun KeyBox(saved: String, onSave: (String) -> Unit) {
    val tone = PageTone.now()
    var text by remember(saved) { mutableStateOf(saved) }
    var show by remember { mutableStateOf(false) }
    Column(modifier = Modifier.padding(bottom = 10.dp)) {
        SettingLine(tone)
        OutlinedTextField(
            value = text, onValueChange = { text = it }, singleLine = true, modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
            label = { Text("StatPal-kulcs") },
            visualTransformation = if (show) VisualTransformation.None else PasswordVisualTransformation()
        )
        Text(
            if (show) "Kulcs elrejtése" else "Kulcs megjelenítése", modifier = Modifier.clickable { show = !show }.padding(vertical = 10.dp),
            color = tone.ink, fontSize = 14.sp, fontWeight = FontWeight.Bold
        )
        if (text.trim() != saved) SettingButton("Kulcs mentése", strong = true) { onSave(text.trim()) }
    }
}

/** Mennyi adatlekérés ment ma, az elmúlt héten, és a Tippmix-kulcson. */
@Composable
private fun Traffic(prefs: ApiPreferences, key: String) {
    val context = LocalContext.current
    val tone = PageTone.now()
    val days = remember { ApiUsageStats.lastDays(context, 7) }
    var account by remember { mutableStateOf("") }
    var tippmix by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    LaunchedEffect(key) {
        tippmix = withContext(Dispatchers.IO) { if (TippmixLocal.hasKey(context)) TippmixLocal.usage(context) else null }
        if (key.isNotBlank()) {
            account = try {
                val root = NetworkModule.statpalMatchDetailsApi.getDetails(url = "https://statpal.io/api/user-request-count", accessKey = key.trim())
                root.get("request_count")?.asString?.let { "A kulcsodon ma összesen $it." } ?: ""
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                AppLog.warn("SettingsPage", e)
                "A kulcs forgalma most nem kérdezhető le."
            }
        }
    }
    SettingMeter("Mai lekérések", "Ebből az appból. $account".trim(), days.lastOrNull()?.second ?: 0, prefs.dailyApiBudget)
    tippmix?.let { (hour, day) ->
        SettingMeter("Tippmix az elmúlt órában", "Az óránkénti korlát", hour, TippmixLocal.HOUR_CAP)
        SettingMeter("Tippmix ma", "A napi korlát", day, TippmixLocal.DAY_CAP)
    }
    SettingLine(tone)
    Text("Az elmúlt 7 nap", modifier = Modifier.padding(top = 11.dp), color = tone.ink, fontSize = 16.sp, fontWeight = FontWeight.Bold)
    val top = (days.maxOfOrNull { it.second } ?: 0).coerceAtLeast(1)
    Row(modifier = Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 12.dp), verticalAlignment = Alignment.Bottom) {
        days.forEach { (label, n) ->
            Column(modifier = Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                Text("$n", color = tone.ink, fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                Box(Modifier.width(30.dp).height((4 + 56f * n / top).dp).clip(Skewed(5.dp)).background(SettingOn))
                Text(label, color = tone.soft, fontSize = 11.sp, maxLines = 1, textAlign = TextAlign.Center)
            }
        }
    }
}
