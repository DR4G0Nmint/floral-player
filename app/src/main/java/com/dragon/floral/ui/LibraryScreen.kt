package com.dragon.floral.ui

import com.dragon.floral.data.Loc
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.PlaylistRemove
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SearchOff
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.dragon.floral.data.Playlist
import com.dragon.floral.data.Track
import com.dragon.floral.data.formatDuration
import com.dragon.floral.data.formatLibraryDuration
import kotlin.math.roundToInt

private fun songSummary(tracks: List<Track>): String {
    val songLabel = if (tracks.size == 1) Loc.t("1 song") else Loc.f("%d songs", tracks.size)
    val total = tracks.sumOf { it.durationMs }
    return Loc.f("%s · %s", songLabel, formatLibraryDuration(total))
}

private enum class SortMode {
    TITLE, ARTIST, RECENT, LAST_PLAYED, MOST_PLAYED;

    val label: String
        get() = when (this) {
            TITLE -> Loc.t("Title")
            ARTIST -> Loc.t("Artist")
            RECENT -> Loc.t("Recent")
            LAST_PLAYED -> Loc.t("Last played")
            MOST_PLAYED -> Loc.t("Most played")
        }
}

private enum class LibraryFilter {
    ALL, FAVORITES, PLAYLISTS;

    val label: String
        get() = when (this) {
            ALL -> Loc.t("All")
            FAVORITES -> Loc.t("Favorites")
            PLAYLISTS -> Loc.t("Playlists")
        }
}

