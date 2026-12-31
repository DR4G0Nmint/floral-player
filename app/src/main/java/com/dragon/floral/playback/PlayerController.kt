package com.dragon.floral.playback

import com.dragon.floral.data.Loc
import android.content.ComponentName
import android.content.Context
import androidx.core.content.ContextCompat
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.dragon.floral.data.ArtworkLoader
import com.dragon.floral.data.Track
import com.dragon.floral.data.toMediaItem
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class PlaybackState(
    val connected: Boolean = false,
    val currentId: String? = null,
    val isPlaying: Boolean = false,
    val playbackState: Int = Player.STATE_IDLE,
    val durationMs: Long = 0L,
    val bufferedMs: Long = 0L,
    val shuffleEnabled: Boolean = false,
    val repeatMode: Int = Player.REPEAT_MODE_OFF,
    val hasNext: Boolean = false,
    val hasPrevious: Boolean = false,
    val queueSize: Int = 0,
    val currentTitle: String? = null,
    val currentArtist: String? = null,
    val currentAlbum: String? = null,
    val artworkBytes: ByteArray? = null,
    val errorMessage: String? = null,
)

data class QueueEntry(
    val timelineIndex: Int,
    val key: String,
    val title: String,
    val artist: String,
    val album: String,
    val durationMs: Long,
)

enum class QueueAction {
    ADDED,
    MOVED_NEXT,
    ALREADY_QUEUED,
    ALREADY_PLAYING,
    UNAVAILABLE,
}

