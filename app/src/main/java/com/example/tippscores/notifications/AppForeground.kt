package com.example.tippscores.notifications

/**
 * Az app előtérben van-e (a MainActivity onStart/onStop állítja).
 * A háttér-worker ezt nézi: ha az app nyitva van, nem küld rendszerértesítést
 * (azt a saját gólsáv és a rezgés váltja ki), így nincs dupla értesítés.
 */
object AppForeground {
    @Volatile
    var inForeground: Boolean = false
}