@Composable
fun LibraryScreen(
    library: LibraryUiState,
    favorites: Set<String>,
    playlists: List<Playlist>,
    playCounts: Map<String, Long>,
    lastPlayed: Map<String, Long>,
    currentTrack: Track?,
    isPlaying: Boolean,
    userName: String?,
    bottomPadding: Dp,
    onRescan: () -> Unit,
    onDetectAllSongs: () -> Unit,
    detectingSongs: Boolean,
    onImportMusic: () -> Unit,
    onImportYouTubePlaylist: (String) -> Unit,
    youtubeImport: YouTubeImportState,
    onOpenYouTubeProgress: () -> Unit,
    youtubeDialogRequest: Int = 0,
    onPlay: (List<Track>, Int) -> Unit,
    onPlayNext: (Track) -> Unit,
    onAddToQueue: (Track) -> Unit,
    onToggleFavorite: (String) -> Unit,
    onSetArtwork: (Track) -> Unit,
    onRecognize: (Track) -> Unit,
    onCreatePlaylist: (String) -> Boolean,
    onCreatePlaylistWithTrack: (String, Track) -> Boolean,
    onRenamePlaylist: (String, String) -> Boolean,
    onDeletePlaylist: (String) -> Unit,
    onAddToPlaylist: (String, Track) -> Unit,
    onRemoveFromPlaylist: (String, String) -> Unit,
) {
    var searchActive by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    var filterName by rememberSaveable { mutableStateOf(LibraryFilter.ALL.name) }
    val filter = LibraryFilter.valueOf(filterName)
    var sortModeName by rememberSaveable { mutableStateOf(SortMode.TITLE.name) }
    val sortMode = SortMode.valueOf(sortModeName)
    var openPlaylistId by rememberSaveable { mutableStateOf<String?>(null) }
    var addToPlaylistTrack by remember { mutableStateOf<Track?>(null) }
    var createPlaylistOpen by remember { mutableStateOf(false) }
    var youtubeImportOpen by remember { mutableStateOf(false) }
    var renameTarget by remember { mutableStateOf<Playlist?>(null) }
    var deleteTarget by remember { mutableStateOf<Playlist?>(null) }

    LaunchedEffect(youtubeDialogRequest) {
        if (youtubeDialogRequest > 0 && youtubeImport !is YouTubeImportState.Running) {
            youtubeImportOpen = true
        }
    }

    val openPlaylist = openPlaylistId?.let { id -> playlists.firstOrNull { it.id == id } }

    LaunchedEffect(openPlaylistId, playlists) {
        if (openPlaylistId != null && playlists.none { it.id == openPlaylistId }) {
            openPlaylistId = null
        }
    }

    BackHandler(enabled = openPlaylist != null) {
        openPlaylistId = null
    }
    BackHandler(enabled = searchActive) {
        query = ""
        searchActive = false
    }

    val byKey = remember(library.tracks) { library.tracks.associateBy { it.key } }

    val visibleTracks by remember(library.tracks, favorites, query, filter, sortMode, playCounts, lastPlayed) {
        derivedStateOf {
            // Every word in the query must match a field, in any order, so
            // "love artist" and "artist love" both work. Song file names,
            // titles, artists and albums are all searched.
            val tokens = query.trim().lowercase().split(Regex("\\s+")).filter { it.isNotBlank() }
            val filtered = library.tracks.filter { track ->
                val filterMatch = when (filter) {
                    LibraryFilter.ALL -> true
                    LibraryFilter.FAVORITES -> track.key in favorites
                    LibraryFilter.PLAYLISTS -> true
                }
                val haystack = buildString {
                    append(track.title.lowercase())
                    append(' ')
                    append(track.artist.lowercase())
                    append(' ')
                    append(track.album.lowercase())
                    append(' ')
                    append(track.pathKey.lowercase())
                }
                val queryMatch = tokens.isEmpty() || tokens.all { haystack.contains(it) }
                filterMatch && queryMatch
            }
            when (sortMode) {
                SortMode.TITLE -> filtered.sortedBy { it.title.lowercase() }
                SortMode.ARTIST -> filtered.sortedWith(
                    compareBy<Track> { it.artist.lowercase() }
                        .thenBy { it.title.lowercase() },
                )

                SortMode.RECENT -> filtered.sortedWith(
                    compareByDescending<Track> { it.dateAddedSec }
                        .thenBy { it.title.lowercase() },
                )

                SortMode.LAST_PLAYED -> filtered.sortedWith(
                    compareByDescending<Track> { lastPlayed[it.key] ?: 0L }
                        .thenBy { it.title.lowercase() },
                )

                SortMode.MOST_PLAYED -> filtered.sortedWith(
                    compareByDescending<Track> { playCounts[it.key] ?: 0L }
                        .thenBy { it.title.lowercase() },
                )
            }
        }
    }

    val openPlaylistTracks = remember(openPlaylist, library.tracks) {
        if (openPlaylist == null) emptyList() else openPlaylist.trackKeys.mapNotNull { byKey[it] }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = bottomPadding),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        item(key = "header") {
            if (openPlaylist != null) {
                PlaylistDetailHeader(
                    playlist = openPlaylist,
                    tracks = openPlaylistTracks,
                    onBack = { openPlaylistId = null },
                    onPlayAll = {
                        if (openPlaylistTracks.isNotEmpty()) onPlay(openPlaylistTracks, 0)
                    },
                    onRename = { renameTarget = openPlaylist },
                    onDelete = { deleteTarget = openPlaylist },
                )
            } else {
                AnimatedContent(
                    targetState = searchActive,
                    transitionSpec = {
                        (fadeIn(tween(200)) + slideInVertically(tween(240)) { -it / 12 }) togetherWith
                            (fadeOut(tween(120)) + slideOutVertically(tween(160)) { -it / 12 })
                    },
                    label = "libraryHeader",
                ) { searching ->
                    if (searching) {
                        LibrarySearchHeader(
                            query = query,
                            onQueryChange = { query = it },
                            onClose = {
                                query = ""
                                searchActive = false
                            },
                        )
                    } else {
                        LibraryHeader(
                            library = library,
                            userName = userName,
                            isPlaying = isPlaying,
                            onOpenSearch = {
                                filterName = LibraryFilter.ALL.name
                                query = ""
                                searchActive = true
                            },
                            onImportMusic = onImportMusic,
                            onOpenYouTubeImport = { youtubeImportOpen = true },
                            youtubeImportRunning = youtubeImport is YouTubeImportState.Running,
                            onOpenYouTubeProgress = onOpenYouTubeProgress,
                            onRescan = onRescan,
                            onDetectAllSongs = onDetectAllSongs,
                            detectingSongs = detectingSongs,
                        )
                    }
                }
            }
        }

        if (openPlaylist == null && searchActive && query.isNotBlank()) {
            item(key = "searchCount") {
                val count = visibleTracks.size
                Text(
                    text = if (count == 1) Loc.f("%d song matches “%s”", 1, query.trim()) else Loc.f("%d songs match “%s”", count, query.trim()),
                    style = MaterialTheme.typography.labelMedium,
                    color = floralColors.textSecondary,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                )
            }
        }

        if (openPlaylist == null && !searchActive) {
            item(key = "filters") {
                FilterSortRow(
                    filter = filter,
                    onFilterChange = { next ->
                        filterName = next.name
                        if (next == LibraryFilter.PLAYLISTS) {
                            query = ""
                            searchActive = false
                        }
                    },
                    sortMode = sortMode,
                    onSortModeChange = { sortModeName = it.name },
                    showSort = filter != LibraryFilter.PLAYLISTS,
                )
            }
        }

        item(key = "refreshing") {
            AnimatedVisibility(visible = library.isLoading && library.tracks.isNotEmpty()) {
                LinearProgressIndicator(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                        .height(2.dp)
                        .clip(RoundedCornerShape(50)),
                    color = floralColors.accent,
                    trackColor = floralColors.accent.copy(alpha = 0.12f),
                )
            }
        }

        when {
            openPlaylist != null -> {
                if (openPlaylistTracks.isEmpty()) {
                    item(key = "emptyPlaylist") {
                        EmptyPlaylistDetailState(playlistName = openPlaylist.name)
                    }
                } else {
                    itemsIndexed(
                        items = openPlaylistTracks,
                        key = { _, track -> "playlist:${openPlaylist.id}:${track.key}" },
                    ) { index, track ->
                        TrackRow(
                            track = track,
                            isCurrent = currentTrack?.key == track.key,
                            isPlaying = isPlaying,
                            isFavorite = track.key in favorites,
                            onPlay = { onPlay(openPlaylistTracks, index) },
                            onPlayNext = { onPlayNext(track) },
                            onAddToQueue = { onAddToQueue(track) },
                            onAddToPlaylist = { addToPlaylistTrack = track },
                            onSetArtwork = { onSetArtwork(track) },
                            onRecognize = { onRecognize(track) },
                            onToggleFavorite = { onToggleFavorite(track.key) },
                            onRemoveFromPlaylist = { onRemoveFromPlaylist(openPlaylist.id, track.key) },
                        )
                    }
                    item(key = "listEnd") {
                        Spacer(Modifier.height(8.dp))
                    }
                }
            }

            library.isLoading && library.tracks.isEmpty() -> {
                item(key = "skeleton") {
                    SkeletonLibraryList()
                }
            }

            library.tracks.isEmpty() -> {
                item(key = "emptyLibrary") {
                    EmptyLibraryState(
                        onImportMusic = onImportMusic,
                        onRescan = onRescan,
                    )
                }
            }

            filter == LibraryFilter.PLAYLISTS -> {
                if (playlists.isEmpty()) {
                    item(key = "emptyPlaylists") {
                        EmptyPlaylistsState(onCreate = { createPlaylistOpen = true })
                    }
                } else {
                    item(key = "newPlaylist") {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 8.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.End,
                        ) {
                            SecondaryActionButton(
                                text = Loc.t("New playlist"),
                                onClick = { createPlaylistOpen = true },
                            )
                        }
                    }
                    items(
                        items = playlists,
                        key = { playlist -> "playlist:${playlist.id}" },
                    ) { playlist ->
                        PlaylistRow(
                            playlist = playlist,
                            byKey = byKey,
                            onOpen = {
                                searchActive = false
                                query = ""
                                openPlaylistId = playlist.id
                            },
                        )
                    }
                    item(key = "listEnd") {
                        Spacer(Modifier.height(8.dp))
                    }
                }
            }

            visibleTracks.isEmpty() -> {
                item(key = "noResults") {
                    NoResultsState(
                        query = query,
                        favoritesOnly = filter == LibraryFilter.FAVORITES,
                        onClearSearch = {
                            query = ""
                            searchActive = false
                        },
                        onShowAll = {
                            filterName = LibraryFilter.ALL.name
                            query = ""
                        },
                    )
                }
            }

            else -> {
                itemsIndexed(
                    items = visibleTracks,
                    key = { _, track -> track.key },
                ) { index, track ->
                    TrackRow(
                        track = track,
                        isCurrent = currentTrack?.key == track.key,
                        isPlaying = isPlaying,
                        isFavorite = track.key in favorites,
                        onPlay = { onPlay(visibleTracks, index) },
                        onPlayNext = { onPlayNext(track) },
                        onAddToQueue = { onAddToQueue(track) },
                        onAddToPlaylist = { addToPlaylistTrack = track },
                        onSetArtwork = { onSetArtwork(track) },
                        onRecognize = { onRecognize(track) },
                        onToggleFavorite = { onToggleFavorite(track.key) },
                    )
                }
                item(key = "listEnd") {
                    Spacer(Modifier.height(8.dp))
                }
            }
        }
    }

    if (youtubeImportOpen) {
        var urlInput by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { youtubeImportOpen = false },
            title = { Text(Loc.t("Import from YouTube")) },
            text = {
                Column {
                    OutlinedTextField(
                        value = urlInput,
                        onValueChange = { urlInput = it },
                        singleLine = true,
                        placeholder = { Text(Loc.t("Playlist or video link")) },
                    )
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = Loc.t("Floral saves the audio as Opus files in your library. You can close the progress dialog and keep using the app; a small notice at the top shows the import until it finishes."),
                        style = MaterialTheme.typography.bodySmall,
                        color = floralColors.textSecondary,
                    )
                }
            },
            confirmButton = {
                TextButton(
                    enabled = urlInput.isNotBlank(),
                    onClick = {
                        onImportYouTubePlaylist(urlInput)
                        youtubeImportOpen = false
                        onOpenYouTubeProgress()
                    },
                ) { Text(Loc.t("Import")) }
            },
            dismissButton = {
                TextButton(
                    onClick = { youtubeImportOpen = false },
                ) { Text(Loc.t("Cancel")) }
            },
        )
    }

    if (createPlaylistOpen) {
        PlaylistNameDialog(
            title = Loc.t("New playlist"),
            initial = "",
            confirmLabel = Loc.t("Create"),
            onDismiss = { createPlaylistOpen = false },
            onConfirm = onCreatePlaylist,
        )
    }
    renameTarget?.let { playlist ->
        PlaylistNameDialog(
            title = Loc.t("Rename playlist"),
            initial = playlist.name,
            confirmLabel = Loc.t("Rename"),
            onDismiss = { renameTarget = null },
            onConfirm = { name -> onRenamePlaylist(playlist.id, name) },
        )
    }
    deleteTarget?.let { playlist ->
        DeletePlaylistDialog(
            playlist = playlist,
            onDismiss = { deleteTarget = null },
            onConfirm = {
                onDeletePlaylist(playlist.id)
                deleteTarget = null
                if (openPlaylistId == playlist.id) openPlaylistId = null
            },
        )
    }
    addToPlaylistTrack?.let { track ->
        AddToPlaylistDialog(
            track = track,
            playlists = playlists,
            onDismiss = { addToPlaylistTrack = null },
            onSelect = { playlist ->
                onAddToPlaylist(playlist.id, track)
                addToPlaylistTrack = null
            },
            onCreateAndSelect = { name -> onCreatePlaylistWithTrack(name, track) },
        )
    }
}

