package com.example.tippscores.data.util

import android.content.Context
import android.net.Uri
import com.example.tippscores.data.local.Slip
import com.example.tippscores.data.local.SlipImages
import com.example.tippscores.data.local.SlipStatus
import com.google.gson.Gson
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.google.gson.reflect.TypeToken
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Adatmentés és -visszaállítás: a tippek, szelvények, jóslat-napló, modell-kalibráció,
 * szűrők, bankroll-beállítások stb. egyetlen JSON fájlba. Az API-kulcs NEM kerül a fájlba,
 * és visszaállításkor a telefon saját kulcsa megmarad.
 */
object BackupManager {

    private val PREF_FILES = listOf(
        "api_settings",
        "tippscores_tips",
        "tippscores_follow",
        "tippscores_league_alerts",
        "tippscores_advisor",
        "tippscores_slips",
        "tippscores_prediction_log",
        "tippscores_model_calibration",
        "tippscores_odds_history",
        "tippscores_pressure",
        "tippscores_odds_alerts",
        "tippscores_pinned",
        "tippscores_value_filter",
        "tippscores_value_log",
        "tippscores_scan_config",
        "tippscores_bankroll",
        "tippscores_calibration_log",
        "tippscores_suggestion_log",
        "tippscores_slip_templates",
        "tippscores_builder_combos",
        "tippscores_league_blocklist",
        "tippscores_match_notes",
        "tippscores_value_filter_views",
        "tippscores_bankroll_tx",
        "tippscores_monthly_goal",
        "tippscores_quiet_hours",
        "tippscores_bookmaker",
        "tippscores_list_view",
        "tippscores_list_views",
        "tippscores_bot",
        "tippscores_paper",
        // Később hozzáadott beállítások: csapatnév-átírások, felület, gyors tét, irányítópult
        "tippscores_team_names",
        "tippscores_quick_stake",
        "tippscores_dashboard",
        "tippscores_ui",
        "tippscores_slip_ui",
        "tippscores_strong_alerts",
        // Megjelenés (rejtett elemek, saját nézetek) és az utoljára használt szorzók
        "tippscores_ui_layout",
        "tippscores_recent_odds",
        // Meccsest: családi tippbajnokság és Meccsalbum
        "tippscores_cup",
        "tippscores_album",
        "tippscores_evening",
        // Fibonacci-sorozatok, mentett szelvények, kézzel beírt szorzók, napi tippek naplója
        "tippscores_fib",
        "tippscores_saved_slips",
        "tippscores_manual_odds",
        "tippscores_dailytips",
        // Kinézet és élő nézet
        "tippscores_card_home",
        "tippscores_tab_order",
        "tippscores_slip_card_style",
        "tippscores_slip_header_color",
        "tippscores_team_skin",
        "tippscores_pitch_style",
        "tippscores_live_comfort",
        "tippscores_goal_blast",
        "tippscores_shared_warning",
        // Amit a beolvasó megtanult, az emlékeztetők, a szorzófigyelő és a csapatok címerszínei
        "tippscores_scan_learn",
        "tippscores_reminders",
        "tippscores_tm_watch",
        "tippscores_team_tints"
    )

    /** Az API-kulcs és a gépfüggő állapotok kimaradnak. */
    private val EXCLUDED_KEYS = setOf("statpal_key", "oddsapiio_key", "last_auto_scan_at", "last_value_notify_day")

    private const val VERSION = 1

    fun suggestedFileName(): String =
        "tippscores-mentes-" + SimpleDateFormat("yyyyMMdd-HHmm", Locale.US).format(Date()) + ".json"

    /** A mentés tartalma JSON-ban és a bejegyzések száma. */
    private fun buildJson(app: Context): Pair<JsonObject, Int> {
        val root = JsonObject()
        root.addProperty("app", "tippscores")
        root.addProperty("version", VERSION)
        root.addProperty("exportedAt", System.currentTimeMillis())

        val prefsObj = JsonObject()
        var count = 0

        PREF_FILES.forEach { name ->
            val prefs = app.getSharedPreferences(name, Context.MODE_PRIVATE)
            val fileObj = JsonObject()
            prefs.all.forEach { (key, value) ->
                if (name == "api_settings" && key in EXCLUDED_KEYS) return@forEach
                val entry = JsonObject()
                when (value) {
                    is String -> { entry.addProperty("t", "s"); entry.addProperty("v", value) }
                    is Int -> { entry.addProperty("t", "i"); entry.addProperty("v", value) }
                    is Long -> { entry.addProperty("t", "l"); entry.addProperty("v", value) }
                    is Float -> { entry.addProperty("t", "f"); entry.addProperty("v", value) }
                    is Boolean -> { entry.addProperty("t", "b"); entry.addProperty("v", value) }
                    is Set<*> -> {
                        entry.addProperty("t", "ss")
                        val arr = JsonArray()
                        value.forEach { arr.add(it.toString()) }
                        entry.add("v", arr)
                    }
                    else -> return@forEach
                }
                fileObj.add(key, entry)
                count++
            }
            prefsObj.add(name, fileObj)
        }
        root.add("prefs", prefsObj)
        return root to count
    }

