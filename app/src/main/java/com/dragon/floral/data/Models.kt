package com.dragon.floral.data

import android.net.Uri
import androidx.compose.runtime.Immutable
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata

@Immutable
data class Playlist(
    val id: String,
    val name: String,
    val trackKeys: List<String> = emptyList(),
)

@Immutable
data class Track(
    val key: String,
    val uri: Uri,
    val title: String,
    val artist: String,
    val album: String,
    val durationMs: Long,
    val trackNumber: Int = 0,
    val dateAddedSec: Long = 0L,
    val pathKey: String = "",
    val directPath: String? = null,
    val hasCustomArtwork: Boolean = false,
    val hasCustomLyrics: Boolean = false,
    val hasSyncedLyrics: Boolean = false,
    val artworkStamp: Long = 0L,
)

fun Track.toMediaItem(artworkBytes: ByteArray? = null): MediaItem {
    val metadata = MediaMetadata.Builder()
        .setTitle(title)
        .setArtist(artist)
        .setDurationMs(durationMs)
    if (album.isNotBlank()) metadata.setAlbumTitle(album)
    if (trackNumber > 0) metadata.setTrackNumber(trackNumber)
    if (artworkBytes != null) {
        metadata.setArtworkData(artworkBytes, MediaMetadata.PICTURE_TYPE_FRONT_COVER)
    }
    return MediaItem.Builder()
        .setMediaId(key)
        .setUri(uri)
        .setMediaMetadata(metadata.build())
        .build()
}

fun formatDuration(durationMs: Long): String {
    val totalSeconds = (durationMs.coerceAtLeast(0L) / 1000L)
    val hours = totalSeconds / 3600L
    val minutes = (totalSeconds % 3600L) / 60L
    val seconds = totalSeconds % 60L
    return if (hours > 0) {
        "%d:%02d:%02d".format(hours, minutes, seconds)
    } else {
        "%d:%02d".format(minutes, seconds)
    }
}

fun formatLibraryDuration(durationMs: Long): String {
    val totalMinutes = durationMs.coerceAtLeast(0L) / 60_000L
    if (totalMinutes < 1L) return Loc.t("under a minute")
    val hours = totalMinutes / 60L
    val minutes = totalMinutes % 60L
    return when {
        hours > 0L && minutes > 0L -> Loc.f("%d hr %d min", hours, minutes)
        hours > 0L -> Loc.f("%d hr", hours)
        else -> Loc.f("%d min", minutes)
    }
}