@Composable
internal fun YouTubeImportProgressDialog(
    state: YouTubeImportState.Running,
    onDismiss: () -> Unit,
    onCancel: () -> Unit,
) {
    val palette = floralColors
    val progress = state.progress
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(Loc.t("Importing YouTube playlist")) },
        text = {
            Column {
                Text(
                    text = state.status,
                    style = MaterialTheme.typography.bodyMedium,
                    color = palette.textPrimary,
                )
                if (state.currentName.isNotBlank()) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = state.currentName,
                        style = MaterialTheme.typography.bodySmall,
                        color = palette.textSecondary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(Modifier.height(16.dp))
                if (progress != null) {
                    LinearProgressIndicator(
                        progress = { progress.coerceIn(0f, 1f) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(RoundedCornerShape(50)),
                        color = palette.accent,
                        trackColor = palette.accent.copy(alpha = 0.14f),
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = "${(progress * 100).roundToInt().coerceIn(0, 100)}%",
                            style = MaterialTheme.typography.labelMedium,
                            color = palette.textSecondary,
                        )
                        state.etaSeconds?.let { eta ->
                            Text(
                                text = Loc.f("About %s left", formatDuration(eta * 1000L)),
                                style = MaterialTheme.typography.labelMedium,
                                color = palette.textSecondary,
                            )
                        }
                    }
                } else {
                    LinearProgressIndicator(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(4.dp)
                            .clip(RoundedCornerShape(50)),
                        color = palette.accent,
                        trackColor = palette.accent.copy(alpha = 0.14f),
                    )
                }
                val item = state.item
                val total = state.totalItems
                if (item != null && total != null && total > 0) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = Loc.f("Song %d of %d", item, total),
                        style = MaterialTheme.typography.labelMedium,
                        color = palette.textSecondary,
                    )
                }
                Spacer(Modifier.height(10.dp))
                Text(
                    text = Loc.t("Keep Floral open until the import finishes."),
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.textTertiary,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onCancel) { Text(Loc.t("Cancel")) }
        },
    )
}

@Composable
internal fun YouTubeImportErrorDialog(
    message: String,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(Loc.t("YouTube import failed")) },
        text = {
            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium,
                color = floralColors.textPrimary,
            )
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(Loc.t("OK")) }
        },
    )
}

/** Small in-app notice shown while a YouTube import runs in the background. */
@Composable
internal fun YouTubeImportNotice(
    state: YouTubeImportState.Running,
    onClick: () -> Unit,
) {
    val palette = floralColors
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(18.dp),
        color = palette.surface,
        contentColor = palette.textPrimary,
        shadowElevation = 8.dp,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                StepIrisSpinner(size = 16.dp, color = palette.accent)
                Spacer(Modifier.width(10.dp))
                Text(
                    text = Loc.f("YouTube import · %s", state.status),
                    style = MaterialTheme.typography.labelMedium,
                    color = palette.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = if (state.progress != null) {
                        "${(state.progress * 100).roundToInt().coerceIn(0, 100)}%"
                    } else {
                        Loc.t("View")
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = palette.accent,
                )
            }
            val progress = state.progress
            if (progress != null) {
                Spacer(Modifier.height(7.dp))
                LinearProgressIndicator(
                    progress = { progress.coerceIn(0f, 1f) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(3.dp)
                        .clip(RoundedCornerShape(50)),
                    color = palette.accent,
                    trackColor = palette.accent.copy(alpha = 0.14f),
                )
            }
        }
    }
}

