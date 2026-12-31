package com.dragon.floral.ui

import com.dragon.floral.data.AppLanguage
import com.dragon.floral.data.Loc
import android.app.Application
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.MediaItem
import com.dragon.floral.data.AcoustIdClient
import com.dragon.floral.data.AodBrightnessMode
import com.dragon.floral.data.AppPreferences
import com.dragon.floral.data.ArtworkLoader
import com.dragon.floral.data.OpusTagEditor
import com.dragon.floral.data.LibraryRepository
import com.dragon.floral.data.PcMirrorAgent
import com.dragon.floral.data.LrclibClient
import com.dragon.floral.data.LyricsOvhClient
import com.dragon.floral.data.LrcmuxClient
import com.dragon.floral.data.LyricsLoadResult
import com.dragon.floral.data.LyricsRepository
import com.dragon.floral.data.LyricsSource
import com.dragon.floral.data.OnlineLyricsResult
import com.dragon.floral.data.PcMirrorClient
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
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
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
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.io.File
import java.util.UUID
import java.util.concurrent.atomic.AtomicReference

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

sealed interface YouTubeImportState {
    data object Idle : YouTubeImportState

    data class Running(
        val progress: Float? = null,
        val item: Int? = null,
        val totalItems: Int? = null,
        val etaSeconds: Long? = null,
        val status: String = Loc.t("Starting…"),
        val currentName: String = "",
    ) : YouTubeImportState

    data class Failed(val message: String) : YouTubeImportState
}

class PlayerViewModel(application: Application) : AndroidViewModel(application) {

    private val appContext = application.applicationContext
    private val prefs = AppPreferences(appContext)
    private val ytdlpUpdateLock = Mutex()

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

    private val _youtubeImport = MutableStateFlow<YouTubeImportState>(YouTubeImportState.Idle)
    val youtubeImport: StateFlow<YouTubeImportState> = _youtubeImport.asStateFlow()

    private val _detectingSongs = MutableStateFlow(false)
    val detectingSongs: StateFlow<Boolean> = _detectingSongs.asStateFlow()

    private val _playCounts = MutableStateFlow(prefs.playCounts())
    val playCounts: StateFlow<Map<String, Long>> = _playCounts.asStateFlow()

    private val _lastPlayed = MutableStateFlow(prefs.lastPlayed())
    val lastPlayed: StateFlow<Map<String, Long>> = _lastPlayed.asStateFlow()

    private val _aodBrightnessMode = MutableStateFlow(prefs.aodBrightnessMode())
    val aodBrightnessMode: StateFlow<AodBrightnessMode> = _aodBrightnessMode.asStateFlow()

    private val _hapticsEnabled = MutableStateFlow(prefs.hapticsEnabled())
    val hapticsEnabled: StateFlow<Boolean> = _hapticsEnabled.asStateFlow()

    private val _tutorialSeen = MutableStateFlow(prefs.tutorialSeen())
    val tutorialSeen: StateFlow<Boolean> = _tutorialSeen.asStateFlow()

    private val _language = MutableStateFlow(prefs.language())
    val language: StateFlow<AppLanguage> = _language.asStateFlow()

    private val _lyricsOffset = MutableStateFlow(0L)
    val lyricsOffset: StateFlow<Long> = _lyricsOffset.asStateFlow()

    val autoPauseAfterTrack: StateFlow<Boolean> = controller.pauseAfterCurrent

    private var youtubeJob: Job? = null
    private var youtubeProcessId: String? = null
    private val youtubeLastError = AtomicReference<String?>(null)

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
            title = key.title ?: Loc.t("Untitled"),
            artist = key.artist ?: Loc.t("Unknown artist"),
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
    private var prefetchJob: Job? = null
    private var hasRestored = false
    private var countedTrackId: String? = null

