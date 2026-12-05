package com.example.tippscores.data.local

import android.content.Context
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * A nagy JSON-tárak első feldolgozása háttérszálon. A feldolgozott eredményt a [JsonMemo] megőrzi,
 * így a fülek megnyitásakor a főszálon már nem kell feldolgozni semmit (nincs akadás / ANR).
 */
object StoreWarmup {

    suspend fun run(context: Context) {
        val app = context.applicationContext
        withContext(Dispatchers.Default) {
            step { SlipStore(app).slips() }
            step { SlipStore(app).draft() }
            step { TipStore(app).all() }
            step { PredictionLogStore(app).all() }
            step { ValueTipLogStore(app).all() }
            step { AdvisorLogStore(app).all() }
            step { OddsHistoryStore.all(app) }
            step { TeamFormStore.formOf(app, "") }
        }
    }

    private inline fun step(block: () -> Unit) {
        try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
        }
    }
}
