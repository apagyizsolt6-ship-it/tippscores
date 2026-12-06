package com.example.tippscores.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.tippscores.data.model.Match
import com.example.tippscores.ui.theme.AppColorScheme
import com.example.tippscores.ui.theme.LocalAppColors
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

/**
 * Napválasztó az Értékes / Esélyes / Szelvény nézetekhez: a kiválasztott nap meccseit a főoldali
 * listától függetlenül tölti be (az adatbázist nem érinti).
 */
class DayScopeState(
    val enabled: Boolean,
    val offset: Int,
    val select: (Int) -> Unit,
    /** A kiválasztott nap meccsei; null, amíg töltődik vagy hiba történt. */
    val matches: List<Match>?,
    val error: String?,
    val reload: () -> Unit
)

@Composable
fun rememberDayScope(
    baseMatches: List<Match>,
    baseOffset: Int,
    dayLoader: (suspend (Int, Boolean) -> List<Match>)?
): DayScopeState {
    var dayOffset by rememberSaveable { mutableIntStateOf(baseOffset.coerceIn(0, 7)) }
    var loaded by remember { mutableStateOf<List<Match>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var tick by remember { mutableIntStateOf(0) }
    val sameAsBase = dayLoader == null || dayOffset == baseOffset

    LaunchedEffect(dayOffset, tick, sameAsBase) {
        loaded = null
        error = null
        if (!sameAsBase) {
            try {
                loaded = dayLoader!!(dayOffset, tick > 0)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                error = e.localizedMessage ?: "Nem sikerült betölteni a kiválasztott nap meccseit."
            }
        }
    }

    return DayScopeState(
        enabled = dayLoader != null,
        offset = dayOffset,
        select = { dayOffset = it },
        matches = if (sameAsBase) baseMatches else loaded,
        error = error,
        reload = { tick++ }
    )
}

/** Napválasztó sáv + a kiválasztott nap meccseivel felépített tartalom (töltés / hiba kezelve). */
@Composable
fun DayScoped(state: DayScopeState, content: @Composable (List<Match>, Int) -> Unit) {
    val colors = LocalAppColors.current
    Column(modifier = Modifier.fillMaxSize()) {
        if (state.enabled) {
            DayPickerBar(selected = state.offset, colors = colors, onSelect = state.select)
        }
        Box(modifier = Modifier.weight(1f)) {
            val list = state.matches
            if (list == null) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(32.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    if (state.error != null) {
                        Text(state.error, color = colors.secondaryText, fontSize = 12.sp, textAlign = TextAlign.Center)
                        Spacer(Modifier.height(12.dp))
                        Text(
                            "Újra",
                            color = Color(0xFF2563EB),
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier
                                .clickable { state.reload() }
                                .padding(8.dp)
                        )
                    } else {
                        CircularProgressIndicator(modifier = Modifier.size(28.dp), strokeWidth = 3.dp)
                        Spacer(Modifier.height(10.dp))
                        Text("Meccsek betöltése…", color = colors.secondaryText, fontSize = 12.sp)
                    }
                }
            } else {
                key(state.offset) { content(list, state.offset) }
            }
        }
    }
}

@Composable
private fun DayPickerBar(selected: Int, colors: AppColorScheme, onSelect: (Int) -> Unit) {
    val fmt = remember { SimpleDateFormat("MMM d.", Locale("hu", "HU")) }
    val dow = remember { SimpleDateFormat("EEE", Locale("hu", "HU")) }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(colors.cardBackground)
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 10.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        for (offset in 0..7) {
            val cal = remember(offset) { Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, offset) } }
            val title = when (offset) {
                0 -> "Ma"
                1 -> "Holnap"
                else -> dow.format(cal.time).replaceFirstChar { it.uppercase() }
            }
            val isSel = offset == selected
            Surface(
                modifier = Modifier.clickable { onSelect(offset) },
                shape = RoundedCornerShape(12.dp),
                color = if (isSel) Color(0xFF2563EB) else colors.chipBackground
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        title,
                        color = if (isSel) Color.White else colors.primaryText,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp,
                        maxLines = 1
                    )
                    Text(
                        fmt.format(cal.time),
                        color = if (isSel) Color.White.copy(alpha = 0.85f) else colors.tertiaryText,
                        fontSize = 10.sp,
                        maxLines = 1
                    )
                }
            }
        }
    }
}
