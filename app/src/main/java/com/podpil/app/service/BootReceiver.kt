package com.podpil.app.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.podpil.app.Perms
import com.podpil.app.Prefs

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        if (action != Intent.ACTION_BOOT_COMPLETED && action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        if (Prefs.notifyEnabled(context) && Perms.hasScan(context)) {
            runCatching { PodsService.start(context) }
        }
    }
}
