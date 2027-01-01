package com.example.tippscores.data.local

import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import com.example.tippscores.domain.SystemBets
import android.content.Context
import com.example.tippscores.data.model.Match
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken

/** A szelvény egy tippje (egy meccs egy kimenetele a megadott szorzóval). */
data class SlipLeg(
    val matchId: String,
    val homeTeam: String,
    val awayTeam: String,
    val leagueName: String = "",
    /** A piac neve, ahogy a szorzóknál szerepel, pl. "Mérkőzés kimenetele (1X2)". */
    val market: String,
    /** A kimenetel neve, pl. "Hazai", "Több mint 2,5", "Igen". */
    val outcome: String,
    val odd: Double,
    val modelProb: Double,
    val marketProb: Double,
    /** null = még nincs eldöntve */
    val won: Boolean? = null,
    val score: String? = null,
    /** A piac összes kimenetelének szorzója a tipp idején: "Hazai=2.10;Döntetlen=3.40;Vendég=3.20". */
    val allOdds: String? = null,
    /** Kézzel felvett tipp, amelyet a modell nem tudott értékelni (nincs letöltött tabella): az esély a piacé. */
    val manual: Boolean = false,
    /** Érvénytelen (elhalasztott, törölt) meccs: a szorzó 1,00-ra áll, a láb „nyertnek” számít. */
    val voided: Boolean = false,
    /** Az érvénytelenítés előtti szorzó, hogy a művelet visszavonható legyen. */
    val originalOdd: Double? = null,
    /** Kézzel megadott végeredmény (ha a meccs adata nem érkezett meg a szolgáltatótól). */
    val manualResult: Boolean = false,
    /** Miért zárult így: „23 szabálytalanság volt, ez több mint 21,5”. A régebben lezárt lábakból hiányzik. */
    val why: String? = null
) {
    /** A piac kimenetelei és szorzói a megjelenítéshez (üres, ha nincs adat). */
    val marketOutcomes: List<Pair<String, Double>>
        get() = allOdds.orEmpty().split(";").mapNotNull { part ->
            val i = part.lastIndexOf('=')
            if (i <= 0) null else part.substring(i + 1).toDoubleOrNull()?.let { part.substring(0, i) to it }
        }

    /** Ugyanaz a tipp: egy meccs más tippel többször is lehet a szelvényen. */
    fun isSame(o: SlipLeg): Boolean = matchId == o.matchId && market == o.market && outcome == o.outcome

    /** A modell és a piac súlyozott átlaga (a modell önmagában túl magabiztos lehet). */
    val blendedProb: Double get() = 0.7 * modelProb + 0.3 * marketProb

    val label: String
        get() = when {
            market.contains("1X2") -> when (outcome) {
                "Hazai" -> "$homeTeam nyer"
                "Vendég" -> "$awayTeam nyer"
                else -> "Döntetlen"
            }
            market == com.example.tippscores.domain.BetMarkets.BUILDER ||
                market == com.example.tippscores.domain.BetMarkets.ASIAN ||
                market == com.example.tippscores.domain.BetMarkets.PART_SINGLE ||
                market == com.example.tippscores.domain.BetMarkets.DOUBLE_CHANCE ->
                com.example.tippscores.domain.BetMarkets.describe(outcome, homeTeam, awayTeam)
            else -> outcome
        }
}

enum class SlipStatus { OPEN, WON, LOST }

