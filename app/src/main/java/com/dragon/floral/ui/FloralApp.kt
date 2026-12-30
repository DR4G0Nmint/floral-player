package com.dragon.floral.ui

import android.Manifest
import android.content.Context
import android.content.Intent
import android.app.NotificationManager
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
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
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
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
import androidx.compose.runtime.derivedStateOf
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
import com.dragon.floral.data.UpdateManager
import kotlinx.coroutines.delay

/** Small pill that shows what the updater is doing. */
@Composable
private fun UpdateStatusNotice(status: UpdateManager.Status) {
    val palette = floralColors
    val active = status.stage == UpdateManager.Stage.CHECKING ||
        status.stage == UpdateManager.Stage.DOWNLOADING ||
        status.stage == UpdateManager.Stage.APPLYING ||
        status.stage == UpdateManager.Stage.INSTALLING
    val label = when (status.stage) {
        UpdateManager.Stage.CHECKING -> "Checking for updates"
        UpdateManager.Stage.DOWNLOADING -> status.text.ifEmpty { "Downloading update" }
        UpdateManager.Stage.APPLYING -> status.text.ifEmpty { "Applying update" }
        UpdateManager.Stage.INSTALLING -> status.text.ifEmpty { "Installing update" }
        UpdateManager.Stage.FAILED -> status.text.ifEmpty { "Update failed" }
        UpdateManager.Stage.IDLE -> ""
    }
    Surface(
        shape = RoundedCornerShape(50),
        color = palette.surface,
        contentColor = palette.textPrimary,
        shadowElevation = 8.dp,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (active) {
                StepIrisSpinner(size = 14.dp, color = palette.accent)
                Spacer(Modifier.width(9.dp))
            } else {
                Box(
                    modifier = Modifier
                        .width(8.dp)
                        .height(8.dp)
                        .background(
                            if (status.stage == UpdateManager.Stage.FAILED) Color(0xFFE57373)
                            else palette.accent,
                            RoundedCornerShape(50),
                        ),
                )
                Spacer(Modifier.width(9.dp))
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = palette.textPrimary,
                maxLines = 1,
            )
        }
    }
}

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
    val youtubeImport by viewModel.youtubeImport.collectAsStateWithLifecycle()
    val detectingSongs by viewModel.detectingSongs.collectAsStateWithLifecycle()

    var nowPlayingOpen by rememberSaveable { mutableStateOf(false) }
    var showNameDialog by rememberSaveable { mutableStateOf(userName == null) }
    var idle by rememberSaveable { mutableStateOf(false) }
    var artworkTarget by remember { mutableStateOf<Track?>(null) }
    var showSplash by remember { mutableStateOf(!isAppInitialized) }
    var youtubeDialogOpen by rememberSaveable { mutableStateOf(false) }
    val contentScale = remember { mutableStateOf(1f) }
    val idleClock = remember { IdleClock() }
    val imeVisible = WindowInsets.isImeVisible
    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current
    val updateStatus = UpdateManager.status

    // Hide the failed notice after a short time.
    LaunchedEffect(updateStatus) {
        if (updateStatus.stage == UpdateManager.Stage.FAILED) {
            delay(6000)
            UpdateManager.dismiss()
        }
    }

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

    val requestAllFilesAccess: () -> Unit = {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && !Environment.isExternalStorageManager()) {
            val appIntent = Intent(
                Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                Uri.parse("package:${context.packageName}"),
            )
            runCatching { context.startActivity(appIntent) }
                .onFailure {
                    runCatching {
                        context.startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
                    }
                }
        }
    }

    val requestFullScreenIntent: () -> Unit = {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (!nm.canUseFullScreenIntent()) {
                android.widget.Toast.makeText(
                    context,
                    "Allow \"Full screen alerts\" for Floral so the always-on player can open when the screen turns off.",
                    android.widget.Toast.LENGTH_LONG,
                ).show()
                runCatching {
                    context.startActivity(
                        Intent(
                            Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT,
                            Uri.parse("package:${context.packageName}"),
                        ),
                    )
                }
            }
        }
    }

    val requestMissingPermissions: () -> Unit = {
        requestBatteryOptimization()
        requestAllFilesAccess()
        requestFullScreenIntent()
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { _ -> requestMissingPermissions() }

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
            requestMissingPermissions()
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

    val requestArtwork: (Track) -> Unit = { track ->
        artworkTarget = track
        artworkPicker.launch(arrayOf("image/*"))
    }

    LaunchedEffect(Unit) {
        viewModel.refreshLibrary()
    }

    // The splash stays until the first library scan has finished, so the app
    // never reveals an empty or half-built screen.
    LaunchedEffect(library.loadedOnce) {
        if (library.loadedOnce) onAppInitialized()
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

    val youtubeImportActive = youtubeImport is YouTubeImportState.Running ||
        youtubeImport is YouTubeImportState.Failed
    LaunchedEffect(youtubeImportActive) {
        youtubeDialogOpen = youtubeImportActive
    }
    LaunchedEffect(youtubeImport is YouTubeImportState.Failed) {
        if (youtubeImport is YouTubeImportState.Failed) youtubeDialogOpen = true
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
    // Only use the full-screen graphics layer while the idle transition is
    // actually running. At rest (and in AMOLED idle) the layer is removed, so
    // scrolling and lists draw straight to the window with lower cost.
    val chromeLayerActive by remember {
        derivedStateOf { chromeAlpha > 0.002f || chromeScale < 0.999f }
    }
    // Scaling the whole app content every frame during the splash makes the
    // UI feel laggy on slower phones. Keep the content still instead.
    val contentScaleModifier = Modifier

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.background)
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        awaitPointerEvent(PointerEventPass.Initial)
                        idleClock.mark()
                    }
                }
            },
    ) {
        // Top gradient sits in the root so it also paints behind the status
        // bar and cutout area. Content stays below with its own insets.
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
                .windowInsetsPadding(WindowInsets.displayCutout)
                .then(contentScaleModifier)
                .then(
                    if (chromeLayerActive) {
                        Modifier.graphicsLayer {
                            alpha = chromeAlpha
                            scaleX = chromeScale
                            scaleY = chromeScale
                            transformOrigin = TransformOrigin.Center
                        }
                    } else {
                        Modifier
                    },
                ),
        ) {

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
                    onDetectAllSongs = { viewModel.detectAllSongs() },
                    detectingSongs = detectingSongs,
                    onImportMusic = launchMusicImport,
                    onImportYouTubePlaylist = viewModel::importYouTubePlaylist,
                    youtubeImport = youtubeImport,
                    onOpenYouTubeProgress = { youtubeDialogOpen = true },
                    onPlay = viewModel::playTracks,
                    onPlayNext = viewModel::playNext,
                    onAddToQueue = viewModel::addToQueue,
                    onToggleFavorite = viewModel::toggleFavorite,
                    onSetArtwork = requestArtwork,
                    onRecognize = viewModel::recognizeTrack,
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

            Column(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .statusBarsPadding()
                    .padding(top = 6.dp, start = 16.dp, end = 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                AnimatedVisibility(
                    visible = youtubeImport is YouTubeImportState.Running && !youtubeDialogOpen,
                    enter = fadeIn(tween(200)) + slideInVertically(tween(240)) { -it },
                    exit = fadeOut(tween(180)) + slideOutVertically(tween(180)) { -it },
                ) {
                    val runningImport = youtubeImport as? YouTubeImportState.Running
                    if (runningImport != null) {
                        YouTubeImportNotice(
                            state = runningImport,
                            onClick = { youtubeDialogOpen = true },
                        )
                    }
                }

                AnimatedVisibility(
                    visible = updateStatus.stage != UpdateManager.Stage.IDLE && !idle,
                    enter = fadeIn(tween(200)) + slideInVertically(tween(240)) { -it },
                    exit = fadeOut(tween(180)) + slideOutVertically(tween(180)) { -it },
                ) {
                    UpdateStatusNotice(status = updateStatus)
                }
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
                lyrics = lyrics,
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

        if (youtubeDialogOpen) {
            when (val importState = youtubeImport) {
                is YouTubeImportState.Running -> YouTubeImportProgressDialog(
                    state = importState,
                    onDismiss = { youtubeDialogOpen = false },
                    onCancel = {
                        youtubeDialogOpen = false
                        viewModel.cancelYouTubeImport()
                    },
                )

                is YouTubeImportState.Failed -> YouTubeImportErrorDialog(
                    message = importState.message,
                    onDismiss = {
                        youtubeDialogOpen = false
                        viewModel.dismissYouTubeImportError()
                    },
                )

                YouTubeImportState.Idle -> Unit
            }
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
    lyrics: LyricsUiState,
    onExit: () -> Unit,
) {
    val playback by viewModel.playback.collectAsStateWithLifecycle()
    AmbientScreen(
        state = playback,
        positionFlow = viewModel.positionMs,
        track = track,
        lyrics = lyrics,
        onExit = onExit,
        onTogglePlay = viewModel::togglePlayPause,
        onNext = viewModel::skipNext,
        onPrevious = viewModel::skipPrevious,
    )
}
