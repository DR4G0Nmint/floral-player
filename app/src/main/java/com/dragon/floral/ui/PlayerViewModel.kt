package com.dragon.floral.ui

import android.app.Application
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.MediaItem
import com.dragon.floral.data.AppPreferences
import com.dragon.floral.data.LibraryRepository
import com.dragon.floral.data.LrclibClient
import com.dragon.floral.data.LyricsLoadResult
import com.dragon.floral.data.LyricsRepository
import com.dragon.floral.data.LyricsSource
import com.dragon.floral.data.OnlineLyricsResult
import com.dragon.floral.data.ParsedLyrics
import com.dragon.floral.data.Playlist
import com.dragon.floral.data.Track
import com.dragon.floral.data.TrackPackage
import com.dragon.floral.data.toMediaItem
import com.dragon.floral.playback.PlaybackState
import com.dragon.floral.playback.PlayerController
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import com.yausername.ffmpeg.FFmpeg
import com.dragon.floral.playback.QueueAction
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.UUID

data class LibraryUiState(
    val tracks: List<Track> = emptyList(),
    val isLoading: Boolean = true,
    val loadedOnce: Boolean = false,
)

data class QueueItem(
    val timelineIndex: Int,
    val track: Track,
)

private data class CurrentTrackKey(
    val id: String?,
    val title: String?,
    val artist: String?,
    val album: String?,
    val durationMs: Long,
)

sealed interface LyricsUiState {
    data object Idle : LyricsUiState
    data object Loading : LyricsUiState
    data object Empty : LyricsUiState
    data class Ready(
        val lyrics: ParsedLyrics,
        val source: LyricsSource,
        val canDelete: Boolean,
        val raw: String,
    ) : LyricsUiState
}

data class SleepTimerState(
    val minutes: Int,
    val remainingMs: Long,
)

class PlayerViewModel(application: Application) : AndroidViewModel(application) {

    private val appContext = application.applicationContext
    private val prefs = AppPreferences(appContext)

    private val _userName = MutableStateFlow(prefs.userName())
    val userName: StateFlow<String?> = _userName.asStateFlow()
    private val repository = LibraryRepository(appContext)
    private val lyricsRepository = LyricsRepository(appContext)
    private val controller = PlayerController(appContext)