data class Slip(
    val id: String,
    val createdAt: Long,
    val stake: Int,
    val legs: List<SlipLeg>,
    /** A rendszerszelvény neve (pl. "Trixie"); null = hagyományos kombinált szelvény. */
    val system: String? = null,
    /** A rendszer kombinációinak méretei (pl. a Trixie [2, 3]). */
    val systemSizes: List<Int> = emptyList(),
    /** A felhasználó által adott név (pl. "Hétvégi Canadian"); null = nincs. */
    val name: String? = null,
    /** Címkék (pl. "Hétvégi", "Bomba"). */
    val tags: List<String> = emptyList(),
    /** Az iroda neve, ahol a szelvényt feladtad; null = nincs megadva. */
    val bookmaker: String? = null,
    /** Ha az irodánál idő előtt kiszálltál (cash-out), az ott kapott összeg; null = nem szálltál ki. */
    val cashOut: Double? = null,
    /** A kártya fejlécének saját színe (ARGB); null = a globális beállítás, SlipHeaderColor.SLIP_AUTO = állapotszín. */
    val headerColor: Int? = null,
    /** Rendszerszelvény bankár (fix) lábainak indexei: ezek minden kombinációban benne vannak. */
    val systemBankers: List<Int> = emptyList()
) {
    val isCashedOut: Boolean get() = cashOut != null

    /** A bankár-lábak bitmaszkja (régi mentéseknél a Gson null-t hagyhat, ezért óvatosan). */
    val bankerMask: Int
        @Suppress("USELESS_ELVIS", "SENSELESS_COMPARISON")
        get() = SystemBets.bankerMask((systemBankers as List<Int>?) ?: emptyList())

    val isSystem: Boolean get() = system != null && systemSizes.isNotEmpty()

    /** Hány fogadásból áll (hagyományos szelvénynél 1). */
    val betCount: Int get() = if (isSystem) SystemBets.countBets(legs.size, systemSizes, bankerMask) else 1

    /** Egy fogadás tétje rendszerszelvénynél. */
    val unitStake: Double get() = stake.toDouble() / betCount

    private fun systemReturn(allWin: Boolean): Double = SystemBets.payout(
        odds = legs.map { it.odd },
        won = legs.map { allWin || it.won == true },
        sizes = systemSizes,
        unitStake = unitStake,
        banker = bankerMask
    )

    /** Hagyományosnál a szorzatszorzó; rendszernél a legnagyobb kifizetés / tét (eredő szorzó). */
    val combinedOdd: Double
        get() = if (isSystem) {
            if (stake > 0) systemReturn(true) / stake else 0.0
        } else {
            legs.fold(1.0) { acc, leg -> acc * leg.odd }
        }

    val status: SlipStatus
        get() = if (cashOut != null) {
            if (cashOut >= stake - 0.5) SlipStatus.WON else SlipStatus.LOST
        } else if (isSystem) {
            when {
                legs.isEmpty() || legs.any { it.won == null } -> SlipStatus.OPEN
                systemReturn(false) >= stake - 0.5 -> SlipStatus.WON
                else -> SlipStatus.LOST
            }
        } else {
            when {
                legs.any { it.won == false } -> SlipStatus.LOST
                legs.isNotEmpty() && legs.all { it.won == true } -> SlipStatus.WON
                else -> SlipStatus.OPEN
            }
        }

    /** Visszakapott összeg: hagyományosnál csak nyertes szelvénynél; rendszernél a lezárás után a nyertes fogadások összege. */
    val payout: Double
        get() = if (cashOut != null) {
            cashOut
        } else if (isSystem) {
            if (status == SlipStatus.OPEN) 0.0 else systemReturn(false)
        } else {
            if (status == SlipStatus.WON) stake * combinedOdd else 0.0
        }

    /** Nyereség / veszteség; null, amíg nyitott. */
    val profit: Double?
        get() = if (cashOut != null) cashOut - stake else when (status) {
            SlipStatus.WON -> payout - stake
            SlipStatus.LOST -> if (isSystem) payout - stake else -stake.toDouble()
            SlipStatus.OPEN -> null
        }
}

data class SlipStats(
    val placed: Int = 0,
    val settled: Int = 0,
    val wins: Int = 0,
    val staked: Double = 0.0,
    val returned: Double = 0.0
) {
    val profit: Double get() = returned - staked
    val roiPercent: Double get() = if (staked > 0) profit / staked * 100.0 else 0.0
}

/** A készülő szelvény (piszkozat) és a leadott szelvények előzménye. */
class SlipStore(context: Context) {

    private val appContext = context.applicationContext

    private val prefs =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private val gson = Gson()

    // ---- Piszkozat ----

    fun draft(): List<SlipLeg> = read(KEY_DRAFT, object : TypeToken<List<SlipLeg>>() {}.type)

    fun isInDraft(matchId: String, market: String, outcome: String): Boolean =
        draft().any { it.matchId == matchId && it.market == market && it.outcome == outcome }

    /** Egy meccsről csak egy tipp lehet a szelvényen (az azonos meccs tippjei összefüggenek). */
    fun addToDraft(leg: SlipLeg): Boolean {
        // Tippmix-szabály: egy szelvényen legfeljebb 4 fogadáskészítős meccs lehet
        if (leg.market == com.example.tippscores.domain.BetMarkets.BUILDER &&
            builderLegsExcept(leg.matchId) >= com.example.tippscores.domain.BetMarkets.MAX_BUILDER_LEGS
        ) return false
        val list = draft().filterNot { it.matchId == leg.matchId } + leg
        prefs.edit().putString(KEY_DRAFT, gson.toJson(list)).apply()
        DraftSignal.label = String.format(java.util.Locale.US, "%.2f", leg.odd).replace('.', ',')
        DraftSignal.added++
        DraftSignal.version++
        return true
    }

