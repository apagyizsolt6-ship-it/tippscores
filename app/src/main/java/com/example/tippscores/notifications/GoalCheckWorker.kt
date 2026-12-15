package com.example.tippscores.notifications

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ListenableWorker.Result
import androidx.work.WorkerParameters
import kotlinx.coroutines.CancellationException

/**
 * Kb. 15 percenként lefutó háttérellenőrzés (a WorkManager minimum
 * periodikus intervalluma ennyi). A valós idejű követést a
 * GoalWatchService végzi, ha az be van kapcsolva; a logika közös: GoalChecker.
 */
class GoalCheckWorker(
    context: Context,
    params: WorkerParameters
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        com.example.tippscores.data.remote.NetworkModule.init(applicationContext)
        return try {
            com.example.tippscores.data.local.ApiCallBreakdown.tag("Háttér: gólfigyelés") {
                GoalChecker.run(applicationContext)
            }
            // Automatikus jóslat-naplózás + napi értékes tipp értesítés (saját hibakezeléssel)
            try {
                com.example.tippscores.data.local.ApiCallBreakdown.tag("Háttér: értékes tippek") {
                    ValueTipNotifier.run(applicationContext)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                e.printStackTrace()
            }

            // Esélyes tippek reggeli értesítése (alapból kikapcsolt, naponta egyszer)
            try {
                com.example.tippscores.data.local.ApiCallBreakdown.tag("Háttér: Esélyes tippek") {
                    AdvisorMorningNotifier.run(applicationContext)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                e.printStackTrace()
            }

            // Napi tippek: új tipp értesítés a kiválasztott szinten (saját hibakezeléssel)
            try {
                com.example.tippscores.data.local.ApiCallBreakdown.tag("Háttér: Napi tippek") {
                    DailyTipsNotifier.run(applicationContext)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                e.printStackTrace()
            }

            // Fibonacci-emlékeztető (naponta egyszer, saját hibakezeléssel)
            try {
                FibReminder.run(applicationContext)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                e.printStackTrace()
            }

            // Szorzóriasztások (saját hibakezeléssel: nem akaszthatja meg a gólellenőrzést)
            try {
                com.example.tippscores.data.local.ApiCallBreakdown.tag("Háttér: szorzóriasztások") {
                    OddsAlertChecker.run(applicationContext)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                e.printStackTrace()
            }
            // Élő szelvénykövető
            try {
                com.example.tippscores.data.local.ApiCallBreakdown.tag("Háttér: élő szelvénykövetés") {
                    SlipLiveTracker.run(applicationContext)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                e.printStackTrace()
            }

            // Szelvény-szorzók figyelése + értékes tipp napló lezárása
            try {
                com.example.tippscores.data.local.ApiCallBreakdown.tag("Háttér: szelvény-szorzók") {
                    SlipOddsWatcher.run(applicationContext)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                e.printStackTrace()
            }
            // Tippmix szorzófigyelő: kedvencek, készülő és mentett szelvények
            try {
                TippmixWatcher.run(applicationContext)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                e.printStackTrace()
            }
            // Kezdőcsapat-figyelő a nyitott szelvények meccseire
            try {
                com.example.tippscores.data.local.ApiCallBreakdown.tag("Háttér: kezdőcsapat-figyelő") {
                    LineupWatcher.run(applicationContext)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                e.printStackTrace()
            }
            // Élő értékkereső értesítés (alapból kikapcsolt, napi korláttal)
            try {
                com.example.tippscores.data.local.ApiCallBreakdown.tag("Háttér: élő értékkereső") {
                    LiveValueNotifier.run(applicationContext)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                e.printStackTrace()
            }
            // Heti mentés (helyi fájlműveletek, nem hív API-t)
            try {
                WeeklyBackup.run(applicationContext)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                e.printStackTrace()
            }
            // Esti napi összefoglaló (nem hív API-t, csak a helyi naplókat olvassa)
            try {
                DailySummary.run(applicationContext)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                e.printStackTrace()
            }
            Result.success()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            e.printStackTrace()
            Result.retry()
        }
    }
}
