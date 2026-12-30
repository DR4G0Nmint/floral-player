package com.dragon.floral

import android.app.ActivityManager
import android.app.KeyguardManager
import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.dragon.floral.playback.AmbientState
import com.dragon.floral.playback.AodNegotiator
import com.dragon.floral.ui.AmbientScreen
import com.dragon.floral.ui.AodViewModel
import com.dragon.floral.ui.FloralTheme

/**
 * Always-on display for playback. It runs in its own process (:aod), opens
 * over the lock screen and other apps when the screen turns off while music
 * is playing, and coordinates with the system AOD, the keyguard and system
 * dreams: it yields when the user unlocks or another AOD/dream takes over,
 * and comes back when the system release is done and music is still playing.
 * A tap wakes the real app.
 */
class AmbientActivity : ComponentActivity() {

    private val viewModel: AodViewModel by viewModels()
    private var wakeLock: PowerManager.WakeLock? = null
    private var finishing = false
    private var hasWindowFocus = false
    private var yieldedToOtherAod = false
    private val handler = Handler(Looper.getMainLooper())

    private val aodReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                // User unlocked the phone: hand the screen back to the system.
                Intent.ACTION_USER_PRESENT -> finishSilently()
                // The system dream/AOD or another AOD took over: yield.
                Intent.ACTION_DREAMING_STARTED -> yieldedToOtherAod = true
                Intent.ACTION_DREAMING_STOPPED -> {
                    yieldedToOtherAod = false
                    handler.postDelayed({ reclaimIfPossible() }, 300L)
                }
                Intent.ACTION_SCREEN_ON -> handler.postDelayed({ reclaimIfPossible() }, 500L)
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        AmbientState.setActive(this, true)
        getSystemService(NotificationManager::class.java)?.cancel(AmbientState.AOD_NOTIFICATION_ID)
        // Read the system AOD switches (doze_enabled / doze_always_on).
        runCatching { AodNegotiator.systemAod(this) }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        }
        reassertWindowFlags()
        acquireWakeLock()
        window.attributes = window.attributes.apply {
            screenBrightness = AOD_BRIGHTNESS
            layoutInDisplayCutoutMode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            } else {
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }
        enableEdgeToEdge()
        hideSystemBars()
        ContextCompat.registerReceiver(
            this,
            aodReceiver,
            IntentFilter().apply {
                addAction(Intent.ACTION_USER_PRESENT)
                addAction(Intent.ACTION_DREAMING_STARTED)
                addAction(Intent.ACTION_DREAMING_STOPPED)
                addAction(Intent.ACTION_SCREEN_ON)
            },
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )

        setContent {
            FloralTheme {
                val playback by viewModel.playback.collectAsStateWithLifecycle()
                val track by viewModel.track.collectAsStateWithLifecycle()
                val lyrics by viewModel.lyrics.collectAsStateWithLifecycle()
                BackHandler { wakeToApp() }
                AmbientScreen(
                    state = playback,
                    positionFlow = viewModel.positionMs,
                    track = track,
                    lyrics = lyrics,
                    onExit = { wakeToApp() },
                    onTogglePlay = viewModel::togglePlayPause,
                    onNext = viewModel::skipNext,
                    onPrevious = viewModel::skipPrevious,
                )
            }
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        hasWindowFocus = hasFocus
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        acquireWakeLock()
        reassertWindowFlags()
    }

    private fun reassertWindowFlags() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        }
        @Suppress("DEPRECATION")
        window.addFlags(
            WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON or
                WindowManager.LayoutParams.FLAG_ALLOW_LOCK_WHILE_SCREEN_ON or
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON,
        )
    }

    private fun acquireWakeLock() {
        runCatching {
            val pm = getSystemService(PowerManager::class.java)
            @Suppress("DEPRECATION")
            val lock = pm.newWakeLock(
                PowerManager.FULL_WAKE_LOCK or
                    PowerManager.ACQUIRE_CAUSES_WAKEUP or
                    PowerManager.ON_AFTER_RELEASE,
                "Floral:AOD",
            )
            lock.acquire(10 * 60 * 1000L)
            wakeLock = lock
        }
        // Some devices (Samsung) stay in AOD/doze mode even with a wake lock.
        // Try the hidden wakeUp() as a best effort; ignore security failures.
        runCatching {
            val method = PowerManager::class.java.getMethod("wakeUp", Long::class.javaPrimitiveType)
            method.invoke(getSystemService(PowerManager::class.java), System.currentTimeMillis())
        }
    }

    /**
     * If the system dream/AOD or another AOD released the screen and music is
     * still playing on the locked phone, take the AOD back to the front.
     */
    private fun reclaimIfPossible() {
        if (finishing || yieldedToOtherAod) return
        val keyguard = getSystemService(KeyguardManager::class.java)
        if (keyguard?.isDeviceLocked != true) {
            finishSilently()
            return
        }
        if (!viewModel.playback.value.isPlaying) {
            finishSilently()
            return
        }
        if (hasWindowFocus) return
        reassertWindowFlags()
        acquireWakeLock()
        runCatching {
            val am = getSystemService(ActivityManager::class.java)
            am?.moveTaskToFront(taskId, 0)
        }
    }

    private fun wakeToApp() {
        if (finishing) return
        finishing = true
        AmbientState.setActive(this, false)
        startActivity(
            Intent(this, MainActivity::class.java).addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_CLEAR_TOP or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP,
            ),
        )
        finish()
    }

    private fun finishSilently() {
        if (finishing) return
        finishing = true
        AmbientState.setActive(this, false)
        finish()
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        runCatching { unregisterReceiver(aodReceiver) }
        runCatching {
            wakeLock?.let { if (it.isHeld) it.release() }
        }
        wakeLock = null
        AmbientState.setActive(this, false)
        super.onDestroy()
    }

    private fun hideSystemBars() {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        val controller = WindowInsetsControllerCompat(window, window.decorView)
        controller.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller.hide(WindowInsetsCompat.Type.systemBars())
    }

    private companion object {
        // Very dim but still visible on AMOLED. 0.01 can look fully black on
        // some phones, which makes the AOD seem "not shown".
        const val AOD_BRIGHTNESS = 0.04f
    }
}