    /** A piszkozatban lévő fogadáskészítős lábak száma (az adott meccs nélkül). */
    fun builderLegsExcept(matchId: String): Int =
        draft().count { it.market == com.example.tippscores.domain.BetMarkets.BUILDER && it.matchId != matchId }

    /** A készülő szelvény teljes cseréje (mentett szelvény visszatöltése szerkesztésre). */
    fun setDraft(legs: List<SlipLeg>) {
        prefs.edit().putString(KEY_DRAFT, gson.toJson(legs.map { it.copy(won = null) })).apply()
        DraftSignal.version++
    }

    fun removeFromDraft(matchId: String) {
        val list = draft().filterNot { it.matchId == matchId }
        prefs.edit().putString(KEY_DRAFT, gson.toJson(list)).apply()
        DraftSignal.version++
    }

    fun clearDraft() {
        prefs.edit().remove(KEY_DRAFT).remove(KEY_DRAFT_NAME).apply()
        DraftSignal.version++
    }

    /** A készülő szelvény neve (a rögzítéskor a leadott szelvény neve lesz). */
    fun draftName(): String = prefs.getString(KEY_DRAFT_NAME, "") ?: ""

    fun setDraftName(name: String) {
        prefs.edit().putString(KEY_DRAFT_NAME, name.take(40)).apply()
    }

    /** A piszkozatot leadott szelvénnyé alakítja. */
    fun place(
        stake: Int,
        systemName: String? = null,
        systemSizes: List<Int> = emptyList(),
        bookmaker: String? = null,
        tags: List<String> = emptyList(),
        nameOverride: String? = null,
        systemBankers: List<Int> = emptyList()
    ): Slip? {
        val legs = draft()
        if (legs.isEmpty() || stake <= 0) return null

        val slip = Slip(
            name = draftName().trim().takeIf { it.isNotEmpty() } ?: nameOverride?.takeIf { it.isNotBlank() },
            tags = tags.distinct(),
            id = "slip-${System.currentTimeMillis()}",
            createdAt = System.currentTimeMillis(),
            stake = stake,
            legs = legs,
            system = systemName?.takeIf { systemSizes.isNotEmpty() },
            systemSizes = if (systemName != null) systemSizes else emptyList(),
            bookmaker = bookmaker?.trim()?.takeIf { it.isNotEmpty() },
            systemBankers = if (systemName != null && systemSizes.isNotEmpty()) systemBankers else emptyList()
        )
        synchronized(LOCK) { writeSlips(listOf(slip) + slips()) }
        clearDraft()
        return slip
    }

    /** Kész (pl. képről beolvasott) szelvény felvétele; a készülő szelvényt nem érinti. */
    fun add(slip: Slip) = synchronized(LOCK) { writeSlips(listOf(slip) + slips()) }

    /**
     * Egy már mentett szelvény frissítése az újra beolvasottal. A neve, címkéi, színe és a mentés ideje megmarad; a nem
     * változott tippek lezárása is, ha az új beolvasás még nem tudja az eredményüket.
     */
    fun refresh(id: String, fresh: Slip) = synchronized(LOCK) { writeSlips(slips().map { old ->
        if (old.id != id) return@map old
        val legs = fresh.legs.map { n ->
            val o = old.legs.firstOrNull { it.market == n.market && it.outcome == n.outcome && (it.matchId == n.matchId || (it.homeTeam == n.homeTeam && it.awayTeam == n.awayTeam)) }
            if (o?.won == null || n.won != null) n
            else n.copy(won = o.won, score = o.score, voided = o.voided, manualResult = o.manualResult, originalOdd = if (o.originalOdd != null) n.odd else null, odd = if (o.originalOdd != null) o.odd else n.odd)
        }
        old.copy(stake = fresh.stake, legs = legs, system = fresh.system, systemSizes = fresh.systemSizes, systemBankers = fresh.systemBankers, bookmaker = old.bookmaker ?: fresh.bookmaker)
    }) }