class PlayerController(private val context: Context) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val controllerFuture = MediaController.Builder(
        context,
        SessionToken(context, ComponentName(context, PlaybackService::class.java)),
    ).buildAsync()

    private var controller: MediaController? = null
    private var tickerJob: Job? = null
    private val artworkRequested = HashSet<String>()
    private var trackLookup: Map<String, Track> = emptyMap()

    private val _state = MutableStateFlow(PlaybackState())
    val state: StateFlow<PlaybackState> = _state.asStateFlow()

    private val _positionMs = MutableStateFlow(0L)
    val positionMs: StateFlow<Long> = _positionMs.asStateFlow()

    private val _queue = MutableStateFlow<List<QueueEntry>>(emptyList())
    val queue: StateFlow<List<QueueEntry>> = _queue.asStateFlow()

    private val listener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) {
            val refreshQueue = events.containsAny(
                Player.EVENT_TIMELINE_CHANGED,
                Player.EVENT_MEDIA_ITEM_TRANSITION,
                Player.EVENT_MEDIA_METADATA_CHANGED,
                Player.EVENT_TRACKS_CHANGED,
                Player.EVENT_SHUFFLE_MODE_ENABLED_CHANGED,
                Player.EVENT_REPEAT_MODE_CHANGED,
            )
            refreshState(refreshQueue)
            if (events.containsAny(
                    Player.EVENT_MEDIA_ITEM_TRANSITION,
                    Player.EVENT_TIMELINE_CHANGED,
                    Player.EVENT_MEDIA_METADATA_CHANGED,
                )
            ) {
                loadArtworkForCurrentIfNeeded()
            }
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            // "Pause after this song": stop when the track ends by itself, not
            // when the user skips manually.
            if (_pauseAfterCurrent.value &&
                (reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO ||
                    reason == Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT)
            ) {
                _pauseAfterCurrent.value = false
                controller?.pause()
            }
        }

        override fun onPlayerError(error: PlaybackException) {
            _state.update {
                it.copy(errorMessage = Loc.t("This file could not be played. It may be damaged or unsupported."))
            }
            refreshState()
        }
    }

    init {
        controllerFuture.addListener(
            {
                try {
                    val connected = controllerFuture.get()
                    controller = connected
                    connected.addListener(listener)
                    refreshState()
                    loadArtworkForCurrentIfNeeded()
                } catch (_: Exception) {
                    _state.update {
                        it.copy(errorMessage = Loc.t("The playback service could not be started."))
                    }
                }
            },
            ContextCompat.getMainExecutor(context),
        )
        startTicker()
    }

    fun setPauseAfterCurrent(enabled: Boolean) {
        _pauseAfterCurrent.value = enabled
    }

    fun clearPauseAfterCurrent() {
        _pauseAfterCurrent.value = false
    }

    fun updateTrackLookup(tracks: Map<String, Track>) {
        trackLookup = tracks
        refreshQueue()
    }

    /** True when the live playback session already holds a queue. */
    fun hasQueueItems(): Boolean = (controller?.mediaItemCount ?: 0) > 0

    suspend fun prepareMediaItem(track: Track): MediaItem = withContext(Dispatchers.IO) {
        val artwork = ArtworkLoader.loadBytes(context, track)
        track.toMediaItem(artwork)
    }

    fun playQueue(items: List<MediaItem>, startIndex: Int, positionMs: Long = 0L) {
        val player = controller ?: return
        if (items.isEmpty()) return
        _state.update { it.copy(errorMessage = null) }
        player.setMediaItems(items, startIndex.coerceIn(0, items.lastIndex), positionMs.coerceAtLeast(0L))
        player.prepare()
        player.play()
    }

    fun restoreQueue(
        items: List<MediaItem>,
        startIndex: Int,
        positionMs: Long,
        shuffle: Boolean,
        repeatMode: Int,
    ) {
        val player = controller ?: return
        if (items.isEmpty()) return
        // Never replace a queue that is already loaded in the live session:
        // that would restart the current song and rewind it to an old position.
        if (player.mediaItemCount > 0) return
        player.setMediaItems(items, startIndex.coerceIn(0, items.lastIndex), positionMs.coerceAtLeast(0L))
        player.shuffleModeEnabled = shuffle
        player.repeatMode = repeatMode.coerceIn(Player.REPEAT_MODE_OFF, Player.REPEAT_MODE_ALL)
        player.prepare()
    }

    fun togglePlayPause() {
        val player = controller ?: return
        if (player.mediaItemCount == 0) return
        when {
            player.playbackState == Player.STATE_IDLE -> {
                player.prepare()
                player.play()
            }

            player.playbackState == Player.STATE_ENDED -> {
                player.seekTo(0, 0L)
                player.play()
            }

            player.isPlaying -> player.pause()
            else -> player.play()
        }
    }

    fun seekTo(positionMs: Long) {
        val player = controller ?: return
        if (player.mediaItemCount == 0) return
        val duration = player.duration
        val target = if (duration != C.TIME_UNSET && duration > 0L) {
            positionMs.coerceIn(0L, duration)
        } else {
            positionMs.coerceAtLeast(0L)
        }
        player.seekTo(target)
        _positionMs.value = target
    }

    fun seekToIndex(timelineIndex: Int) {
        val player = controller ?: return
        if (timelineIndex !in 0 until player.mediaItemCount) return
        player.seekTo(timelineIndex, 0L)
        _positionMs.value = 0L
        player.play()
    }

    fun skipNext() {
        val player = controller ?: return
        if (player.hasNextMediaItem()) player.seekToNextMediaItem()
    }

    fun skipPrevious() {
        val player = controller ?: return
        if (player.mediaItemCount == 0) return
        if (player.currentPosition > 3_000L) {
            player.seekTo(0L)
        } else if (player.hasPreviousMediaItem()) {
            player.seekToPreviousMediaItem()
        } else {
            player.seekTo(0L)
        }
    }

    fun toggleShuffle() {
        val player = controller ?: return
        player.shuffleModeEnabled = !player.shuffleModeEnabled
    }

    fun cycleRepeatMode() {
        val player = controller ?: return
        player.repeatMode = when (player.repeatMode) {
            Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
            Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
            else -> Player.REPEAT_MODE_OFF
        }
    }

    fun addToQueue(item: MediaItem): QueueAction {
        val player = controller ?: return QueueAction.UNAVAILABLE
        val key = item.mediaId
        if (player.currentMediaItem?.mediaId == key) return QueueAction.ALREADY_PLAYING
        if (indicesOf(player, key).isNotEmpty()) return QueueAction.ALREADY_QUEUED
        if (player.mediaItemCount == 0) {
            player.setMediaItems(listOf(item))
            player.prepare()
            return QueueAction.ADDED
        }
        player.addMediaItems(listOf(item))
        return QueueAction.ADDED
    }

    fun playNext(item: MediaItem): QueueAction {
        val player = controller ?: return QueueAction.UNAVAILABLE
        val key = item.mediaId
        if (player.currentMediaItem?.mediaId == key) return QueueAction.ALREADY_PLAYING

        val existing = indicesOf(player, key)
        val wasQueued = existing.isNotEmpty()
        existing.sortedDescending().forEach(player::removeMediaItem)

        if (player.mediaItemCount == 0) {
            player.setMediaItems(listOf(item))
            player.prepare()
            return QueueAction.MOVED_NEXT
        }

        val currentIndex = player.currentMediaItemIndex
        val insertIndex = if (currentIndex == C.INDEX_UNSET) {
            player.mediaItemCount
        } else {
            (currentIndex + 1).coerceAtMost(player.mediaItemCount)
        }
        player.addMediaItems(insertIndex, listOf(item))
        return if (wasQueued) QueueAction.MOVED_NEXT else QueueAction.ADDED
    }

    fun removeQueueItem(timelineIndex: Int) {
        val player = controller ?: return
        if (timelineIndex <= player.currentMediaItemIndex) return
        if (timelineIndex !in 0 until player.mediaItemCount) return
        player.removeMediaItem(timelineIndex)
    }

    fun clearError() {
        _state.update { it.copy(errorMessage = null) }
    }

    /** Rebuilds queued items for [key] after its custom artwork changed. */
    suspend fun refreshArtworkForTrack(key: String) {
        val track = trackLookup[key] ?: return
        val artwork = withContext(Dispatchers.IO) { ArtworkLoader.loadBytes(context, track) }
        val player = controller ?: return
        val oldIndex = player.currentMediaItemIndex
        val oldPosition = player.currentPosition.coerceAtLeast(0L)
        val oldPlaying = player.playWhenReady
        var replacedCurrent = false
        for (index in 0 until player.mediaItemCount) {
            val item = player.getMediaItemAt(index)
            if (item.mediaId == key) {
                player.replaceMediaItem(index, track.toMediaItem(artwork))
                if (index == oldIndex) replacedCurrent = true
            }
        }
        if (replacedCurrent && oldIndex != C.INDEX_UNSET) {
            player.seekTo(oldIndex, oldPosition)
            player.playWhenReady = oldPlaying
        }
        refreshState()
    }

    /** Rebuilds queued items for [key] after its title or artist changed. */
    suspend fun refreshMetadataForTrack(key: String) {
        val track = trackLookup[key] ?: return
        val player = controller ?: return
        val oldIndex = player.currentMediaItemIndex
        val oldPosition = player.currentPosition.coerceAtLeast(0L)
        val oldPlaying = player.playWhenReady
        var replacedCurrent = false
        for (index in 0 until player.mediaItemCount) {
            val item = player.getMediaItemAt(index)
            if (item.mediaId == key) {
                val artwork = if (index == oldIndex) item.mediaMetadata.artworkData else null
                player.replaceMediaItem(index, track.toMediaItem(artwork))
                if (index == oldIndex) replacedCurrent = true
            }
        }
        if (replacedCurrent && oldIndex != C.INDEX_UNSET) {
            player.seekTo(oldIndex, oldPosition)
            player.playWhenReady = oldPlaying
        }
        refreshState()
    }

    fun snapshotForSaving(): SavedSnapshot? {
        val player = controller ?: return null
        if (player.mediaItemCount == 0) return null
        val keys = (0 until player.mediaItemCount).mapNotNull { player.getMediaItemAt(it).mediaId }
        if (keys.isEmpty()) return null
        return SavedSnapshot(
            keys = keys,
            index = player.currentMediaItemIndex.coerceIn(0, keys.lastIndex),
            positionMs = player.currentPosition.coerceAtLeast(0L),
            shuffle = player.shuffleModeEnabled,
            repeatMode = player.repeatMode,
        )
    }

    fun release() {
        persistArtworkJob?.cancel()
        tickerJob?.cancel()
        controller?.removeListener(listener)
        controller = null
        MediaController.releaseFuture(controllerFuture)
        scope.cancel()
    }

    private var persistArtworkJob: Job? = null

    private val _pauseAfterCurrent = MutableStateFlow(false)
    val pauseAfterCurrent: StateFlow<Boolean> = _pauseAfterCurrent.asStateFlow()

    data class SavedSnapshot(
        val keys: List<String>,
        val index: Int,
        val positionMs: Long,
        val shuffle: Boolean,
        val repeatMode: Int,
    )

    private fun startTicker() {
        tickerJob = scope.launch {
            while (isActive) {
                delay(500L)
                val player = controller ?: continue
                if (!player.isPlaying) continue
                _positionMs.value = player.currentPosition.coerceAtLeast(0L)
                val duration = player.duration.takeIf { it != C.TIME_UNSET && it > 0L }
                if (duration != null && _state.value.durationMs != duration) {
                    _state.update { it.copy(durationMs = duration) }
                }
            }
        }
    }

    private fun refreshState(refreshQueue: Boolean = true) {
        val player = controller ?: return
        val metadata = player.currentMediaItem?.mediaMetadata
        val duration = player.duration.takeIf { it != C.TIME_UNSET && it > 0L }
            ?: metadata?.durationMs?.takeIf { it > 0L }
            ?: 0L
        _positionMs.value = player.currentPosition.coerceAtLeast(0L)
        _state.update { old ->
            old.copy(
                connected = true,
                currentId = player.currentMediaItem?.mediaId,
                isPlaying = player.isPlaying,
                playbackState = player.playbackState,
                durationMs = duration,
                bufferedMs = player.bufferedPosition.coerceAtLeast(0L),
                shuffleEnabled = player.shuffleModeEnabled,
                repeatMode = player.repeatMode,
                hasNext = player.hasNextMediaItem(),
                hasPrevious = player.hasPreviousMediaItem(),
                queueSize = player.mediaItemCount,
                currentTitle = metadata?.title?.toString(),
                currentArtist = metadata?.artist?.toString(),
                currentAlbum = metadata?.albumTitle?.toString(),
                artworkBytes = metadata?.artworkData,
            )
        }
        if (refreshQueue) refreshQueue()
    }

    private fun refreshQueue() {
        val player = controller ?: return
        _queue.value = buildQueue(player)
    }

    private fun buildQueue(player: MediaController): List<QueueEntry> {
        val count = player.mediaItemCount
        if (count == 0) return emptyList()
        val timeline = player.currentTimeline
        if (timeline.windowCount == 0) return emptyList()
        val current = player.currentMediaItemIndex
        if (current == C.INDEX_UNSET) return emptyList()

        val repeat = if (player.repeatMode == Player.REPEAT_MODE_ONE) {
            Player.REPEAT_MODE_OFF
        } else {
            player.repeatMode
        }
        val result = ArrayList<QueueEntry>(maxOf(0, count - 1))
        val seen = HashSet<Int>()
        var index = timeline.getNextWindowIndex(current, repeat, player.shuffleModeEnabled)
        while (index != C.INDEX_UNSET &&
            index != current &&
            index in 0 until count &&
            seen.add(index) &&
            result.size < count - 1
        ) {
            val item = player.getMediaItemAt(index)
            val metadata = item.mediaMetadata
            result += QueueEntry(
                timelineIndex = index,
                key = item.mediaId,
                title = metadata.title?.toString() ?: Loc.t("Untitled"),
                artist = metadata.artist?.toString() ?: Loc.t("Unknown artist"),
                album = metadata.albumTitle?.toString().orEmpty(),
                durationMs = metadata.durationMs ?: 0L,
            )
            index = timeline.getNextWindowIndex(index, repeat, player.shuffleModeEnabled)
        }
        return result
    }

    private fun indicesOf(player: Player, key: String): List<Int> {
        val result = ArrayList<Int>()
        for (index in 0 until player.mediaItemCount) {
            if (player.getMediaItemAt(index).mediaId == key) result += index
        }
        return result
    }

    private fun loadArtworkForCurrentIfNeeded() {
        val player = controller ?: return
        val item = player.currentMediaItem ?: return
        if (item.mediaMetadata.artworkData != null) return
        // Replacing the current media item restarts the player at the start of
        // the track. Only do it while paused or right at the start of a track,
        // and always restore the exact position and play state afterwards.
        if (player.isPlaying && player.currentPosition > 1_500L) return
        val key = item.mediaId
        if (!artworkRequested.add(key)) return
        val track = trackLookup[key] ?: return
        persistArtworkJob?.cancel()
        persistArtworkJob = scope.launch {
            val artwork = ArtworkLoader.loadBytes(context, track) ?: return@launch
            val current = controller ?: return@launch
            val index = current.currentMediaItemIndex
            if (index == C.INDEX_UNSET) return@launch
            val currentItem = current.currentMediaItem ?: return@launch
            if (currentItem.mediaId != key || currentItem.mediaMetadata.artworkData != null) return@launch
            val savedPosition = current.currentPosition.coerceAtLeast(0L)
            val savedPlaying = current.playWhenReady
            current.replaceMediaItem(index, track.toMediaItem(artwork))
            current.seekTo(index, savedPosition)
            current.playWhenReady = savedPlaying
        }
    }
}
