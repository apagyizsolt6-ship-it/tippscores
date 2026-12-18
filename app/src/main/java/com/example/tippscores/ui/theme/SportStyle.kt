package com.example.tippscores.ui.theme

import androidx.compose.foundation.shape.GenericShape
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

/**
 * A „sportos” kinézet közös segédei (Pálya / Eredményjelző téma): ferde alakzatok, vastag dőlt feliratok,
 * állapotszínes csík a meccssorok szélén. Csak kártyás főképernyő-stílusnál és bekapcsolt témánál aktív.
 */
object SportStyle {

    /** Be van-e kapcsolva a sportos téma (Compose-állapotot olvas, a váltás azonnal látszik). */
    val on: Boolean get() = CardHomeSettings.sportOn

    /** Ferde oldalú paralelogramma: a dőlés a magasság 20%-a. */
    val slant: Shape = GenericShape { size, _ ->
        val s = size.height * 0.2f
        moveTo(s, 0f)
        lineTo(size.width, 0f)
        lineTo(size.width - s, size.height)
        lineTo(0f, size.height)
        close()
    }

    /** Sportos témánál a ferde alak, egyébként a megadott. */
    fun shape(classic: Shape): Shape = if (on) slant else classic

    /** Sportos témánál extra vastag, egyébként a megadott vastagság. */
    fun weight(classic: FontWeight): FontWeight = if (on) FontWeight.ExtraBold else classic

    // A Stúdió tévés kinézete álló, normál betűs; csak az alakzatok ferdék
    private val loud: Boolean get() = on && !CardHomeSettings.studioOn

    /** Sportos témánál dőlt, egyébként álló betű. */
    fun fontStyle(): FontStyle = if (loud) FontStyle.Italic else FontStyle.Normal

    /** Sportos témánál NAGYBETŰS, egyébként a megadott szöveg. */
    fun caps(text: String): String = if (loud) text.uppercase() else text
}

/** A sor bal szélén 4 dp-s színes csík (rajzolási fázisban, nem okoz újrakompozíciót); csak sportos témánál. */
fun Modifier.sportStripe(color: Color): Modifier =
    if (!SportStyle.on) this
    else this.drawBehind { drawRect(color, size = Size(4.dp.toPx(), size.height)) }
