package com.example.tippscores.data.remote

import com.example.tippscores.data.local.AppLog
import android.content.Context
import com.example.tippscores.data.util.JsonX
import com.google.gson.JsonParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.net.URLEncoder
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/**
 * Csapatlogó-keresés, ha a StatPal nem ad logót. Forrás: TheSportsDB (ingyenes, kulcs nélkül
 * használható teszt-kulccsal). A találatot tartósan elmentjük, így minden csapatot csak egyszer
 * kérdezünk le; a lekérdezések üteme a 30/perc korlát alatt marad.
 *
 * A StatPal saját API-keretét ez nem terheli.
 */
object TeamLogoResolver {

    private const val PREFS = "tippscores_team_logos"
    private const val BASE = "https://www.thesportsdb.com/api/v1/json/123/searchteams.php?t="
    private const val FOUND_TTL_MS = 60L * 24 * 60 * 60 * 1000
    private const val MISS_TTL_MS = 3L * 24 * 60 * 60 * 1000
    private const val MIN_GAP_MS = 2200L

    private val memory = ConcurrentHashMap<String, String>()
    private val mutex = Mutex()
    private var nextAllowedAt = 0L

    private val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(8, TimeUnit.SECONDS)
            .build()
    }

    /**
     * A mentett eredmény: URL, "" (nincs ilyen logó, nem érdemes újra próbálni) vagy null (még nem tudjuk).
     */
    private fun keyOf(name: String, country: String?): String {
        val n = JsonX.norm(name)
        val c = countryEnglish(country)
        return if (c.isEmpty()) n else "$n@$c"
    }

    /** A bajnokság országa angolul, normalizálva (a magyar nevet visszafordítjuk). */
    private fun countryEnglish(country: String?): String {
        val raw = country?.trim().orEmpty()
        if (raw.isEmpty()) return ""
        val english = com.example.tippscores.data.localization.CountryLocalizer.englishName(raw) ?: raw
        return JsonX.norm(english)
    }

    fun cached(context: Context, name: String, country: String? = null): String? {
        val key = keyOf(name, country)
        if (JsonX.norm(name).length < 3) return ""
        memory[key]?.let { return it }

        val raw = prefs(context).getString(key, null) ?: return null
        val at = raw.substringAfterLast('|', "").toLongOrNull() ?: return null
        val url = raw.substringBeforeLast('|')
        val ttl = if (url.isEmpty()) MISS_TTL_MS else FOUND_TTL_MS
        if (System.currentTimeMillis() - at > ttl) return null

        memory[key] = url
        return url
    }

    /** Megkeresi a csapat logóját (hálózat, lassú: korlátozott ütemben). null = most nem sikerült. */
    suspend fun resolve(context: Context, name: String, country: String? = null): String? {
        cached(context, name, country)?.let { return it }
        val key = keyOf(name, country)
        if (JsonX.norm(name).length < 3) return ""
        val countryKey = countryEnglish(country)

        return mutex.withLock {
            cached(context, name, country)?.let { return@withLock it }

            val wait = nextAllowedAt - System.currentTimeMillis()
            if (wait > 0) delay(wait)
            nextAllowedAt = System.currentTimeMillis() + MIN_GAP_MS

            var url = ""
            for ((index, query) in queryVariants(name).withIndex()) {
                if (index > 0) {
                    val gap = nextAllowedAt - System.currentTimeMillis()
                    if (gap > 0) delay(gap)
                    nextAllowedAt = System.currentTimeMillis() + MIN_GAP_MS
                }
                val body = try {
                    withContext(Dispatchers.IO) { fetch(query) }
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (e: Exception) {
                    AppLog.warn("TeamLogoResolver", e)
                    null
                } ?: return@withLock null

                url = pick(body, JsonX.norm(query), countryKey)
                if (url.isNotEmpty()) break
            }
            store(context, key, url)
            url
        }
    }

    private fun fetch(name: String): String? {
        val request = Request.Builder()
            .url(BASE + URLEncoder.encode(name.trim(), "UTF-8"))
            .header("User-Agent", "tippscores")
            .build()
        return try {
            client.newCall(request).execute().use { response ->
                if (response.code == 429) {
                    // Túl sok kérés: egy percet várunk, és most nem mentünk semmit.
                    nextAllowedAt = System.currentTimeMillis() + 60_000L
                    null
                } else if (!response.isSuccessful) {
                    null
                } else {
                    response.body?.string()
                }
            }
        } catch (_: IOException) {
            null
        }
    }

    /** Az eredeti név, majd a rövidítések (Utd, Atl., Man, St) kibontott változata. */
    private fun queryVariants(name: String): List<String> {
        val expanded = name.trim()
            .replace(Regex("(?i)\\butd\\b\\.?"), "United")
            .replace(Regex("(?i)\\batl\\.?(?=\\s)"), "Atletico")
            .replace(Regex("(?i)^man\\.?\\s"), "Manchester ")
            .replace(Regex("(?i)\\bst\\.?(?=\\s)"), "Saint")
            .replace(Regex("(?i)\\bfc\\b|\\bcf\\b"), "")
            .replace(Regex("\\s+"), " ")
            .trim()
        return if (expanded.equals(name.trim(), ignoreCase = true) || expanded.isEmpty()) {
            listOf(name)
        } else {
            listOf(name, expanded)
        }
    }

    /** A legjobban illeszkedő labdarúgó csapat jelvénye; "" ha nincs megbízható találat. */
    private fun pick(body: String, key: String, countryKey: String): String {
        val root = try {
            JsonParser().parse(body)
        } catch (e: Exception) {
            AppLog.warn("TeamLogoResolver", e)
            return ""
        }
        if (!root.isJsonObject) return ""
        val teams = root.asJsonObject.get("teams")
        if (teams == null || !teams.isJsonArray) return ""

        var bestScore = Int.MAX_VALUE
        var bestUrl = ""

        for (element in teams.asJsonArray) {
            if (!element.isJsonObject) continue
            val team = element.asJsonObject

            fun text(field: String): String {
                val v = team.get(field)
                return if (v == null || v.isJsonNull) "" else v.asString
            }

            if (text("strSport") != "Soccer") continue

            val badge = text("strBadge").ifBlank { text("strTeamBadge") }
            if (badge.isBlank()) continue

            val name = JsonX.norm(text("strTeam"))
            val alternates = text("strTeamAlternate").split(',', ';')
                .map { JsonX.norm(it) }
                .filter { it.isNotEmpty() }

            val nameScore = when {
                name == key -> 0
                key in alternates -> 1
                name.startsWith(key) -> 2
                alternates.any { it.startsWith(key) } -> 3
                name.contains(key) -> 4
                else -> continue
            }

            // Azonos nevű csapatok megkülönböztetése az ország alapján (pl. Newcastle United / Jets).
            val teamCountry = JsonX.norm(text("strCountry"))
            val countryOk = countryKey.isEmpty() || teamCountry.isEmpty() ||
                teamCountry == countryKey || teamCountry.contains(countryKey) || countryKey.contains(teamCountry)
            if (!countryOk && nameScore > 1) continue
            val score = nameScore + if (countryOk) 0 else 10

            if (score < bestScore) {
                bestScore = score
                bestUrl = sized(badge)
            }
        }
        return bestUrl
    }

    /** A kisebb (250 px) változat: gyorsabb és kevesebb adat. */
    private fun sized(url: String): String =
        if (url.endsWith(".png", true) || url.endsWith(".jpg", true)) "$url/small" else url

    private fun store(context: Context, key: String, url: String) {
        memory[key] = url
        prefs(context).edit().putString(key, url + "|" + System.currentTimeMillis()).apply()
    }

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}
