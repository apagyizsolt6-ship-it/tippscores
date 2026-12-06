package com.example.tippscores.ui.components

import com.example.tippscores.ui.theme.ThemeSettings
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.tippscores.data.local.OddsAlert
import com.example.tippscores.data.local.OddsAlertStore
import com.example.tippscores.data.model.OddsInfo
import com.example.tippscores.notifications.OddsAlertChecker
import com.example.tippscores.ui.theme.LocalAppColors
import java.util.Locale

private val Accent: Color get() = ThemeSettings.accent

/**
 * Szorzóriasztás beállítása egy (még el nem kezdődött) meccsre: kiválasztod a
 * kimenetelt, a határt és az irányt, az app pedig háttérben (kb. 15 percenként)
 * figyeli a legjobb szorzót, és értesít, ha a határt elérte.
 */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun OddsAlertCard(
    matchId: String,
    leagueId: String?,
    homeTeam: String,
    awayTeam: String,
    odds: OddsInfo?
) {
    val colors = LocalAppColors.current
    val context = LocalContext.current
    val store = remember { OddsAlertStore(context) }

    var alerts by remember(matchId) { mutableStateOf(store.forMatch(matchId)) }

    val outcomes = remember(odds) {
        odds?.markets.orEmpty().flatMap { it.outcomes }
    }

    var selectedLabel by remember(matchId) { mutableStateOf<String?>(null) }
    var above by remember(matchId) { mutableStateOf(true) }
    var thresholdText by remember(matchId) { mutableStateOf("") }

    val permissionLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.RequestPermission()
    ) { }

    fun suggested(label: String, wantAbove: Boolean): String {
        val current = outcomes.firstOrNull { it.label == label }?.best ?: return ""
        val value = if (wantAbove) current * 1.10 else current * 0.90
        return String.format(Locale.US, "%.2f", value)
    }

    val selectedOutcome = outcomes.firstOrNull { it.label == selectedLabel }
    val threshold = thresholdText.replace(',', '.').toDoubleOrNull()

    if (outcomes.isNotEmpty() || alerts.isNotEmpty()) Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = colors.cardBackground,
        border = androidx.compose.foundation.BorderStroke(0.8.dp, colors.divider.copy(alpha = 0.55f))
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Text(
                "📈 Szorzóriasztás",
                color = colors.primaryText,
                fontWeight = FontWeight.Bold,
                fontSize = 14.sp
            )
            Text(
                "Értesítést kapsz, ha a legjobb szorzó eléri a megadott határt " +
                    "(háttérben, kb. 15 percenként ellenőrizve).",
                color = colors.secondaryText,
                fontSize = 11.sp
            )

            if (outcomes.isNotEmpty()) {
                Spacer(Modifier.height(10.dp))

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    outcomes.forEach { outcome ->
                        val selected = outcome.label == selectedLabel
                        Surface(
                            modifier = Modifier.clickable {
                                selectedLabel = outcome.label
                                thresholdText = suggested(outcome.label, above)
                            },
                            shape = RoundedCornerShape(10.dp),
                            color = if (selected) Accent else colors.chipBackground
                        ) {
                            Text(
                                "${outcome.label}  ${String.format(Locale.US, "%.2f", outcome.best)}",
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                                color = if (selected) Color.White else colors.primaryText,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }

                if (selectedOutcome != null) {
                    Spacer(Modifier.height(10.dp))

                    Row(modifier = Modifier.fillMaxWidth()) {
                        listOf(true to "Legalább ennyi", false to "Legfeljebb ennyi").forEach { (value, label) ->
                            val selected = above == value
                            Surface(
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(end = if (value) 6.dp else 0.dp)
                                    .clickable {
                                        above = value
                                        thresholdText = suggested(selectedOutcome.label, value)
                                    },
                                shape = RoundedCornerShape(10.dp),
                                color = if (selected) Accent else colors.chipBackground
                            ) {
                                Text(
                                    label,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 8.dp),
                                    color = if (selected) Color.White else colors.primaryText,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    textAlign = androidx.compose.ui.text.style.TextAlign.Center
                                )
                            }
                        }
                    }

                    Spacer(Modifier.height(8.dp))

                    OutlinedTextField(
                        value = thresholdText,
                        onValueChange = { thresholdText = it },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        label = { Text("Szorzó határ", fontSize = 11.sp) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal)
                    )

                    Spacer(Modifier.height(8.dp))

                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(enabled = threshold != null && threshold > 1.0) {
                                val t = threshold ?: return@clickable
                                store.add(
                                    OddsAlert(
                                        id = "$matchId-${System.currentTimeMillis()}",
                                        matchId = matchId,
                                        leagueId = leagueId,
                                        homeTeam = homeTeam,
                                        awayTeam = awayTeam,
                                        outcomeLabel = selectedOutcome.label,
                                        above = above,
                                        threshold = t,
                                        createdAt = System.currentTimeMillis()
                                    )
                                )
                                OddsAlertChecker.ensureScheduled(context)
                                if (android.os.Build.VERSION.SDK_INT >= 33) {
                                    permissionLauncher.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                                }
                                alerts = store.forMatch(matchId)
                                selectedLabel = null
                                thresholdText = ""
                            },
                        shape = RoundedCornerShape(10.dp),
                        color = if (threshold != null && threshold > 1.0) Accent else colors.chipBackground
                    ) {
                        Text(
                            "Riasztás beállítása",
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 10.dp),
                            color = if (threshold != null && threshold > 1.0) Color.White else colors.tertiaryText,
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp,
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center
                        )
                    }
                }
            }

            if (alerts.isNotEmpty()) {
                Spacer(Modifier.height(12.dp))
                Text(
                    "Aktív riasztások",
                    color = colors.secondaryText,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold
                )
                alerts.forEach { alert ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 6.dp)
                            .background(colors.statusChipBackground, RoundedCornerShape(10.dp))
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            "${alert.outcomeLabel} " +
                                (if (alert.above) "≥ " else "≤ ") +
                                String.format(Locale.US, "%.2f", alert.threshold),
                            modifier = Modifier.weight(1f),
                            color = colors.primaryText,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            "✕",
                            modifier = Modifier
                                .clickable {
                                    store.remove(alert.id)
                                    alerts = store.forMatch(matchId)
                                }
                                .padding(start = 12.dp, top = 2.dp, bottom = 2.dp),
                            color = colors.secondaryText,
                            fontSize = 14.sp
                        )
                    }
                }
            }
        }
    }
}