    // ---- Leadott szelvények ----

    /**
     * A Gson a konstruktort megkerüli, ezért a régebben mentett szelvényekből hiányzó
     * mezők (systemSizes) null-ok maradnak. Itt újraépítjük őket biztonságos értékekkel.
     */
    fun slips(): List<Slip> {
        val raw: List<Slip?> = readSlips()
        return raw.filterNotNull().map { normalizeSlip(it) }
    }

    fun delete(id: String) {
        synchronized(LOCK) { writeSlips(slips().filterNot { it.id == id }) }
    }

    /** Egy meglévő szelvény cseréje (pl. a típus utólagos átállítása: kötés ↔ rendszer). */
    fun replace(slip: Slip) = synchronized(LOCK) {
        writeSlips(slips().map { if (it.id == slip.id) slip else it })
    }

    /** Törölt szelvény visszaállítása (a „Visszavonás” gombhoz); az eredeti sorrendbe kerül vissza. */
    fun restore(slip: Slip) = synchronized(LOCK) {
        val current = slips()
        if (current.any { it.id == slip.id }) return@synchronized
        synchronized(LOCK) { writeSlips((current + slip).sortedByDescending { it.createdAt }) }
    }

    /** A szelvény nevének és címkéinek mentése. */
    fun setMeta(id: String, name: String?, tags: List<String>) {
        synchronized(LOCK) { writeSlips(
            slips().map {
                if (it.id == id) it.copy(name = name?.trim()?.takeIf { n -> n.isNotEmpty() }, tags = tags.distinct())
                else it
            }
        ) }
    }

    /** A szelvény fejlécének saját színe (null = a globális beállítás). */
    fun setHeaderColor(id: String, color: Int?) {
        synchronized(LOCK) { writeSlips(slips().map { if (it.id == id) it.copy(headerColor = color) else it }) }
    }

    /** Az iroda neve a szelvényen (null vagy üres = törlés). */
    fun setBookmaker(id: String, bookmaker: String?) {
        val clean = bookmaker?.trim()?.take(24)?.takeIf { it.isNotEmpty() }
        synchronized(LOCK) { writeSlips(slips().map { if (it.id == id) it.copy(bookmaker = clean) else it }) }
    }

    /** A kiszállás rögzítése: a kapott összeg (0 is lehet); null = visszavonás, a szelvény újra nyitott. */
    fun setCashOut(id: String, amount: Double?) {
        val clean = amount?.takeIf { it >= 0.0 }
        synchronized(LOCK) { writeSlips(slips().map { if (it.id == id) it.copy(cashOut = clean) else it }) }
    }

    /**
     * Egy láb érvénytelenítése (1,00 szorzóval nyertnek számít), vagy visszaállítása a rögzített
     * szorzóra és „még nincs eldöntve” állapotra.
     */
    fun setLegVoid(id: String, matchId: String, voided: Boolean) {
        synchronized(LOCK) { writeSlips(
            slips().map { slip ->
                if (slip.id != id) return@map slip
                slip.copy(
                    legs = slip.legs.map { leg ->
                        if (leg.matchId != matchId) return@map leg
                        if (voided && !leg.voided) {
                            leg.copy(voided = true, won = true, originalOdd = leg.odd, odd = 1.0)
                        } else if (!voided && leg.voided) {
                            leg.copy(voided = false, won = null, odd = leg.originalOdd ?: leg.odd, originalOdd = null)
                        } else leg
                    }
                )
            }
        ) }
    }

