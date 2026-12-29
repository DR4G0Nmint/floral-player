package com.dragon.floral

import android.app.KeyguardManager
import android.app.NotificationManager
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.dragon.floral.playback.AmbientState
import com.dragon.floral.ui.AmbientScreen
import com.dragon.floral.ui.FloralTheme
import com.dragon.floral.ui.PlayerViewModel

/**
 * Always-on display for playback. PlaybackService opens it when the screen
 * turns off while music is playing. It lights the screen over the lock screen
 * at the lowest brightness with the black AmbientScreen, so it replaces the
 * system lock/AOD while Floral is playing. A tap wakes the real app.
 */
class AmbientActivity : ComponentActivity() {

    private val viewModel: PlayerViewModel by viewModels()
    private var wakeLock: PowerManager.WakeLock? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        AmbientState.active = true
        getSystemService(NotificationManager::class.java)?.cancel(AmbientState.AOD_NOTIFICATION_ID)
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
        // Ensure the screen actually turns on on devices where the window flags
        // are not enough (for example Samsung while the system AOD is on top).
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

        setContent {
            FloralTheme {
                val playback by viewModel.playback.collectAsStateWithLifecycle()
                val currentTrack by viewModel.currentTrack.collectAsStateWithLifecycle()
                val lyrics by viewModel.lyrics.collectAsStateWithLifecycle()
                LaunchedEffect(Unit) { viewModel.refreshLibrary(prefetchArtwork = false) }
                BackHandler { wakeToApp() }
                AmbientScreen(
                    state = playback,
                    positionFlow = viewModel.positionMs,
                    track = currentTrack,
                    lyrics = lyrics,
                    onExit = { wakeToApp() },
                    onTogglePlay = viewModel::togglePlayPause,
                    onNext = viewModel::skipNext,
                    onPrevious = viewModel::skipPrevious,
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
    }

    private fun wakeToApp() {
        AmbientState.active = false
        startActivity(
            Intent(this, MainActivity::class.java).addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_CLEAR_TOP or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP,
            ),
        )
        finish()
    }

    override fun onDestroy() {
        runCatching {
            wakeLock?.let { if (it.isHeld) it.release() }
        }
        wakeLock = null
        AmbientState.active = false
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
