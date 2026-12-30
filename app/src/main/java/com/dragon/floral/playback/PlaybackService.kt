package com.dragon.floral.playback

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.dragon.floral.AmbientActivity
import com.dragon.floral.DeviceModels
import com.dragon.floral.MainActivity
import com.dragon.floral.R
import com.dragon.floral.data.PcMirrorAgent

class PlaybackService : MediaSessionService() {

    private var mediaSession: MediaSession? = null

    private val screenOffReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == Intent.ACTION_SCREEN_OFF) {
                showAmbientIfPlaying()
            }
        }
    }

    private val dreamReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == Intent.ACTION_DREAMING_STARTED) {
                // Another AOD/screensaver (e.g. Essentials) took the screen.
                // If Floral's AOD is already up, reclaim it; otherwise open it.
                Handler(Looper.getMainLooper()).postDelayed({
                    if (AmbientState.isActive(this@PlaybackService)) {
                        showAmbientIfPlaying(force = true)
                    } else {
                        showAmbientIfPlaying()
                    }
                }, 500L)
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        PcMirrorAgent.ensureStarted(this)

        val player = ExoPlayer.Builder(this)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                    .build(),
                true,
            )
            .setHandleAudioBecomingNoisy(true)
            .setSeekBackIncrementMs(5_000L)
            .setSeekForwardIncrementMs(10_000L)
            .build()

        player.addListener(object : Player.Listener {
            override fun onEvents(player: Player, events: Player.Events) {
                if (events.containsAny(
                        Player.EVENT_MEDIA_ITEM_TRANSITION,
                        Player.EVENT_MEDIA_METADATA_CHANGED,
                        Player.EVENT_TIMELINE_CHANGED,
                    )
                ) {
                    publishMirrorTrack(player)
                }
            }
        })

        val sessionActivity = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        setMediaNotificationProvider(RosewoodNotificationProvider(this))

        mediaSession = MediaSession.Builder(this, player)
            .setId("floral_session")
            .setSessionActivity(sessionActivity)
            .build()

        createAmbientChannel()

        // Real AOD: when the phone screen turns off while music is playing,
        // open the black AmbientActivity over the lock screen.
        ContextCompat.registerReceiver(
            this,
            screenOffReceiver,
            IntentFilter(Intent.ACTION_SCREEN_OFF),
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        ContextCompat.registerReceiver(
            this,
            dreamReceiver,
            IntentFilter(Intent.ACTION_DREAMING_STARTED),
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
    }

    private fun createAmbientChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = getSystemService(NotificationManager::class.java) ?: return
        if (manager.getNotificationChannel(AmbientState.AOD_CHANNEL_ID) == null) {
            val channel = NotificationChannel(
                AmbientState.AOD_CHANNEL_ID,
                "Always-on display",
                NotificationManager.IMPORTANCE_HIGH,
            ).apply {
                description = "Opens the Floral always-on player when the screen turns off"
                setSound(null, null)
                enableVibration(false)
                setShowBadge(false)
                lockscreenVisibility = android.app.Notification.VISIBILITY_PUBLIC
            }
            manager.createNotificationChannel(channel)
        }
    }

    private fun showAmbientIfPlaying(force: Boolean = false) {
        // LCD panels should not stay lit all night. Keep the normal media
        // notification (with track info) and skip the AOD activity.
        if (DeviceModels.isLcd()) return
        val player = mediaSession?.player ?: return
        if (!player.playWhenReady ||
            player.mediaItemCount == 0 ||
            player.playbackState == Player.STATE_IDLE ||
            player.playbackState == Player.STATE_ENDED
        ) {
            return
        }
        if (!force && AmbientState.isActive(this)) return
        val intent = Intent(this, AmbientActivity::class.java).addFlags(
            Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_SINGLE_TOP or
                Intent.FLAG_ACTIVITY_CLEAR_TOP,
        )
        val notificationsAllowed = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.POST_NOTIFICATIONS,
        ) == PackageManager.PERMISSION_GRANTED
        if (notificationsAllowed && canUseFullScreenIntent()) {
            val pendingIntent = PendingIntent.getActivity(
                this,
                AmbientState.AOD_NOTIFICATION_ID,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            val notification = NotificationCompat.Builder(this, AmbientState.AOD_CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_stat_floral)
                .setContentTitle("Floral always-on player")
                .setContentText("Tap to open the player")
                .setContentIntent(pendingIntent)
                .setFullScreenIntent(pendingIntent, true)
                .setPriority(NotificationCompat.PRIORITY_MAX)
                .setCategory(NotificationCompat.CATEGORY_CALL)
                .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                .setOngoing(true)
                .setSilent(true)
                .setAutoCancel(true)
                .build()
            val manager = getSystemService(NotificationManager::class.java)
            // Direct start works while the app may start activities from the
            // background. On newer Android versions this is blocked.
            runCatching { startActivity(intent) }
                .onFailure { Log.w("Floral", "Could not open the AOD screen", it) }
            runCatching {
                manager?.notify(AmbientState.AOD_NOTIFICATION_ID, notification)
            }.onFailure { Log.w("Floral", "Could not post the AOD notification", it) }
            // Some devices do not launch the full-screen intent themselves
            // (for example when the keyguard is not secure or a system AOD
            // dream already runs). The posted notification allowlists this
            // PendingIntent for a short time, so send it ourselves to bring
            // the AOD up over the lock screen or system AOD.
            Handler(Looper.getMainLooper()).postDelayed({
                if (!force && AmbientState.isActive(this)) return@postDelayed
                runCatching { pendingIntent.send() }
                    .onFailure { Log.w("Floral", "Could not send the AOD intent", it) }
            }, 700L)
        } else {
            runCatching { startActivity(intent) }
                .onFailure { Log.w("Floral", "Could not open the AOD screen", it) }
        }
    }

    private fun canUseFullScreenIntent(): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            getSystemService(NotificationManager::class.java)?.canUseFullScreenIntent() ?: false
        } else {
            true
        }

    private fun publishMirrorTrack(player: Player) {
        val item = player.currentMediaItem ?: return
        val md = item.mediaMetadata
        PcMirrorAgent.publishCurrentTrack(
            key = item.mediaId,
            title = md.title?.toString(),
            artist = md.artist?.toString(),
            album = md.albumTitle?.toString(),
            durationMs = md.durationMs ?: 0L,
        )
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = mediaSession

    override fun onTaskRemoved(rootIntent: Intent?) {
        val player = mediaSession?.player
        if (player == null ||
            !player.playWhenReady ||
            player.mediaItemCount == 0 ||
            player.playbackState == Player.STATE_ENDED
        ) {
            stopSelf()
            return
        }
        // Keep playback running in the background after the app leaves recents.
    }

    override fun onDestroy() {
        runCatching { unregisterReceiver(screenOffReceiver) }
        runCatching { unregisterReceiver(dreamReceiver) }
        mediaSession?.run {
            player.release()
            release()
        }
        mediaSession = null
        super.onDestroy()
    }
}
