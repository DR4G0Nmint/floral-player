package com.dragon.floral.ui

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.os.SystemClock
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.dragon.floral.data.Track
import com.dragon.floral.playback.ForegroundState
import kotlinx.coroutines.delay

private class IdleClock {
    private var lastActivity = SystemClock.elapsedRealtime()

    fun mark() {
        lastActivity = SystemClock.elapsedRealtime()
    }

    fun idleMs(): Long = SystemClock.elapsedRealtime() - lastActivity
}

private const val IDLE_TIMEOUT_MS = 15_000L

@Composable
fun FloralApp(
    viewModel: PlayerViewModel = viewModel(),
    isAppInitialized: Boolean = true,
    onAppInitialized: () -> Unit = {},
) {
    val palette = floralColors
    val lifecycleOwner = LocalLifecycleOwner.current

    val library by viewModel.library.collectAsStateWithLifecycle()
    val favorites by viewModel.favorites.collectAsStateWithLifecycle()
    val playlists by viewModel.playlists.collectAsStateWithLifecycle()
    val isPlaying by viewModel.isPlaying.collectAsStateWithLifecycle()
    val currentTrack by viewModel.currentTrack.collectAsStateWithLifecycle()
    val userName by viewModel.userName.collectAsStateWithLifecycle()
    val upNext by viewModel.upNext.collectAsStateWithLifecycle()
    val lyrics by viewModel.lyrics.collectAsStateWithLifecycle()
    val fetchingLyrics by viewModel.fetchingLyrics.collectAsStateWithLifecycle()
    val sleepTimer by viewModel.sleepTimer.collectAsStateWithLifecycle()

    var nowPlayingOpen by rememberSaveable { mutableStateOf(false) }
    var showNameDialog by rememberSaveable { mutableStateOf(userName == null) }
    var idle by rememberSaveable { mutableStateOf(false) }
    var artworkTarget by remember { mutableStateOf<Track?>(null) }
    var showSplash by remember { mutableStateOf(!isAppInitialized) }
    val contentScale = remember { mutableStateOf(1f) }
    val idleClock = remember { IdleClock() }
    val imeVisible = WindowInsets.isImeVisible
    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current

    val requestBatteryOptimization: () -> Unit = {
        val pm = context.getSystemService(Context.POWER_SERVICE) as PowerManager
        if (!pm.isIgnoringBatteryOptimizations(context.packageName)) {
            runCatching {
                context.startActivity(
                    Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
                        data = Uri.parse("package:${context.packageName}")
                    },
                )
            }
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { _ -> requestBatteryOptimization() }

    LaunchedEffect(Unit) {
        val needed = buildList {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                add(Manifest.permission.READ_MEDIA_AUDIO)
                add(Manifest.permission.POST_NOTIFICATIONS)
            } else {
                add(Manifest.permission.READ_EXTERNAL_STORAGE)
            }
        }
        val missing = needed.filter {
            ContextCompat.checkSelfPermission(context, it) != PackageManager.PERMISSION_GRANTED
        }
        if (missing.isNotEmpty()) {
            permissionLauncher.launch(missing.toTypedArray())
        } else {
            requestBatteryOptimization()
        }
    }

    val musicPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments(),
    ) { uris ->
        if (uris.isNotEmpty()) viewModel.importMusic(uris)
    }
    val lrcPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) viewModel.importLrc(uri)
    }
    val artworkPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        val target = artworkTarget
        artworkTarget = null
        if (uri != null && target != null) viewModel.setCustomArtwork(target, uri)
    }

    val launchMusicImport: () -> Unit = {
        musicPicker.launch(
            arrayOf("audio/*", "application/ogg", "application/octet-stream", "text/plain"),
        )
    }

    LaunchedEffect(Unit) {
        ForegroundState.isForeground = true
    }
    DisposableEffect(Unit) {
        onDispose { ForegroundState.isForeground = false }
    }
    val requestArtwork: (Track) -> Unit = { track ->
        artworkTarget = track
        artworkPicker.launch(arrayOf("image/*"))
    }

    LaunchedEffect(Unit) {
        onAppInitialized()
        viewModel.refreshLibrary()
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                idleClock.mark()
                idle = false
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(Unit) {
        viewModel.messages.collect { message ->
            snackbarHostState.currentSnackbarData?.dismiss()
            snackbarHostState.showSnackbar(
                message = message,
                withDismissAction = false,
                duration = SnackbarDuration.Short,
            )
        }
    }

    LaunchedEffect(currentTrack?.key) {
        if (currentTrack == null) nowPlayingOpen = false
    }

    LaunchedEffect(currentTrack == null) {
        if (currentTrack == null) idle = false
    }

    LaunchedEffect(currentTrack != null, idle, imeVisible) {
        if (currentTrack == null || idle || imeVisible) return@LaunchedEffect
        while (true) {
            delay(500L)
            if (idleClock.idleMs() >= IDLE_TIMEOUT_MS) {
                idle = true
                break
            }
        }
    }

    BackHandler(enabled = nowPlayingOpen) {
        nowPlayingOpen = false
    }
    BackHandler(enabled = idle) {
        idle = false
        idleClock.mark()
    }

    val navigationBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val libraryBottomPadding = if (currentTrack != null) {
        navigationBottom + 94.dp
    } else {
        navigationBottom + 24.dp
    }
    val chromeAlpha by animateFloatAsState(
        targetValue = if (idle) 0f else 1f,
        animationSpec = tween(durationMillis = if (idle) 460 else 360),
        label = "idleChromeAlpha",
    )
    val chromeScale by animateFloatAsState(
        targetValue = if (idle) 0.92f else 1f,
        animationSpec = tween(durationMillis = 640, easing = FastOutSlowInEasing),
        label = "idleChromeScale",
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.background)
            .graphicsLayer {
                scaleX = contentScale.value
                scaleY = contentScale.value
                transformOrigin = TransformOrigin.Center
            }
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        awaitPointerEvent(PointerEventPass.Initial)
                        idleClock.mark()
                    }
                }
            },
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    alpha = chromeAlpha
                    scaleX = chromeScale
                    scaleY = chromeScale
                    transformOrigin = TransformOrigin.Center
                },
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(300.dp)
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                palette.accentSoft.copy(alpha = if (palette.isDark) 0.42f else 0.62f),
                                Color.Transparent,
                            ),
                        ),
                    ),
            )

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding(),
            ) {
                LibraryScreen(
                    library = library,
                    favorites = favorites,
                    playlists = playlists,
                    currentTrack = currentTrack,
                    isPlaying = isPlaying,
                    userName = userName,
                    bottomPadding = libraryBottomPadding,
                    onRescan = { viewModel.refreshLibrary() },
                    onImportMusic = launchMusicImport,
                    onImportYouTubePlaylist = viewModel::importYouTubePlaylist,
                    onPlay = viewModel::playTracks,
                    onPlayNext = viewModel::playNext,
                    onAddToQueue = viewModel::addToQueue,
                    onToggleFavorite = viewModel::toggleFavorite,
                    onSetArtwork = requestArtwork,
                    onCreatePlaylist = viewModel::createPlaylist,
                    onCreatePlaylistWithTrack = viewModel::createPlaylistWithTrack,
                    onRenamePlaylist = viewModel::renamePlaylist,
                    onDeletePlaylist = viewModel::deletePlaylist,
                    onAddToPlaylist = viewModel::addToPlaylist,
                    onRemoveFromPlaylist = viewModel::removeFromPlaylist,
                )
            }

            AnimatedVisibility(
                visible = currentTrack != null && !nowPlayingOpen,
                modifier = Modifier.align(Alignment.BottomCenter),
                enter = slideInVertically(animationSpec = tween(340)) { it } + fadeIn(tween(220)),
                exit = slideOutVertically(animationSpec = tween(220)) { it } + fadeOut(tween(160)),
            ) {
                MiniPlayerHost(
                    viewModel = viewModel,
                    track = currentTrack,
                    onOpen = { nowPlayingOpen = true },
                )
            }

            AnimatedVisibility(
                visible = nowPlayingOpen,
                modifier = Modifier
                    .fillMaxSize()
                    .align(Alignment.Center),
                enter = slideInVertically(animationSpec = tween(400)) { it } + fadeIn(tween(220)),
                exit = slideOutVertically(animationSpec = tween(300)) { it } + fadeOut(tween(180)),
            ) {
                NowPlayingHost(
                    viewModel = viewModel,
                    currentTrack = currentTrack,
                    upNext = upNext,
                    lyrics = lyrics,
                    favorites = favorites,
                    sleepTimer = sleepTimer,
                    fetchingLyrics = fetchingLyrics,
                    onClose = { nowPlayingOpen = false },
                    onImportLrc = { lrcPicker.launch(arrayOf("*/*")) },
                    onSetArtwork = { currentTrack?.let(requestArtwork) },
                )
            }

            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(
                        start = 20.dp,
                        end = 20.dp,
                        bottom = if (currentTrack != null && !nowPlayingOpen) 98.dp else 18.dp,
                    ),
            ) { data ->
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = palette.textPrimary,
                    contentColor = palette.background,
                    shadowElevation = 10.dp,
                ) {
                    Text(
                        text = data.visuals.message,
                        modifier = Modifier.padding(horizontal = 18.dp, vertical = 12.dp),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
        }

        AnimatedVisibility(
            visible = idle && currentTrack != null,
            modifier = Modifier.fillMaxSize(),
            enter = fadeIn(tween(650)) + scaleIn(
                initialScale = 0.86f,
                animationSpec = tween(720, easing = FastOutSlowInEasing),
            ),
            exit = fadeOut(tween(340)) + scaleOut(
                targetScale = 0.94f,
                animationSpec = tween(340),
            ),
        ) {
            AmbientHost(
                viewModel = viewModel,
                track = currentTrack,
                onExit = {
                    idle = false
                    idleClock.mark()
                },
            )
        }

        if (showSplash) {
            MaskLogoSplash(
                isReady = isAppInitialized,
                onExitFinished = { showSplash = false },
                contentScaleState = contentScale,
            )
        }

        if (showNameDialog) {
            var nameInput by remember { mutableStateOf("") }
            AlertDialog(
                onDismissRequest = { showNameDialog = false },
                title = { Text("What should Floral call you?") },
                text = {
                    OutlinedTextField(
                        value = nameInput,
                        onValueChange = { nameInput = it },
                        singleLine = true,
                        placeholder = { Text("Name or nickname") },
                    )
                },
                confirmButton = {
                    TextButton(
                        onClick = {
                            if (viewModel.setUserName(nameInput)) {
                                showNameDialog = false
                            }
                        },
                    ) { Text("Save") }
                },
                dismissButton = {
                    TextButton(
                        onClick = { showNameDialog = false },
                    ) { Text("Skip") }
                },
            )
        }
    }
}

