package com.example.tippscores.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Szelvény-azonosító → Fibonacci-szint (a Szelvény fül számolja ki, a kártyák fejléce mutatja). */
object FibSlipLevels {
    var map by mutableStateOf<Map<String, Int>>(emptyMap())

    fun of(slipId: String): Int? = map[slipId]
}

/** „1. szint” címke a szelvénykártya fejlécében; ha a szelvény nem Fibonacci-sorozat része, semmit sem rajzol. */
@Composable
fun FibLevelChip(slipId: String, ink: Color = Color.White, modifier: Modifier = Modifier) {
    val lv = FibSlipLevels.of(slipId)
    if (lv != null) {
        Text(
            "$lv. szint",
            modifier = modifier.background(ink.copy(alpha = 0.18f), RoundedCornerShape(8.dp)).padding(horizontal = 9.dp, vertical = 3.dp),
            color = ink, fontSize = 12.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1
        )
    }
}
