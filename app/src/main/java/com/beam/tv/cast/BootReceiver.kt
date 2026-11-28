package com.beam.tv.cast

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.beam.tv.Prefs

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (Prefs.autoStart.value) CastService.start(context)
    }
}
