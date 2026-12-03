package com.example.tippscores.data.util

import android.content.Context
import android.net.Uri
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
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
        "tippscores_league_blocklist"
    )

    /** Az API-kulcs és a gépfüggő állapotok kimaradnak. */
    private val EXCLUDED_KEYS = setOf("statpal_key", "last_auto_scan_at", "last_value_notify_day")

    private const val VERSION = 1

    fun suggestedFileName(): String =
        "tippscores-mentes-" + SimpleDateFormat("yyyyMMdd-HHmm", Locale.US).format(Date()) + ".json"

    /** @return a mentett bejegyzések száma */
    fun export(context: Context, uri: Uri): Int {
        val app = context.applicationContext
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

        val stream = app.contentResolver.openOutputStream(uri)
            ?: throw IllegalStateException("A fájl nem írható")
        stream.use { it.write(root.toString().toByteArray(Charsets.UTF_8)) }
        return count
    }

    /** @return a visszaállított bejegyzések száma; kivételt dob, ha a fájl nem megfelelő */
    fun import(context: Context, uri: Uri): Int {
        val app = context.applicationContext
        val text = app.contentResolver.openInputStream(uri)?.use { String(it.readBytes(), Charsets.UTF_8) }
            ?: throw IllegalStateException("A fájl nem olvasható")

        val root: JsonObject = JsonParser().parse(text).asJsonObject
        if (root.get("app")?.asString != "tippscores") {
            throw IllegalArgumentException("Ez nem Tippscores mentés")
        }
        val prefsObj: JsonObject = root.get("prefs")?.takeIf { it.isJsonObject }?.asJsonObject
            ?: throw IllegalArgumentException("Hiányzó adatok a fájlban")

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
            editor.apply()
        }
        return count
    }
}
