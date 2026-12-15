package com.dsh.app.runtime

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED) return
        val prefs = context.getSharedPreferences("dsh_prefs", Context.MODE_PRIVATE)
        if (prefs.getBoolean("autostart_on_boot", false)) {
            DshService.sendAction(context, DshService.ACTION_START)
        }
    }
}
