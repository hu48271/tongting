package com.tongting.tv.launcher

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.tongting.tv.MainActivity
import com.tongting.tv.guard.GuardSetup

class BootCompletedReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        if (action == Intent.ACTION_BOOT_COMPLETED ||
            action == Intent.ACTION_LOCKED_BOOT_COMPLETED ||
            action == "android.intent.action.QUICKBOOT_POWERON" ||
            action == "com.htc.intent.action.QUICKBOOT_POWERON"
        ) {
            GuardSetup.clearTemporaryOverrides()
            GuardSetup.ensureAccessibilityEnabled(context)
            val launchIntent = Intent(context, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            }
            runCatching { context.startActivity(launchIntent) }
        }
    }
}
