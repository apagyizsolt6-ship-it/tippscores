package com.example.tippscores.data.local

import android.content.Context
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken

/** Egy bankroll-mozgás: pozitív összeg = befizetés, negatív = kivét. */
data class BankrollTx(
    val id: String,
    val at: Long,
    val amount: Int,
    val note: String = ""
) {
    val isDeposit: Boolean get() = amount >= 0
}

/**
 * Befizetések és kivétek naplója. A keret = induló keret + a mozgások egyenlege + a szelvények
 * eredménye − a nyitott tétek, így a Kelly-tét és a limitek a valós pénzzel számolnak.
 */
object BankrollTxStore {

    const val PREFS = "tippscores_bankroll_tx"
    private const val KEY = "tx"
    private const val MAX = 200

    private val gson = Gson()

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** Újabbak elöl. A régi vagy sérült adat nem dob kivételt. */
    fun all(context: Context): List<BankrollTx> {
        val raw = prefs(context).getString(KEY, null) ?: return emptyList()
        return try {
            val list: List<BankrollTx?>? = gson.fromJson(raw, object : TypeToken<List<BankrollTx?>>() {}.type)
            list.orEmpty().filterNotNull().map { it.copy(note = (it.note as String?).orEmpty()) }
                .sortedByDescending { it.at }
        } catch (_: Exception) {
            emptyList()
        }
    }

    /** A befizetések és kivétek egyenlege. */
    fun net(context: Context): Int = all(context).sumOf { it.amount }

    fun deposits(list: List<BankrollTx>): Int = list.filter { it.amount > 0 }.sumOf { it.amount }

    fun withdrawals(list: List<BankrollTx>): Int = -list.filter { it.amount < 0 }.sumOf { it.amount }

    /** @param amount pozitív = befizetés, negatív = kivét; 0 nem kerül mentésre */
    fun add(context: Context, amount: Int, note: String, at: Long = System.currentTimeMillis()) {
        if (amount == 0) return
        val tx = BankrollTx(
            id = "tx-$at-${amount}",
            at = at,
            amount = amount,
            note = note.trim().take(40)
        )
        write(context, listOf(tx) + all(context))
    }

    fun remove(context: Context, id: String) {
        write(context, all(context).filterNot { it.id == id })
    }

    /** A törölt mozgás visszarakása (a „Visszavonás” gombhoz). */
    fun restore(context: Context, tx: BankrollTx) {
        val current = all(context)
        if (current.any { it.id == tx.id }) return
        write(context, current + tx)
    }

    private fun write(context: Context, list: List<BankrollTx>) {
        prefs(context).edit().putString(KEY, gson.toJson(list.sortedByDescending { it.at }.take(MAX))).apply()
    }
}