    /** Ennyi képadat fér egy mentésbe; a legújabb szelvények képei az elsők. */
    private const val IMAGE_LIMIT = 24_000_000L

    /** @return a mentett bejegyzések száma */
    fun export(context: Context, uri: Uri): Int {
        val app = context.applicationContext
        val (root, count) = buildJson(app)
        val images = JsonObject()
        var room = IMAGE_LIMIT
        SlipImages.all(app).forEach { f ->
            if (f.length() <= room) {
                room -= f.length()
                images.addProperty(f.name, android.util.Base64.encodeToString(f.readBytes(), android.util.Base64.NO_WRAP))
            }
        }
        root.add("images", images)
        val stream = app.contentResolver.openOutputStream(uri)
            ?: throw IllegalStateException("A fájl nem írható")
        // Közvetlenül a fájlba ír, hogy a képek ne foglaljanak kétszer helyet a memóriában
        stream.bufferedWriter(Charsets.UTF_8).use { Gson().toJson(root, it) }
        return count
    }

    // ------------------------------------------------------------------
    // Visszaállítás előnézete
    // ------------------------------------------------------------------

    /** Egy mentés (vagy a mostani állapot) tartalmának összefoglalója. */
    data class BackupPreview(
        val exportedAt: Long,
        val entries: Int,
        val slips: Int,
        val openSlips: Int,
        val tips: Int,
        val valueLogEntries: Int,
        val bankrollTx: Int
    )

    private fun parseRoot(text: String): JsonObject {
        val root: JsonObject = JsonParser().parse(text).asJsonObject
        if (root.get("app")?.asString != "tippscores") {
            throw IllegalArgumentException("Ez nem Tippscores mentés")
        }
        return root
    }

    private fun prefsOf(root: JsonObject): JsonObject =
        root.get("prefs")?.takeIf { it.isJsonObject }?.asJsonObject
            ?: throw IllegalArgumentException("Hiányzó adatok a fájlban")

    /** Egy mentett SharedPreferences-fájlból a megadott String-kulcs értéke. */
    private fun storedString(prefsObj: JsonObject, file: String, key: String): String? =
        prefsObj.get(file)?.takeIf { it.isJsonObject }?.asJsonObject
            ?.get(key)?.takeIf { it.isJsonObject }?.asJsonObject
            ?.get("v")?.takeIf { it.isJsonPrimitive }?.asString

    private fun arraySize(json: String?): Int =
        try {
            if (json == null) 0 else JsonParser().parse(json).asJsonArray.size()
        } catch (_: Exception) {
            0
        }

    private fun slipCounts(json: String?): Pair<Int, Int> =
        try {
            if (json == null) {
                0 to 0
            } else {
                val list: List<Slip?>? = Gson().fromJson(json, object : TypeToken<List<Slip?>>() {}.type)
                val slips = list.orEmpty().filterNotNull()
                // A régi mentésekből hiányozhatnak mezők: a hibás szelvényt nyitottnak nem számoljuk
                slips.size to slips.count { s ->
                    try {
                        s.status == SlipStatus.OPEN
                    } catch (_: Exception) {
                        false
                    }
                }
            }
        } catch (_: Exception) {
            0 to 0
        }

    private fun previewOf(root: JsonObject): BackupPreview {
        val prefsObj = prefsOf(root)
        var entries = 0
        PREF_FILES.forEach { name ->
            prefsObj.get(name)?.takeIf { it.isJsonObject }?.asJsonObject?.let { entries += it.entrySet().size }
        }
        val (slipCount, openCount) = slipCounts(storedString(prefsObj, "tippscores_slips", "slips"))
        return BackupPreview(
            exportedAt = root.get("exportedAt")?.takeIf { it.isJsonPrimitive }?.asLong ?: 0L,
            entries = entries,
            slips = slipCount,
            openSlips = openCount,
            tips = arraySize(storedString(prefsObj, "tippscores_tips", "tips")),
            valueLogEntries = arraySize(storedString(prefsObj, "tippscores_value_log", "entries")),
            bankrollTx = arraySize(storedString(prefsObj, "tippscores_bankroll_tx", "tx"))
        )
    }