@Composable
private fun LibraryHeader(
    library: LibraryUiState,
    userName: String?,
    isPlaying: Boolean,
    youtubeImportRunning: Boolean,
    onOpenSearch: () -> Unit,
    onImportMusic: () -> Unit,
    onOpenYouTubeImport: () -> Unit,
    onOpenYouTubeProgress: () -> Unit,
    onRescan: () -> Unit,
    onDetectAllSongs: () -> Unit,
    detectingSongs: Boolean,
) {
    val palette = floralColors
    var menuOpen by remember { mutableStateOf(false) }
    var plusMenuOpen by remember { mutableStateOf(false) }

    Column(modifier = Modifier.padding(horizontal = 8.dp)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (isPlaying) {
                LivingFlower(
                    size = 30.dp,
                    tint = palette.accent,
                    mood = FlowerMood.Playing,
                )
            } else {
                FloralMark(
                    modifier = Modifier.size(30.dp),
                    tint = palette.accent,
                )
            }
            Spacer(Modifier.width(9.dp))
            Text(
                text = Loc.t("FLORAL LIBRARY"),
                style = MaterialTheme.typography.labelSmall,
                color = palette.accent,
                modifier = Modifier.weight(1f),
            )
            Box {
                FloralIconButton(
                    icon = Icons.Rounded.Add,
                    contentDescription = Loc.t("Import music"),
                    onClick = { plusMenuOpen = true },
                    tint = palette.textPrimary,
                    size = 44.dp,
                    iconSize = 23.dp,
                )
                DropdownMenu(
                    expanded = plusMenuOpen,
                    onDismissRequest = { plusMenuOpen = false },
                ) {
                    DropdownMenuItem(
                        text = { Text(Loc.t("Import music")) },
                        leadingIcon = { Icon(Icons.Rounded.Add, contentDescription = null) },
                        onClick = {
                            plusMenuOpen = false
                            onImportMusic()
                        },
                    )
                    DropdownMenuItem(
                        text = {
                            Text(
                                if (youtubeImportRunning) {
                                    Loc.t("YouTube import in progress…")
                                } else {
                                    Loc.t("Import YouTube playlist")
                                },
                            )
                        },
                        leadingIcon = {
                            if (youtubeImportRunning) {
                                StepIrisSpinner(size = 18.dp, color = floralColors.accent)
                            } else {
                                Icon(Icons.Rounded.Add, contentDescription = null)
                            }
                        },
                        onClick = {
                            plusMenuOpen = false
                            if (youtubeImportRunning) onOpenYouTubeProgress() else onOpenYouTubeImport()
                        },
                    )
                }
            }
            FloralIconButton(
                icon = Icons.Rounded.Search,
                contentDescription = Loc.t("Search library"),
                onClick = onOpenSearch,
                tint = palette.textPrimary,
                size = 44.dp,
                iconSize = 22.dp,
            )
            Box {
                FloralIconButton(
                    icon = Icons.Rounded.MoreVert,
                    contentDescription = Loc.t("Library options"),
                    onClick = { menuOpen = true },
                    tint = palette.textPrimary,
                    size = 44.dp,
                    iconSize = 22.dp,
                )
                DropdownMenu(
                    expanded = menuOpen,
                    onDismissRequest = { menuOpen = false },
                ) {
                    DropdownMenuItem(
                        text = { Text(Loc.t("Rescan library")) },
                        leadingIcon = { Icon(Icons.Rounded.Refresh, contentDescription = null) },
                        onClick = {
                            menuOpen = false
                            onRescan()
                        },
                    )
                    DropdownMenuItem(
                        text = { Text(if (detectingSongs) Loc.t("Detecting songs…") else Loc.t("Detect all songs")) },
                        leadingIcon = {
                            if (detectingSongs) StepIrisSpinner(size = 18.dp, color = floralColors.accent)
                            else Icon(Icons.Rounded.AutoAwesome, contentDescription = null)
                        },
                        onClick = {
                            menuOpen = false
                            if (!detectingSongs) onDetectAllSongs()
                        },
                    )
                }
            }
        }

        Spacer(Modifier.height(4.dp))
        Text(
            text = if (userName.isNullOrBlank()) Loc.t("Your music") else Loc.f("Hi, %s", userName.orEmpty()),
            style = MaterialTheme.typography.headlineLarge,
            color = palette.textPrimary,
        )
        Spacer(Modifier.height(6.dp))
        val summary = when {
            library.isLoading && library.tracks.isEmpty() -> Loc.t("Gathering your music…")
            library.tracks.isEmpty() -> Loc.t("No music yet")
            else -> songSummary(library.tracks)
        }
        Text(
            text = summary,
            style = MaterialTheme.typography.bodyMedium,
            color = palette.textSecondary,
        )
        Spacer(Modifier.height(4.dp))
    }
}

