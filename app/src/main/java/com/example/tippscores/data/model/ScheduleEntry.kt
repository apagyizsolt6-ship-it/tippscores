package com.example.tippscores.data.model

/**
 * A meccsnaptár egy sora: egy közelgő (vagy éppen élő) meccs a kedvenc
 * csapatok / kedvenc meccsek közül.
 *
 * @param kickoffMillis a kezdés pontos ideje (epoch ms), ha ismert
 */
data class ScheduleEntry(
    val match: Match,
    val kickoffMillis: Long?
)
