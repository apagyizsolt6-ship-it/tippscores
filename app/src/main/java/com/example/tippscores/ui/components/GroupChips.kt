package com.example.tippscores.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Csoportválasztó a többcsoportos tabellákhoz; a kiválasztottnál kezd. */
@Composable
internal fun GroupChips(names: List<String>, selected: String?, onSelect: (String) -> Unit) {
    val tone = PageTone.now()
    val state = rememberLazyListState(initialFirstVisibleItemIndex = names.indexOf(selected).coerceAtLeast(0))
    LazyRow(
        state = state, modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(3.dp),
        contentPadding = PaddingValues(horizontal = 4.dp)
    ) {
        items(names) { n ->
            val on = n == selected
            Text(
                n, modifier = Modifier.clip(if (com.example.tippscores.ui.theme.CardHomeSettings.isColor) androidx.compose.foundation.shape.RoundedCornerShape(50) else Skewed(8.dp)).background(if (on) tone.pick else tone.line).clickable { onSelect(n) }.padding(horizontal = 18.dp, vertical = 11.dp),
                color = if (on) tone.onPick else tone.ink, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1
            )
        }
    }
}
