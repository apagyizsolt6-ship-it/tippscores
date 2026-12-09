package com.example.tippscores.data.remote

import com.example.tippscores.data.local.AppLog
import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.example.tippscores.data.local.ApiCallBreakdown
import com.example.tippscores.data.local.ApiError
import com.example.tippscores.data.local.ApiErrorLog
import com.example.tippscores.data.local.ApiUsageStats
import okhttp3.HttpUrl
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import java.io.File
import java.io.IOException
import java.security.MessageDigest

/** Az offline állapot kijelzéséhez (Compose-állapot: a felület azonnal reagál). */
object OfflineState {
    /** Igaz, ha az utolsó kérést a mentett (gyorsítótárazott) válasz szolgálta ki. */
    var offline by mutableStateOf(false)

    /** A kiszolgált mentett adat mentésének ideje (ms). */
    var savedAt by mutableLongStateOf(0L)
}

/**
 * Offline mód: a sikeres StatPal-válaszokat lemezre menti, és ha nincs hálózat,
 * a legutóbb mentett választ adja vissza. Emellett számolja a valódi hálózati kéréseket.
 *
 * Az élő végpontokat (matches/live, odds/live) nem mentjük: az elavult élő adat félrevezető lenne.
 */
class OfflineCacheInterceptor : Interceptor {

    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val context = NetworkModule.appContext
        val url = request.url

        val isStatpal = url.host.endsWith("statpal.io")
        val cacheable = context != null && isStatpal && request.method == "GET" && !isLive(url.encodedPath)

        try {
            val response = chain.proceed(request)

            if (context != null && isStatpal && response.header("X-Proxy") == null) {
                ApiUsageStats.record(context)
                ApiCallBreakdown.record(context, url.encodedPath)
            }
            if (isStatpal) OfflineState.offline = false
            if (context != null && isStatpal && !response.isSuccessful) {
                ApiErrorLog.record(
                    context,
                    ApiError(
                        at = System.currentTimeMillis(),
                        path = url.encodedPath,
                        code = response.code,
                        message = response.message
                    )
                )
            }

            val body = response.body
            val isJson = body?.contentType()?.toString()?.contains("json", ignoreCase = true) == true

            if (cacheable && response.isSuccessful && body != null && isJson) {
                val bytes = body.bytes()
                store(context!!, url, bytes)
                return response.newBuilder()
                    .body(bytes.toResponseBody(body.contentType()))
                    .build()
            }

            return response
        } catch (e: IOException) {
            val hasSaved = cacheable && fileFor(context!!, url).let { it.exists() && it.length() > 0 }
            if (context != null && isStatpal) {
                ApiErrorLog.record(
                    context,
                    ApiError(
                        at = System.currentTimeMillis(),
                        path = url.encodedPath,
                        code = 0,
                        message = e.javaClass.simpleName,
                        servedFromCache = hasSaved
                    )
                )
            }
            if (cacheable) {
                val file = fileFor(context!!, url)
                if (file.exists() && file.length() > 0) {
                    OfflineState.offline = true
                    OfflineState.savedAt = file.lastModified()
                    return Response.Builder()
                        .request(request)
                        .protocol(Protocol.HTTP_1_1)
                        .code(200)
                        .message("OK (offline)")
                        .addHeader("X-Offline-Cache", "1")
                        .body(file.readBytes().toResponseBody("application/json".toMediaTypeOrNull()))
                        .build()
                }
            }
            throw e
        }
    }

    private fun isLive(path: String): Boolean =
        path.contains("matches/live") || path.contains("odds/live")

    private fun fileFor(context: Context, url: HttpUrl): File {
        val clean = url.newBuilder().removeAllQueryParameters("access_key").build().toString()
        val hash = MessageDigest.getInstance("SHA-1")
            .digest(clean.toByteArray())
            .joinToString("") { "%02x".format(it) }
        val dir = File(context.cacheDir, "offline").apply { mkdirs() }
        return File(dir, "$hash.json")
    }

    private var writes = 0

    private fun store(context: Context, url: HttpUrl, bytes: ByteArray) {
        if (bytes.isEmpty() || bytes.size > MAX_ENTRY_BYTES) return
        try {
            val file = fileFor(context, url)
            file.writeBytes(bytes)
            file.setLastModified(System.currentTimeMillis())

            writes++
            if (writes % 40 == 0) prune(file.parentFile)
        } catch (e: Exception) {
            AppLog.warn("OfflineCache", e)
            // A mentés hibája nem akaszthatja meg a hívást.
        }
    }

    /** Ha a mentett adatok összmérete túl nagy, a legrégebbieket törli. */
    private fun prune(dir: File?) {
        val files = dir?.listFiles()?.sortedBy { it.lastModified() } ?: return
        var total = files.sumOf { it.length() }
        for (file in files) {
            if (total <= TARGET_TOTAL_BYTES) break
            total -= file.length()
            file.delete()
        }
    }

    private companion object {
        const val MAX_ENTRY_BYTES = 6L * 1024 * 1024
        const val TARGET_TOTAL_BYTES = 25L * 1024 * 1024
    }
}
