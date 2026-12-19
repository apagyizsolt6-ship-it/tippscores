package com.example.tippscores.data.update

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import androidx.core.content.pm.PackageInfoCompat
import com.example.tippscores.data.local.ApiPreferences
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.concurrent.TimeUnit

/** A GitHub tároló, ahonnan a frissítéseket (Release-ek) olvassuk. */
object UpdateConfig {
    const val OWNER = "apagyizsolt6-ship-it"
    const val REPO = "tippscores"
}

data class UpdateInfo(
    val versionCode: Long,
    val versionName: String,
    val notes: String,
    /** A Release APK-jának API-címe (letöltéshez). */
    val assetApiUrl: String,
    val assetName: String,
    val sizeBytes: Long
)

sealed class UpdateCheckResult {
    data class Available(val info: UpdateInfo) : UpdateCheckResult()
    data class UpToDate(val currentName: String) : UpdateCheckResult()
    data class Failed(val message: String, val needsToken: Boolean = false) : UpdateCheckResult()
}

/**
 * Appon belüli frissítés: a GitHub legnagyobb sorszámú Release-ét nézi, és ha újabb verziót talál,
 * letölti az APK-t, majd elindítja a telepítést. A verziószámot a GitHub Actions
 * futásszáma adja (versionCode = futásszám), ebből tudja, mi az újabb.
 */
object UpdateChecker {

    private const val CHECK_INTERVAL_MS = 6 * 60 * 60 * 1000L

