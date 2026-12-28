package com.dragon.floral.playback

import android.content.Context
import androidx.annotation.OptIn
import androidx.core.app.NotificationCompat
import androidx.core.graphics.drawable.IconCompat
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.CommandButton
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaNotification
import androidx.media3.session.MediaSession
import com.dragon.floral.R
import com.google.common.collect.ImmutableList

/**
 * A MediaStyle notification with Floral's channel, icon, rosewood color and artwork,
 * a richer subtitle, and an expanded "Stop playback" action after the three compact controls.
 */
@OptIn(UnstableApi::class)
class RosewoodNotificationProvider(
    context: Context,
) : DefaultMediaNotificationProvider(
    context,
    DefaultMediaNotificationProvider.NotificationIdProvider { NOTIFICATION_ID },
    CHANNEL_ID,
    R.string.playback_channel_name,
) {

    private val hostContext: Context = context

    init {
        setSmallIcon(R.drawable.ic_stat_floral)
    }

    override fun addNotificationActions(
        mediaSession: MediaSession,
        mediaButtons: ImmutableList<CommandButton>,
        builder: NotificationCompat.Builder,
        actionFactory: MediaNotification.ActionFactory,
    ): IntArray {
        val compactIndices = super.addNotificationActions(mediaSession, mediaButtons, builder, actionFactory)
        val stopAction = actionFactory.createMediaAction(
            mediaSession,
            IconCompat.createWithResource(hostContext, R.drawable.ic_notification_close),
            hostContext.getString(R.string.stop_playback),
            Player.COMMAND_STOP,
        )
        builder
            .addAction(stopAction)
            .setColor(ROSEWOOD)
            .setColorized(false)
            .setOnlyAlertOnce(true)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
        return compactIndices
    }

    override fun getNotificationContentText(metadata: MediaMetadata): CharSequence? {
        val artist = metadata.artist?.toString().orEmpty()
        val album = metadata.albumTitle?.toString().orEmpty()
        return when {
            artist.isNotBlank() && album.isNotBlank() -> "$artist · $album"
            artist.isNotBlank() -> artist
            album.isNotBlank() -> album
            else -> super.getNotificationContentText(metadata)
        }
    }

    companion object {
        const val CHANNEL_ID = "floral_playback"
        const val NOTIFICATION_ID = 4107
        private val ROSEWOOD = 0xFF8E4053.toInt()
    }
}
