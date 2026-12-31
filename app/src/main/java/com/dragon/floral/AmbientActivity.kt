package com.dragon.floral

import android.app.ActivityManager
import android.app.KeyguardManager
import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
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
import com.dragon.floral.data.AodBrightness
import com.dragon.floral.data.AppPreferences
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
    private var reclaimAttempts = 0
    private var prefs: AppPreferences? = null
    private var lightLux = 0f
    private var lightSensor: Sensor? = null
    private val lightListener = object : SensorEventListener {
        override fun onSensorChanged(event: SensorEvent?) {
            val value = event?.values?.firstOrNull() ?: return
            // Smooth sudden changes so the screen does not flicker.
            lightLux = if (lightLux <= 0f) value else lightLux * 0.7f + value * 0.3f
            applyAodBrightness()
        }

        override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
    }
    private val handler = Handler(Looper.getMainLooper())
    private val reclaimRunnable = object : Runnable {
        override fun run() {
            if (finishing) return
            if (hasWindowFocus) { reclaimAttempts = 0; return }
            val playback = viewModel.playback.value
            if (playback.currentId == null) { finishSilently(); return }
            if (!playback.isPlaying) { reclaimAttempts = 0; return }
            reassertWindowFlags()
            acquireWakeLock()
            runCatching {
                getSystemService(ActivityManager::class.java)?.moveTaskToFront(taskId, 0)
            }
            if (reclaimAttempts < 6) {
                reclaimAttempts++
                handler.postDelayed(this, 1500L)
            } else {
                reclaimAttempts = 0
            }
        }
    }

    private val aodReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                // User unlocked the phone: hand the screen back to the system.
                Intent.ACTION_USER_PRESENT -> finishSilently()
                // The system dream/AOD took the screen: schedule a reclaim so
                // Floral's AOD comes back while music is still playing.
                Intent.ACTION_DREAMING_STARTED -> scheduleReclaim(1200L)
                Intent.ACTION_DREAMING_STOPPED -> scheduleReclaim(300L)
                Intent.ACTION_SCREEN_ON -> scheduleReclaim(500L)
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
        prefs = AppPreferences(this)
        window.attributes = window.attributes.apply {
            screenBrightness = AodBrightness.resolve(
                prefs?.aodBrightnessMode() ?: com.dragon.floral.data.AodBrightnessMode.AUTO,
                lightLux,
                AodBrightness.currentHour(),
            )
            layoutInDisplayCutoutMode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            } else {
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }
        registerLightSensor()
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
                val lyricsOffsetMs by viewModel.lyricsOffsetMs.collectAsStateWithLifecycle()
                BackHandler { wakeToApp() }
                AmbientScreen(
                    state = playback,
                    positionFlow = viewModel.positionMs,
                    track = track,
                    lyrics = lyrics,
                    lyricsOffsetMs = lyricsOffsetMs,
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
        if (hasFocus) {
            handler.removeCallbacks(reclaimRunnable)
            reclaimAttempts = 0
        } else if (!finishing) {
            scheduleReclaim(800L)
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        acquireWakeLock()
        reassertWindowFlags()
        scheduleReclaim(300L)
    }

    private fun registerLightSensor() {
        runCatching {
            val manager = getSystemService(SensorManager::class.java) ?: return
            val sensor = manager.getDefaultSensor(Sensor.TYPE_LIGHT) ?: return
            lightSensor = sensor
            manager.registerListener(lightListener, sensor, SensorManager.SENSOR_DELAY_NORMAL)
        }
    }

    private fun applyAodBrightness() {
        val mode = prefs?.aodBrightnessMode() ?: com.dragon.floral.data.AodBrightnessMode.AUTO
        val value = AodBrightness.resolve(mode, lightLux, AodBrightness.currentHour())
        runCatching {
            window.attributes = window.attributes.apply { screenBrightness = value }
        }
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

    private fun scheduleReclaim(delayMs: Long) {
        if (finishing) return
        handler.removeCallbacks(reclaimRunnable)
        reclaimAttempts = 0
        handler.postDelayed(reclaimRunnable, delayMs)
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
        runCatching {
            val sensor = lightSensor
            if (sensor != null) {
                getSystemService(SensorManager::class.java)?.unregisterListener(lightListener)
            }
        }
        runCatching { unregisterReceiver(aodReceiver) }
        // If this AOD was opened by FloralDreamService, end the dream too.
        runCatching {
            sendBroadcast(
                Intent(FloralDreamService.ACTION_FINISH_DREAM).setPackage(packageName),
            )
        }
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

}
