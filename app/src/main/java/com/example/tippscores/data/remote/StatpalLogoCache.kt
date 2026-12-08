package com.example.tippscores.data.remote

import com.example.tippscores.data.local.AppLog
import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/**
 * A StatPal saját csapatlogói (v2/soccer/images). A kérés ingyenes és nem számít bele a napi
 * keretbe, de korlátozott a gyakorisága, és az átirányított kép linkje csak 5 percig érvényes.
 * Ezért minden logót egyszer letöltünk a telefon tárhelyére, és onnan jelenítjük meg.
 */
object StatpalLogoCache {

    private const val DIR = "team_logos"
    private const val MIN_GAP_MS = 250L
    private const val BACKOFF_MS = 20_000L
    private const val MISSING_TTL_MS = 7L * 24 * 60 * 60 * 1000

    // Memória-gyorsítótár: a lista görgetésekor soronként nem nyúlunk a fájlrendszerhez (főszálon lassú).
    private val fileHit = ConcurrentHashMap<String, File>()
    private val fileNone = ConcurrentHashMap<String, Boolean>()
    private val missingMemo = ConcurrentHashMap<String, Boolean>()

    private val mutex = Mutex()
    private var nextAllowedAt = 0L

    private val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(10, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }

    private fun dir(context: Context): File =
        File(context.applicationContext.filesDir, DIR).apply { mkdirs() }

    private fun clean(id: String): String = id.filter { it.isLetterOrDigit() }

    private fun file(context: Context, id: String) = File(dir(context), "${clean(id)}.png")
    private fun marker(context: Context, id: String) = File(dir(context), "${clean(id)}.none")

    /** A már letöltött logó, vagy null. */
    fun cachedFile(context: Context, teamId: String?): File? {
        if (teamId.isNullOrBlank()) return null
        fileHit[teamId]?.let { return it }
        if (fileNone[teamId] == true) return null
        val f = file(context, teamId)
        return if (f.exists() && f.length() > 100) {
            fileHit[teamId] = f
            f
        } else {
            fileNone[teamId] = true
            null
        }
    }

    /** Igaz, ha a StatPal nem ismer logót ehhez a csapathoz (nem érdemes újra kérni). */
    fun isMissing(context: Context, teamId: String?): Boolean {
        if (teamId.isNullOrBlank()) return true
        missingMemo[teamId]?.let { return it }
        val m = marker(context, teamId)
        val missing = m.exists() && System.currentTimeMillis() - m.lastModified() < MISSING_TTL_MS
        missingMemo[teamId] = missing
        return missing
    }

    /** Letölti a logót. null = most nem sikerült (később újra lehet próbálni). */
    suspend fun fetch(context: Context, teamId: String?): File? {
        cachedFile(context, teamId)?.let { return it }
        if (teamId.isNullOrBlank() || isMissing(context, teamId)) return null

        return mutex.withLock {
            cachedFile(context, teamId)?.let { return@withLock it }

            val url = StatpalImages.team(teamId) ?: return@withLock null

            val wait = nextAllowedAt - System.currentTimeMillis()
            if (wait > 0) delay(wait)
            nextAllowedAt = System.currentTimeMillis() + MIN_GAP_MS

            try {
                withContext(Dispatchers.IO) { download(context, teamId, url) }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                AppLog.warn("StatpalLogoCache", e)
                null
            }
        }
    }

    private fun download(context: Context, teamId: String, url: String): File? {
        val request = Request.Builder().url(url).header("Accept", "image/png").build()
        return try {
            client.newCall(request).execute().use { response ->
                when {
                    response.code == 429 -> {
                        nextAllowedAt = System.currentTimeMillis() + BACKOFF_MS
                        null
                    }
                    response.code == 404 -> {
                        marker(context, teamId).writeText("none")
                        missingMemo[teamId] = true
                        null
                    }
                    !response.isSuccessful -> null
                    else -> {
                        val bytes = response.body?.bytes()
                        if (bytes == null || bytes.size < 100) {
                            null
                        } else {
                            val target = file(context, teamId)
                            val tmp = File(target.parentFile, target.name + ".tmp")
                            tmp.writeBytes(bytes)
                            tmp.renameTo(target)
                            fileHit[teamId] = target
                            fileNone.remove(teamId)
                            target
                        }
                    }
                }
            }
        } catch (_: IOException) {
            null
        }
    }
}
