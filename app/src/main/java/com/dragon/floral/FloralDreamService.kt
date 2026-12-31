package com.dragon.floral

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.service.dreams.DreamService

/**
 * Lets Floral act as the system screensaver / always-on display. On Android 17
 * the background-activity-launch rules block the previous full-screen-intent
 * path, so the AOD is instead exposed as a [DreamService] that the system
 * starts itself (no background launch). When the dream starts we open the same
 * [AmbientActivity] UI that the older path uses. The dream stays alive so the
 * activity remains on screen; it is finished when the activity exits.
 *
 * The user selects "Floral" as the screensaver in Settings -> Display ->
 * Screen saver for this to be used instead of another app's AOD.
 */
class FloralDreamService : DreamService() {

    private val finishReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == ACTION_FINISH_DREAM) finish()
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        isInteractive = true
        isFullscreen = true
        registerReceiver(
            finishReceiver,
            IntentFilter(ACTION_FINISH_DREAM),
            Context.RECEIVER_NOT_EXPORTED,
        )
    }

    override fun onDreamingStarted() {
        super.onDreamingStarted()
        runCatching {
            startActivity(
                Intent(this, AmbientActivity::class.java).addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_SINGLE_TOP or
                        Intent.FLAG_ACTIVITY_CLEAR_TOP,
                ),
            )
        }
        // Keep the dream alive; AmbientActivity owns the screen and broadcasts
        // ACTION_FINISH_DREAM when it exits.
    }

    override fun onDetachedFromWindow() {
        runCatching { unregisterReceiver(finishReceiver) }
        super.onDetachedFromWindow()
    }

    companion object {
        const val ACTION_FINISH_DREAM = "com.dragon.floral.FINISH_DREAM"
    }
}