@Composable
private fun LibrarySearchHeader(
    query: String,
    onQueryChange: (String) -> Unit,
    onClose: () -> Unit,
) {
    val palette = floralColors
    val focusRequester = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current

    LaunchedEffect(Unit) {
        focusRequester.requestFocus()
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 16.dp, bottom = 8.dp)
            .height(54.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(palette.surface)
            .border(1.dp, palette.divider, RoundedCornerShape(18.dp))
            .padding(start = 16.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = Icons.Rounded.Search,
            contentDescription = null,
            tint = palette.textSecondary,
            modifier = Modifier.size(20.dp),
        )
        Spacer(Modifier.width(10.dp))
        BasicTextField(
            value = query,
            onValueChange = onQueryChange,
            modifier = Modifier
                .weight(1f)
                .focusRequester(focusRequester),
            singleLine = true,
            textStyle = MaterialTheme.typography.bodyLarge.copy(color = palette.textPrimary),
            cursorBrush = SolidColor(palette.accent),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            decorationBox = { innerTextField ->
                Box(contentAlignment = Alignment.CenterStart) {
                    if (query.isEmpty()) {
                        Text(
                            text = Loc.t("Search songs, artists, albums, files"),
                            style = MaterialTheme.typography.bodyLarge,
                            color = palette.textSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    innerTextField()
                }
            },
        )
        FloralIconButton(
            icon = Icons.Rounded.Close,
            contentDescription = Loc.t("Close search"),
            onClick = {
                focusManager.clearFocus()
                onClose()
            },
            tint = palette.textSecondary,
            size = 44.dp,
            iconSize = 21.dp,
        )
    }
}

@Composable
private fun FilterSortRow(
    filter: LibraryFilter,
    onFilterChange: (LibraryFilter) -> Unit,
    sortMode: SortMode,
    onSortModeChange: (SortMode) -> Unit,
    showSort: Boolean,
) {
    val palette = floralColors
    var sortMenuOpen by remember { mutableStateOf(false) }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            modifier = Modifier
                .weight(1f)
                .horizontalScroll(rememberScrollState()),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            LibraryFilter.entries.forEachIndexed { index, entry ->
                if (index > 0) Spacer(Modifier.width(8.dp))
                LibraryFilterPill(
                    label = entry.label,
                    selected = filter == entry,
                    onClick = { onFilterChange(entry) },
                )
            }
        }
        if (showSort) {
            Spacer(Modifier.width(6.dp))
            Box {
                Surface(
                    onClick = { sortMenuOpen = true },
                    shape = RoundedCornerShape(50),
                    color = Color.Transparent,
                    contentColor = palette.textSecondary,
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.SwapVert,
                            contentDescription = null,
                            modifier = Modifier.size(17.dp),
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = sortMode.label,
                            style = MaterialTheme.typography.labelLarge,
                        )
                    }
                }
                DropdownMenu(
                    expanded = sortMenuOpen,
                    onDismissRequest = { sortMenuOpen = false },
                ) {
                    SortMode.entries.forEach { mode ->
                        DropdownMenuItem(
                            text = { Text(mode.label) },
                            trailingIcon = if (mode == sortMode) {
                                {
                                    Icon(
                                        imageVector = Icons.Rounded.Check,
                                        contentDescription = null,
                                        tint = palette.accent,
                                    )
                                }
                            } else {
                                null
                            },
                            onClick = {
                                sortMenuOpen = false
                                onSortModeChange(mode)
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun LibraryFilterPill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val palette = floralColors
    val background by animateColorAsState(
        targetValue = if (selected) palette.accent else palette.surfaceMuted,
        animationSpec = tween(220),
        label = "filterBackground",
    )
    val foreground by animateColorAsState(
        targetValue = if (selected) palette.onAccent else palette.textSecondary,
        animationSpec = tween(220),
        label = "filterForeground",
    )
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(50),
        color = background,
        contentColor = foreground,
        border = if (selected) null else BorderStroke(1.dp, palette.divider),
    ) {
        Text(
            text = label,
            modifier = Modifier.padding(horizontal = 15.dp, vertical = 9.dp),
            style = MaterialTheme.typography.labelLarge,
            maxLines = 1,
        )
    }
}

@Composable
private fun PlaylistRow(
    playlist: Playlist,
    byKey: Map<String, Track>,
    onOpen: () -> Unit,
) {
    val palette = floralColors
    val tracks = playlist.trackKeys.mapNotNull { byKey[it] }
    val summary = if (tracks.isEmpty()) Loc.t("No songs yet") else songSummary(tracks)
    Surface(
        onClick = onOpen,
        shape = RoundedCornerShape(20.dp),
        color = palette.surface,
        border = BorderStroke(1.dp, palette.divider.copy(alpha = 0.7f)),
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp),
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(46.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(palette.accentSoft),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.QueueMusic,
                    contentDescription = null,
                    tint = palette.accent,
                    modifier = Modifier.size(23.dp),
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = playlist.name,
                    style = MaterialTheme.typography.titleMedium,
                    color = palette.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = summary,
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.width(6.dp))
            Icon(
                imageVector = Icons.Rounded.ChevronRight,
                contentDescription = null,
                tint = palette.textTertiary,
                modifier = Modifier.size(22.dp),
            )
        }
    }
}

@Composable
private fun PlaylistDetailHeader(
    playlist: Playlist,
    tracks: List<Track>,
    onBack: () -> Unit,
    onPlayAll: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
) {
    val palette = floralColors
    var menuOpen by remember { mutableStateOf(false) }
    var plusMenuOpen by remember { mutableStateOf(false) }

    Column(modifier = Modifier.padding(horizontal = 8.dp)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            FloralIconButton(
                icon = Icons.AutoMirrored.Rounded.ArrowBack,
                contentDescription = Loc.t("Back to playlists"),
                onClick = onBack,
                tint = palette.textPrimary,
                size = 44.dp,
                iconSize = 23.dp,
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = "PLAYLIST",
                style = MaterialTheme.typography.labelSmall,
                color = palette.accent,
                modifier = Modifier.weight(1f),
            )
            Box {
                FloralIconButton(
                    icon = Icons.Rounded.MoreVert,
                    contentDescription = Loc.t("Playlist options"),
                    onClick = { menuOpen = true },
                    tint = palette.textPrimary,
                    size = 44.dp,
                    iconSize = 22.dp,
                )
                DropdownMenu(
                    expanded = menuOpen,
                    onDismissRequest = { menuOpen = false },
                ) {
                    DropdownMenuItem(
                        text = { Text(Loc.t("Rename playlist")) },
                        leadingIcon = { Icon(Icons.Rounded.Edit, contentDescription = null) },
                        onClick = {
                            menuOpen = false
                            onRename()
                        },
                    )
                    DropdownMenuItem(
                        text = { Text(Loc.t("Delete playlist")) },
                        leadingIcon = { Icon(Icons.Rounded.DeleteOutline, contentDescription = null) },
                        onClick = {
                            menuOpen = false
                            onDelete()
                        },
                    )
                }
            }
        }
        Spacer(Modifier.height(4.dp))
        Text(
            text = playlist.name,
            style = MaterialTheme.typography.headlineLarge,
            color = palette.textPrimary,
        )
        Spacer(Modifier.height(6.dp))
        val summary = if (tracks.isEmpty()) Loc.t("No songs yet") else songSummary(tracks)
        Text(
            text = summary,
            style = MaterialTheme.typography.bodyMedium,
            color = palette.textSecondary,
        )
        Spacer(Modifier.height(12.dp))
        val enabled = tracks.isNotEmpty()
        Surface(
            onClick = onPlayAll,
            enabled = enabled,
            shape = RoundedCornerShape(50),
            color = if (enabled) palette.accent else palette.surfaceMuted,
            contentColor = if (enabled) palette.onAccent else palette.textTertiary,
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 18.dp, vertical = 11.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = Icons.Rounded.PlayArrow,
                    contentDescription = null,
                    modifier = Modifier.size(19.dp),
                )
                Spacer(Modifier.width(6.dp))
                Text(Loc.t("Play all"), style = MaterialTheme.typography.labelLarge)
            }
        }
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun TrackRow(
    track: Track,
    isCurrent: Boolean,
    isPlaying: Boolean,
    isFavorite: Boolean,
    onPlay: () -> Unit,
    onPlayNext: () -> Unit,
    onAddToQueue: () -> Unit,
    onAddToPlaylist: () -> Unit,
    onSetArtwork: () -> Unit,
    onRecognize: () -> Unit,
    onToggleFavorite: () -> Unit,
    onRemoveFromPlaylist: (() -> Unit)? = null,
) {
    val palette = floralColors
    var menuOpen by remember { mutableStateOf(false) }
    var plusMenuOpen by remember { mutableStateOf(false) }
    val rowColor by animateColorAsState(
        targetValue = if (isCurrent) palette.accentSoft.copy(alpha = 0.55f) else Color.Transparent,
        animationSpec = tween(260),
        label = "rowBackground",
    )

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(rowColor)
            .clickable(role = Role.Button, onClickLabel = Loc.f("Play %s", track.title), onClick = onPlay)
            .padding(start = 8.dp, end = 2.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(modifier = Modifier.size(58.dp), contentAlignment = Alignment.Center) {
            TrackArtwork(
                track = track,
                size = 54.dp,
                cornerRadius = 14.dp,
            )
            if (isCurrent) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .offset(x = 2.dp, y = 2.dp)
                        .size(22.dp)
                        .clip(CircleShape)
                        .background(palette.accent),
                    contentAlignment = Alignment.Center,
                ) {
                    EqualizerBars(
                        playing = isPlaying,
                        color = palette.onAccent,
                        barWidth = 2.dp,
                        barHeight = 10.dp,
                    )
                }
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = track.title,
                    style = MaterialTheme.typography.titleMedium,
                    color = if (isCurrent) palette.accent else palette.textPrimary,
                    fontWeight = if (isCurrent) FontWeight.SemiBold else FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                TrackBadges(
                    track = track,
                    isFavorite = isFavorite,
                    modifier = Modifier.padding(start = 6.dp),
                )
            }
            Spacer(Modifier.height(3.dp))
            val subtitle = if (track.album.isNotBlank()) {
                "${track.artist} · ${track.album}"
            } else {
                track.artist
            }
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = palette.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.width(6.dp))
        Text(
            text = formatDuration(track.durationMs),
            style = MaterialTheme.typography.labelMedium,
            color = palette.textSecondary,
        )
        Box {
            FloralIconButton(
                icon = Icons.Rounded.MoreVert,
                contentDescription = Loc.f("Options for %s", track.title),
                onClick = { menuOpen = true },
                tint = palette.textSecondary,
                size = 42.dp,
                iconSize = 21.dp,
            )
            DropdownMenu(
                expanded = menuOpen,
                onDismissRequest = { menuOpen = false },
            ) {
                DropdownMenuItem(
                    text = { Text(Loc.t("Play next")) },
                    leadingIcon = { Icon(Icons.Rounded.PlayArrow, contentDescription = null) },
                    onClick = {
                        menuOpen = false
                        onPlayNext()
                    },
                )
                DropdownMenuItem(
                    text = { Text(Loc.t("Add to queue")) },
                    leadingIcon = { Icon(Icons.AutoMirrored.Rounded.QueueMusic, contentDescription = null) },
                    onClick = {
                        menuOpen = false
                        onAddToQueue()
                    },
                )
                DropdownMenuItem(
                    text = { Text(Loc.t("Add to playlist")) },
                    leadingIcon = { Icon(Icons.AutoMirrored.Rounded.PlaylistAdd, contentDescription = null) },
                    onClick = {
                        menuOpen = false
                        onAddToPlaylist()
                    },
                )
                if (onRemoveFromPlaylist != null) {
                    DropdownMenuItem(
                        text = { Text(Loc.t("Remove from playlist")) },
                        leadingIcon = { Icon(Icons.Rounded.PlaylistRemove, contentDescription = null) },
                        onClick = {
                            menuOpen = false
                            onRemoveFromPlaylist()
                        },
                    )
                }
                DropdownMenuItem(
                    text = { Text(if (track.hasCustomArtwork) Loc.t("Change artwork") else Loc.t("Set artwork")) },
                    leadingIcon = { Icon(Icons.Rounded.Image, contentDescription = null) },
                    onClick = {
                        menuOpen = false
                        onSetArtwork()
                    },
                )
                DropdownMenuItem(
                    text = { Text(Loc.t("Detect song info")) },
                    leadingIcon = { Icon(Icons.Rounded.AutoAwesome, contentDescription = null) },
                    onClick = {
                        menuOpen = false
                        onRecognize()
                    },
                )
                DropdownMenuItem(
                    text = { Text(if (isFavorite) Loc.t("Remove from favorites") else Loc.t("Add to favorites")) },
                    leadingIcon = {
                        Icon(
                            imageVector = if (isFavorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                            contentDescription = null,
                            tint = palette.heart,
                        )
                    },
                    onClick = {
                        menuOpen = false
                        onToggleFavorite()
                    },
                )
            }
        }
    }
}

