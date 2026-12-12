package com.example.tippscores.data.local

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.Context
import android.os.Build
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Összeomlás- és ANR-napló: az utolsó néhány hibát az app maga menti, így a Beállítások → Diagnosztika
 * alatt egy gombbal megosztható (nem kell a rendszer „Visszajelzés küldése" képernyőjét fényképezni).
 */
object CrashLog {

    private const val PREFS = "crash_log"
    private const val KEY = "entries"
    private const val KEY_ANR_SEEN = "anr_seen_at"
    private const val SEPARATOR = "\n␞\n"
    private const val MAX_ENTRIES = 6
    private const val MAX_CHARS = 7000

    /** Az alapértelmezett kezeletlen-kivétel kezelő elé áll: előbb menti a hibát, aztán továbbadja a rendszernek. */
    fun install(context: Context) {
        val app = context.applicationContext
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            try {
                add(app, "Összeomlás", thread.name, format(error))
            } catch (_: Throwable) {
            }
            previous?.uncaughtException(thread, error)
        }
        try {
            recordAnrs(app)
        } catch (_: Throwable) {
        }
    }

    /** A memóriahelyzet egy sorban: használt / maximum (MB) és a legnagyobb gyorsítótárak. */
    fun memoryLine(): String = try {
        val rt = Runtime.getRuntime()
        val usedMb = (rt.totalMemory() - rt.freeMemory()) / 1_048_576
        val maxMb = rt.maxMemory() / 1_048_576
        val big = JsonMemo.sizes().take(4).joinToString(", ") { "${it.first}=${it.second / 1024}kB" }
        "Memória: $usedMb / $maxMb MB • gyorsítótár: ${big.ifEmpty { "üres" }}"
    } catch (_: Throwable) {
        "Memória: ismeretlen"
    }

    /** A kivétel és az okok szövege, a hossz korlátozásával. */
    fun format(error: Throwable): String {
        val writer = StringWriter()
        error.printStackTrace(PrintWriter(writer))
        return summary(error) + writer.toString().take(MAX_CHARS)
    }

    /** Rövid összefoglaló az elején: a legmélyebb ok és az app első érintett sora (a hosszú nyomvonal vége levágódhat). */
    private fun summary(error: Throwable): String = try {
        var root: Throwable = error
        var guard = 0
        while (root.cause != null && root.cause !== root && guard++ < 10) root = root.cause!!
        val appFrame = (listOf(error, root) + error.suppressed.toList()).flatMap { it.stackTrace.toList() }
            .firstOrNull { it.className.startsWith("com.example.tippscores") }
        "ÖSSZEFOGLALÓ: ${error.javaClass.simpleName}: ${error.message?.take(160)}\n" +
            "OK: ${root.javaClass.simpleName}: ${root.message?.take(160)}\n" +
            "APP-SOR: ${appFrame?.let { "${it.className.substringAfterLast('.')}.${it.methodName}:${it.lineNumber}" } ?: "nincs"}\n\n"
    } catch (_: Throwable) {
        ""
    }

    fun all(context: Context): List<String> {
        val raw = prefs(context).getString(KEY, null).orEmpty()
        if (raw.isEmpty()) return emptyList()
        return raw.split(SEPARATOR).filter { it.isNotBlank() }
    }

    fun clear(context: Context) {
        prefs(context).edit().remove(KEY).commit()
    }

    fun asText(context: Context): String = all(context).joinToString("\n\n————————\n\n")

    private fun add(context: Context, kind: String, thread: String, body: String) {
        val stamp = SimpleDateFormat("yyyy.MM.dd HH:mm:ss", Locale.US).format(Date())
        val entry = "[$stamp] $kind (szál: $thread, Android ${Build.VERSION.SDK_INT}, ${Build.MODEL})\n${memoryLine()}\n$body"
        val list = (listOf(entry) + all(context)).take(MAX_ENTRIES)
        // commit: az összeomló folyamat leállása előtt biztosan kiírjuk
        prefs(context).edit().putString(KEY, list.joinToString(SEPARATOR)).commit()
    }

    /** Android 11 felett a rendszer megőrzi az ANR-okat: a legutóbbiak a naplóba kerülnek (egyszer). */
    private fun recordAnrs(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager ?: return
        val seen = prefs(context).getLong(KEY_ANR_SEEN, 0L)
        var newest = seen
        val exits = am.getHistoricalProcessExitReasons(context.packageName, 0, 5)
        for (info in exits) {
            if (info.reason != ApplicationExitInfo.REASON_ANR || info.timestamp <= seen) continue
            val trace = try {
                info.traceInputStream?.bufferedReader()?.use { it.readText() }.orEmpty()
            } catch (_: Throwable) {
                ""
            }
            // Csak a főszál (main) szakasza érdekes
            val mainPart = trace.substringAfter("\"main\"", trace).take(MAX_CHARS)
            val stamp = SimpleDateFormat("yyyy.MM.dd HH:mm:ss", Locale.US).format(Date(info.timestamp))
            add(context, "ANR (nem válaszol)", "main", "Időpont: $stamp\n${info.description.orEmpty()}\n$mainPart")
            if (info.timestamp > newest) newest = info.timestamp
        }
        if (newest > seen) prefs(context).edit().putLong(KEY_ANR_SEEN, newest).apply()
    }

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}
