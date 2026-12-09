package com.example.tippscores.push

import com.example.tippscores.data.local.AppLog
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/** Egy szerverhívás eredménye: ok, emberi szöveg, és a válasz törzse. */
data class PushResult(val ok: Boolean, val message: String, val body: String = "")

/** A családi szerver hívásai (blokkoló: háttérszálról hívandó). */
object PushServerClient {
    private val client = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .build()

    private val JSON_TYPE = "application/json; charset=utf-8".toMediaType()

    fun post(base: String, path: String, familyCode: String, body: JSONObject): PushResult {
        return try {
            val request = Request.Builder()
                .url(base + path)
                .header("X-Family-Code", familyCode)
                .post(body.toString().toRequestBody(JSON_TYPE))
                .build()
            client.newCall(request).execute().use { response ->
                val text = response.body?.string().orEmpty()
                when {
                    response.isSuccessful -> PushResult(true, "OK", text)
                    response.code == 401 -> PushResult(false, "Hibás családi kód (401)")
                    else -> PushResult(false, "Szerverhiba: HTTP ${response.code}")
                }
            }
        } catch (e: Exception) {
            AppLog.warn("PushServerClient", e)
            PushResult(false, "Nem érem el a szervert: " + (e.message ?: e.javaClass.simpleName))
        }
    }
}