    val playback: StateFlow<PlaybackState> = controller.state
    val positionMs: StateFlow<Long> = controller.positionMs
    val isPlaying: StateFlow<Boolean> = playback
        .map { it.isPlaying }
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.Eagerly, false)

    private val _library = MutableStateFlow(LibraryUiState())
    val library: StateFlow<LibraryUiState> = _library.asStateFlow()

    private val _favorites = MutableStateFlow(prefs.favorites())
    val favorites: StateFlow<Set<String>> = _favorites.asStateFlow()

    private val _playlists = MutableStateFlow(prefs.playlists())
    val playlists: StateFlow<List<Playlist>> = _playlists.asStateFlow()

    private val _lyrics = MutableStateFlow<LyricsUiState>(LyricsUiState.Idle)
    val lyrics: StateFlow<LyricsUiState> = _lyrics.asStateFlow()

    private val _fetchingLyrics = MutableStateFlow(false)
    val fetchingLyrics: StateFlow<Boolean> = _fetchingLyrics.asStateFlow()

    private val _sleepTimer = MutableStateFlow<SleepTimerState?>(null)
    val sleepTimer: StateFlow<SleepTimerState?> = _sleepTimer.asStateFlow()

    private val messagesChannel = Channel<String>(Channel.BUFFERED)
    val messages = messagesChannel.receiveAsFlow()

    val currentTrack: StateFlow<Track?> = combine(
        playback.map { state ->
            CurrentTrackKey(
                id = state.currentId,
                title = state.currentTitle,
                artist = state.currentArtist,
                album = state.currentAlbum,
                durationMs = state.durationMs,
            )
        }.distinctUntilChanged(),
        _library.map { it.tracks }.distinctUntilChanged(),
    ) { key, tracks ->
        val id = key.id ?: return@combine null
        tracks.firstOrNull { it.key == id } ?: Track(
            key = id,
            uri = Uri.EMPTY,
            title = key.title ?: "Untitled",
            artist = key.artist ?: "Unknown artist",
            album = key.album.orEmpty(),
            durationMs = key.durationMs,
        )
    }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    val upNext: StateFlow<List<QueueItem>> = combine(controller.queue, _library) { entries, lib ->
        val byKey = lib.tracks.associateBy { it.key }
        entries.map { entry ->
            QueueItem(
                timelineIndex = entry.timelineIndex,
                track = byKey[entry.key] ?: Track(
                    key = entry.key,
                    uri = Uri.EMPTY,
                    title = entry.title,
                    artist = entry.artist,
                    album = entry.album,
                    durationMs = entry.durationMs,
                ),
            )
        }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    private var scanJob: Job? = null
    private var sleepJob: Job? = null
    private var hasRestored = false

    init {
        viewModelScope.launch {
            playback.map { it.errorMessage }.filterNotNull().distinctUntilChanged().collect { message ->
                notify(message)
                controller.clearError()
            }
        }

        viewModelScope.launch {
            val idFlow = playback.map { it.currentId }.distinctUntilChanged()
            val libraryFlow = _library.map { it.tracks }.distinctUntilChanged()
            combine(idFlow, libraryFlow) { id, tracks -> id to tracks }.collectLatest { (id, tracks) ->
                if (id == null) {
                    _lyrics.value = LyricsUiState.Idle
                    return@collectLatest
                }
                val track = tracks.firstOrNull { it.key == id }
                if (track == null) {
                    _lyrics.value = LyricsUiState.Empty
                    return@collectLatest
                }
                _lyrics.value = LyricsUiState.Loading
                _lyrics.value = toLyricsState(lyricsRepository.load(track))
            }
        }

        viewModelScope.launch {
            while (isActive) {
                delay(4_000L)
                persistPlayback(clearWhenEmpty = true)
            }
        }
    }

    fun refreshLibrary(): Job {
        scanJob?.cancel()
        val job = viewModelScope.launch {
            _library.update { it.copy(isLoading = true) }
            val result = withContext(Dispatchers.IO) {
                runCatching { repository.scan() }
            }
            result.onSuccess { tracks ->
                _library.value = LibraryUiState(
                    tracks = tracks,
                    isLoading = false,
                    loadedOnce = true,
                )
                controller.updateTrackLookup(tracks.associateBy { it.key })
                if (!hasRestored) {
                    hasRestored = true
                    restorePlayback(tracks)
                }
            }.onFailure {
                _library.update { it.copy(isLoading = false, loadedOnce = true) }
                notify("The music library could not be read. Try again.")
            }
        }
        scanJob = job
        return job
    }

    fun importMusic(uris: List<Uri>) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching { repository.importUris(uris) }.getOrNull()
            }
            refreshLibrary().join()
            notify(result?.summary() ?: "The files could not be imported.")
        }
    }

    fun importYouTubePlaylist(url: String) {
        if (url.isBlank()) return
        viewModelScope.launch {
            val success = withContext(Dispatchers.IO) {
                runCatching {
                    YoutubeDL.getInstance().init(appContext)
                    FFmpeg.getInstance().init(appContext)
                    val dir = repository.libraryDir
                    val request = YoutubeDLRequest(url)
                    request.addOption("-x")
                    request.addOption("--audio-format", "opus")
                    request.addOption("--audio-quality", "0")
                    request.addOption("-P", dir.absolutePath)
                    request.addOption("--no-mtime")
                    YoutubeDL.getInstance().execute(request)
                    true
                }.getOrDefault(false)
            }
            refreshLibrary().join()
            notify(if (success) "YouTube playlist import finished" else "YouTube import failed")
        }
    }

    fun setUserName(name: String): Boolean {
        val clean = name.trim()
        if (clean.isBlank()) return false
        prefs.saveUserName(clean)
        _userName.value = clean
        return true
    }

    fun toggleFavorite(key: String) {
        _favorites.value = prefs.toggleFavorite(key)
    }

    fun createPlaylist(name: String): Boolean {
        val clean = name.trim()
        if (clean.isEmpty()) return false
        val current = _playlists.value
        if (current.any { it.name.equals(clean, ignoreCase = true) }) return false
        val playlist = Playlist(id = UUID.randomUUID().toString(), name = clean)
        persistPlaylists(current + playlist)
        notify("Playlist “$clean” created")
        return true
    }

    fun createPlaylistWithTrack(name: String, track: Track): Boolean {
        val clean = name.trim()
        if (clean.isEmpty()) return false
        val current = _playlists.value
        if (current.any { it.name.equals(clean, ignoreCase = true) }) return false
        val playlist = Playlist(
            id = UUID.randomUUID().toString(),
            name = clean,
            trackKeys = listOf(track.key),
        )
        persistPlaylists(current + playlist)
        notify("“${track.title}” added to new playlist “$clean”")
        return true
    }

    fun renamePlaylist(id: String, name: String): Boolean {
        val clean = name.trim()
        if (clean.isEmpty()) return false
        val current = _playlists.value
        val target = current.firstOrNull { it.id == id } ?: return false
        if (current.any { it.id != id && it.name.equals(clean, ignoreCase = true) }) return false
        if (target.name == clean) return true
        persistPlaylists(current.map { if (it.id == id) it.copy(name = clean) else it })
        notify("Playlist renamed to “$clean”")
        return true
    }

    fun deletePlaylist(id: String) {
        val current = _playlists.value
        val target = current.firstOrNull { it.id == id } ?: return
        persistPlaylists(current.filterNot { it.id == id })
        notify("Playlist “${target.name}” deleted")
    }

    fun addToPlaylist(playlistId: String, track: Track) {
        val current = _playlists.value
        val playlist = current.firstOrNull { it.id == playlistId } ?: return
        if (track.key in playlist.trackKeys) {
            notify("“${track.title}” is already in “${playlist.name}”")
            return
        }
        persistPlaylists(
            current.map {
                if (it.id == playlistId) it.copy(trackKeys = it.trackKeys + track.key) else it
            },
        )
        notify("“${track.title}” added to “${playlist.name}”")
    }

    fun removeFromPlaylist(playlistId: String, trackKey: String) {
        val current = _playlists.value
        val playlist = current.firstOrNull { it.id == playlistId } ?: return
        persistPlaylists(
            current.map {
                if (it.id == playlistId) it.copy(trackKeys = it.trackKeys - trackKey) else it
            },
        )
        notify("Removed from “${playlist.name}”")
    }

    fun playTracks(tracks: List<Track>, startIndex: Int) {
        if (tracks.isEmpty()) return
        viewModelScope.launch {
            val start = startIndex.coerceIn(0, tracks.lastIndex)
            val firstItem = controller.prepareMediaItem(tracks[start])
            val items = tracks.mapIndexed { index, track ->
                if (index == start) firstItem else track.toMediaItem()
            }
            controller.playQueue(items, start)
        }
    }

    fun togglePlayPause() = controller.togglePlayPause()

    fun seekTo(positionMs: Long) = controller.seekTo(positionMs)

    fun seekToIndex(index: Int) = controller.seekToIndex(index)

    fun skipNext() = controller.skipNext()

    fun skipPrevious() = controller.skipPrevious()

    fun toggleShuffle() = controller.toggleShuffle()

    fun cycleRepeatMode() = controller.cycleRepeatMode()

    fun playNext(track: Track) {
        viewModelScope.launch {
            val item = controller.prepareMediaItem(track)
            when (controller.playNext(item)) {
                QueueAction.ADDED -> notify("“${track.title}” plays next")
                QueueAction.MOVED_NEXT -> notify("“${track.title}” moved to play next")
                QueueAction.ALREADY_PLAYING -> notify("“${track.title}” is already playing")
                QueueAction.ALREADY_QUEUED -> notify("“${track.title}” is already queued")
                QueueAction.UNAVAILABLE -> notify("The player is not ready yet")
            }
        }
    }

    fun addToQueue(track: Track) {
        viewModelScope.launch {
            val item = controller.prepareMediaItem(track)
            when (controller.addToQueue(item)) {
                QueueAction.ADDED -> notify("“${track.title}” added to queue")
                QueueAction.MOVED_NEXT -> notify("“${track.title}” added to queue")
                QueueAction.ALREADY_PLAYING -> notify("“${track.title}” is already playing")
                QueueAction.ALREADY_QUEUED -> notify("“${track.title}” is already in your queue")
                QueueAction.UNAVAILABLE -> notify("The player is not ready yet")
            }
        }
    }

    fun removeQueueItem(timelineIndex: Int) = controller.removeQueueItem(timelineIndex)

    fun saveLyrics(raw: String) {
        val track = currentTrack.value ?: return
        viewModelScope.launch {
            val saved = lyricsRepository.save(track, raw)
            if (!saved) {
                notify("Lyrics could not be saved.")
                return@launch
            }
            reloadLibraryAndLyrics(track.key)
            notify("Lyrics saved with “${track.title}”")
        }
    }

    fun removeSavedLyrics() {
        val track = currentTrack.value ?: return
        viewModelScope.launch {
            lyricsRepository.deleteSaved(track)
            reloadLibraryAndLyrics(track.key)
            notify("Lyrics removed from the song pack")
        }
    }

    fun importLrc(uri: Uri) {
        val track = currentTrack.value ?: return
        viewModelScope.launch {
            val text = withContext(Dispatchers.IO) { readTextLimited(uri, 2 * 1024 * 1024) }
            if (text == null) {
                notify("The LRC file could not be read.")
                return@launch
            }
            if (!lyricsRepository.save(track, text)) {
                notify("That file has no usable lyrics.")
                return@launch
            }
            reloadLibraryAndLyrics(track.key)
            notify("LRC lyrics saved with “${track.title}”")
        }
    }

    fun fetchLyricsOnline() {
        if (_fetchingLyrics.value) return
        val track = currentTrack.value ?: return
        viewModelScope.launch {
            _fetchingLyrics.value = true
            try {
                when (val result = LrclibClient.fetch(track.title, track.artist, track.album, track.durationMs)) {
                    is OnlineLyricsResult.Found -> {
                        if (lyricsRepository.save(track, result.raw)) {
                            reloadLibraryAndLyrics(track.key)
                            notify(
                                if (result.synced) {
                                    "Synced lyrics fetched and saved with “${track.title}”"
                                } else {
                                    "Lyrics fetched and saved with “${track.title}”"
                                },
                            )
                        } else {
                            notify("The fetched lyrics could not be saved.")
                        }
                    }

                    OnlineLyricsResult.NotFound -> notify("No lyrics found online for “${track.title}”.")
                    is OnlineLyricsResult.Error -> notify(result.message)
                }
            } finally {
                _fetchingLyrics.value = false
            }
        }
    }

    fun setCustomArtwork(track: Track, uri: Uri) {
        viewModelScope.launch {
            val audio = track.directPath?.let(::File)
            val bytes = withContext(Dispatchers.IO) { prepareArtwork(uri) }
            if (audio == null || bytes == null) {
                notify("The artwork could not be loaded.")
                return@launch
            }
            val saved = withContext(Dispatchers.IO) {
                runCatching {
                    TrackPackage.writeArtwork(audio, bytes)
                    true
                }.getOrDefault(false)
            }
            if (!saved) {
                notify("The artwork could not be saved.")
                return@launch
            }
            refreshLibrary().join()
            controller.refreshArtworkForTrack(track.key)
            notify("Artwork saved with “${track.title}”")
        }
    }

    fun removeCustomArtwork(track: Track) {
        viewModelScope.launch {
            val audio = track.directPath?.let(::File) ?: return@launch
            withContext(Dispatchers.IO) { runCatching { TrackPackage.removeArtwork(audio) } }
            refreshLibrary().join()
            controller.refreshArtworkForTrack(track.key)
            notify("Custom artwork removed")
        }
    }

    fun setSleepTimer(minutes: Int?) {
        sleepJob?.cancel()
        sleepJob = null
        if (minutes == null) {
            _sleepTimer.value = null
            return
        }
        val durationMs = minutes * 60_000L
        val endAt = SystemClock.elapsedRealtime() + durationMs
        _sleepTimer.value = SleepTimerState(minutes, durationMs)
        sleepJob = viewModelScope.launch {
            while (isActive) {
                val remaining = endAt - SystemClock.elapsedRealtime()
                if (remaining <= 0L) {
                    _sleepTimer.value = null
                    if (playback.value.isPlaying) {
                        controller.togglePlayPause()
                        notify("Sleep timer ended. Playback paused.")
                    }
                    break
                }
                _sleepTimer.value = SleepTimerState(minutes, remaining)
                delay(500L)
            }
        }
    }

    override fun onCleared() {
        persistPlayback(clearWhenEmpty = false)
        sleepJob?.cancel()
        scanJob?.cancel()
        controller.release()
        super.onCleared()
    }

    private fun persistPlaylists(next: List<Playlist>) {
        _playlists.value = next
        prefs.savePlaylists(next)
    }

    private fun notify(message: String) {
        messagesChannel.trySend(message)
    }

    private suspend fun reloadLibraryAndLyrics(key: String) {
        refreshLibrary().join()
        val track = _library.value.tracks.firstOrNull { it.key == key } ?: currentTrack.value
        if (track != null) {
            _lyrics.value = toLyricsState(lyricsRepository.load(track))
        }
    }

    private fun readTextLimited(uri: Uri, limit: Int): String? = runCatching {
        appContext.contentResolver.openInputStream(uri)?.use { input ->
            val out = ByteArrayOutputStream()
            val buffer = ByteArray(16 * 1024)
            var total = 0
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                total += read
                if (total > limit) return null
                out.write(buffer, 0, read)
            }
            out.toString(Charsets.UTF_8.name())
        }
    }.getOrNull()

    private fun prepareArtwork(uri: Uri): ByteArray? = runCatching {
        val resolver = appContext.contentResolver
        val decoded: Bitmap? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val source = ImageDecoder.createSource(resolver, uri)
            ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                val width = info.size.width
                val height = info.size.height
                val largest = maxOf(width, height)
                if (largest > MAX_ARTWORK_SIZE) {
                    val scale = MAX_ARTWORK_SIZE.toFloat() / largest
                    decoder.setTargetSize(
                        (width * scale).toInt().coerceAtLeast(1),
                        (height * scale).toInt().coerceAtLeast(1),
                    )
                }
            }
        } else {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
            var sample = 1
            while (bounds.outWidth / (sample * 2) >= MAX_ARTWORK_SIZE ||
                bounds.outHeight / (sample * 2) >= MAX_ARTWORK_SIZE
            ) {
                sample *= 2
            }
            resolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(
                    it,
                    null,
                    BitmapFactory.Options().apply { inSampleSize = sample },
                )
            }
        }
        val bitmap = decoded ?: return null

        val out = ByteArrayOutputStream()
        if (!bitmap.compress(Bitmap.CompressFormat.JPEG, 90, out)) return null
        out.toByteArray()
    }.getOrNull()

    private fun persistPlayback(clearWhenEmpty: Boolean) {
        if (!hasRestored) return
        val snapshot = controller.snapshotForSaving()
        if (snapshot != null) {
            prefs.savePlayback(
                keys = snapshot.keys,
                index = snapshot.index,
                positionMs = snapshot.positionMs,
                shuffle = snapshot.shuffle,
                repeatMode = snapshot.repeatMode,
            )
        } else if (clearWhenEmpty) {
            prefs.clearPlayback()
        }
    }

    private fun restorePlayback(tracks: List<Track>) {
        val saved = prefs.savedPlayback() ?: return
        val byKey = tracks.associateBy { it.key }
        val restored = saved.keys.mapNotNull { key -> byKey[key]?.let { key to it } }
        if (restored.isEmpty()) return
        val savedCurrentKey = saved.keys.getOrNull(saved.index)
        val restoredStart = restored.indexOfFirst { it.first == savedCurrentKey }.takeIf { it >= 0 } ?: 0
        val items: List<MediaItem> = restored.map { (_, track) -> track.toMediaItem() }
        controller.restoreQueue(
            items = items,
            startIndex = restoredStart,
            positionMs = if (restored[restoredStart].first == savedCurrentKey) saved.positionMs else 0L,
            shuffle = saved.shuffle,
            repeatMode = saved.repeatMode,
        )
    }

    private fun toLyricsState(result: LyricsLoadResult): LyricsUiState = when (result) {
        LyricsLoadResult.None -> LyricsUiState.Empty
        is LyricsLoadResult.Found -> LyricsUiState.Ready(
            lyrics = result.lyrics,
            source = result.source,
            canDelete = result.canDelete,
            raw = result.raw,
        )
    }

    private companion object {
        const val MAX_ARTWORK_SIZE = 1400
    }
}