@Composable
private fun EmptyLibraryState(
    onImportMusic: () -> Unit,
    onRescan: () -> Unit,
) {
    val palette = floralColors
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp)
            .padding(top = 38.dp, bottom = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .size(92.dp)
                .clip(CircleShape)
                .background(palette.accentSoft),
            contentAlignment = Alignment.Center,
        ) {
            FloralMark(
                modifier = Modifier.size(52.dp),
                tint = palette.accent,
            )
        }
        Spacer(Modifier.height(22.dp))
        Text(
            text = Loc.t("Your library is quiet"),
            style = MaterialTheme.typography.headlineMedium,
            color = palette.textPrimary,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(10.dp))
        Text(
            text = Loc.t("Import Opus, MP3 or WAV files. Floral copies them into its own music folder and packs lyrics and artwork beside each song."),
            style = MaterialTheme.typography.bodyMedium,
            color = palette.textSecondary,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = 14.dp),
        )
        Spacer(Modifier.height(14.dp))
        Text(
            text = "OPUS  ·  MP3  ·  WAV",
            style = MaterialTheme.typography.labelSmall,
            color = palette.accent,
        )
        Spacer(Modifier.height(22.dp))
        PrimaryActionButton(text = Loc.t("Import music"), onClick = onImportMusic)
        Spacer(Modifier.height(8.dp))
        SecondaryActionButton(text = Loc.t("Rescan library"), onClick = onRescan)
    }
}