    /**
     * Kézi végeredmény egy lábhoz: a megadott gólokból kiértékeli a tippet. Igaz, ha sikerült
     * (ismeretlen piacnál hamis, és semmi nem változik).
     */
    fun setLegResult(
        id: String,
        matchId: String,
        home: Int,
        away: Int,
        /** Szögletek és büntetőpontok csapatonként (csak a szöglet-/lapszámot tartalmazó lábhoz kell). */
        homeCorners: Int? = null,
        awayCorners: Int? = null,
        homeCards: Int? = null,
        awayCards: Int? = null,
        /** Félidei állás (csak félidős piachoz kell). */
        htHome: Int? = null,
        htAway: Int? = null
    ): Boolean {
        var ok = false
        val rec = if (homeCorners != null || awayCorners != null || homeCards != null || awayCards != null ||
            htHome != null || htAway != null
        ) {
            com.example.tippscores.domain.MatchStatRecord(
                matchId = matchId, homeId = "", homeName = "", awayId = "", awayName = "",
                homeCorners = homeCorners, awayCorners = awayCorners,
                // A büntetőpont a sárga mezőben (a piros 0): a képlet így pont a megadott pontot adja
                homeYellow = homeCards, awayYellow = awayCards,
                htHome = htHome, htAway = htAway
            )
        } else null
        synchronized(LOCK) { writeSlips(
            slips().map { slip ->
                if (slip.id != id) return@map slip
                slip.copy(
                    legs = slip.legs.map { leg ->
                        // Ugyanannak a meccsnek a másik, már lezárt tippjéhez nem nyúl
                        if (leg.matchId != matchId || leg.voided || (leg.won != null && !leg.manualResult)) return@map leg
                        val settled = settledLeg(leg, home, away, rec) ?: return@map leg
                        ok = true
                        settled.copy(manualResult = true)
                    }
                )
            }
        ) }
        return ok
    }

    /** A láb lezárása adat nélkül: a felhasználó mondja meg, bejött-e. Ugyanúgy visszavonható, mint a kézi végeredmény. */
    fun setLegOutcome(id: String, target: SlipLeg, won: Boolean) {
        synchronized(LOCK) { writeSlips(
            slips().map { slip ->
                if (slip.id != id) return@map slip
                slip.copy(legs = slip.legs.map { if (!it.isSame(target) || it.voided) it else it.copy(won = won, score = it.score ?: "kézzel lezárva", manualResult = true, why = null) })
            }
        ) }
    }

    /**
     * A régebbi verzió magyarázat nélkül zárt le darabszámos tippeket, néha túl korai adatból. Az elmúlt három nap ilyen tippjeit
     * egyszer újra megnyitja, hogy a pontosabb adatból zárjon; a kézzel lezártakhoz nem nyúl.
     */
    fun reopenUnexplained() {
        if (prefs.getBoolean(KEY_REOPENED, false)) return
        val since = System.currentTimeMillis() - 3 * 86_400_000L
        synchronized(LOCK) {
            val list = slips()
            val out = list.map { s ->
                if (s.isCashedOut || s.createdAt < since) s else s.copy(legs = s.legs.map { l ->
                    if (l.won != null && !l.manualResult && !l.voided && l.why == null && com.example.tippscores.domain.BetMarkets.needsStats(l.market, l.outcome)) l.copy(won = null, score = null) else l
                })
            }
            if (out != list) writeSlips(out)
            prefs.edit().putBoolean(KEY_REOPENED, true).apply()
        }
    }

    /** A kézi végeredmény visszavonása: a láb újra „még nincs eldöntve”, és a meccs adatából értékelődik ki. */
    fun clearLegResult(id: String, target: SlipLeg) {
        synchronized(LOCK) { writeSlips(
            slips().map { slip ->
                if (slip.id != id) return@map slip
                slip.copy(
                    legs = slip.legs.map { leg ->
                        if (!leg.isSame(target) || !leg.manualResult) return@map leg
                        leg.copy(won = null, score = null, manualResult = false, why = null)
                    }
                )
            }
        ) }
    }

    /** A lezárult meccsek eredményét beírja a szelvényekbe. Igaz, ha változott valami. */
    fun settleFrom(matches: List<Match>): Boolean {
        // Ami a zár alatt is kell, azt előbb betölti, hogy közben más ne várakozzon
        if (slips().any { s -> !s.isCashedOut && s.legs.any { it.won == null && com.example.tippscores.domain.BetMarkets.needsRecord(it.market, it.outcome) } }) TeamStatsStore.ensureLoaded(appContext)
        return synchronized(LOCK) { settleLocked(matches) }
    }