@Composable
private fun MiniPlayerHost(
    viewModel: PlayerViewModel,
    track: Track?,
    onOpen: () -> Unit,
) {
    val playback by viewModel.playback.collectAsStateWithLifecycle()
    val positionMs by viewModel.positionMs.collectAsStateWithLifecycle()
    MiniPlayer(
        track = track,
        artworkBytes = playback.artworkBytes,
        state = playback,
        positionMs = positionMs,
        onOpen = onOpen,
        onTogglePlay = viewModel::togglePlayPause,
        onNext = viewModel::skipNext,
    )
}

@Composable
private fun NowPlayingHost(
    viewModel: PlayerViewModel,
    currentTrack: Track?,
    upNext: List<QueueItem>,
    lyrics: LyricsUiState,
    favorites: Set<String>,
    sleepTimer: SleepTimerState?,
    fetchingLyrics: Boolean,
    onClose: () -> Unit,
    onImportLrc: () -> Unit,
    onSetArtwork: () -> Unit,
) {
    val playback by viewModel.playback.collectAsStateWithLifecycle()
    NowPlayingScreen(
        state = playback,
        positionFlow = viewModel.positionMs,
        track = currentTrack,
        upNext = upNext,
        lyricsState = lyrics,
        favorites = favorites,
        sleepTimer = sleepTimer,
        fetchingLyrics = fetchingLyrics,
        onClose = onClose,
        onTogglePlay = viewModel::togglePlayPause,
        onSeek = viewModel::seekTo,
        onNext = viewModel::skipNext,
        onPrevious = viewModel::skipPrevious,
        onToggleShuffle = viewModel::toggleShuffle,
        onCycleRepeat = viewModel::cycleRepeatMode,
        onToggleFavorite = {
            currentTrack?.let { viewModel.toggleFavorite(it.key) }
        },
        onPlayQueueItem = viewModel::seekToIndex,
        onRemoveQueueItem = viewModel::removeQueueItem,
        onSaveLyrics = viewModel::saveLyrics,
        onRemoveSavedLyrics = viewModel::removeSavedLyrics,
        onFetchLyricsOnline = viewModel::fetchLyricsOnline,
        onImportLrc = onImportLrc,
        onSetArtwork = onSetArtwork,
        onRemoveCustomArtwork = { currentTrack?.let(viewModel::removeCustomArtwork) },
        onSetSleepTimer = viewModel::setSleepTimer,
    )
}

@Composable
private fun AmbientHost(
    viewModel: PlayerViewModel,
    track: Track?,
    onExit: () -> Unit,
) {
    val playback by viewModel.playback.collectAsStateWithLifecycle()
    AmbientScreen(
        state = playback,
        positionFlow = viewModel.positionMs,
        track = track,
        onExit = onExit,
        onTogglePlay = viewModel::togglePlayPause,
        onNext = viewModel::skipNext,
        onPrevious = viewModel::skipPrevious,
    )
}
