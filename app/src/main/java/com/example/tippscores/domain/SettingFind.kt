package com.example.tippscores.domain

/** Keresés a beállítások között, és a kezdőoldal állapotkártyája. */
object SettingFind {
    private const val FROM = "áéíóöőúüű"
    private const val TO = "aeiooouuu"

    /** Kisbetűs, ékezet nélküli alak, hogy az „ertesites” is megtalálja az „Értesítés”-t. */
    fun plain(text: String): String = buildString {
        text.lowercase().forEach { c ->
            val i = FROM.indexOf(c)
            append(if (i >= 0) TO[i] else c)
        }
    }

    /** Minden beírt szónak szerepelnie kell valahol a szövegben. */
    fun matches(query: String, text: String): Boolean {
        val words = plain(query).split(' ').filter { it.isNotBlank() }
        val where = plain(text)
        return words.isNotEmpty() && words.all { it in where }
    }

    /** Ami miatt az app most nem tudja a dolgát; üres lista: minden rendben. */
    fun problems(hasKey: Boolean, goals: Boolean, allowed: Boolean, batteryFree: Boolean): List<String> = buildList {
        if (!hasKey) add("Nincs StatPal-kulcs, ezért nem jönnek meccsek.")
        if (goals && !allowed) add("A telefon letiltotta az app értesítéseit.")
        if (goals && allowed && !batteryFree) add("A telefon alvó módja késleltetheti a gólértesítést.")
    }

    /** A csoportcím elejéről leveszi a jelet: „🔻 Alsó sáv” helyett „Alsó sáv”. */
    fun title(text: String): String = text.dropWhile { !it.isLetterOrDigit() }.ifEmpty { text }
}
