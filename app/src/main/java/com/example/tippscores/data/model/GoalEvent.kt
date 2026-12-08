package com.example.tippscores.data.model

/** Egy frissen észlelt gól (kedvenc / követett csapat vagy a megnyitott meccs). */
data class GoalEvent(
    val matchId: String,
    val scorerTeam: String,
    val homeTeam: String,
    val awayTeam: String,
    val homeScore: Int,
    val awayScore: Int,
    val status: String,
    /** Igaz, ha a gólt visszavonták (a csapat állása csökkent). */
    val cancelled: Boolean = false
)
