package com.example.tippscores.notifications

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** Újraindítás után visszaállítja a meccs előtti emlékeztetőket (az alarmok újraindításkor törlődnek). */
class BootReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED) {
            ReminderScheduler.restoreAfterBoot(context)
        }
    }
}
