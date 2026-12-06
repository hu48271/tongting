package com.tongting.tv.guard

import android.os.Handler
import android.os.Looper
import android.service.notification.NotificationListenerService

/**
 * Passive process-revival hook modeled after aerial-tv's RevivalListener.
 * Never reads or interacts with any notifications; Android automatically rebinds
 * allowed NotificationListenerServices after standby/boot, reliably reviving
 * TongTingHomeGuardService if the TV firmware killed third-party processes in standby.
 */
class TongTingRevivalListener : NotificationListenerService() {
    private val handler = Handler(Looper.getMainLooper())

    override fun onCreate() {
        super.onCreate()
        scheduleGuardCheck()
    }

    override fun onListenerConnected() {
        super.onListenerConnected()
        GuardSetup.isNotificationListenerBound = true
        scheduleGuardCheck()
    }

    override fun onListenerDisconnected() {
        super.onListenerDisconnected()
        GuardSetup.isNotificationListenerBound = false
    }

    private fun scheduleGuardCheck() {
        GuardSetup.ensureAccessibilityEnabled(this)
        handler.postDelayed({
            if (!GuardSetup.isGuardServiceRunning) {
                GuardSetup.rebindIfStalled(this)
            }
        }, 2500L)
    }

    override fun onDestroy() {
        super.onDestroy()
        GuardSetup.isNotificationListenerBound = false
        handler.removeCallbacksAndMessages(null)
    }
}
