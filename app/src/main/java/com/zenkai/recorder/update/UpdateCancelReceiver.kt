package com.zenkai.recorder.update

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** Non-exported receiver triggered by the Cancel action on the active update download notification. */
class UpdateCancelReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action == ACTION_CANCEL_UPDATE) {
            UpdateManager.cancel(context)
        }
    }

    companion object {
        const val ACTION_CANCEL_UPDATE = "com.zenkai.recorder.ACTION_CANCEL_UPDATE"
    }
}
