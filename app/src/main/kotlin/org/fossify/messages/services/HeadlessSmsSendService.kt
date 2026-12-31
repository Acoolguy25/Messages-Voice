package org.fossify.messages.services

import android.app.Service
import android.content.Intent

class HeadlessSmsSendService : Service() {
    override fun onBind(intent: Intent?) = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // Android requires this service for the default SMS role. Decline text replies.
        stopSelf(startId)
        return START_NOT_STICKY
    }
}
