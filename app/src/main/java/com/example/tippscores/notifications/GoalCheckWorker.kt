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
            GoalChecker.run(applicationContext)
            // Automatikus jóslat-naplózás + napi értékes tipp értesítés (saját hibakezeléssel)
            try {
                ValueTipNotifier.run(applicationContext)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                e.printStackTrace()
            }

            // Szorzóriasztások (saját hibakezeléssel: nem akaszthatja meg a gólellenőrzést)
            try {
                OddsAlertChecker.run(applicationContext)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                e.printStackTrace()
            }
            // Élő szelvénykövető
            try {
                SlipLiveTracker.run(applicationContext)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                e.printStackTrace()
            }

            // Szelvény-szorzók figyelése + értékes tipp napló lezárása
            try {
                SlipOddsWatcher.run(applicationContext)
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