    private fun settleLocked(matches: List<Match>): Boolean {
        val current = slips()
        if (current.none { s -> !s.isCashedOut && s.legs.any { it.won == null } }) return false

        var changed = false
        val updated = current.map { slip ->
            // A már vesztes szelvény többi tippjét is lezárja, hogy a mérleg piaconként pontos legyen
            if (slip.isCashedOut || slip.legs.none { it.won == null }) return@map slip

            val legs = slip.legs.map { leg ->
                if (leg.won != null) return@map leg

                val match = com.example.tippscores.domain.LegMatch.find(leg, matches) ?: return@map leg
                // Elhalasztott vagy törölt meccs: a láb érvénytelen (1,00 szorzó, nyertnek számít); visszavonható
                if (isCalledOff(match.status)) {
                    changed = true
                    return@map leg.copy(voided = true, won = true, originalOdd = leg.odd, odd = 1.0)
                }
                val home = match.homeScore
                val away = match.awayScore
                if (!TipStore.isFinishedStatus(match.status) || home == null || away == null) {
                    return@map leg
                }

                // Szöglet- vagy lapszámot tartalmazó fogadáskészítő: a letöltött meccsrekord kell hozzá
                val rec = if (com.example.tippscores.domain.BetMarkets.needsRecord(leg.market, leg.outcome)) {
                    com.example.tippscores.data.repository.SlipFacts.get(leg.matchId)
                } else null
                val settled = settledLeg(leg, home, away, rec) ?: return@map leg
                changed = true
                settled
            }
            slip.copy(legs = legs)
        }

        if (changed) synchronized(LOCK) { writeSlips(updated) }
        return changed
    }

    fun stats(): SlipStats {
        val all = slips()
        val settled = all.filter { it.status != SlipStatus.OPEN }
        return SlipStats(
            placed = all.size,
            settled = settled.size,
            wins = settled.count { it.status == SlipStatus.WON },
            staked = settled.sumOf { it.stake.toDouble() },
            returned = settled.sumOf { it.payout }
        )
    }

