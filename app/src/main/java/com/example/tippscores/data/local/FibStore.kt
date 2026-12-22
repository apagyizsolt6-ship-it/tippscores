package com.example.tippscores.data.local

import android.content.Context
import com.example.tippscores.domain.FibConfig
import com.example.tippscores.domain.FibSeries
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken

/** A Fibonacci-sorozatok beállításai (SharedPreferences, JSON). */
class FibStore(context: Context) {

    private val prefs = context.applicationContext
        .getSharedPreferences("tippscores_fib", Context.MODE_PRIVATE)
    private val gson = Gson()

    fun all(): List<FibConfig> {
        val json = prefs.getString("series", null) ?: return emptyList()
        return try {
            val raw: List<FibConfig?> = gson.fromJson(json, object : TypeToken<List<FibConfig>>() {}.type)
            raw.filterNotNull().filter { it.label.isNotBlank() }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun save(list: List<FibConfig>) {
        prefs.edit().putString("series", gson.toJson(list)).apply()
    }

    fun clean(label: String): String = label.trim().trimStart('#').replace(" ", "").take(20)

    fun add(label: String, unit: Int): Boolean {
        val l = clean(label)
        if (l.isEmpty() || all().any { it.label.equals(l, true) }) return false
        save(all() + FibConfig(label = l, unit = unit.coerceIn(FibSeries.MIN_UNIT, FibSeries.MAX_UNIT)))
        if (active() == null) setActive(l)
        return true
    }

    fun update(cfg: FibConfig) {
        save(all().map { if (it.label.equals(cfg.label, true)) cfg else it })
    }

    fun setUnit(label: String, unit: Int) {
        all().firstOrNull { it.label.equals(label, true) }?.let {
            update(it.copy(unit = unit.coerceIn(FibSeries.MIN_UNIT, FibSeries.MAX_UNIT)))
        }
    }

    /** Kézi szint: a megadott szinttől számol tovább (a korábbi szelvényeket figyelmen kívül hagyja). */
    fun setLevel(label: String, level: Int) {
        val cfg = all().firstOrNull { it.label.equals(label, true) } ?: return
        val lv = level.coerceIn(1, 60).coerceAtMost(FibSeries.lastLevel(cfg))
        update(
            cfg.copy(
                overrideLevel = lv,
                overrideAt = System.currentTimeMillis(),
                overrideLoss = FibSeries.lossBeforeCfg(cfg, lv)
            )
        )
    }

    /** Számítási mód beállítása (0 klasszikus, 1 Fibo 5.5, 2 Fibo 7.5, 3 egyéni). A kézi szint törlődik. */
    fun setMode(label: String, mode: Int, extra: List<Long>? = null) {
        val cfg = all().firstOrNull { it.label.equals(label, true) } ?: return
        val m = mode.coerceIn(0, 3)
        // A Fibo 5.5 / 7.5 tábla után hozzáadott saját szintek (más módban nincs értelmük)
        val ex = if (m == 1 || m == 2) extra?.filter { it > 0L }?.take(FibSeries.MAX_CUSTOM_LEVELS - 10)?.takeIf { it.isNotEmpty() } else null
        update(cfg.copy(mode = m, extra = ex, overrideLevel = 0, overrideAt = 0L, overrideLoss = 0.0))
    }

    /** Egyéni tábla és célszorzó mentése (a mód 3 lesz). */
    fun setCustom(label: String, stakes: List<Long>, targetOdd: Double) {
        val cfg = all().firstOrNull { it.label.equals(label, true) } ?: return
        val clean = stakes.filter { it > 0L }.take(FibSeries.MAX_CUSTOM_LEVELS)
        if (clean.isEmpty()) return
        update(
            cfg.copy(
                mode = 3, custom = clean, targetOdd = targetOdd.coerceIn(0.0, 100.0),
                overrideLevel = 0, overrideAt = 0L, overrideLoss = 0.0
            )
        )
    }

    fun clearOverride(label: String) {
        all().firstOrNull { it.label.equals(label, true) }?.let {
            update(it.copy(overrideLevel = 0, overrideAt = 0L, overrideLoss = 0.0))
        }
    }

    // ---- Közös korlátok (rögzítés előtti figyelmeztetés) ----

    val LEVEL_CAPS = listOf(0, 8, 10, 12, 15)
    val EXPOSURE_CAPS = listOf(0, 10, 20, 30, 50)

    /** Fibonacci-fék: a legnagyobb tét forintban, amit az app még ajánl (0 = kikapcsolva). */
    fun brake(): Int = prefs.getInt("brake", com.example.tippscores.domain.FibBrake.DEFAULT)

    fun setBrake(value: Int) {
        prefs.edit().putInt("brake", value.coerceAtLeast(0)).apply()
    }

    /** Legnagyobb megengedett szint (0 = nincs korlát). */
    fun maxLevel(): Int = prefs.getInt("max_level", 0)

    /** Legnagyobb együttes tét a bankroll százalékában (0 = nincs korlát). */
    fun maxExposurePct(): Int = prefs.getInt("max_exposure", 0)

    fun setMaxLevel(value: Int) {
        prefs.edit().putInt("max_level", value).apply()
    }

    fun setMaxExposure(value: Int) {
        prefs.edit().putInt("max_exposure", value).apply()
    }

    fun cycleMaxLevel() {
        val i = LEVEL_CAPS.indexOf(maxLevel())
        prefs.edit().putInt("max_level", LEVEL_CAPS[(i + 1) % LEVEL_CAPS.size]).apply()
    }

    fun cycleMaxExposure() {
        val i = EXPOSURE_CAPS.indexOf(maxExposurePct())
        prefs.edit().putInt("max_exposure", EXPOSURE_CAPS[(i + 1) % EXPOSURE_CAPS.size]).apply()
    }

    /** A piaci szűrő léptetése: Bármi → G/G + 3,5 → G/G + 2,5 → Bármi. */
    fun cycleMarket(label: String) {
        val cfg = all().firstOrNull { it.label.equals(label, true) } ?: return
        val keys = FibSeries.MARKETS.map { it.first }
        val i = keys.indexOf(cfg.market ?: "")
        update(cfg.copy(market = keys[(i + 1) % keys.size]))
    }

    fun toggleSingle(label: String) {
        val cfg = all().firstOrNull { it.label.equals(label, true) } ?: return
        update(cfg.copy(maxLegs = if (cfg.maxLegs == 1) 0 else 1))
    }

    fun toggleRemind(label: String) {
        val cfg = all().firstOrNull { it.label.equals(label, true) } ?: return
        update(cfg.copy(remind = !cfg.remind))
    }

    fun remove(label: String) {
        save(all().filterNot { it.label.equals(label, true) })
        if (active().equals(label, true)) setActive(all().firstOrNull()?.label)
    }

    /** Az aktív sorozat címkéje; null = nincs aktív sorozat (a gyors szelvény nem Fibonacci). */
    fun active(): String? = prefs.getString("active", null)?.takeIf { l -> all().any { it.label.equals(l, true) } }

    fun setActive(label: String?) {
        prefs.edit().apply { if (label == null) remove("active") else putString("active", label) }.apply()
    }

    fun activeConfig(): FibConfig? = active()?.let { a -> all().firstOrNull { it.label.equals(a, true) } }

    /** A következő aktív sorozatra lép (a végén „ki”). */
    fun cycleActive() {
        val list = all()
        if (list.isEmpty()) return
        val i = list.indexOfFirst { it.label.equals(active(), true) }
        setActive(if (i < 0) list[0].label else list.getOrNull(i + 1)?.label)
    }
}
