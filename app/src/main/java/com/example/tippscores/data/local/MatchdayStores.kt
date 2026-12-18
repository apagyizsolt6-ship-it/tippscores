package com.example.tippscores.data.local

import android.content.Context
import com.example.tippscores.domain.AlbumCard
import com.example.tippscores.domain.CupData
import com.google.gson.Gson
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Az Esti műsor kijelölt meccsei; másnap magától kiürül. */
class EveningStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("tippscores_evening", Context.MODE_PRIVATE)

    private fun today() = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())

    fun ids(): Set<String> =
        if (prefs.getString("day", null) == today()) prefs.getStringSet("ids", null).orEmpty().toSet() else emptySet()

    fun save(ids: Set<String>) {
        prefs.edit().putString("day", today()).putStringSet("ids", ids).apply()
    }
}

/** A családi tippbajnokság ezen a telefonon. */
class CupStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("tippscores_cup", Context.MODE_PRIVATE)

    var me: String
        get() = prefs.getString("me", null).orEmpty()
        set(value) = prefs.edit().putString("me", value.trim()).apply()

    fun data(): CupData = try {
        prefs.getString("data", null)?.let { Gson().fromJson(it, CupData::class.java) } ?: CupData()
    } catch (e: Exception) {
        AppLog.warn("CupStore", e)
        CupData()
    }

    fun save(data: CupData) {
        prefs.edit().putString("data", Gson().toJson(data)).apply()
    }
}

/** A Meccsalbum kártyái, meccsenként külön kulcson. */
class AlbumStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("tippscores_album", Context.MODE_PRIVATE)
    private val gson = Gson()

    fun get(key: String): AlbumCard? = parse(prefs.getString(key, null))

    fun put(card: AlbumCard) {
        prefs.edit().putString(card.key, gson.toJson(card)).apply()
    }

    /** Minden kártya, a legfrissebb elöl; amit csak pár percig néztél, két nap után kikerül. */
    fun all(): List<AlbumCard> {
        val limit = System.currentTimeMillis() - 2L * 24 * 3600 * 1000
        val cards = prefs.all.values.mapNotNull { parse(it as? String) }
        val old = cards.filter { it.tier == null && it.at < limit }
        if (old.isNotEmpty()) {
            val edit = prefs.edit()
            old.forEach { edit.remove(it.key) }
            edit.apply()
        }
        return (cards - old.toSet()).sortedByDescending { it.at }
    }

    private fun parse(raw: String?): AlbumCard? = try {
        raw?.let { gson.fromJson(it, AlbumCard::class.java) }
    } catch (e: Exception) {
        AppLog.warn("AlbumStore", e)
        null
    }
}
