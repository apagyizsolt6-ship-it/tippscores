package com.example.tippscores.data.remote

import com.example.tippscores.data.local.AppLog
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.setValue
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

/**
 * A StatPal napi feed "updated" időbélyege (UTC). Ha ez régi, a hiba a szolgáltatónál van,
 * nem az appban: erről a főképernyő figyelmeztet.
 */
object FeedStatus {

    /** A feed utolsó frissítése epoch ms-ben (0 = ismeretlen). */
    var updatedAtMillis by mutableLongStateOf(0L)

    fun record(rawUpdated: String?) {
        val parsed = parse(rawUpdated) ?: return
        updatedAtMillis = parsed
    }

    fun parseTime(raw: String?): Long? = parse(raw)

    private fun parse(raw: String?): Long? {
        val text = raw?.trim().orEmpty()
        if (text.isEmpty()) return null
        text.toLongOrNull()?.let { return if (it < 10_000_000_000L) it * 1000 else it }
        for (pattern in listOf("dd.MM.yyyy HH:mm:ss", "dd.MM.yyyy HH:mm", "yyyy-MM-dd HH:mm:ss")) {
            try {
                val f = SimpleDateFormat(pattern, Locale.US)
                f.timeZone = TimeZone.getTimeZone("UTC")
                f.isLenient = false
                return f.parse(text)?.time
            } catch (e: Exception) {
                AppLog.warn("FeedStatus", e)
            }
        }
        return null
    }
}