    private fun <T> read(key: String, type: java.lang.reflect.Type): List<T> {
        val raw = prefs.getString(key, null) ?: return emptyList()
        return try {
            JsonMemo.get("slip:$key", raw) {
                val list: List<T>? = gson.fromJson(raw, type)
                list.orEmpty()
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    /**
     * A leadott szelvények. Ha a tárolt lista sérült vagy eltűnt, nem üres listával folytatja (a következő mentés felülírná az
     * összeset), hanem megmenti, ami olvasható, a többit pedig az utolsó jó másolatból pótolja.
     */
    private fun readSlips(): List<Slip?> {
        val type = object : TypeToken<List<Slip>>() {}.type
        val raw = prefs.getString(KEY_SLIPS, null)
        if (raw == null && !SlipCopy.exists(appContext)) return emptyList()
        try {
            if (raw != null) return JsonMemo.get("slip:$KEY_SLIPS", raw) { gson.fromJson<List<Slip?>?>(raw, type).orEmpty() }
        } catch (e: Exception) {
            AppLog.warn("SlipStore", e)
        }
        return synchronized(LOCK) {
            val now = prefs.getString(KEY_SLIPS, null)
            if (now != raw) return@synchronized readSlips()
            val rescued = SlipCopy.rescue(appContext, raw)
            prefs.edit().putString(KEY_SLIPS, gson.toJson(rescued)).apply()
            rescued
        }
    }

    private fun writeSlips(list: List<Slip>) {
        SlipCopy.keep(appContext, prefs.getString(KEY_SLIPS, null))
        prefs.edit().putString(KEY_SLIPS, gson.toJson(list)).apply()
        // A kezdőképernyő widget a nyitott szelvények számát és a keretet is mutatja
        com.example.tippscores.widget.TipsWidgetProvider.refresh(appContext)
        com.example.tippscores.widget.SlipsWidgetProvider.refresh(appContext)
    }

    companion object {
        /** A háttérfeladat és a képernyő egyszerre is módosíthat: egyszerre csak egyik olvashat-módosíthat-írhat. */
        private val LOCK = Any()
        private const val KEY_REOPENED = "reopened_counts_46"

        private val CALLED_OFF = setOf(
            "ELHALASZTVA", "TÖRÖLVE", "POSTP", "POSTP.", "POSTPONED", "CANCELLED", "CANCELED", "CANC"
        )

        /** Elhalasztott vagy törölt meccs állapota (a nyers és a magyarra fordított szöveget is ismeri). */
        fun isCalledOff(status: String?): Boolean = status?.trim()?.uppercase() in CALLED_OFF

        private const val PREFS = "tippscores_slips"
        private const val KEY_DRAFT = "draft"
        private const val KEY_DRAFT_NAME = "draft_name"
        private const val KEY_SLIPS = "slips"

        /**
         * Igaz, ha a tipp nyert a végeredménnyel; null, ha a piacot nem ismerjük fel.
         */
        fun evaluate(market: String, outcome: String, home: Int, away: Int): Boolean? =
            evaluateWithStats(market, outcome, home, away, null)

        /**
         * A láb lezárása a végeredménnyel; null, ha nem értékelhető (ismeretlen piac vagy hiányzó adat).
         * Ázsiai piacnál: visszajáró (push) = érvénytelen láb (1,00); fél nyeremény / fél vesztés = módosított szorzó
         * (a szelvény szorzata így pontosan a kifizetést adja); teljes vesztés = elbukott láb.
         */
        fun settledLeg(
            leg: SlipLeg,
            home: Int,
            away: Int,
            rec: com.example.tippscores.domain.MatchStatRecord?
        ): SlipLeg? {
            val score = "$home–$away"
            if (leg.market == com.example.tippscores.domain.BetMarkets.ASIAN) {
                val halves = com.example.tippscores.domain.BetMarkets.asianHalves(leg.outcome, home, away, rec) ?: return null
                val factor = halves.map { if (it > 0) leg.odd else if (it == 0) 1.0 else 0.0 }.average()
                return when {
                    factor <= 1e-9 -> leg.copy(won = false, score = score)
                    halves.all { it == 0 } ->
                        leg.copy(won = true, odd = 1.0, originalOdd = leg.odd, voided = true, score = score)
                    halves.all { it > 0 } -> leg.copy(won = true, score = score)
                    else -> leg.copy(won = true, odd = factor, originalOdd = leg.odd, score = score)
                }
            }
            val won = evaluateWithStats(leg.market, leg.outcome, home, away, rec) ?: return null
            return leg.copy(won = won, score = score, why = com.example.tippscores.domain.CloseReason.of(leg.market, leg.outcome, leg.homeTeam, leg.awayTeam, home, away, rec))
        }

        /** Mint az [evaluate], de a szöglet-/lapszámot tartalmazó fogadáskészítőhöz a meccs rekordjával is. */
        fun evaluateWithStats(
            market: String,
            outcome: String,
            home: Int,
            away: Int,
            rec: com.example.tippscores.domain.MatchStatRecord?
        ): Boolean? =
            when {
                market.contains("1X2") -> when (outcome) {
                    "Hazai" -> home > away
                    "Döntetlen" -> home == away
                    "Vendég" -> home < away
                    else -> null
                }
                market.contains("Gólok") -> when (outcome) {
                    "Több mint 2,5" -> home + away >= 3
                    "Kevesebb mint 2,5" -> home + away <= 2
                    else -> null
                }
                market.contains("Mindkét") -> when (outcome) {
                    "Igen" -> home > 0 && away > 0
                    "Nem" -> !(home > 0 && away > 0)
                    else -> null
                }
                else -> com.example.tippscores.domain.BetMarkets.evaluate(market, outcome, home, away, rec)
            }
    }
}


/** A készülő szelvény változásának jelzése a felületnek (új tipp: [added] nő, [label] a szorzója). */
object DraftSignal {
    var version by androidx.compose.runtime.mutableIntStateOf(0)
    var added by androidx.compose.runtime.mutableIntStateOf(0)
    @Volatile
    var label: String = ""
}

/** Régi (Gsonnal beolvasott) szelvény: a hiányzó listák null helyett üresek, hogy a copy() ne szálljon el. */
internal fun normalizeSlip(s: Slip): Slip {
    return run {
            @Suppress("USELESS_ELVIS", "SENSELESS_COMPARISON")
            val sizes: List<Int> = (s.systemSizes as List<Int>?) ?: emptyList()
            @Suppress("USELESS_ELVIS", "SENSELESS_COMPARISON")
            val legs: List<SlipLeg> = (s.legs as List<SlipLeg>?) ?: emptyList()
            @Suppress("USELESS_ELVIS", "SENSELESS_COMPARISON")
            val tags: List<String> = (s.tags as List<String>?) ?: emptyList()
            @Suppress("USELESS_ELVIS", "SENSELESS_COMPARISON")
            val bankers: List<Int> = (s.systemBankers as List<Int>?) ?: emptyList()
            Slip(
                id = s.id,
                createdAt = s.createdAt,
                stake = s.stake,
                legs = legs,
                system = if (sizes.isEmpty()) null else s.system,
                systemSizes = sizes,
                name = s.name,
                tags = tags,
                bookmaker = s.bookmaker,
                cashOut = s.cashOut,
                headerColor = s.headerColor,
                systemBankers = if (sizes.isEmpty()) emptyList() else bankers
            )
        }
    }
