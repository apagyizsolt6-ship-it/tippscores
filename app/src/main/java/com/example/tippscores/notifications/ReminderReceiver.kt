package com.example.tippscores.notifications

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** Az AlarmManager ezt hívja a meccs előtti emlékeztető időpontjában. */
class ReminderReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val matchId = intent.getStringExtra(EXTRA_MATCH_ID) ?: return
        val title = intent.getStringExtra(EXTRA_TITLE) ?: return
        val text = intent.getStringExtra(EXTRA_TEXT).orEmpty()

        ReminderScheduler.onFired(context, matchId, title, text)
    }

    companion object {
        const val EXTRA_MATCH_ID = "match_id"
        const val EXTRA_TITLE = "title"
        const val EXTRA_TEXT = "text"
    }
}