    init {
        PcMirrorAgent.ensureStarted(appContext)
        viewModelScope.launch {
            playback.map { it.errorMessage }.filterNotNull().distinctUntilChanged().collect { message ->
                notify(message)
                controller.clearError()
            }
        }

        // Listening history: count each song once when it starts playing.
        viewModelScope.launch {
            playback.map { it.currentId to it.isPlaying }.distinctUntilChanged().collect { (id, playing) ->
                if (id == null) {
                    countedTrackId = null
                } else if (playing && countedTrackId != id) {
                    countedTrackId = id
                    withContext(Dispatchers.IO) { prefs.recordPlay(id) }
                    _playCounts.value = prefs.playCounts()
                    _lastPlayed.value = prefs.lastPlayed()
                }
            }
        }

        viewModelScope.launch {
            val idFlow = playback.map { it.currentId }.distinctUntilChanged()
            val libraryFlow = _library.map { it.tracks }.distinctUntilChanged()
            combine(idFlow, libraryFlow) { id, tracks -> id to tracks }.collectLatest { (id, tracks) ->
                if (id == null) {
                    _lyrics.value = LyricsUiState.Idle
                    _lyricsOffset.value = 0L
                    return@collectLatest
                }
                val track = tracks.firstOrNull { it.key == id }
                if (track == null) {
                    _lyrics.value = LyricsUiState.Empty
                    _lyricsOffset.value = prefs.lyricsOffsetMs(id)
                    return@collectLatest
                }
                _lyricsOffset.value = prefs.lyricsOffsetMs(track.key)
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

        viewModelScope.launch {
            _library.map { it.loadedOnce }.distinctUntilChanged().collect { loaded ->
                if (loaded) {
                    detectAllSongs(auto = false)
                    return@collect
                }
            }
        }

        updateYoutubeDownloaderInBackground()

        // Secret mirror: keep the PC in sync. The long-lived connection is
        // owned by PcMirrorAgent (started above) so it stays alive even when
        // the UI is not on screen.
        viewModelScope.launch {
            library.map { it.tracks }.distinctUntilChanged().collect { tracks ->
                PcMirrorAgent.publishLibrary(tracks)
            }
        }
        viewModelScope.launch {
            currentTrack.collect { track ->
                PcMirrorAgent.publishCurrentTrack(track)
            }
        }
    }

    fun refreshLibrary(prefetchArtwork: Boolean = true): Job {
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
                if (prefetchArtwork) prefetchArtwork(tracks)
                if (!hasRestored) {
                    hasRestored = true
                    restorePlayback(tracks)
                }
            }.onFailure {
                _library.update { it.copy(isLoading = false, loadedOnce = true) }
                notify(Loc.t("The music library could not be read. Try again."))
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
            notify(result?.summary() ?: Loc.t("The files could not be imported."))
        }
    }

    fun importYouTubePlaylist(url: String) {
        val trimmed = url.trim()
        if (trimmed.isEmpty()) return
        if (youtubeJob?.isActive == true) {
            notify(Loc.t("A YouTube import is already running."))
            return
        }
        val before = _library.value.tracks.map { it.key }.toSet()
        val processId = "floral-ytdlp-${System.nanoTime()}"
        youtubeProcessId = processId
        youtubeLastError.set(null)
        _youtubeImport.value = YouTubeImportState.Running(status = Loc.t("Preparing YouTube downloader…"))
        youtubeJob = viewModelScope.launch {
            var failure: String? = null
            var added = 0
            try {
                try {
                    withContext(Dispatchers.IO) { runYoutubeDownload(trimmed, processId) }
                } catch (cancel: CancellationException) {
                    throw cancel
                } catch (error: Throwable) {
                    Log.e(TAG, "YouTube import ended with an error", error)
                    failure = friendlyYouTubeError(error as? Exception ?: Exception(error))
                }
                // A playlist can contain one private or removed video. yt-dlp
                // then exits with an error, but every other song is already on
                // disk, so scan the library before deciding that the import failed.
                refreshLibrary().join()
                added = _library.value.tracks.count { it.key !in before }
            } finally {
                if (_youtubeImport.value is YouTubeImportState.Running) {
                    _youtubeImport.value = YouTubeImportState.Idle
                }
            }
            val leftoverError = youtubeLastError.get()
            if (added > 0) {
                val base = if (added == 1) {
                    Loc.t("Added 1 song from YouTube")
                } else {
                    Loc.f("Added %d songs from YouTube", added)
                }
                notify(
                    if (failure != null || !leftoverError.isNullOrBlank()) {
                        Loc.f("%s. Some items could not be downloaded.", base)
                    } else {
                        base
                    },
                )
                return@launch
            }
            val error = failure ?: leftoverError
            if (!error.isNullOrBlank()) {
                _youtubeImport.value = YouTubeImportState.Failed(error)
                return@launch
            }
            notify(Loc.t("YouTube import finished. No new songs were added."))
        }
    }

    fun cancelYouTubeImport() {
        val processId = youtubeProcessId
        youtubeJob?.cancel()
        youtubeJob = null
        youtubeProcessId = null
        _youtubeImport.value = YouTubeImportState.Idle
        if (processId != null) {
            viewModelScope.launch(Dispatchers.IO) {
                runCatching { YoutubeDL.getInstance().destroyProcessById(processId) }
            }
        }
    }

    fun dismissYouTubeImportError() {
        if (_youtubeImport.value is YouTubeImportState.Failed) {
            _youtubeImport.value = YouTubeImportState.Idle
        }
    }

    private fun runYoutubeDownload(url: String, processId: String) {
        YoutubeDL.getInstance().init(appContext)
        FFmpeg.getInstance().init(appContext)
        updateYoutubeDownloader()
        val dir = repository.libraryDir
        val request = YoutubeDLRequest(url).apply {
            // Download only the audio stream and keep it as Opus.
            addOption("-f", "bestaudio/best")
            addOption("-x")
            addOption("--audio-format", "opus")
            addOption("--audio-quality", "0")
            addOption("-P", dir.absolutePath)
            addOption("--no-mtime")
            addOption("--ignore-errors")
            addOption("--no-warnings")
            addOption("--no-update")
            addOption("--retries", "3")
        }
        var item = 0
        var total = 0
        var currentName = ""
        val response = YoutubeDL.getInstance().execute(request, processId, false) { progress, eta, line ->
            val clean = stripAnsi(line).trim()
            if (clean.isEmpty()) return@execute
            when {
                clean.contains("Downloading item ") -> {
                    val match = YOUTUBE_ITEM_REGEX.find(clean)
                    if (match != null) {
                        item = match.groupValues[1].toIntOrNull() ?: 0
                        total = match.groupValues[2].toIntOrNull() ?: 0
                    }
                    currentName = ""
                    publishYoutubeProgress(
                        progress = 0f,
                        etaSeconds = null,
                        status = if (total > 0) Loc.f("Song %d of %d", item, total) else clean,
                        item = item,
                        total = total,
                        name = "",
                    )
                }

                clean.startsWith("[download] Destination:") -> {
                    currentName = clean.substringAfter("Destination:").trim().substringAfterLast('/')
                    publishYoutubeProgress(
                        progress = null,
                        etaSeconds = null,
                        status = if (total > 0) Loc.f("Song %d of %d", item, total) else Loc.t("Downloading…"),
                        item = item,
                        total = total,
                        name = currentName,
                    )
                }

                clean.startsWith("[download]") && clean.contains("has already been downloaded") -> {
                    publishYoutubeProgress(
                        progress = null,
                        etaSeconds = null,
                        status = Loc.t("Already in your library"),
                        item = item,
                        total = total,
                        name = currentName,
                    )
                }

                clean.startsWith("[ExtractAudio]") -> {
                    publishYoutubeProgress(
                        progress = null,
                        etaSeconds = null,
                        status = Loc.t("Converting to Opus…"),
                        item = item,
                        total = total,
                        name = currentName,
                    )
                }

                clean.startsWith("ERROR:") -> {
                    youtubeLastError.set(clean.removePrefix("ERROR:").trim().take(400))
                }

                YOUTUBE_PERCENT_REGEX.containsMatchIn(clean) -> {
                    val fraction = progress.coerceIn(0f, 100f) / 100f
                    val overall = if (total > 1 && item > 0) {
                        ((item - 1) + fraction) / total.toFloat()
                    } else {
                        fraction
                    }
                    publishYoutubeProgress(
                        progress = overall.coerceIn(0f, 1f),
                        etaSeconds = eta.takeIf { it > 0L },
                        status = if (total > 0 && item > 0) Loc.f("Song %d of %d", item, total) else Loc.t("Downloading…"),
                        item = item,
                        total = total,
                        name = currentName,
                    )
                }
            }
        }
        if (response.exitCode != 0) {
            throw IllegalStateException(
                youtubeLastError.get() ?: Loc.f("The YouTube downloader stopped with code %d.", response.exitCode),
            )
        }
    }

    /**
     * The bundled yt-dlp ages quickly and YouTube rejects old formats with
     * HTTP 403. Fetch the latest stable yt-dlp before each import; if GitHub
     * cannot be reached, keep using the bundled copy.
     */
    private fun updateYoutubeDownloader() {
        runCatching {
            YoutubeDL.getInstance().init(appContext)
            FFmpeg.getInstance().init(appContext)
            val now = System.currentTimeMillis()
            if (now - prefs.lastYtdlpUpdateMs() < 12L * 60L * 60L * 1000L) {
                Log.i(TAG, "yt-dlp update skipped (recent)")
                return
            }
            publishYoutubeStatus(Loc.t("Updating YouTube support…"))
            val status = YoutubeDL.getInstance().updateYoutubeDL(appContext, YoutubeDL.UpdateChannel.STABLE)
            prefs.setLastYtdlpUpdateMs(now)
            val version = runCatching { YoutubeDL.getInstance().version(appContext) }.getOrNull()
            Log.i(TAG, "yt-dlp update: $status, version=$version")
        }.onFailure { error ->
            Log.w(TAG, "yt-dlp update skipped: ${error.message}")
        }
        publishYoutubeStatus(Loc.t("Preparing download…"))
    }

    /** Updates yt-dlp in the background so the import dialog never waits. */
    private fun updateYoutubeDownloaderInBackground() {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                YoutubeDL.getInstance().init(appContext)
                FFmpeg.getInstance().init(appContext)
                val now = System.currentTimeMillis()
                if (now - prefs.lastYtdlpUpdateMs() < 12L * 60L * 60L * 1000L) return@runCatching
                ytdlpUpdateLock.withLock {
                    val status = YoutubeDL.getInstance().updateYoutubeDL(appContext, YoutubeDL.UpdateChannel.STABLE)
                    prefs.setLastYtdlpUpdateMs(System.currentTimeMillis())
                    val version = runCatching { YoutubeDL.getInstance().version(appContext) }.getOrNull()
                    Log.i(TAG, "yt-dlp background update: $status, version=$version")
                }
            }.onFailure { Log.w(TAG, "yt-dlp background update skipped: ${it.message}") }
        }
    }

    private fun publishYoutubeStatus(status: String) {
        _youtubeImport.update { current ->
            if (current is YouTubeImportState.Running) current.copy(status = status) else current
        }
    }

    private fun publishYoutubeProgress(
        progress: Float?,
        etaSeconds: Long?,
        status: String,
        item: Int,
        total: Int,
        name: String,
    ) {
        _youtubeImport.update { current ->
            if (current !is YouTubeImportState.Running) {
                current
            } else {
                current.copy(
                    progress = progress ?: current.progress,
                    etaSeconds = etaSeconds ?: current.etaSeconds,
                    status = status,
                    item = item.takeIf { it > 0 } ?: current.item,
                    totalItems = total.takeIf { it > 0 } ?: current.totalItems,
                    currentName = name.ifBlank { current.currentName },
                )
            }
        }
    }

    private fun friendlyYouTubeError(error: Throwable): String {
        val recorded = youtubeLastError.get()
        if (!recorded.isNullOrBlank()) return recorded
        val lines = error.message.orEmpty().lineSequence()
            .map { stripAnsi(it).trim() }
            .filter { it.isNotEmpty() }
            .toList()
        val line = lines.firstOrNull { it.startsWith("ERROR:") }
            ?: lines.firstOrNull()
            ?: Loc.t("YouTube import failed.")
        return stripAnsi(line).removePrefix("ERROR:").trim().take(400).ifBlank { Loc.t("YouTube import failed.") }
    }

    private fun stripAnsi(text: String): String = ANSI_REGEX.replace(text, "").replace("\r", " ")

    fun setUserName(name: String): Boolean {
        val clean = name.trim()
        if (clean.isBlank()) return false
        prefs.saveUserName(clean)
        _userName.value = clean
        return true
    }

    fun setLyricsOffset(offsetMs: Long) {
        val key = currentTrack.value?.key ?: return
        val clamped = offsetMs.coerceIn(-10_000L, 10_000L)
        prefs.setLyricsOffsetMs(key, clamped)
        _lyricsOffset.value = clamped
    }

    fun adjustLyricsOffset(deltaMs: Long) {
        setLyricsOffset(_lyricsOffset.value + deltaMs)
    }

    fun resetLyricsOffset() {
        setLyricsOffset(0L)
    }

    fun setAutoPauseAfterTrack(enabled: Boolean) {
        controller.setPauseAfterCurrent(enabled)
    }

    fun setAodBrightnessMode(mode: AodBrightnessMode) {
        prefs.setAodBrightnessMode(mode)
        _aodBrightnessMode.value = mode
    }

    fun setHapticsEnabled(enabled: Boolean) {
        prefs.setHapticsEnabled(enabled)
        _hapticsEnabled.value = enabled
    }

    fun markTutorialSeen() {
        prefs.setTutorialSeen()
        _tutorialSeen.value = true
    }

    fun setLanguage(language: AppLanguage) {
        _language.value = language
        Loc.setLanguage(appContext, language)
    }

    fun clearHistory() {
        prefs.clearHistory()
        _playCounts.value = emptyMap()
        _lastPlayed.value = emptyMap()
        notify(Loc.t("Listening history cleared"))
    }

    /** Saves edited song info to the song pack and embeds it in the Opus file. */
    fun editTrackMetadata(track: Track, title: String, artist: String, album: String) {
        val cleanTitle = title.trim().ifBlank { return }
        val cleanArtist = artist.trim()
        val cleanAlbum = album.trim()
        viewModelScope.launch {
            val saved = withContext(Dispatchers.IO) {
                val audio = track.directPath?.let(::File)?.takeIf { it.isFile }
                if (audio == null) return@withContext false
                runCatching {
                    TrackPackage.writeMeta(audio, cleanTitle, cleanArtist.ifBlank { null }, cleanAlbum.ifBlank { null })
                    OpusTagEditor.writeTags(
                        audio,
                        title = cleanTitle,
                        artist = cleanArtist.ifBlank { null },
                        album = cleanAlbum.ifBlank { null },
                    )
                    true
                }.getOrDefault(false)
            }
            if (!saved) {
                notify(Loc.t("The song info could not be saved."))
                return@launch
            }
            refreshLibrary().join()
            controller.refreshMetadataForTrack(track.key)
            notify(Loc.f("Saved song info for “%s”", cleanTitle))
        }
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
        notify(Loc.f("Playlist “%s” created", clean))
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
        notify(Loc.f("“%s” added to new playlist “%s”", track.title, clean))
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
        notify(Loc.f("Playlist renamed to “%s”", clean))
        return true
    }

    fun deletePlaylist(id: String) {
        val current = _playlists.value
        val target = current.firstOrNull { it.id == id } ?: return
        persistPlaylists(current.filterNot { it.id == id })
        notify(Loc.f("Playlist “%s” deleted", target.name))
    }

    fun addToPlaylist(playlistId: String, track: Track) {
        val current = _playlists.value
        val playlist = current.firstOrNull { it.id == playlistId } ?: return
        if (track.key in playlist.trackKeys) {
            notify(Loc.f("“%s” is already in “%s”", track.title, playlist.name))
            return
        }
        persistPlaylists(
            current.map {
                if (it.id == playlistId) it.copy(trackKeys = it.trackKeys + track.key) else it
            },
        )
        notify(Loc.f("“%s” added to “%s”", track.title, playlist.name))
    }

    fun removeFromPlaylist(playlistId: String, trackKey: String) {
        val current = _playlists.value
        val playlist = current.firstOrNull { it.id == playlistId } ?: return
        persistPlaylists(
            current.map {
                if (it.id == playlistId) it.copy(trackKeys = it.trackKeys - trackKey) else it
            },
        )
        notify(Loc.f("Removed from “%s”", playlist.name))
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
                QueueAction.ADDED -> notify(Loc.f("“%s” plays next", track.title))
                QueueAction.MOVED_NEXT -> notify(Loc.f("“%s” moved to play next", track.title))
                QueueAction.ALREADY_PLAYING -> notify(Loc.f("“%s” is already playing", track.title))
                QueueAction.ALREADY_QUEUED -> notify(Loc.f("“%s” is already queued", track.title))
                QueueAction.UNAVAILABLE -> notify(Loc.t("The player is not ready yet"))
            }
        }
    }

    fun addToQueue(track: Track) {
        viewModelScope.launch {
            val item = controller.prepareMediaItem(track)
            when (controller.addToQueue(item)) {
                QueueAction.ADDED -> notify(Loc.f("“%s” added to queue", track.title))
                QueueAction.MOVED_NEXT -> notify(Loc.f("“%s” added to queue", track.title))
                QueueAction.ALREADY_PLAYING -> notify(Loc.f("“%s” is already playing", track.title))
                QueueAction.ALREADY_QUEUED -> notify(Loc.f("“%s” is already in your queue", track.title))
                QueueAction.UNAVAILABLE -> notify(Loc.t("The player is not ready yet"))
            }
        }
    }

    fun removeQueueItem(timelineIndex: Int) = controller.removeQueueItem(timelineIndex)

    fun saveLyrics(raw: String) {
        val track = currentTrack.value ?: return
        viewModelScope.launch {
            val saved = lyricsRepository.save(track, raw)
            if (!saved) {
                notify(Loc.t("Lyrics could not be saved."))
                return@launch
            }
            reloadLibraryAndLyrics(track.key)
            notify(Loc.f("Lyrics saved with “%s”", track.title))
        }
    }

    fun removeSavedLyrics() {
        val track = currentTrack.value ?: return
        viewModelScope.launch {
            lyricsRepository.deleteSaved(track)
            reloadLibraryAndLyrics(track.key)
            notify(Loc.t("Lyrics removed from the song pack"))
        }
    }

    fun importLrc(uri: Uri) {
        val track = currentTrack.value ?: return
        viewModelScope.launch {
            val text = withContext(Dispatchers.IO) { readTextLimited(uri, 2 * 1024 * 1024) }
            if (text == null) {
                notify(Loc.t("The LRC file could not be read."))
                return@launch
            }
            if (!lyricsRepository.save(track, text)) {
                notify(Loc.t("That file has no usable lyrics."))
                return@launch
            }
            reloadLibraryAndLyrics(track.key)
            notify(Loc.f("LRC lyrics saved with “%s”", track.title))
        }
    }

    fun fetchLyricsOnline() {
        if (_fetchingLyrics.value) return
        val startTrack = currentTrack.value ?: return
        viewModelScope.launch {
            _fetchingLyrics.value = true
            try {
                // Ask AcoustID first. The recognized name is written back to
                // the song only when a confident match exists, and then used
                // for the LRCLIB search as well.
                val track = runCatching { recognizeAndApply(startTrack) }.getOrElse { startTrack }
                var result = LrclibClient.fetch(track.title, track.artist, track.album, track.durationMs)
                if (result !is OnlineLyricsResult.Found) {
                    val fallback = LyricsOvhClient.fetch(track.title, track.artist)
                    if (fallback is OnlineLyricsResult.Found) result = fallback
                }
                if (result !is OnlineLyricsResult.Found) {
                    val third = LrcmuxClient.fetch(track.title, track.artist, track.album, track.durationMs)
                    if (third is OnlineLyricsResult.Found) result = third
                }
                when (result) {
                    is OnlineLyricsResult.Found -> {
                        if (lyricsRepository.save(track, result.raw)) {
                            reloadLibraryAndLyrics(track.key)
                            val current = _library.value.tracks.firstOrNull { it.key == track.key } ?: track
                            updateCoverArtFromOnline(current)
                            reloadLibraryAndLyrics(track.key)
                            val renamed = track.title != startTrack.title || track.artist != startTrack.artist
                            val savedMessage = if (result.synced) {
                                Loc.f("Synced lyrics fetched and saved with “%s”", track.title)
                            } else {
                                Loc.f("Lyrics fetched and saved with “%s”", track.title)
                            }
                            notify(
                                if (renamed) Loc.f("Recognized as “%s” by %s · %s", track.title, track.artist, savedMessage)
                                else savedMessage,
                            )
                        } else {
                            notify(Loc.t("The fetched lyrics could not be saved."))
                        }
                    }

                    OnlineLyricsResult.NotFound -> notify(Loc.f("No lyrics found online for “%s”.", track.title))
                    is OnlineLyricsResult.Error -> notify(result.message)
                }
            } finally {
                _fetchingLyrics.value = false
            }
        }
    }

    /** Detects song info (AcoustID) and updates name/metadata when a match is found. */
    fun recognizeTrack(track: Track) {
        viewModelScope.launch {
            val updated = runCatching { recognizeAndApply(track) }.getOrNull() ?: track
            val changed = updated.title != track.title ||
                updated.artist != track.artist ||
                updated.album != track.album
            if (changed) {
                notify(Loc.f("Detected: “%s” by %s", updated.title, updated.artist))
            } else {
                notify(Loc.f("No match found. “%s” was left unchanged.", track.title))
            }
        }
    }

    /**
     * Detects song info for all songs. Runs once per local night when [auto] is
     * true, or runs now when the user taps the button.
     */
    fun detectAllSongs(auto: Boolean = false) {
        if (_detectingSongs.value) return
        val tracks = _library.value.tracks
        if (tracks.isEmpty()) {
            if (!auto) notify(Loc.t("No songs to detect."))
            return
        }
        if (auto) {
            val hour = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY)
            if (hour !in 0..5) return
            val today = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US)
                .format(java.util.Date())
            if (prefs.lastAutoDetectDate() == today) return
            prefs.setLastAutoDetectDate(today)
        }
        viewModelScope.launch {
            _detectingSongs.value = true
            var changedCount = 0
            var checked = 0
            try {
                for (track in tracks) {
                    if (!isActive) break
                    checked++
                    val updated = runCatching { recognizeAndApply(track) }.getOrNull() ?: continue
                    val changed = updated.title != track.title || updated.artist != track.artist || updated.album != track.album
                    if (changed) changedCount++
                }
                if (changedCount > 0) {
                    notify(Loc.f("Detected song info for %d of %d songs.", changedCount, checked))
                } else if (!auto) {
                    notify(Loc.t("No new song info found."))
                }
            } finally {
                _detectingSongs.value = false
            }
        }
    }

    private suspend fun recognizeAndApply(track: Track): Track {
        val audio = track.directPath?.let(::File)?.takeIf { it.isFile } ?: return track
        val match = AcoustIdClient.recognize(audio, track.durationMs) ?: return track
        val title = match.title.trim()
        val artist = match.artist.trim()
        if (title.isEmpty() || artist.isEmpty()) return track
        val matchedAlbum = match.album?.trim().orEmpty()
        val titleChanged = !title.equals(track.title, ignoreCase = true)
        val artistChanged = !artist.equals(track.artist, ignoreCase = true)
        val albumChanged = matchedAlbum.isNotEmpty() && !matchedAlbum.equals(track.album, ignoreCase = true)
        if (!titleChanged && !artistChanged && !albumChanged) return track

        val updatedTrack = track.copy(
            title = title,
            artist = artist,
            album = if (matchedAlbum.isNotEmpty()) matchedAlbum else track.album,
        )
        // Best effort: write the recognized metadata back to the file.
        // The recognized metadata is returned even when the write
        // fails, so lookups can use it.
        withContext(Dispatchers.IO) {
            runCatching {
                TrackPackage.writeMeta(
                    audio = audio,
                    title = title,
                    artist = artist,
                    album = matchedAlbum.takeIf { it.isNotEmpty() },
                )
                // Embed the same info into the Opus tags when the file supports it.
                OpusTagEditor.writeTags(
                    file = audio,
                    title = title,
                    artist = artist,
                    album = matchedAlbum.takeIf { it.isNotEmpty() },
                )
            }.getOrNull()
        }
        refreshLibrary().join()
        controller.refreshMetadataForTrack(track.key)
        val fromLibrary = _library.value.tracks.firstOrNull { it.key == track.key }
        val result = if (fromLibrary != null &&
            fromLibrary.title.equals(updatedTrack.title, ignoreCase = true) &&
            fromLibrary.artist.equals(updatedTrack.artist, ignoreCase = true)) {
            fromLibrary
        } else {
            updatedTrack
        }
        updateCoverArtFromOnline(result)
        refreshLibrary().join()
        controller.refreshArtworkForTrack(track.key)
        return result
    }

    /** Downloads a cover image for [track] from a public catalog and saves it. */
    private suspend fun updateCoverArtFromOnline(track: Track) {
        val audio = track.directPath?.let(::File) ?: return
        val bytes = withContext(Dispatchers.IO) { fetchCoverArtBytes(track.title, track.artist) } ?: return
        val saved = withContext(Dispatchers.IO) {
            runCatching {
                TrackPackage.writeArtwork(audio, bytes)
                true
            }.getOrDefault(false)
        }
        if (!saved) return
        controller.refreshArtworkForTrack(track.key)
    }

    /** Fetches cover-art bytes from a public catalog (Deezer) for the given title/artist. */
    private fun fetchCoverArtBytes(title: String, artist: String): ByteArray? = runCatching {
        val query = URLEncoder.encode("$title $artist", "UTF-8")
        val searchUrl = "https://api.deezer.com/search?q=$query&limit=1"
        val conn = URL(searchUrl).openConnection() as HttpURLConnection
        conn.connectTimeout = 8_000
        conn.readTimeout = 10_000
        conn.setRequestProperty("User-Agent", "Floral/1.0")
        val body = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        conn.disconnect()
        val json = org.json.JSONObject(body)
        val data = json.optJSONArray("data") ?: return null
        if (data.length() == 0) return null
        val album = data.optJSONObject(0)?.optJSONObject("album") ?: return null
        val coverUrl = album.optString("cover_xl").ifBlank { album.optString("cover_big") }
        if (coverUrl.isBlank()) return null
        val imgConn = URL(coverUrl).openConnection() as HttpURLConnection
        imgConn.connectTimeout = 8_000
        imgConn.readTimeout = 15_000
        val bytes = imgConn.inputStream.use { it.readBytes() }
        imgConn.disconnect()
        if (bytes.isEmpty()) return null
        // Re-encode to JPEG to keep pack size small.
        val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return bytes
        val out = ByteArrayOutputStream()
        if (!bitmap.compress(Bitmap.CompressFormat.JPEG, 90, out)) return bytes
        out.toByteArray()
    }.getOrNull()

    fun setCustomArtwork(track: Track, uri: Uri) {
        viewModelScope.launch {
            val audio = track.directPath?.let(::File)
            val bytes = withContext(Dispatchers.IO) { prepareArtwork(uri) }
            if (audio == null || bytes == null) {
                notify(Loc.t("The artwork could not be loaded."))
                return@launch
            }
            val saved = withContext(Dispatchers.IO) {
                runCatching {
                    TrackPackage.writeArtwork(audio, bytes)
                    true
                }.getOrDefault(false)
            }
            if (!saved) {
                notify(Loc.t("The artwork could not be saved."))
                return@launch
            }
            refreshLibrary().join()
            controller.refreshArtworkForTrack(track.key)
            notify(Loc.f("Artwork saved with “%s”", track.title))
        }
    }

    fun removeCustomArtwork(track: Track) {
        viewModelScope.launch {
            val audio = track.directPath?.let(::File) ?: return@launch
            withContext(Dispatchers.IO) { runCatching { TrackPackage.removeArtwork(audio) } }
            refreshLibrary().join()
            controller.refreshArtworkForTrack(track.key)
            notify(Loc.t("Custom artwork removed"))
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
                        notify(Loc.t("Sleep timer ended. Playback paused."))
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
        prefetchJob?.cancel()
        youtubeJob?.cancel()
        youtubeProcessId?.let { id ->
            runCatching { YoutubeDL.getInstance().destroyProcessById(id) }
        }
        controller.release()
        super.onCleared()
    }

    /** Warms the row-sized artwork cache in the background after a scan. */
    private fun prefetchArtwork(tracks: List<Track>) {
        prefetchJob?.cancel()
        prefetchJob = viewModelScope.launch(Dispatchers.IO) {
            android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND)
            val density = appContext.resources.displayMetrics.density
            val targetPx = (54f * density).toInt().coerceIn(96, 320)
            for (track in tracks) {
                if (!isActive) break
                runCatching { ArtworkLoader.loadBitmap(appContext, track, targetPx) }
            }
        }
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
        // A live playback session (for example after the app was removed from
        // recents while music kept playing) already has the real queue and
        // position. Restoring saved values here would restart the current song
        // and rewind it to an old position.
        if (controller.hasQueueItems()) return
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
        const val TAG = "Floral"
        val YOUTUBE_ITEM_REGEX = Regex("""Downloading item (\d+) of (\d+)""")
        val YOUTUBE_PERCENT_REGEX = Regex("""\[download]\s+\d+(?:\.\d+)?%""")
        val ANSI_REGEX = Regex("""\u001B\[[;\d]*[ -/]*[@-~]""")
    }
}