    private val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(90, TimeUnit.SECONDS)
            .followRedirects(true)
            .build()
    }

    /** A telepített verzió: (versionCode, versionName). */
    fun currentVersion(context: Context): Pair<Long, String> =
        try {
            val info = context.packageManager.getPackageInfo(context.packageName, 0)
            PackageInfoCompat.getLongVersionCode(info) to (info.versionName ?: "?")
        } catch (_: Exception) {
            0L to "?"
        }

    private fun request(url: String, token: String, accept: String): Request =
        Request.Builder()
            .url(url)
            .header("Accept", accept)
            .header("X-GitHub-Api-Version", "2022-11-28")
            .header("User-Agent", "TippScores-App")
            .apply {
                if (token.isNotBlank()) header("Authorization", "Bearer ${token.trim()}")
            }
            .build()

    /** Lekéri a legfrissebb kiadást, és összeveti a telepített verzióval. */
    suspend fun check(context: Context): UpdateCheckResult = withContext(Dispatchers.IO) {
        val appContext = context.applicationContext
        val token = ApiPreferences(appContext).githubToken
        val (currentCode, currentName) = currentVersion(appContext)

        try {
            val url = "https://api.github.com/repos/${UpdateConfig.OWNER}/${UpdateConfig.REPO}/releases?per_page=30"

            client.newCall(request(url, token, "application/vnd.github+json")).execute().use { response ->
                when {
                    response.code == 404 -> UpdateCheckResult.Failed(
                        "Nem található kiadás. Ha a tároló privát, add meg a GitHub tokent; " +
                            "ha még nem készült kiadás, várd meg az első sikeres buildet.",
                        needsToken = true
                    )

                    response.code == 401 -> UpdateCheckResult.Failed(
                        "A GitHub token érvénytelen vagy lejárt.",
                        needsToken = true
                    )

                    response.code == 403 -> UpdateCheckResult.Failed(
                        "A GitHub most nem engedi a lekérést (kérési korlát vagy jogosultság). " +
                            "Próbáld később, vagy adj meg tokent.",
                        needsToken = true
                    )

                    !response.isSuccessful -> UpdateCheckResult.Failed(
                        "A frissítés ellenőrzése nem sikerült (HTTP ${response.code})."
                    )

                    else -> parse(response.body?.string().orEmpty(), currentCode, currentName)
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            UpdateCheckResult.Failed("Nincs kapcsolat a GitHubbal: ${e.localizedMessage ?: "ismeretlen hiba"}")
        }
    }

    private fun hasApk(release: JSONObject): Boolean {
        val assets = release.optJSONArray("assets") ?: return false
        return (0 until assets.length()).any { assets.optJSONObject(it)?.optString("name").orEmpty().endsWith(".apk", ignoreCase = true) }
    }

    private fun parse(body: String, currentCode: Long, currentName: String): UpdateCheckResult {
        // Nem a GitHub „latest” jelölését követjük: az a legutoljára ELKÉSZÜLT build, és ha több fut egyszerre,
        // egy régebbi is végezhet utoljára. A legnagyobb sorszámú, telepíthető kiadás kell.
        val list = JSONArray(body)
        val json = (0 until list.length()).mapNotNull { list.optJSONObject(it) }
            .filter { !it.optBoolean("draft") && !it.optBoolean("prerelease") && hasApk(it) }
            .maxByOrNull { Regex("(\\d+)$").find(it.optString("tag_name"))?.value?.toLongOrNull() ?: 0L }
            ?: return UpdateCheckResult.Failed(
                "Nem található telepíthető kiadás. Ha még nem készült, várd meg az első sikeres buildet."
            )
        val tag = json.optString("tag_name")
        val assets = json.optJSONArray("assets")

        var apkUrl: String? = null
        var apkName: String? = null
        var apkSize = 0L

        if (assets != null) {
            for (i in 0 until assets.length()) {
                val asset = assets.optJSONObject(i) ?: continue
                val name = asset.optString("name")
                if (name.endsWith(".apk", ignoreCase = true)) {
                    apkUrl = asset.optString("url")
                    apkName = name
                    apkSize = asset.optLong("size")
                    break
                }
            }
        }

        // A verziószám a címke vagy az APK neve végén lévő szám (pl. build-42, TippScores-1.0.42.apk).
        val remoteCode =
            Regex("(\\d+)$").find(tag)?.groupValues?.get(1)?.toLongOrNull()
                ?: apkName?.let { Regex("(\\d+)\\.apk$", RegexOption.IGNORE_CASE).find(it)?.groupValues?.get(1)?.toLongOrNull() }

        return when {
            apkUrl.isNullOrBlank() || apkName == null || remoteCode == null ->
                UpdateCheckResult.Failed("A legfrissebb kiadásban nincs telepíthető APK.")

            remoteCode > currentCode -> UpdateCheckResult.Available(
                UpdateInfo(
                    versionCode = remoteCode,
                    versionName = "1.0.$remoteCode",
                    notes = json.optString("body").trim(),
                    assetApiUrl = apkUrl,
                    assetName = apkName,
                    sizeBytes = apkSize
                )
            )

            else -> UpdateCheckResult.UpToDate(currentName)
        }
    }

    /**
     * Induláskor hívott csendes ellenőrzés: legfeljebb 6 óránként, és csak akkor ad vissza
     * eredményt, ha van újabb verzió, amit a felhasználó még nem hárított el.
     */
    suspend fun checkInBackground(context: Context): UpdateInfo? {
        val prefs = ApiPreferences(context.applicationContext)
        val now = System.currentTimeMillis()

        if (now - prefs.lastUpdateCheck < CHECK_INTERVAL_MS) return null
        prefs.lastUpdateCheck = now

        val result = check(context)
        return if (result is UpdateCheckResult.Available &&
            result.info.versionCode != prefs.dismissedUpdateCode
        ) {
            result.info
        } else {
            null
        }
    }

    /** "Később" gomb: ezt a verziót nem ajánljuk fel újra automatikusan. */
    fun markDismissed(context: Context, versionCode: Long) {
        ApiPreferences(context.applicationContext).dismissedUpdateCode = versionCode
    }

    /** Letölti az APK-t a cache/updates mappába, folyamatjelzéssel (0.0 - 1.0). */
    suspend fun download(
        context: Context,
        info: UpdateInfo,
        onProgress: (Float) -> Unit
    ): File = withContext(Dispatchers.IO) {
        val appContext = context.applicationContext
        val token = ApiPreferences(appContext).githubToken

        val dir = File(appContext.cacheDir, "updates")
        dir.deleteRecursively()
        dir.mkdirs()
        val target = File(dir, "TippScores-${info.versionCode}.apk")

        client.newCall(request(info.assetApiUrl, token, "application/octet-stream")).execute().use { response ->
            if (!response.isSuccessful) {
                throw IllegalStateException("A letöltés nem sikerült (HTTP ${response.code}).")
            }
            val body = response.body ?: throw IllegalStateException("Üres válasz a letöltésnél.")
            val total = body.contentLength().takeIf { it > 0 } ?: info.sizeBytes

            body.byteStream().use { input ->
                target.outputStream().use { output ->
                    val buffer = ByteArray(64 * 1024)
                    var done = 0L
                    while (true) {
                        val read = input.read(buffer)
                        if (read < 0) break
                        output.write(buffer, 0, read)
                        done += read
                        if (total > 0) onProgress((done.toFloat() / total).coerceIn(0f, 1f))
                    }
                }
            }
        }

        if (target.length() < 100_000) {
            throw IllegalStateException("A letöltött fájl hibás vagy hiányos.")
        }

        // Ellenőrzés: tényleg ennek az appnak az újabb verziója-e.
        val archive = appContext.packageManager.getPackageArchiveInfo(target.absolutePath, 0)
        if (archive == null || archive.packageName != appContext.packageName) {
            target.delete()
            throw IllegalStateException("A letöltött fájl nem a TippScores telepítőcsomagja.")
        }

        onProgress(1f)
        target
    }

    // ------------------------------------------------------------
    // Telepítés
    // ------------------------------------------------------------

    /** Android 8+ : az appnak engedélyeznie kell az "ismeretlen forrásból" telepítést. */
    fun canInstall(context: Context): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.O ||
            context.packageManager.canRequestPackageInstalls()

    fun openInstallPermissionSettings(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.startActivity(
                Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }
    }

    /** Elindítja a rendszer telepítőjét a letöltött APK-val. */
    fun install(context: Context, apk: File) {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", apk)
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }
}
