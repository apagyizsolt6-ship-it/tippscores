package com.example.tippscores.ui.components

import android.content.Context
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.example.tippscores.data.local.AppLog
import com.example.tippscores.data.localization.TeamNames
import com.example.tippscores.data.model.Match
import com.example.tippscores.data.model.PitchFrame
import com.example.tippscores.domain.GoalBlastPlan
import com.example.tippscores.domain.LiveComfort
import com.example.tippscores.domain.ShowGoal
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** Gólnál a csapat színe végigsöpör a képernyőn; a nézett meccs figyelője indítja. */
object GoalBlast {
    private const val PREFS = "tippscores_goal_blast"
    private const val KEY = "on"

    class Item(val match: Match, val frame: PitchFrame, val home: Boolean)

    var on by mutableStateOf(true)
        private set
    var item: Item? by mutableStateOf(null)
        private set
    private val repeats = LiveComfort.Once()

    fun load(context: Context) {
        on = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY, true)
    }

    fun choose(context: Context, value: Boolean) {
        on = value
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY, value).apply()
    }

    /** [key]: a meccs és az állás; ugyanaz a gól csak egyszer robban. */
    fun fire(match: Match, frame: PitchFrame, home: Boolean, key: String) {
        if (on && PitchStyle.broadcast && MatchShow.item == null && repeats.first(key)) item = Item(match, frame, home)
    }

    fun close(which: Item) {
        if (item === which) item = null
    }
}

/** Minden fölött jelenik meg, ezért a MainActivity rajzolja ki; koppintásra azonnal eltűnik. */
@Composable
fun GoalBlastScreen() {
    val item = GoalBlast.item
    if (item != null) {
        key(item) {
            val frame = item.frame
            val home = TeamNames.display(item.match.homeTeam)
            val away = TeamNames.display(item.match.awayTeam)
            val time = sceneClock(item, null)
            LaunchedEffect(item) {
                delay((GoalBlastPlan.LENGTH_S * 1000).toLong())
                GoalBlast.close(item)
            }
            // A góllövő neve általában később érkezik; ha már megvan, kiírjuk
            val goal by produceState(
                initialValue = ShowGoal(item.home, frame.minute, frame.homeGoals, frame.awayGoals), item
            ) {
                try {
                    val events = withContext(Dispatchers.IO) { TvExtras.events?.invoke(item.match) }.orEmpty()
                    val named = ShowGoal.named(value, events)
                    val extra = TvExtras.of(item.match)
                    value = named.copy(
                        number = if (named.own || extra == null) null
                        else if (named.home) ShowGoal.number(named.player, extra.homeNames, extra.homeNumbers)
                        else ShowGoal.number(named.player, extra.awayNames, extra.awayNumbers)
                    )
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    AppLog.warn("GoalBlast", e)
                }
            }
            val look = remember { ShowLook(frame.homeColor, frame.awayColor) }
            val words = ShowRenderer.BlastText(
                home, away, goal.player?.let { ShowGoal.shortName(it) } ?: if (item.home) home else away, goal.number,
                if (goal.minute != null) "${goal.title} a ${goal.minute}. percben" else goal.title,
                frame.homeGoals, frame.awayGoals
            )
            val holder = remember { ShowHolder() }
            Canvas(
                modifier = Modifier.fillMaxSize().clipToBounds().clickable { GoalBlast.close(item) }
                    .semantics { contentDescription = "Gól! $home ${frame.homeGoals} : ${frame.awayGoals} $away" }
            ) {
                val t = time.value
                val renderer = holder.of(size.width, size.height)
                drawIntoCanvas { renderer.blast(it.nativeCanvas, t, item.home, look, words) }
            }
        }
    }
}
