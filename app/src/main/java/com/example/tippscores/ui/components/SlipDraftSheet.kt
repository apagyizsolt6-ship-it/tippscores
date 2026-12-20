package com.example.tippscores.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.tippscores.domain.FibSeries
import com.example.tippscores.ui.theme.AppColorScheme
import java.util.Locale

/**
 * Rögzített alsó sáv a Szelvény fülön, ha van készülő tipp:
 * "Készülő · 2 tipp · @4,31 · #1G3,5", a tét és a "Megnyit" gomb.
 */
@Composable
fun SlipDraftBar(
    legCount: Int,
    combinedOdd: Double,
    stake: Int,
    stakeAuto: Boolean,
    seriesLabel: String?,
    colors: AppColorScheme,
    onOpen: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp).clickable { onOpen() },
        shape = RoundedCornerShape(18.dp),
        color = colors.cardBackground,
        shadowElevation = 10.dp
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                val head = buildString {
                    append("Készülő · ").append(legCount).append(" tipp")
                    if (combinedOdd > 0.0) append(" · @").append(String.format(Locale.US, "%.2f", combinedOdd))
                    if (!seriesLabel.isNullOrBlank()) append(" · ").append(seriesLabel)
                }
                Text(
                    head,
                    color = colors.primaryText,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                val tail = if (stake > 0) {
                    "tét " + FibSeries.money(stake.toDouble()) + (if (stakeAuto) " (automatikus)" else "")
                } else "add meg a tétet"
                Text(tail, color = colors.secondaryText, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Spacer(Modifier.width(10.dp))
            Surface(shape = RoundedCornerShape(12.dp), color = Color(0xFF2563EB)) {
                Text(
                    "Megnyit ▴",
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                    color = Color.White,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

/** A szelvényépítő alulról felcsúszó panelje. A tartalom (hero, ellenőrzés, szelvényjegy) görgethető. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SlipBuilderSheet(
    colors: AppColorScheme,
    onDismiss: () -> Unit,
    content: @Composable () -> Unit
) {
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = state,
        containerColor = colors.cardBackground
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .imePadding()
                .navigationBarsPadding()
                .padding(start = 14.dp, end = 14.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            content()
        }
    }
}
