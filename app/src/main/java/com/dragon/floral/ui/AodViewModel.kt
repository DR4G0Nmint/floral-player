package com.dragon.floral.ui

import com.dragon.floral.data.Loc
import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.dragon.floral.data.AppPreferences
import com.dragon.floral.data.LibraryRepository
import com.dragon.floral.data.LyricsLoadResult
import com.dragon.floral.data.LyricsRepository
import com.dragon.floral.data.Track
import com.dragon.floral.playback.PlaybackState
import com.dragon.floral.playback.PlayerController
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import java.io.File

private data class AodTrackKey(
    val id: String?,
    val title: String?,
    val artist: String?,
    val album: String?,
    val durationMs: Long,
)

/**
 * Lightweight view model for the always-on display process. It connects to
 * PlaybackService through a MediaController and loads lyrics directly, so the
 * AOD does not start the mirror, yt-dlp or a full library scan.
 */
class AodViewModel(application: Application) : AndroidViewModel(application) {

    private val appContext = application.applicationContext
    private val controller = PlayerController(appContext)
    private val libraryRepository = LibraryRepository(appContext)
    private val lyricsRepository = LyricsRepository(appContext)
    private val prefs = AppPreferences(appContext)

    val playback: StateFlow<PlaybackState> = controller.state
    val positionMs: StateFlow<Long> = controller.positionMs

    private val _track = MutableStateFlow<Track?>(null)
    val track: StateFlow<Track?> = _track.asStateFlow()

    private val _lyrics = MutableStateFlow<LyricsUiState>(LyricsUiState.Idle)
    val lyrics: StateFlow<LyricsUiState> = _lyrics.asStateFlow()

    private val _lyricsOffsetMs = MutableStateFlow(0L)
    val lyricsOffsetMs: StateFlow<Long> = _lyricsOffsetMs.asStateFlow()

    init {
        viewModelScope.launch {
            playback
                .map { state ->
                    AodTrackKey(
                        id = state.currentId,
                        title = state.currentTitle,
                        artist = state.currentArtist,
                        album = state.currentAlbum,
                        durationMs = state.durationMs,
                    )
                }
                .distinctUntilChanged()
                .collectLatest { key ->
                    val id = key.id
                    if (id == null) {
                        _track.value = null
                        _lyrics.value = LyricsUiState.Idle
                        _lyricsOffsetMs.value = 0L
                        return@collectLatest
                    }
                    _lyricsOffsetMs.value = prefs.lyricsOffsetMs(id)
                    val file = File(libraryRepository.libraryDir, id)
                    val directPath = file.takeIf { it.isFile }?.absolutePath
                    val resolved = Track(
                        key = id,
                        uri = if (directPath != null) Uri.fromFile(file) else Uri.EMPTY,
                        title = key.title ?: Loc.t("Untitled"),
                        artist = key.artist ?: Loc.t("Unknown artist"),
                        album = key.album.orEmpty(),
                        durationMs = key.durationMs,
                        directPath = directPath,
                    )
                    _track.value = resolved
                    if (directPath == null) {
                        _lyrics.value = LyricsUiState.Empty
                        return@collectLatest
                    }
                    _lyrics.value = LyricsUiState.Loading
                    _lyrics.value = when (val result = lyricsRepository.load(resolved)) {
                        LyricsLoadResult.None -> LyricsUiState.Empty
                        is LyricsLoadResult.Found -> LyricsUiState.Ready(
                            lyrics = result.lyrics,
                            source = result.source,
                            canDelete = result.canDelete,
                            raw = result.raw,
                        )
                    }
                }
        }
    }

    fun togglePlayPause() = controller.togglePlayPause()

    fun skipNext() = controller.skipNext()

    fun skipPrevious() = controller.skipPrevious()

    override fun onCleared() {
        controller.release()
        super.onCleared()
    }
}