    /** A kiválasztott fájl tartalma, semmi nem íródik át. Kivételt dob, ha a fájl nem megfelelő. */
    fun preview(context: Context, uri: Uri): BackupPreview {
        val text = context.applicationContext.contentResolver.openInputStream(uri)
            ?.use { String(it.readBytes(), Charsets.UTF_8) }
            ?: throw IllegalStateException("A fájl nem olvasható")
        return previewOf(parseRoot(text))
    }

    /** A telefonon most lévő adatok összefoglalója (az összehasonlításhoz). */
    fun previewCurrent(context: Context): BackupPreview = previewOf(buildJson(context.applicationContext).first)

    // ------------------------------------------------------------------
    // Pillanatkép a visszaállítás előtt és visszavonás
    // ------------------------------------------------------------------

    private fun snapshotFile(app: Context) = File(app.filesDir, "pre-restore-snapshot.json")

    /** Mikor készült a legutóbbi pillanatkép; null, ha nincs. */
    fun snapshotTime(context: Context): Long? {
        val f = snapshotFile(context.applicationContext)
        return if (f.exists() && f.length() > 0) f.lastModified() else null
    }

    private fun writeSnapshot(app: Context) {
        val (root, _) = buildJson(app)
        snapshotFile(app).writeText(root.toString(), Charsets.UTF_8)
    }

    /** Visszaállítja a legutóbbi visszaállítás előtti állapotot. @return a visszaállított bejegyzések száma */
    fun undoLastRestore(context: Context): Int {
        val app = context.applicationContext
        val f = snapshotFile(app)
        if (!f.exists() || f.length() == 0L) throw IllegalStateException("Nincs visszaállítható pillanatkép")
        val count = applyJson(app, parseRoot(f.readText(Charsets.UTF_8)))
        f.delete()
        return count
    }

    /**
     * Visszaállítás a fájlból. Előtte automatikusan pillanatkép készül a mostani adatokról,
     * amelyhez az [undoLastRestore] visszatér.
     * @return a visszaállított bejegyzések száma; kivételt dob, ha a fájl nem megfelelő
     */
    fun import(context: Context, uri: Uri): Int {
        val app = context.applicationContext
        val text = app.contentResolver.openInputStream(uri)?.use { String(it.readBytes(), Charsets.UTF_8) }
            ?: throw IllegalStateException("A fájl nem olvasható")

        val root = parseRoot(text)
        prefsOf(root) // érvényesség ellenőrzése még a pillanatkép előtt
        writeSnapshot(app)
        return applyJson(app, root)
    }

    private fun applyJson(app: Context, root: JsonObject): Int {
        val prefsObj = prefsOf(root)

        var count = 0
        for (name in PREF_FILES) {
            val fileObj: JsonObject = prefsObj.get(name)?.takeIf { it.isJsonObject }?.asJsonObject ?: continue
            val prefs = app.getSharedPreferences(name, Context.MODE_PRIVATE)
            val editor = prefs.edit()

            // A mentett fájl felülírja a meglévő adatokat (az API-kulcs és a gépfüggő kulcsok kivételével)
            prefs.all.keys
                .filter { !(name == "api_settings" && it in EXCLUDED_KEYS) }
                .forEach { editor.remove(it) }

            for (mapEntry in fileObj.entrySet()) {
                val key: String = mapEntry.key
                if (name == "api_settings" && key in EXCLUDED_KEYS) continue
                val entry: JsonObject = mapEntry.value.asJsonObject
                val v = entry.get("v")
                when (entry.get("t")?.asString) {
                    "s" -> editor.putString(key, v.asString)
                    "i" -> editor.putInt(key, v.asInt)
                    "l" -> editor.putLong(key, v.asLong)
                    "f" -> editor.putFloat(key, v.asFloat)
                    "b" -> editor.putBoolean(key, v.asBoolean)
                    "ss" -> editor.putStringSet(key, v.asJsonArray.map { e -> e.asString }.toSet())
                    else -> continue
                }
                count++
            }
            // A szelvényeknél a mentésé az utolsó szó, a régi biztonsági másolat már nem érvényes
            if (name == "tippscores_slips") com.example.tippscores.data.local.SlipCopy.clear(app)
            editor.apply()
        }
        root.get("images")?.takeIf { it.isJsonObject }?.asJsonObject?.entrySet()?.forEach { (name, v) ->
            try {
                SlipImages.put(app, name, android.util.Base64.decode(v.asString, android.util.Base64.NO_WRAP))
            } catch (e: Exception) {
                com.example.tippscores.data.local.AppLog.warn("BackupManager", e)
            }
        }
        com.example.tippscores.notifications.ReminderScheduler.restoreAfterBoot(app)
        return count
    }
}
