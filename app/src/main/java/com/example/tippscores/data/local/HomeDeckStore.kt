package com.example.tippscores.data.local

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** A saját kezdőlap egy kártyája: típus és méret (0 kicsi, 1 közepes, 2 nagy). */
data class DeckItem(val type: String, val size: Int = 1)

/** A saját kezdőlap (kártyák sorrendje és mérete) tárolása. */
object HomeDeckStore {
    private const val PREFS = "tippscores_homedeck"
    private const val KEY_CARDS = "cards"
    private const val KEY_COLLAPSED = "collapsed"

    const val FORYOU = "FORYOU"
    const val LIVE = "LIVE"
    const val BOMB = "BOMB"
    const val SLIPS = "SLIPS"
    const val BALANCE = "BALANCE"
    const val FAV = "FAV"
    const val NEXT = "NEXT"
    const val SAFE = "SAFE"
    const val PATTERNS = "PATTERNS"

    val ALL = listOf(FORYOU, LIVE, BOMB, SLIPS, BALANCE, FAV, NEXT, SAFE, PATTERNS)

    /** Kész elrendezések. */
    val PRESETS: List<Pair<String, List<DeckItem>>> = listOf(
        "🎯 Tippelő" to listOf(DeckItem(BOMB, 1), DeckItem(SAFE, 1), DeckItem(SLIPS, 1), DeckItem(PATTERNS, 0)),
        "📺 Meccsnéző" to listOf(DeckItem(LIVE, 2), DeckItem(FAV, 1), DeckItem(NEXT, 0)),
        "✨ Minimál" to listOf(DeckItem(FORYOU, 0), DeckItem(SLIPS, 0))
    )
    private val DEFAULT = listOf(DeckItem(FORYOU, 1), DeckItem(LIVE, 0), DeckItem(BOMB, 0))

    val cards = mutableStateListOf<DeckItem>()
    var collapsed by mutableStateOf(false)
        private set
    private var loaded = false

    fun load(context: Context) {
        if (loaded) return
        loaded = true
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val raw = p.getString(KEY_CARDS, null)
        val list = raw?.split(",")?.mapNotNull { part ->
            val bits = part.split(":")
            val t = bits.getOrNull(0)?.takeIf { it in ALL } ?: return@mapNotNull null
            DeckItem(t, bits.getOrNull(1)?.toIntOrNull()?.coerceIn(0, 2) ?: 1)
        } ?: DEFAULT
        cards.clear(); cards.addAll(list)
        collapsed = p.getBoolean(KEY_COLLAPSED, false)
    }

    private fun save(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(KEY_CARDS, cards.joinToString(",") { "${it.type}:${it.size}" })
            .putBoolean(KEY_COLLAPSED, collapsed).apply()
    }

    fun set(context: Context, list: List<DeckItem>) { cards.clear(); cards.addAll(list.distinctBy { it.type }); save(context) }
    fun add(context: Context, type: String) { if (cards.none { it.type == type }) { cards.add(DeckItem(type, 1)); save(context) } }
    fun remove(context: Context, type: String) { cards.removeAll { it.type == type }; save(context) }
    fun resize(context: Context, type: String, size: Int) {
        val i = cards.indexOfFirst { it.type == type }
        if (i >= 0) { cards[i] = cards[i].copy(size = size); save(context) }
    }
    fun move(context: Context, from: Int, to: Int) {
        if (from !in cards.indices || to !in cards.indices || from == to) return
        val item = cards.removeAt(from); cards.add(to, item); save(context)
    }
    fun toggleCollapsed(context: Context) { collapsed = !collapsed; save(context) }
}