@Composable
private fun EmptyPlaylistsState(onCreate: () -> Unit) {
    val palette = floralColors
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp)
            .padding(top = 38.dp, bottom = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .size(84.dp)
                .clip(CircleShape)
                .background(palette.accentSoft),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.QueueMusic,
                contentDescription = null,
                tint = palette.accent,
                modifier = Modifier.size(36.dp),
            )
        }
        Spacer(Modifier.height(20.dp))
        Text(
            text = Loc.t("No playlists yet"),
            style = MaterialTheme.typography.headlineMedium,
            color = palette.textPrimary,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = Loc.t("Make a playlist, then add songs from any track menu."),
            style = MaterialTheme.typography.bodyMedium,
            color = palette.textSecondary,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = 18.dp),
        )
        Spacer(Modifier.height(22.dp))
        PrimaryActionButton(text = Loc.t("New playlist"), onClick = onCreate)
    }
}

@Composable
private fun EmptyPlaylistDetailState(playlistName: String) {
    val palette = floralColors
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp)
            .padding(top = 40.dp, bottom = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .size(76.dp)
                .clip(CircleShape)
                .background(palette.surfaceMuted),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.QueueMusic,
                contentDescription = null,
                tint = palette.accent,
                modifier = Modifier.size(32.dp),
            )
        }
        Spacer(Modifier.height(18.dp))
        Text(
            text = Loc.t("No songs yet"),
            style = MaterialTheme.typography.titleLarge,
            color = palette.textPrimary,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = Loc.f("Open All and use a song’s menu to add it to “%s”.", playlistName),
            style = MaterialTheme.typography.bodyMedium,
            color = palette.textSecondary,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun NoResultsState(
    query: String,
    favoritesOnly: Boolean,
    onClearSearch: () -> Unit,
    onShowAll: () -> Unit,
) {
    val palette = floralColors
    val searching = query.isNotBlank()
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp)
            .padding(top = 40.dp, bottom = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .size(76.dp)
                .clip(CircleShape)
                .background(palette.surfaceMuted),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = if (searching) Icons.Rounded.SearchOff else Icons.Rounded.FavoriteBorder,
                contentDescription = null,
                tint = palette.accent,
                modifier = Modifier.size(32.dp),
            )
        }
        Spacer(Modifier.height(18.dp))
        Text(
            text = if (searching) Loc.f("No matches for “%s”", query.trim()) else Loc.t("No favorites yet"),
            style = MaterialTheme.typography.titleLarge,
            color = palette.textPrimary,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = if (searching) {
                Loc.t("Try a song title, artist, album or file name.")
            } else {
                Loc.t("Use the heart on Now Playing or a track’s menu to save a favorite here.")
            },
            style = MaterialTheme.typography.bodyMedium,
            color = palette.textSecondary,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = 18.dp),
        )
        Spacer(Modifier.height(20.dp))
        if (searching) {
            PrimaryActionButton(text = Loc.t("Clear search"), onClick = onClearSearch)
        } else if (favoritesOnly) {
            PrimaryActionButton(text = Loc.t("Show all songs"), onClick = onShowAll)
        }
    }
}

@Composable
private fun PrimaryActionButton(
    text: String,
    onClick: () -> Unit,
) {
    val palette = floralColors
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(50),
        color = palette.accent,
        contentColor = palette.onAccent,
    ) {
        Text(
            text = text,
            modifier = Modifier.padding(horizontal = 24.dp, vertical = 13.dp),
            style = MaterialTheme.typography.labelLarge,
        )
    }
}

@Composable
private fun SecondaryActionButton(
    text: String,
    onClick: () -> Unit,
) {
    val palette = floralColors
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(50),
        color = Color.Transparent,
        contentColor = palette.accent,
        border = BorderStroke(1.dp, palette.accent.copy(alpha = 0.45f)),
    ) {
        Text(
            text = text,
            modifier = Modifier.padding(horizontal = 22.dp, vertical = 12.dp),
            style = MaterialTheme.typography.labelLarge,
        )
    }
}

@Composable
private fun NameField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
) {
    val palette = floralColors
    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(palette.background)
            .border(1.dp, palette.divider, RoundedCornerShape(14.dp))
            .padding(horizontal = 14.dp, vertical = 12.dp),
        singleLine = true,
        textStyle = MaterialTheme.typography.bodyLarge.copy(color = palette.textPrimary),
        cursorBrush = SolidColor(palette.accent),
        decorationBox = { innerTextField ->
            Box {
                if (value.isEmpty()) {
                    Text(
                        text = placeholder,
                        style = MaterialTheme.typography.bodyLarge,
                        color = palette.textTertiary,
                    )
                }
                innerTextField()
            }
        },
    )
}

