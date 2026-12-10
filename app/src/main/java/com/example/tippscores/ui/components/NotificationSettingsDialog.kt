package com.example.tippscores.ui.components

import android.Manifest
import android.app.AlarmManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.tippscores.data.local.ApiPreferences
import com.example.tippscores.notifications.ReminderScheduler
import com.example.tippscores.notifications.OddsAlertChecker
import com.example.tippscores.notifications.SpeechCommentator

/**
 * Részletes értesítési beállítások:
 *  - melyik eseménytípusról kérsz értesítést (gól, piros lap, kezdés, félidő, vége, kezdőcsapat)
 *  - meccs előtti emlékeztető (be/ki, hány perccel a kezdés előtt)
 *
 * A beállításokat közvetlenül az ApiPreferences-be írja.
 */
@Composable
fun NotificationSettingsDialog(
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val prefs = remember { ApiPreferences(context) }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { }

    fun askNotificationPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    var goal by remember { mutableStateOf(prefs.notifyGoal) }
    var goalScorer by remember { mutableStateOf(prefs.goalShowScorer) }
    var goalMinute by remember { mutableStateOf(prefs.goalShowMinute) }
    var goalCancelled by remember { mutableStateOf(prefs.notifyGoalCancelled) }
    var redCard by remember { mutableStateOf(prefs.notifyRedCard) }
    var countMilestones by remember { mutableStateOf(prefs.notifyCountMilestones) }
    var kickoff by remember { mutableStateOf(prefs.notifyKickoff) }
    var halfTime by remember { mutableStateOf(prefs.notifyHalfTime) }
    var fullTime by remember { mutableStateOf(prefs.notifyFullTime) }
    var lineup by remember { mutableStateOf(prefs.notifyLineup) }

    var playerGoals by remember { mutableStateOf(prefs.notifyPlayerGoals) }
    var playerCards by remember { mutableStateOf(prefs.notifyPlayerCards) }
    var playerSubs by remember { mutableStateOf(prefs.notifyPlayerSubs) }

    var voice by remember { mutableStateOf(prefs.voiceCommentary) }
    var voiceBackground by remember { mutableStateOf(prefs.voiceInBackground) }

    var autoLog by remember { mutableStateOf(prefs.autoPredictionLog) }
    var valueNotify by remember { mutableStateOf(prefs.valueTipNotify) }
    var advisorNotify by remember { mutableStateOf(prefs.advisorMorningNotify) }
    var slipNotify by remember { mutableStateOf(prefs.slipNotify) }
    var slipOddsNotify by remember { mutableStateOf(prefs.slipOddsNotify) }
    var strongNotify by remember { mutableStateOf(prefs.strongTipNotify) }
    var dropNotify by remember { mutableStateOf(prefs.oddsDropNotify) }
    var summaryNotify by remember { mutableStateOf(prefs.dailySummaryNotify) }
    var liveValueNotify by remember { mutableStateOf(prefs.liveValueNotify) }
    var goalRecalcNotify by remember { mutableStateOf(prefs.goalRecalcNotify) }
    var goalProfile by remember { mutableStateOf(prefs.goalSoundProfile) }
    var redProfile by remember { mutableStateOf(prefs.redCardSoundProfile) }
    var infoProfile by remember { mutableStateOf(prefs.infoSoundProfile) }
    var favProfile by remember { mutableStateOf(prefs.favSoundProfile) }
    var slipProfile by remember { mutableStateOf(prefs.slipSoundProfile) }
    var weeklyBackup by remember { mutableStateOf(prefs.weeklyBackupNotify) }

    var reminder by remember { mutableStateOf(prefs.reminderEnabled) }
    var minutes by remember { mutableStateOf(prefs.reminderMinutes) }

    val goalMaster = prefs.goalNotificationsEnabled

    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Kész") }
        },
        title = { Text("Értesítések részletesen") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState())
            ) {

                Text(
                    "Mit jelezzen a kedvenc meccseidnél és követett csapataidnál?",
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp
                )

                if (!goalMaster) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "Ezek csak bekapcsolt „Push értesítés gólnál” főkapcsoló mellett működnek " +
                            "(Beállítások).",
                        fontSize = 11.sp,
                        color = Color(0xFFDC2626)
                    )
                }

                Spacer(Modifier.height(6.dp))

                TypeRow("⚽ Gól", "Gól értesítés az állással", goal) {
                    goal = it; prefs.notifyGoal = it
                    if (it) askNotificationPermission()
                }
                if (goal) {
                    Column(modifier = Modifier.padding(start = 18.dp)) {
                        TypeRow("Gólszerző neve", "Kiírja, ki lőtte a gólt", goalScorer) {
                            goalScorer = it; prefs.goalShowScorer = it
                        }
                        TypeRow("Gól perce", "Kiírja, hányadik percben esett", goalMinute) {
                            goalMinute = it; prefs.goalShowMinute = it
                        }
                    }
                }
                TypeRow("❌ Gól visszavonva", "Ha egy gólt érvénytelenítenek (VAR)", goalCancelled) {
                    goalCancelled = it; prefs.notifyGoalCancelled = it
                    if (it) askNotificationPermission()
                }
                TypeRow("📐 Szöglet / lap a szelvényemen", "Bejött, elbukott vagy már csak 1 kell", countMilestones) {
                    countMilestones = it; prefs.notifyCountMilestones = it
                    if (it) askNotificationPermission()
                }
                TypeRow("🟥 Piros lap", "Kiállítás a játékos nevével", redCard) {
                    redCard = it; prefs.notifyRedCard = it
                    if (it) askNotificationPermission()
                }
                TypeRow("▶ Meccs kezdete", "Amikor elindul a meccs", kickoff) {
                    kickoff = it; prefs.notifyKickoff = it
                }
                TypeRow("⏸ Félidő", "A félidei állással", halfTime) {
                    halfTime = it; prefs.notifyHalfTime = it
                }
                TypeRow("🏁 Végeredmény", "Amikor véget ér a meccs", fullTime) {
                    fullTime = it; prefs.notifyFullTime = it
                }
                TypeRow("📋 Kezdőcsapat", "Amikor megjelenik az összeállítás", lineup) {
                    lineup = it; prefs.notifyLineup = it
                }

                Spacer(Modifier.height(10.dp))
                HorizontalDivider()
                Spacer(Modifier.height(10.dp))

                Text(
                    "⭐ Kedvenc játékosok eseményei",
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp
                )
                Text(
                    "A követett (★) játékosokról, függetlenül attól, hogy a meccs kedvenc-e. " +
                        "A játékosok listáját a 📅 Naptár képernyő „Játékosok” fülén látod.",
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(6.dp))

                TypeRow("⚽ Gól és gólpassz", "Ha a játékos gólt lő vagy gólpasszt ad", playerGoals) {
                    playerGoals = it; prefs.notifyPlayerGoals = it
                }
                TypeRow("🟨🟥 Lapok", "Sárga és piros lap", playerCards) {
                    playerCards = it; prefs.notifyPlayerCards = it
                }
                TypeRow("🔄 Csere", "Beáll vagy lecserélik", playerSubs) {
                    playerSubs = it; prefs.notifyPlayerSubs = it
                }

                Spacer(Modifier.height(10.dp))
                HorizontalDivider()
                Spacer(Modifier.height(10.dp))

                Text(
                    "🔊 Hangos kommentár",
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp
                )
                Spacer(Modifier.height(6.dp))

                TypeRow(
                    "Gólok és lapok felolvasása",
                    "A telefon hangosan bemondja a gólokat és a piros lapokat",
                    voice
                ) {
                    voice = it; prefs.voiceCommentary = it
                }

                if (voice) {
                    TypeRow(
                        "Háttérben is",
                        "Akkor is, ha az app nincs megnyitva (a gólértesítéssel együtt)",
                        voiceBackground
                    ) {
                        voiceBackground = it; prefs.voiceInBackground = it
                    }

                    TextButton(onClick = {
                        SpeechCommentator.speak(
                            context,
                            "Gól! 75. perc. Kyoto Cerezo Osaka 3-1"
                        )
                    }) {
                        Text("▶ Próba felolvasás")
                    }

                    Text(
                        "Ha nem magyarul szól, telepítsd a magyar hangot: Beállítások → Rendszer → " +
                            "Nyelv → Szövegfelolvasó.",
                        fontSize = 10.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Spacer(Modifier.height(10.dp))
                HorizontalDivider()
                Spacer(Modifier.height(10.dp))

                Text(
                    "💎 Értékes tippek",
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp
                )
                Spacer(Modifier.height(6.dp))

                TypeRow(
                    "Automatikus jóslat-naplózás",
                    "Az app magától (kb. 1-3 óránként) végignézi a napi meccseket, naplózza a modell " +
                        "jóslatait és a szorzókat. Ez API-lekérdezéseket használ.",
                    autoLog
                ) {
                    autoLog = it
                    prefs.autoPredictionLog = it
                    if (it) OddsAlertChecker.ensureScheduled(context)
                }

                TypeRow(
                    "Napi értesítés az értékes tippekről",
                    "Reggel egy értesítés, ha a modell értékes tippet talált a napi meccsekre",
                    valueNotify
                ) {
                    valueNotify = it
                    prefs.valueTipNotify = it
                    if (it) {
                        askNotificationPermission()
                        OddsAlertChecker.ensureScheduled(context)
                    }
                }

                TypeRow(
                    "🎯 Esélyes tippek reggel",
                    "Reggel (8 és 11 óra között) egy értesítés a nap 3 legerősebb, kalibrált esélyű tippjéről. " +
                        "Naponta egyszer fut, tabella-lekérdezéseket használ a napi keretből.",
                    advisorNotify
                ) {
                    advisorNotify = it
                    prefs.advisorMorningNotify = it
                    if (it) {
                        askNotificationPermission()
                        OddsAlertChecker.ensureScheduled(context)
                    }
                }

                TypeRow(
                    "💎 Erős tipp értesítés",
                    "Értesítés, ha a háttérkeresés új, erős megbízhatóságú értékes tippet talál, " +
                        "és ha egy korábban jelzett tippnél elszállt a lehetőség (2 óránként keres, " +
                        "naponta egy tippről egyszer jelez)",
                    strongNotify
                ) {
                    strongNotify = it
                    prefs.strongTipNotify = it
                    if (it) {
                        askNotificationPermission()
                        OddsAlertChecker.ensureScheduled(context)
                    }
                }

                TypeRow(
                    "📉 Szorzóesés-figyelő",
                    "Értesítés, ha egy értékes tipp, vagy a kedvenc / követett meccseid szorzója " +
                        "10%+ -ot esett az elmúlt órákban (a háttérkeresés jelzi, naponta egyszer " +
                        "kimenetelenként). A gyors esés gyakran azt jelzi, hogy a piac erre a kimenetelre tesz",
                    dropNotify
                ) {
                    dropNotify = it
                    prefs.oddsDropNotify = it
                    if (it) {
                        askNotificationPermission()
                        OddsAlertChecker.ensureScheduled(context)
                    }
                }

                TypeRow(
                    "⚡ Értékes élő szorzó",
                    "A kitűzött meccsekre, a szelvényeden lévő meccsekre és a kiválasztott keresési bajnokságok " +
                        "élő meccseire szól, ha a modell szerint legalább 8% a várható hozam. Naponta legfeljebb 6 " +
                        "értesítés, és 15 percenként legfeljebb 3 meccs élő szorzóját kéri le (API-keretet fogyaszt)",
                    liveValueNotify
                ) {
                    liveValueNotify = it
                    prefs.liveValueNotify = it
                    if (it) {
                        askNotificationPermission()
                        OddsAlertChecker.ensureScheduled(context)
                    }
                }

                Text("🔊 Hang és rezgés eseményenként", fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                Text(
                    "Koppints a váltáshoz. A telefon a hangerőt és a Ne zavarjanak módot továbbra is figyelembe veszi.",
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                SoundProfileRow("⚽ Gól", goalProfile) {
                    goalProfile = it
                    prefs.goalSoundProfile = it
                }
                SoundProfileRow("🟥 Piros lap", redProfile) {
                    redProfile = it
                    prefs.redCardSoundProfile = it
                }
                SoundProfileRow("▶ Kezdés, félidő, vége", infoProfile) {
                    infoProfile = it
                    prefs.infoSoundProfile = it
                }
                SoundProfileRow("⭐ Kedvenc csapat (gól, piros lap, vége)", favProfile) {
                    favProfile = it
                    prefs.favSoundProfile = it
                }
                SoundProfileRow("🎟 Szelvényes meccs (gól, piros lap)", slipProfile) {
                    slipProfile = it
                    prefs.slipSoundProfile = it
                }
                Text(
                    "A szelvényeden lévő meccsnél a rezgés jelzi az irányt: rövid, emelkedő minta = a szelvényednek jó hír, " +
                        "lassú, kettős nehéz minta = rossz hír, hosszabb hármas = piros lap vagy nem egyértelmű.",
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(8.dp))

                TypeRow(
                    "📊 Gól után újraszámolás",
                    "Ha gól esik egy követett meccsen, lekéri az élő szorzókat, és egy értesítésben megmutatja " +
                        "az újraszámolt 1X2 esélyeket és a legjobb értékű szorzót. Naponta legfeljebb 8 értesítés " +
                        "(gólonként egy élő szorzó-lekérés, API-keretet fogyaszt)",
                    goalRecalcNotify
                ) {
                    goalRecalcNotify = it
                    prefs.goalRecalcNotify = it
                    if (it) {
                        askNotificationPermission()
                    }
                }

                QuietHoursSection()
                Spacer(Modifier.height(6.dp))
                HorizontalDivider()
                Spacer(Modifier.height(6.dp))

                TypeRow(
                    "💾 Heti mentés",
                    "Hetente egyszer elkészíti az adatmentés fájlt (tippek, szelvények, napló, beállítások, az " +
                        "API-kulcs nélkül), és az értesítésre koppintva a megosztás menüből elmentheted, " +
                        "pl. Drive-ra vagy e-mailbe. Telefoncserénél innen állítható vissza",
                    weeklyBackup
                ) {
                    weeklyBackup = it
                    prefs.weeklyBackupNotify = it
                    if (it) {
                        askNotificationPermission()
                        OddsAlertChecker.ensureScheduled(context)
                    }
                }

                TypeRow(
                    "🌙 Esti napi összefoglaló",
                    "Este 21 óra után egy értesítés a nap eredményeiről: a lezárt értékes tippek " +
                        "találati aránya és hozama, a szelvényeid és a keret. Csak akkor jön, ha van mit jelenteni",
                    summaryNotify
                ) {
                    summaryNotify = it
                    prefs.dailySummaryNotify = it
                    if (it) {
                        askNotificationPermission()
                        OddsAlertChecker.ensureScheduled(context)
                    }
                }

                TypeRow(
                    "📈 Szelvény-szorzó figyelő",
                    "Értesítés, ha a nyitott szelvényed még el nem kezdődött meccsének szorzója " +
                        "jelentősen (8%+) jobb vagy rosszabb lett, mint amin rögzítetted",
                    slipOddsNotify
                ) {
                    slipOddsNotify = it
                    prefs.slipOddsNotify = it
                    if (it) {
                        askNotificationPermission()
                        OddsAlertChecker.ensureScheduled(context)
                    }
                }

                TypeRow(
                    "🧾 Élő szelvénykövető",
                    "Értesítés, ha a leadott szelvényed egyik tippje véglegesen bejött vagy elbukott, " +
                        "illetve ha a szelvény lezárult",
                    slipNotify
                ) {
                    slipNotify = it
                    prefs.slipNotify = it
                    if (it) {
                        askNotificationPermission()
                        OddsAlertChecker.ensureScheduled(context)
                    }
                }

                Spacer(Modifier.height(10.dp))
                HorizontalDivider()
                Spacer(Modifier.height(10.dp))

                Text(
                    "Meccs előtti emlékeztető",
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp
                )
                Spacer(Modifier.height(6.dp))

                TypeRow(
                    "⏰ Emlékeztető a kezdés előtt",
                    "A kedvenc meccseidre és a követett csapataid meccseire",
                    reminder
                ) {
                    reminder = it
                    prefs.reminderEnabled = it
                    if (it) {
                        askNotificationPermission()
                    } else {
                        ReminderScheduler.cancelAll(context)
                    }
                }

                if (reminder) {
                    Spacer(Modifier.height(8.dp))
                    Text("Mennyivel a kezdés előtt?", fontSize = 12.sp)
                    Spacer(Modifier.height(6.dp))

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(5, 15, 30, 60).forEach { option ->
                            MinuteChip(
                                label = if (option == 60) "1 óra" else "$option perc",
                                selected = minutes == option
                            ) {
                                minutes = option
                                prefs.reminderMinutes = option
                            }
                        }
                    }

                    if (!canScheduleExact(context)) {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            "Pontosabb időzítéshez engedélyezd a „Pontos ébresztők” jogosultságot. " +
                                "Enélkül az emlékeztető néhány perccel késhet.",
                            fontSize = 11.sp
                        )
                        TextButton(onClick = { openExactAlarmSettings(context) }) {
                            Text("Jogosultság megnyitása")
                        }
                    }

                    Spacer(Modifier.height(4.dp))
                    Text(
                        "Az emlékeztetők az app megnyitásakor frissülnek a megjelenített nap meccseire.",
                        fontSize = 10.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    )
}

@Composable
private fun TypeRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
            Text(
                subtitle,
                fontSize = 11.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Spacer(Modifier.width(8.dp))
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
private fun SoundProfileRow(
    title: String,
    profile: Int,
    onChange: (Int) -> Unit
) {
    val profiles = com.example.tippscores.notifications.NotificationHelper.SOUND_PROFILES
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onChange((profile + 1) % profiles.size) }
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(title, modifier = Modifier.weight(1f), fontSize = 13.sp)
        Text(
            profiles.getOrElse(profile) { profiles[0] },
            fontWeight = FontWeight.SemiBold,
            fontSize = 12.sp,
            color = MaterialTheme.colorScheme.primary
        )
    }
}

@Composable
private fun MinuteChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(50),
        color = if (selected) MaterialTheme.colorScheme.primary
        else MaterialTheme.colorScheme.surfaceVariant,
        modifier = Modifier.clickable(onClick = onClick)
    ) {
        Text(
            label,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            color = if (selected) MaterialTheme.colorScheme.onPrimary
            else MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

private fun canScheduleExact(context: Context): Boolean {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return true
    val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager
    return alarmManager?.canScheduleExactAlarms() ?: true
}

private fun openExactAlarmSettings(context: Context) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        try {
            context.startActivity(
                Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM).apply {
                    data = Uri.parse("package:${context.packageName}")
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            )
        } catch (_: Exception) {
        }
    }
}
