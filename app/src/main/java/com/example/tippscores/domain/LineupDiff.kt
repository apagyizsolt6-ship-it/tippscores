package com.example.tippscores.domain

/** A várható és a megerősített kezdőcsapat összevetése. */
object LineupDiff {

    private fun norm(name: String): String = name.trim().lowercase()

    /**
     * Azok a játékosok, akik a várható tizenegyben benne voltak, a megerősítettben viszont nincsenek.
     * Üres lista, ha valamelyik összeállítás nem teljes (nem lehet megbízhatóan összevetni).
     */
    fun missing(projected: List<String>, confirmed: List<String>): List<String> {
        if (projected.size < 11 || confirmed.size < 11) return emptyList()
        val confirmedSet = confirmed.map { norm(it) }.toSet()
        return projected.filter { norm(it) !in confirmedSet }
    }
}