@Composable
private fun PlaylistNameDialog(
    title: String,
    initial: String,
    confirmLabel: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Boolean,
) {
    val palette = floralColors
    var name by rememberSaveable(initial) { mutableStateOf(initial) }
    var error by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(26.dp),
        containerColor = palette.surface,
        titleContentColor = palette.textPrimary,
        textContentColor = palette.textPrimary,
        title = {
            Text(
                text = title,
                style = MaterialTheme.typography.headlineMedium,
                color = palette.textPrimary,
            )
        },
        text = {
            Column {
                NameField(
                    value = name,
                    onValueChange = {
                        name = it
                        error = null
                    },
                    placeholder = Loc.t("Playlist name"),
                )
                error?.let {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = it,
                        style = MaterialTheme.typography.bodySmall,
                        color = palette.heart,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    if (onConfirm(name)) onDismiss() else error = Loc.t("Use a new name that is not empty.")
                },
                enabled = name.isNotBlank(),
                colors = ButtonDefaults.textButtonColors(
                    contentColor = palette.accent,
                    disabledContentColor = palette.textTertiary,
                ),
            ) {
                Text(confirmLabel, fontWeight = FontWeight.SemiBold)
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                colors = ButtonDefaults.textButtonColors(contentColor = palette.textSecondary),
            ) {
                Text(Loc.t("Cancel"))
            }
        },
    )
}

@Composable
private fun DeletePlaylistDialog(
    playlist: Playlist,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    val palette = floralColors
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(26.dp),
        containerColor = palette.surface,
        titleContentColor = palette.textPrimary,
        textContentColor = palette.textPrimary,
        title = {
            Text(
                text = Loc.t("Delete playlist?"),
                style = MaterialTheme.typography.headlineMedium,
                color = palette.textPrimary,
            )
        },
        text = {
            Text(
                text = Loc.f("“%s” will be removed. Your song files stay in the library.", playlist.name),
                style = MaterialTheme.typography.bodyMedium,
                color = palette.textSecondary,
            )
        },
        confirmButton = {
            TextButton(
                onClick = onConfirm,
                colors = ButtonDefaults.textButtonColors(contentColor = palette.heart),
            ) {
                Text(Loc.t("Delete"), fontWeight = FontWeight.SemiBold)
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                colors = ButtonDefaults.textButtonColors(contentColor = palette.textSecondary),
            ) {
                Text(Loc.t("Cancel"))
            }
        },
    )
}

@Composable
private fun AddToPlaylistDialog(
    track: Track,
    playlists: List<Playlist>,
    onDismiss: () -> Unit,
    onSelect: (Playlist) -> Unit,
    onCreateAndSelect: (String) -> Boolean,
) {
    val palette = floralColors
    var name by rememberSaveable { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(26.dp),
        containerColor = palette.surface,
        titleContentColor = palette.textPrimary,
        textContentColor = palette.textPrimary,
        title = {
            Text(
                text = Loc.t("Add to playlist"),
                style = MaterialTheme.typography.headlineMedium,
                color = palette.textPrimary,
            )
        },
        text = {
            Column {
                Text(
                    text = Loc.f("Choose a playlist for “%s”.", track.title),
                    style = MaterialTheme.typography.bodyMedium,
                    color = palette.textSecondary,
                )
                Spacer(Modifier.height(12.dp))
                if (playlists.isEmpty()) {
                    Text(
                        text = Loc.t("No playlists yet. Make one below."),
                        style = MaterialTheme.typography.bodySmall,
                        color = palette.textSecondary,
                    )
                } else {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 210.dp)
                            .verticalScroll(rememberScrollState()),
                    ) {
                        playlists.forEach { playlist ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable(role = Role.Button) { onSelect(playlist) }
                                    .padding(horizontal = 6.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.QueueMusic,
                                    contentDescription = null,
                                    tint = palette.accent,
                                    modifier = Modifier.size(20.dp),
                                )
                                Spacer(Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = playlist.name,
                                        style = MaterialTheme.typography.titleSmall,
                                        color = palette.textPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    val count = playlist.trackKeys.size
                                    Text(
                                        text = if (count == 1) Loc.t("1 song") else Loc.f("%d songs", count),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = palette.textSecondary,
                                    )
                                }
                            }
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
                HorizontalDivider(color = palette.divider)
                Spacer(Modifier.height(12.dp))
                NameField(
                    value = name,
                    onValueChange = {
                        name = it
                        error = null
                    },
                    placeholder = Loc.t("New playlist name"),
                )
                error?.let {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = it,
                        style = MaterialTheme.typography.bodySmall,
                        color = palette.heart,
                    )
                }
                Spacer(Modifier.height(12.dp))
                val canCreate = name.isNotBlank()
                Surface(
                    onClick = {
                        if (onCreateAndSelect(name)) {
                            onDismiss()
                        } else {
                            error = Loc.t("Use a new name that is not empty.")
                        }
                    },
                    enabled = canCreate,
                    shape = RoundedCornerShape(50),
                    color = if (canCreate) palette.accent else palette.surfaceMuted,
                    contentColor = if (canCreate) palette.onAccent else palette.textTertiary,
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Add,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(Loc.t("Create playlist and add"), style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                colors = ButtonDefaults.textButtonColors(contentColor = palette.textSecondary),
            ) {
                Text(Loc.t("Cancel"))
            }
        },
    )
}

@Composable
private fun SkeletonLibraryList() {
    val palette = floralColors
    val transition = rememberInfiniteTransition(label = "skeleton")
    val pulse by transition.animateFloat(
        initialValue = 0.35f,
        targetValue = 0.8f,
        animationSpec = infiniteRepeatable(tween(760), RepeatMode.Reverse),
        label = "skeletonPulse",
    )
    Column(
        modifier = Modifier.padding(horizontal = 8.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        repeat(6) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(54.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(palette.surfaceMuted.copy(alpha = pulse)),
                )
                Spacer(Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(0.62f)
                            .height(14.dp)
                            .clip(RoundedCornerShape(50))
                            .background(palette.surfaceMuted.copy(alpha = pulse)),
                    )
                    Spacer(Modifier.height(9.dp))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(0.42f)
                            .height(10.dp)
                            .clip(RoundedCornerShape(50))
                            .background(palette.surfaceMuted.copy(alpha = pulse * 0.8f)),
                    )
                }
            }
        }
    }
}
