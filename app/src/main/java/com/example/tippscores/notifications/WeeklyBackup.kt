package com.example.tippscores.notifications

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import com.example.tippscores.data.local.ApiPreferences
import com.example.tippscores.data.util.BackupManager
import java.io.File

/**
 * Heti mentési emlékeztető: legfeljebb hetente egyszer elkészíti az adatmentés fájlt a cache/shared
 * mappába, és értesítést küld, amelyre koppintva megnyílik a megosztás menü (Drive, e-mail stb.).
 */
object WeeklyBackup {

    const val NOTIFICATION_ID = 9840
    private const val WEEK_MS = 7L * 24 * 60 * 60 * 1000

    fun run(context: Context) {
        val app = context.applicationContext
        val prefs = ApiPreferences(app)
        if (!prefs.weeklyBackupNotify) return
        // Csendes órákban nem készül mentés: a következő futáskor pótolja
        if (com.example.tippscores.data.local.QuietHours.mutes(app, goal = false)) return

        val now = System.currentTimeMillis()
        // Az első bekapcsolásnál rögtön készül egy mentés, utána hetente
        if (prefs.lastWeeklyBackupAt != 0L && now - prefs.lastWeeklyBackupAt < WEEK_MS) return

        val dir = File(app.cacheDir, "shared")
        if (!dir.exists()) dir.mkdirs()
        // A régi automatikus mentések törlése
        dir.listFiles()?.filter { it.name.startsWith("tippscores-mentes-") }?.forEach { it.delete() }

        val file = File(dir, BackupManager.suggestedFileName())
        val count = BackupManager.export(app, Uri.fromFile(file))
        prefs.lastWeeklyBackupAt = now

        val uri = FileProvider.getUriForFile(app, app.packageName + ".fileprovider", file)
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "application/json"
            putExtra(Intent.EXTRA_STREAM, uri)
            clipData = ClipData.newRawUri("", uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val chooser = Intent.createChooser(send, "Heti mentés elmentése")
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)

        NotificationHelper.showWithIntent(
            app,
            NOTIFICATION_ID,
            "💾 Elkészült a heti mentés",
            "$count adat mentve (az API-kulcs nélkül). Koppints, és mentsd el a megosztás menüvel, " +
                "pl. Drive-ra vagy e-mailbe, hogy telefoncserénél ne vesszen el semmi.",
            chooser
        )
    }
}
