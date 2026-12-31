package com.dragon.floral.ui

import com.dragon.floral.data.Loc
import android.os.SystemClock
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.FileOpen
import androidx.compose.material.icons.rounded.FormatQuote
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.Player
import com.dragon.floral.data.LrcParser
import com.dragon.floral.data.LyricLine
import com.dragon.floral.data.LyricsSource
import com.dragon.floral.data.Track
import com.dragon.floral.data.formatDuration
import com.dragon.floral.playback.PlaybackState
import kotlinx.coroutines.flow.StateFlow
import kotlin.math.abs

private enum class PlayerPanel { None, Lyrics, Queue }

@Composable
fun NowPlayingScreen(
    state: PlaybackState,
    positionFlow: StateFlow<Long>,
    track: Track?,
    upNext: List<QueueItem>,
    lyricsState: LyricsUiState,
    favorites: Set<String>,
    sleepTimer: SleepTimerState?,
    fetchingLyrics: Boolean,
    lyricsOffsetMs: Long,
    autoPauseAfterTrack: Boolean,
    onSetAutoPause: (Boolean) -> Unit,
    onAdjustLyricsOffset: (Long) -> Unit,
    onResetLyricsOffset: () -> Unit,
    onSaveMetadata: (String, String, String) -> Unit,
    onClose: () -> Unit,
    onTogglePlay: () -> Unit,
    onSeek: (Long) -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    onToggleShuffle: () -> Unit,
    onCycleRepeat: () -> Unit,
    onToggleFavorite: () -> Unit,
    onPlayQueueItem: (Int) -> Unit,
    onRemoveQueueItem: (Int) -> Unit,
    onSaveLyrics: (String) -> Unit,
    onRemoveSavedLyrics: () -> Unit,
    onFetchLyricsOnline: () -> Unit,
    onImportLrc: () -> Unit,
    onSetArtwork: () -> Unit,
    onRemoveCustomArtwork: () -> Unit,
    onSetSleepTimer: (Int?) -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = floralColors
    val backdropInteraction = remember { MutableInteractionSource() }
    var panelName by rememberSaveable { mutableStateOf(PlayerPanel.None.name) }
    val panel = PlayerPanel.valueOf(panelName)
    val isFavorite = track != null && track.key in favorites

    Box(
        modifier = modifier
            .fillMaxSize()
            .clickable(
                interactionSource = backdropInteraction,
                indication = null,
                onClick = {},
            )
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        palette.background,
                        if (palette.isDark) palette.background else Color(0xFFF1E5DE),
                    ),
                ),
            ),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 22.dp),
        ) {
            NowPlayingTopBar(
                sleepTimer = sleepTimer,
                autoPauseAfterTrack = autoPauseAfterTrack,
                track = track,
                hasCustomArtwork = track?.hasCustomArtwork == true,
                canSetArtwork = track != null,
                onSetArtwork = onSetArtwork,
                onRemoveCustomArtwork = onRemoveCustomArtwork,
                onClose = onClose,
                onSetSleepTimer = onSetSleepTimer,
                onSetAutoPause = onSetAutoPause,
                onSaveMetadata = onSaveMetadata,
            )

            AnimatedContent(
                targetState = panel,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                transitionSpec = {
                    (fadeIn(tween(280)) + slideInVertically(tween(340)) { it / 14 }) togetherWith
                        (fadeOut(tween(160)) + slideOutVertically(tween(180)) { -it / 14 })
                },
                contentKey = { it == PlayerPanel.None },
                label = "nowPlayingLayout",
            ) { activePanel ->
                if (activePanel == PlayerPanel.None) {
                    ExpandedBody(
                        state = state,
                        positionFlow = positionFlow,
                        track = track,
                        isFavorite = isFavorite,
                        panel = activePanel,
                        upNextCount = upNext.size,
                        onSeek = onSeek,
                        onTogglePlay = onTogglePlay,
                        onNext = onNext,
                        onPrevious = onPrevious,
                        onToggleShuffle = onToggleShuffle,
                        onCycleRepeat = onCycleRepeat,
                        onToggleFavorite = onToggleFavorite,
                        onPanelChange = { panelName = it.name },
                        onClose = onClose,
                    )
                } else {
                    FocusedBody(
                        state = state,
                        positionFlow = positionFlow,
                        track = track,
                        isFavorite = isFavorite,
                        panel = activePanel,
                        upNext = upNext,
                        lyricsState = lyricsState,
                        fetchingLyrics = fetchingLyrics,
                        onTogglePlay = onTogglePlay,
                        onNext = onNext,
                        onPrevious = onPrevious,
                        onToggleShuffle = onToggleShuffle,
                        onCycleRepeat = onCycleRepeat,
                        onToggleFavorite = onToggleFavorite,
                        onPanelChange = { target ->
                            panelName = if (target == activePanel) PlayerPanel.None.name else target.name
                        },
                        onSeek = onSeek,
                        onPlayQueueItem = onPlayQueueItem,
                        onRemoveQueueItem = onRemoveQueueItem,
                        onSaveLyrics = onSaveLyrics,
                        onRemoveSavedLyrics = onRemoveSavedLyrics,
                        onFetchLyricsOnline = onFetchLyricsOnline,
                        onImportLrc = onImportLrc,
                        lyricsOffsetMs = lyricsOffsetMs,
                        onAdjustLyricsOffset = onAdjustLyricsOffset,
                        onResetLyricsOffset = onResetLyricsOffset,
                    )
                }
            }
        }
    }
}

@Composable
private fun NowPlayingTopBar(
    sleepTimer: SleepTimerState?,
    autoPauseAfterTrack: Boolean,
    track: Track?,
    hasCustomArtwork: Boolean,
    canSetArtwork: Boolean,
    onSetArtwork: () -> Unit,
    onRemoveCustomArtwork: () -> Unit,
    onClose: () -> Unit,
    onSetSleepTimer: (Int?) -> Unit,
    onSetAutoPause: (Boolean) -> Unit,
    onSaveMetadata: (String, String, String) -> Unit,
) {
    val palette = floralColors
    var timerMenuOpen by remember { mutableStateOf(false) }
    var moreMenuOpen by remember { mutableStateOf(false) }
    var editInfoOpen by remember { mutableStateOf(false) }

    if (editInfoOpen && track != null) {
        MetadataEditDialog(
            track = track,
            onDismiss = { editInfoOpen = false },
            onSave = { title, artist, album ->
                editInfoOpen = false
                onSaveMetadata(title, artist, album)
            },
        )
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(52.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        FloralIconButton(
            icon = Icons.Rounded.KeyboardArrowDown,
            contentDescription = Loc.t("Close now playing"),
            onClick = onClose,
            tint = palette.textPrimary,
            size = 44.dp,
            iconSize = 28.dp,
        )
        Spacer(Modifier.width(6.dp))
        Text(
            text = Loc.t("NOW PLAYING"),
            style = MaterialTheme.typography.labelSmall,
            color = palette.textSecondary,
            modifier = Modifier.weight(1f),
        )
        Box {
            FloralIconButton(
                icon = Icons.Rounded.Timer,
                contentDescription = Loc.t("Sleep timer"),
                onClick = { timerMenuOpen = true },
                tint = if (sleepTimer != null) palette.accent else palette.textPrimary,
                containerColor = if (sleepTimer != null) palette.accentSoft else Color.Transparent,
                size = 44.dp,
                iconSize = 22.dp,
            )
            DropdownMenu(
                expanded = timerMenuOpen,
                onDismissRequest = { timerMenuOpen = false },
            ) {
                DropdownMenuItem(
                    text = {
                        Column {
                            Text(
                                text = if (sleepTimer != null) {
                                    Loc.f("Pauses in %s", formatDuration(sleepTimer.remainingMs))
                                } else {
                                    Loc.t("Sleep timer")
                                },
                                style = MaterialTheme.typography.labelLarge,
                                color = palette.textPrimary,
                            )
                            Text(
                                text = Loc.t("Stop playback after"),
                                style = MaterialTheme.typography.bodySmall,
                                color = palette.textSecondary,
                            )
                        }
                    },
                    leadingIcon = { Icon(Icons.Rounded.Timer, contentDescription = null, tint = palette.accent) },
                    onClick = { timerMenuOpen = false },
                )
                DropdownMenuItem(
                    text = { Text(Loc.t("Pause after this song")) },
                    leadingIcon = {
                        Icon(
                            imageVector = if (autoPauseAfterTrack) Icons.Rounded.Check else Icons.Rounded.Pause,
                            contentDescription = null,
                            tint = if (autoPauseAfterTrack) palette.accent else palette.textSecondary,
                        )
                    },
                    onClick = {
                        timerMenuOpen = false
                        onSetAutoPause(!autoPauseAfterTrack)
                    },
                )
                HorizontalDivider(color = palette.divider)
                listOf(5, 10, 15, 30, 60).forEach { minutes ->
                    DropdownMenuItem(
                        text = { Text(Loc.f("%d minutes", minutes)) },
                        trailingIcon = if (sleepTimer?.minutes == minutes) {
                            {
                                Icon(
                                    imageVector = Icons.Rounded.Check,
                                    contentDescription = Loc.t("Active"),
                                    tint = palette.accent,
                                )
                            }
                        } else {
                            null
                        },
                        onClick = {
                            timerMenuOpen = false
                            onSetSleepTimer(minutes)
                        },
                    )
                }
                if (sleepTimer != null) {
                    HorizontalDivider(color = palette.divider)
                    DropdownMenuItem(
                        text = { Text(Loc.t("Turn off timer")) },
                        leadingIcon = { Icon(Icons.Rounded.Close, contentDescription = null) },
                        onClick = {
                            timerMenuOpen = false
                            onSetSleepTimer(null)
                        },
                    )
                }
            }
        }
        Box {
            FloralIconButton(
                icon = Icons.Rounded.MoreVert,
                contentDescription = Loc.t("More options"),
                onClick = { moreMenuOpen = true },
                enabled = canSetArtwork,
                tint = palette.textPrimary,
                size = 44.dp,
                iconSize = 22.dp,
            )
            DropdownMenu(
                expanded = moreMenuOpen,
                onDismissRequest = { moreMenuOpen = false },
            ) {
                if (track != null) {
                    DropdownMenuItem(
                        text = { Text(Loc.t("Edit song info")) },
                        leadingIcon = { Icon(Icons.Rounded.Edit, contentDescription = null) },
                        onClick = {
                            moreMenuOpen = false
                            editInfoOpen = true
                        },
                    )
                }
                DropdownMenuItem(
                    text = { Text(if (hasCustomArtwork) Loc.t("Change artwork") else Loc.t("Set artwork")) },
                    leadingIcon = { Icon(Icons.Rounded.Image, contentDescription = null) },
                    onClick = {
                        moreMenuOpen = false
                        onSetArtwork()
                    },
                )
                if (hasCustomArtwork) {
                    DropdownMenuItem(
                        text = { Text(Loc.t("Remove custom artwork")) },
                        leadingIcon = { Icon(Icons.Rounded.DeleteOutline, contentDescription = null) },
                        onClick = {
                            moreMenuOpen = false
                            onRemoveCustomArtwork()
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun ExpandedBody(
    state: PlaybackState,
    positionFlow: StateFlow<Long>,
    track: Track?,
    isFavorite: Boolean,
    panel: PlayerPanel,
    upNextCount: Int,
    onSeek: (Long) -> Unit,
    onTogglePlay: () -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    onToggleShuffle: () -> Unit,
    onCycleRepeat: () -> Unit,
    onToggleFavorite: () -> Unit,
    onPanelChange: (PlayerPanel) -> Unit,
    onClose: () -> Unit,
) {
    val hapticClick = rememberHapticClick()
    val density = LocalDensity.current
    val swipeThreshold = with(density) { 72.dp.toPx() }
    var dragX by remember { mutableFloatStateOf(0f) }
    var dragY by remember { mutableFloatStateOf(0f) }
    val animatedDragX by animateFloatAsState(
        targetValue = dragX,
        animationSpec = spring(dampingRatio = 0.7f, stiffness = 500f),
        label = "cardSwipeX",
    )
    val animatedDragY by animateFloatAsState(
        targetValue = dragY,
        animationSpec = spring(dampingRatio = 0.7f, stiffness = 500f),
        label = "cardSwipeY",
    )
    Column(modifier = Modifier.fillMaxSize()) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            contentAlignment = Alignment.Center,
        ) {
            val artSize = minOf(
                maxWidth - 24.dp,
                (maxHeight - 92.dp).coerceAtLeast(120.dp),
                382.dp,
            ).coerceAtLeast(96.dp)
            val artShape = RoundedCornerShape(artSize * 0.085f)

            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                TrackArtwork(
                    track = track,
                    artworkBytes = state.artworkBytes,
                    size = artSize,
                    cornerRadius = artSize * 0.085f,
                    modifier = Modifier
                        .shadow(
                            elevation = 26.dp,
                            shape = artShape,
                            clip = false,
                        )
                        // Swipe the card: left/right changes the song, down closes.
                        .pointerInput(state.hasNext, state.currentId) {
                            detectDragGestures(
                                onDragStart = {
                                    dragX = 0f
                                    dragY = 0f
                                },
                                onDrag = { change, drag ->
                                    change.consume()
                                    dragX = (dragX + drag.x).coerceIn(-artSize.value * 2f, artSize.value * 2f)
                                    dragY = (dragY + drag.y).coerceIn(0f, artSize.value * 2f)
                                },
                                onDragEnd = {
                                    val dx = dragX
                                    val dy = dragY
                                    dragX = 0f
                                    dragY = 0f
                                    when {
                                        dy > swipeThreshold && abs(dy) > abs(dx) -> {
                                            hapticClick(onClose)
                                        }
                                        dx < -swipeThreshold && state.hasNext -> {
                                            hapticClick(onNext)
                                        }
                                        dx > swipeThreshold -> {
                                            hapticClick(onPrevious)
                                        }
                                    }
                                },
                                onDragCancel = {
                                    dragX = 0f
                                    dragY = 0f
                                },
                            )
                        }
                        .graphicsLayer {
                            translationX = animatedDragX
                            translationY = animatedDragY
                            rotationZ = (animatedDragX / 60f).coerceIn(-8f, 8f)
                        },
                )
                Spacer(Modifier.height(22.dp))
                TrackTitleRow(
                    track = track,
                    artist = state.currentArtist,
                    album = state.currentAlbum,
                    isFavorite = isFavorite,
                    titleStyle = MaterialTheme.typography.headlineMedium,
                    maxTitleLines = 2,
                    onToggleFavorite = onToggleFavorite,
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = Loc.t("Swipe the cover to change songs · swipe down to close"),
                    style = MaterialTheme.typography.labelSmall,
                    color = floralColors.textTertiary,
                    textAlign = TextAlign.Center,
                )
            }
        }

        NowPlayingProgress(
            positionFlow = positionFlow,
            currentId = state.currentId,
            durationMs = state.durationMs,
            enabled = state.currentId != null && state.durationMs > 0L,
            onSeek = onSeek,
        )

        TransportRow(
            isPlaying = state.isPlaying,
            shuffleEnabled = state.shuffleEnabled,
            repeatMode = state.repeatMode,
            hasNext = state.hasNext,
            canShuffle = state.queueSize > 1,
            buttonSize = 68.dp,
            smallButtonSize = 48.dp,
            iconSize = 34.dp,
            onTogglePlay = onTogglePlay,
            onNext = onNext,
            onPrevious = onPrevious,
            onToggleShuffle = onToggleShuffle,
            onCycleRepeat = onCycleRepeat,
            modifier = Modifier.padding(top = 2.dp),
        )

        PanelTabs(
            active = panel,
            upNextCount = upNextCount,
            onSelect = onPanelChange,
            modifier = Modifier.padding(top = 8.dp),
        )
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun FocusedBody(
    state: PlaybackState,
    positionFlow: StateFlow<Long>,
    track: Track?,
    isFavorite: Boolean,
    panel: PlayerPanel,
    upNext: List<QueueItem>,
    lyricsState: LyricsUiState,
    fetchingLyrics: Boolean,
    onTogglePlay: () -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    onToggleShuffle: () -> Unit,
    onCycleRepeat: () -> Unit,
    onToggleFavorite: () -> Unit,
    onPanelChange: (PlayerPanel) -> Unit,
    onSeek: (Long) -> Unit,
    onPlayQueueItem: (Int) -> Unit,
    onRemoveQueueItem: (Int) -> Unit,
    onSaveLyrics: (String) -> Unit,
    onRemoveSavedLyrics: () -> Unit,
    onFetchLyricsOnline: () -> Unit,
    onImportLrc: () -> Unit,
    lyricsOffsetMs: Long,
    onAdjustLyricsOffset: (Long) -> Unit,
    onResetLyricsOffset: () -> Unit,
) {
    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TrackArtwork(
                track = track,
                artworkBytes = state.artworkBytes,
                size = 66.dp,
                cornerRadius = 17.dp,
                modifier = Modifier.shadow(10.dp, RoundedCornerShape(17.dp), clip = false),
            )
            Spacer(Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = track?.title ?: Loc.t("Nothing playing"),
                    style = MaterialTheme.typography.titleLarge,
                    color = floralColors.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(3.dp))
                Text(
                    text = subtitleFor(track, state.currentArtist, state.currentAlbum),
                    style = MaterialTheme.typography.bodySmall,
                    color = floralColors.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.width(6.dp))
            FavoriteButton(
                isFavorite = isFavorite,
                enabled = track != null,
                onClick = onToggleFavorite,
                size = 46.dp,
                iconSize = 25.dp,
            )
        }

        NowPlayingProgress(
            positionFlow = positionFlow,
            currentId = state.currentId,
            durationMs = state.durationMs,
            enabled = state.currentId != null && state.durationMs > 0L,
            onSeek = onSeek,
            modifier = Modifier.padding(top = 10.dp),
        )

        TransportRow(
            isPlaying = state.isPlaying,
            shuffleEnabled = state.shuffleEnabled,
            repeatMode = state.repeatMode,
            hasNext = state.hasNext,
            canShuffle = state.queueSize > 1,
            buttonSize = 56.dp,
            smallButtonSize = 44.dp,
            iconSize = 29.dp,
            onTogglePlay = onTogglePlay,
            onNext = onNext,
            onPrevious = onPrevious,
            onToggleShuffle = onToggleShuffle,
            onCycleRepeat = onCycleRepeat,
            modifier = Modifier.padding(top = 2.dp),
        )

        PanelTabs(
            active = panel,
            upNextCount = upNext.size,
            onSelect = onPanelChange,
            modifier = Modifier.padding(top = 6.dp),
        )
        Spacer(Modifier.height(10.dp))

        AnimatedContent(
            targetState = panel,
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            transitionSpec = {
                (fadeIn(tween(230)) + slideInVertically(tween(280)) { it / 18 }) togetherWith
                    fadeOut(tween(130))
            },
            label = "panelContent",
        ) { activePanel ->
            when (activePanel) {
                PlayerPanel.Lyrics -> LyricsPanel(
                    state = lyricsState,
                    positionFlow = positionFlow,
                    fetching = fetchingLyrics,
                    lyricsOffsetMs = lyricsOffsetMs,
                    onSeekTo = onSeek,
                    onSaveLyrics = onSaveLyrics,
                    onRemoveSavedLyrics = onRemoveSavedLyrics,
                    onFetchOnline = onFetchLyricsOnline,
                    onImportLrc = onImportLrc,
                    onAdjustLyricsOffset = onAdjustLyricsOffset,
                    onResetLyricsOffset = onResetLyricsOffset,
                )

                PlayerPanel.Queue -> QueuePanel(
                    upNext = upNext,
                    onPlayItem = onPlayQueueItem,
                    onRemoveItem = onRemoveQueueItem,
                )

                PlayerPanel.None -> Unit
            }
        }
    }
}

private fun subtitleFor(track: Track?, artist: String?, album: String?): String {
    val artistText = artist ?: track?.artist ?: Loc.t("Unknown artist")
    val albumText = album ?: track?.album.orEmpty()
    return if (albumText.isNotBlank()) "$artistText · $albumText" else artistText
}

@Composable
private fun TrackTitleRow(
    track: Track?,
    artist: String?,
    album: String?,
    isFavorite: Boolean,
    titleStyle: androidx.compose.ui.text.TextStyle,
    maxTitleLines: Int,
    onToggleFavorite: () -> Unit,
) {
    val palette = floralColors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = track?.title ?: Loc.t("Nothing playing"),
                style = titleStyle,
                color = palette.textPrimary,
                maxLines = maxTitleLines,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(5.dp))
            Text(
                text = subtitleFor(track, artist, album),
                style = MaterialTheme.typography.bodyMedium,
                color = palette.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.width(10.dp))
        FavoriteButton(
            isFavorite = isFavorite,
            enabled = track != null,
            onClick = onToggleFavorite,
            size = 48.dp,
            iconSize = 26.dp,
        )
    }
}

@Composable
private fun FavoriteButton(
    isFavorite: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    size: Dp,
    iconSize: Dp,
) {
    val palette = floralColors
    val container by animateColorAsState(
        targetValue = if (isFavorite) palette.accentSoft else Color.Transparent,
        animationSpec = tween(220),
        label = "favoriteContainer",
    )
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val hapticClick = rememberHapticClick()
    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled) 0.86f else 1f,
        animationSpec = spring(dampingRatio = 0.5f, stiffness = 600f),
        label = "favoritePress",
    )

    Box(
        modifier = Modifier
            .size(size)
            .scale(scale)
            .clip(CircleShape)
            .background(container)
            .clickable(
                interactionSource = interaction,
                indication = null,
                enabled = enabled,
                role = Role.Button,
                onClick = { hapticClick(onClick) },
            ),
        contentAlignment = Alignment.Center,
    ) {
        AnimatedContent(
            targetState = isFavorite,
            transitionSpec = {
                (scaleIn(initialScale = 0.6f, animationSpec = spring(dampingRatio = 0.5f, stiffness = 500f)) + fadeIn(tween(160))) togetherWith
                    (scaleOut(targetScale = 0.6f, animationSpec = tween(120)) + fadeOut(tween(120)))
            },
            label = "favoriteIcon",
        ) { favorite ->
            Icon(
                imageVector = if (favorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                contentDescription = if (favorite) Loc.t("Remove from favorites") else Loc.t("Add to favorites"),
                modifier = Modifier.size(iconSize),
                tint = when {
                    !enabled -> palette.textTertiary.copy(alpha = 0.4f)
                    favorite -> palette.heart
                    else -> palette.textPrimary
                },
            )
        }
    }
}

@Composable
private fun NowPlayingProgress(
    positionFlow: StateFlow<Long>,
    currentId: String?,
    durationMs: Long,
    enabled: Boolean,
    onSeek: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = floralColors
    val position by positionFlow.collectAsStateWithLifecycle()
    var scrubFraction by remember { mutableStateOf<Float?>(null) }

    LaunchedEffect(currentId) {
        scrubFraction = null
    }

    val displayPosition = scrubFraction?.let { (it * durationMs).toLong() } ?: position
    val progress = if (durationMs > 0L) {
        (displayPosition.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
    } else {
        0f
    }
    Column(modifier = modifier.fillMaxWidth()) {
        RosewoodSlider(
            value = progress,
            onValueChange = { scrubFraction = it.coerceIn(0f, 1f) },
            onValueChangeFinished = { fraction ->
                scrubFraction = null
                if (durationMs > 0L) onSeek((fraction.coerceIn(0f, 1f) * durationMs).toLong())
            },
            enabled = enabled,
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = formatDuration(displayPosition),
                style = MaterialTheme.typography.labelMedium,
                color = palette.textSecondary,
            )
            Text(
                text = formatDuration(durationMs),
                style = MaterialTheme.typography.labelMedium,
                color = palette.textSecondary,
            )
        }
    }
}

@Composable
private fun TransportRow(
    isPlaying: Boolean,
    shuffleEnabled: Boolean,
    repeatMode: Int,
    hasNext: Boolean,
    canShuffle: Boolean,
    buttonSize: Dp,
    smallButtonSize: Dp,
    iconSize: Dp,
    onTogglePlay: () -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    onToggleShuffle: () -> Unit,
    onCycleRepeat: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = floralColors
    val repeatActive = repeatMode != Player.REPEAT_MODE_OFF
    val repeatDescription = when (repeatMode) {
        Player.REPEAT_MODE_ALL -> Loc.t("Repeat all tracks")
        Player.REPEAT_MODE_ONE -> Loc.t("Repeat current track")
        else -> Loc.t("Repeat is off")
    }

    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        FloralIconButton(
            icon = Icons.Rounded.Shuffle,
            contentDescription = if (shuffleEnabled) Loc.t("Shuffle is on") else Loc.t("Shuffle is off"),
            onClick = onToggleShuffle,
            enabled = canShuffle,
            tint = if (shuffleEnabled) palette.accent else palette.textSecondary,
            containerColor = if (shuffleEnabled) palette.accentSoft else Color.Transparent,
            size = smallButtonSize,
            iconSize = 23.dp,
        )
        FloralIconButton(
            icon = Icons.Rounded.SkipPrevious,
            contentDescription = Loc.t("Previous track"),
            onClick = onPrevious,
            tint = palette.textPrimary,
            size = smallButtonSize + 4.dp,
            iconSize = iconSize,
        )
        PlayPauseButton(
            isPlaying = isPlaying,
            onClick = onTogglePlay,
            size = buttonSize,
            iconSize = iconSize + 2.dp,
        )
        FloralIconButton(
            icon = Icons.Rounded.SkipNext,
            contentDescription = Loc.t("Next track"),
            onClick = onNext,
            enabled = hasNext,
            tint = palette.textPrimary,
            size = smallButtonSize + 4.dp,
            iconSize = iconSize,
        )
        FloralIconButton(
            icon = if (repeatMode == Player.REPEAT_MODE_ONE) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat,
            contentDescription = repeatDescription,
            onClick = onCycleRepeat,
            tint = if (repeatActive) palette.accent else palette.textSecondary,
            containerColor = if (repeatActive) palette.accentSoft else Color.Transparent,
            size = smallButtonSize,
            iconSize = 23.dp,
        )
    }
}

@Composable
private fun PlayPauseButton(
    isPlaying: Boolean,
    onClick: () -> Unit,
    size: Dp,
    iconSize: Dp,
) {
    val palette = floralColors
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val hapticClick = rememberHapticClick()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.9f else 1f,
        animationSpec = spring(dampingRatio = 0.55f, stiffness = 600f),
        label = "playPress",
    )

    Box(
        modifier = Modifier
            .size(size)
            .scale(scale)
            .clip(CircleShape)
            .background(palette.accent)
            .clickable(
                interactionSource = interaction,
                indication = null,
                role = Role.Button,
                onClickLabel = if (isPlaying) Loc.t("Pause") else Loc.t("Play"),
                onClick = { hapticClick(onClick) },
            ),
        contentAlignment = Alignment.Center,
    ) {
        AnimatedContent(
            targetState = isPlaying,
            transitionSpec = {
                (scaleIn(initialScale = 0.55f, animationSpec = tween(190)) + fadeIn(tween(180))) togetherWith
                    (scaleOut(targetScale = 0.55f, animationSpec = tween(120)) + fadeOut(tween(110)))
            },
            label = "playPauseIcon",
        ) { playing ->
            Icon(
                imageVector = if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                contentDescription = if (playing) Loc.t("Pause") else Loc.t("Play"),
                modifier = Modifier.size(iconSize),
                tint = palette.onAccent,
            )
        }
    }
}

@Composable
private fun PanelTabs(
    active: PlayerPanel,
    upNextCount: Int,
    onSelect: (PlayerPanel) -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = floralColors
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(19.dp))
            .background(palette.surfaceMuted.copy(alpha = 0.85f))
            .padding(4.dp),
    ) {
        PanelTab(
            icon = Icons.Rounded.FormatQuote,
            label = Loc.t("Lyrics"),
            selected = active == PlayerPanel.Lyrics,
            onClick = { onSelect(PlayerPanel.Lyrics) },
        )
        PanelTab(
            icon = Icons.AutoMirrored.Rounded.QueueMusic,
            label = if (upNextCount > 0) Loc.f("Up next · %d", upNextCount) else Loc.t("Up next"),
            selected = active == PlayerPanel.Queue,
            onClick = { onSelect(PlayerPanel.Queue) },
        )
    }
}

@Composable
private fun RowScope.PanelTab(
    icon: ImageVector,
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val palette = floralColors
    val background by animateColorAsState(
        targetValue = if (selected) palette.surface else Color.Transparent,
        animationSpec = tween(240),
        label = "tabBackground",
    )
    val foreground by animateColorAsState(
        targetValue = if (selected) palette.accent else palette.textSecondary,
        animationSpec = tween(240),
        label = "tabForeground",
    )
    Surface(
        onClick = onClick,
        modifier = Modifier.weight(1f),
        shape = RoundedCornerShape(15.dp),
        color = background,
        contentColor = foreground,
        shadowElevation = if (selected) 1.dp else 0.dp,
    ) {
        Row(
            modifier = Modifier.padding(vertical = 10.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(17.dp),
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun LyricsPanel(
    state: LyricsUiState,
    positionFlow: StateFlow<Long>,
    fetching: Boolean,
    lyricsOffsetMs: Long,
    onSeekTo: (Long) -> Unit,
    onSaveLyrics: (String) -> Unit,
    onRemoveSavedLyrics: () -> Unit,
    onFetchOnline: () -> Unit,
    onImportLrc: () -> Unit,
    onAdjustLyricsOffset: (Long) -> Unit,
    onResetLyricsOffset: () -> Unit,
) {
    val palette = floralColors
    var editorOpen by remember { mutableStateOf(false) }
    var editorInitialText by remember { mutableStateOf("") }
    var offsetDialogOpen by remember { mutableStateOf(false) }

    if (editorOpen) {
        LyricsEditorDialog(
            initialText = editorInitialText,
            onDismiss = { editorOpen = false },
            onSave = { text ->
                editorOpen = false
                onSaveLyrics(text)
            },
        )
    }
    if (offsetDialogOpen) {
        LyricsOffsetDialog(
            offsetMs = lyricsOffsetMs,
            onAdjust = onAdjustLyricsOffset,
            onReset = onResetLyricsOffset,
            onDismiss = { offsetDialogOpen = false },
        )
    }

    when (state) {
        LyricsUiState.Idle, LyricsUiState.Loading -> {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                StepIrisSpinner(
                    size = 28.dp,
                    color = palette.accent,
                )
            }
        }

        LyricsUiState.Empty -> {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Box(
                    modifier = Modifier
                        .size(60.dp)
                        .clip(CircleShape)
                        .background(palette.accentSoft),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.FormatQuote,
                        contentDescription = null,
                        tint = palette.accent,
                        modifier = Modifier.size(28.dp),
                    )
                }
                Spacer(Modifier.height(14.dp))
                Text(
                    text = Loc.t("No lyrics yet"),
                    style = MaterialTheme.typography.titleLarge,
                    color = palette.textPrimary,
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = Loc.t("Fetch synced or plain lyrics online, import an LRC file, or write your own. Floral saves them in this song’s pack."),
                    style = MaterialTheme.typography.bodyMedium,
                    color = palette.textSecondary,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(horizontal = 10.dp),
                )
                Spacer(Modifier.height(16.dp))
                Surface(
                    onClick = onFetchOnline,
                    enabled = !fetching,
                    shape = RoundedCornerShape(50),
                    color = if (fetching) palette.surfaceMuted else palette.accent,
                    contentColor = if (fetching) palette.textSecondary else palette.onAccent,
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (fetching) {
                            StepIrisSpinner(
                                size = 16.dp,
                                color = palette.accent,
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = Loc.t("Searching online…"),
                                style = MaterialTheme.typography.labelLarge,
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.Download,
                                contentDescription = null,
                                modifier = Modifier.size(17.dp),
                            )
                            Spacer(Modifier.width(7.dp))
                            Text(
                                text = Loc.t("Fetch lyrics online"),
                                style = MaterialTheme.typography.labelLarge,
                            )
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    LyricsOutlineButton(
                        label = Loc.t("Import LRC"),
                        icon = Icons.Rounded.FileOpen,
                        onClick = onImportLrc,
                    )
                    LyricsOutlineButton(
                        label = Loc.t("Write lyrics"),
                        icon = Icons.Rounded.Edit,
                        onClick = {
                            editorInitialText = ""
                            editorOpen = true
                        },
                    )
                }
            }
        }

        is LyricsUiState.Ready -> {
            key(state.raw, state.source) {
                Column(modifier = Modifier.fillMaxSize()) {
                    LyricsSourceRow(
                        state = state,
                        fetching = fetching,
                        lyricsOffsetMs = lyricsOffsetMs,
                        onEdit = {
                            editorInitialText = state.raw
                            editorOpen = true
                        },
                        onFetchOnline = onFetchOnline,
                        onImportLrc = onImportLrc,
                        onRemoveSaved = onRemoveSavedLyrics,
                        onOpenOffset = { offsetDialogOpen = true },
                    )
                    if (state.lyrics.synced) {
                        SyncedLyricsView(
                            lines = state.lyrics.lines,
                            positionFlow = positionFlow,
                            lyricsOffsetMs = lyricsOffsetMs,
                            onSeekTo = onSeekTo,
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f),
                        )
                    } else {
                        PlainLyricsView(
                            lines = state.lyrics.lines,
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun LyricsSourceRow(
    state: LyricsUiState.Ready,
    fetching: Boolean,
    lyricsOffsetMs: Long,
    onEdit: () -> Unit,
    onFetchOnline: () -> Unit,
    onImportLrc: () -> Unit,
    onRemoveSaved: () -> Unit,
    onOpenOffset: () -> Unit,
) {
    val palette = floralColors
    var menuOpen by remember { mutableStateOf(false) }
    val kind = if (state.lyrics.synced) Loc.t("SYNCED") else Loc.t("PLAIN")
    val sourceLabel = state.source.label.uppercase()
    val offsetLabel = if (lyricsOffsetMs == 0L) "" else Loc.f(" · OFFSET %s", formatOffset(lyricsOffsetMs))

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(38.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = if (fetching) Loc.f("%s · %s · SEARCHING…", kind, sourceLabel) else "$kind · $sourceLabel$offsetLabel",
            style = MaterialTheme.typography.labelSmall,
            color = palette.textTertiary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Box {
            FloralIconButton(
                icon = Icons.Rounded.MoreVert,
                contentDescription = Loc.t("Lyrics options"),
                onClick = { menuOpen = true },
                tint = palette.textSecondary,
                size = 38.dp,
                iconSize = 20.dp,
            )
            DropdownMenu(
                expanded = menuOpen,
                onDismissRequest = { menuOpen = false },
            ) {
                DropdownMenuItem(
                    text = { Text(Loc.t("Fetch lyrics online again")) },
                    leadingIcon = { Icon(Icons.Rounded.Download, contentDescription = null) },
                    enabled = !fetching,
                    onClick = {
                        menuOpen = false
                        onFetchOnline()
                    },
                )
                DropdownMenuItem(
                    text = { Text(Loc.t("Import LRC file")) },
                    leadingIcon = { Icon(Icons.Rounded.FileOpen, contentDescription = null) },
                    onClick = {
                        menuOpen = false
                        onImportLrc()
                    },
                )
                DropdownMenuItem(
                    text = { Text(Loc.t("Edit lyrics")) },
                    leadingIcon = { Icon(Icons.Rounded.Edit, contentDescription = null) },
                    onClick = {
                        menuOpen = false
                        onEdit()
                    },
                )
                if (state.lyrics.synced) {
                    DropdownMenuItem(
                        text = { Text(Loc.t("Lyrics offset…")) },
                        leadingIcon = { Icon(Icons.Rounded.Timer, contentDescription = null) },
                        onClick = {
                            menuOpen = false
                            onOpenOffset()
                        },
                    )
                }
                if (state.canDelete) {
                    DropdownMenuItem(
                        text = { Text(Loc.t("Remove saved lyrics")) },
                        leadingIcon = { Icon(Icons.Rounded.DeleteOutline, contentDescription = null) },
                        onClick = {
                            menuOpen = false
                            onRemoveSaved()
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun LyricsOutlineButton(
    label: String,
    icon: ImageVector,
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
        Row(
            modifier = Modifier.padding(horizontal = 15.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(16.dp),
            )
            Spacer(Modifier.width(6.dp))
            Text(text = label, style = MaterialTheme.typography.labelLarge)
        }
    }
}

@Composable
private fun SyncedLyricsView(
    lines: List<LyricLine>,
    positionFlow: StateFlow<Long>,
    lyricsOffsetMs: Long,
    onSeekTo: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = floralColors
    val listState = rememberLazyListState()
    val dragged by listState.interactionSource.collectIsDraggedAsState()
    var manualScrollUntil by remember { mutableLongStateOf(0L) }
    val positionMs by positionFlow.collectAsStateWithLifecycle()
    val activeLine = remember(lines, positionMs, lyricsOffsetMs) {
        LrcParser.activeLineIndex(lines, positionMs - lyricsOffsetMs)
    }

    LaunchedEffect(dragged) {
        if (dragged) manualScrollUntil = SystemClock.elapsedRealtime() + 5_000L
    }

    LaunchedEffect(activeLine) {
        if (activeLine >= 0 && SystemClock.elapsedRealtime() >= manualScrollUntil) {
            listState.animateScrollToItem((activeLine - 2).coerceAtLeast(0))
        }
    }

    LazyColumn(
        state = listState,
        modifier = modifier,
        contentPadding = PaddingValues(top = 6.dp, bottom = 24.dp),
    ) {
        itemsIndexed(
            items = lines,
            key = { index, line -> "$index:${line.timeMs}:${line.text}" },
        ) { index, line ->
            val isActive = index == activeLine
            val textColor by animateColorAsState(
                targetValue = when {
                    isActive -> palette.accent
                    index < activeLine -> palette.textTertiary
                    else -> palette.textSecondary
                },
                animationSpec = tween(260),
                label = "lyricColor",
            )
            val highlight by animateColorAsState(
                targetValue = if (isActive) palette.accentSoft.copy(alpha = 0.55f) else Color.Transparent,
                animationSpec = tween(260),
                label = "lyricHighlight",
            )
            val fontSize by animateFloatAsState(
                targetValue = if (isActive) 20f else 17f,
                animationSpec = tween(260),
                label = "lyricSize",
            )
            val timeMs = line.timeMs
            val clickModifier = if (timeMs != null) {
                Modifier.clickable(
                    role = Role.Button,
                    onClickLabel = Loc.t("Jump to this line"),
                    onClick = { onSeekTo((timeMs + lyricsOffsetMs).coerceAtLeast(0L)) },
                )
            } else {
                Modifier
            }

            Text(
                text = line.text,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 2.dp)
                    .clip(RoundedCornerShape(13.dp))
                    .background(highlight)
                    .then(clickModifier)
                    .padding(horizontal = 13.dp, vertical = 9.dp),
                color = textColor,
                fontFamily = FontFamily.Serif,
                fontWeight = if (isActive) FontWeight.SemiBold else FontWeight.Normal,
                fontSize = fontSize.sp,
                lineHeight = (fontSize * 1.38f).sp,
            )
        }
    }
}

@Composable
private fun PlainLyricsView(
    lines: List<LyricLine>,
    modifier: Modifier = Modifier,
) {
    val palette = floralColors
    LazyColumn(
        modifier = modifier,
        contentPadding = PaddingValues(start = 13.dp, end = 13.dp, top = 8.dp, bottom = 24.dp),
    ) {
        itemsIndexed(
            items = lines,
            key = { index, line -> "$index:${line.text}" },
        ) { _, line ->
            Text(
                text = line.text,
                modifier = Modifier.padding(vertical = 5.dp),
                color = palette.textPrimary,
                fontFamily = FontFamily.Serif,
                fontSize = 18.sp,
                lineHeight = 27.sp,
            )
        }
    }
}

@Composable
private fun QueuePanel(
    upNext: List<QueueItem>,
    onPlayItem: (Int) -> Unit,
    onRemoveItem: (Int) -> Unit,
) {
    val palette = floralColors
    if (upNext.isEmpty()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Box(
                modifier = Modifier
                    .size(60.dp)
                    .clip(CircleShape)
                    .background(palette.surfaceMuted),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.QueueMusic,
                    contentDescription = null,
                    tint = palette.accent,
                    modifier = Modifier.size(28.dp),
                )
            }
            Spacer(Modifier.height(14.dp))
            Text(
                text = Loc.t("Nothing up next"),
                style = MaterialTheme.typography.titleLarge,
                color = palette.textPrimary,
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = Loc.t("Tracks after the current song will show up here."),
                style = MaterialTheme.typography.bodyMedium,
                color = palette.textSecondary,
                textAlign = TextAlign.Center,
            )
        }
    } else {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(top = 4.dp, bottom = 12.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            itemsIndexed(
                items = upNext,
                key = { _, item -> item.track.key },
            ) { _, item ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .clickable(
                            role = Role.Button,
                            onClickLabel = Loc.f("Play %s", item.track.title),
                            onClick = { onPlayItem(item.timelineIndex) },
                        )
                        .padding(start = 4.dp, top = 7.dp, bottom = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TrackArtwork(
                        track = item.track,
                        size = 46.dp,
                        cornerRadius = 12.dp,
                    )
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = item.track.title,
                            style = MaterialTheme.typography.titleMedium,
                            color = palette.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = item.track.artist,
                            style = MaterialTheme.typography.bodySmall,
                            color = palette.textSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = formatDuration(item.track.durationMs),
                        style = MaterialTheme.typography.labelMedium,
                        color = palette.textSecondary,
                    )
                    FloralIconButton(
                        icon = Icons.Rounded.Close,
                        contentDescription = Loc.f("Remove %s from queue", item.track.title),
                        onClick = { onRemoveItem(item.timelineIndex) },
                        tint = palette.textSecondary,
                        size = 40.dp,
                        iconSize = 19.dp,
                    )
                }
            }
        }
    }
}

@Composable
private fun LyricsEditorDialog(
    initialText: String,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit,
) {
    val palette = floralColors
    var text by rememberSaveable { mutableStateOf(initialText) }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(26.dp),
        containerColor = palette.surface,
        titleContentColor = palette.textPrimary,
        textContentColor = palette.textPrimary,
        title = {
            Text(
                text = Loc.t("Lyrics for this track"),
                style = MaterialTheme.typography.headlineMedium,
                color = palette.textPrimary,
            )
        },
        text = {
            Column {
                Text(
                    text = Loc.t("Paste plain lyrics or LRC lines like [00:12.40]First line."),
                    style = MaterialTheme.typography.bodyMedium,
                    color = palette.textSecondary,
                )
                Spacer(Modifier.height(12.dp))
                BasicTextField(
                    value = text,
                    onValueChange = { text = it },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(210.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(palette.background)
                        .border(1.dp, palette.divider, RoundedCornerShape(14.dp))
                        .padding(12.dp),
                    textStyle = MaterialTheme.typography.bodyMedium.copy(color = palette.textPrimary),
                    cursorBrush = SolidColor(palette.accent),
                    decorationBox = { innerTextField ->
                        Box {
                            if (text.isEmpty()) {
                                Text(
                                    text = Loc.t("[00:12.40]Add your first line"),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = palette.textTertiary,
                                )
                            }
                            innerTextField()
                        }
                    },
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onSave(text.trim()) },
                enabled = text.isNotBlank(),
                colors = ButtonDefaults.textButtonColors(
                    contentColor = palette.accent,
                    disabledContentColor = palette.textTertiary,
                ),
            ) {
                Text(Loc.t("Save lyrics"), fontWeight = FontWeight.SemiBold)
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

internal fun formatOffset(offsetMs: Long): String {
    val sign = if (offsetMs > 0) "+" else if (offsetMs < 0) "-" else ""
    val absMs = abs(offsetMs)
    val seconds = absMs / 1000L
    val tenths = (absMs % 1000L) / 100L
    return "$sign$seconds.${tenths}s"
}

/** Shift synced lyrics earlier or later for the current song. */
@Composable
private fun LyricsOffsetDialog(
    offsetMs: Long,
    onAdjust: (Long) -> Unit,
    onReset: () -> Unit,
    onDismiss: () -> Unit,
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
                text = Loc.t("Lyrics offset"),
                style = MaterialTheme.typography.headlineMedium,
                color = palette.textPrimary,
            )
        },
        text = {
            Column {
                Text(
                    text = Loc.f("Lyrics are %s from the song. Use a positive value when lines show too early.", formatOffset(offsetMs)),
                    style = MaterialTheme.typography.bodyMedium,
                    color = palette.textSecondary,
                )
                Spacer(Modifier.height(16.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    for (delta in listOf(-500L, -100L)) {
                        Surface(
                            onClick = { onAdjust(delta) },
                            shape = RoundedCornerShape(50),
                            color = palette.surfaceMuted,
                            contentColor = palette.textPrimary,
                        ) {
                            Text(
                                text = "${delta / 1000}.${abs(delta % 1000) / 100}s",
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                style = MaterialTheme.typography.labelLarge,
                            )
                        }
                    }
                    Text(
                        text = formatOffset(offsetMs),
                        style = MaterialTheme.typography.headlineMedium,
                        color = palette.accent,
                    )
                    for (delta in listOf(100L, 500L)) {
                        Surface(
                            onClick = { onAdjust(delta) },
                            shape = RoundedCornerShape(50),
                            color = palette.surfaceMuted,
                            contentColor = palette.textPrimary,
                        ) {
                            Text(
                                text = "+${delta / 1000}.${abs(delta % 1000) / 100}s",
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                style = MaterialTheme.typography.labelLarge,
                            )
                        }
                    }
                }
                Spacer(Modifier.height(14.dp))
                Text(
                    text = Loc.t("The offset is saved only for this song and also applies on the always-on screen."),
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.textTertiary,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(Loc.t("Done"), fontWeight = FontWeight.SemiBold) }
        },
        dismissButton = {
            TextButton(
                onClick = onReset,
                colors = ButtonDefaults.textButtonColors(contentColor = palette.textSecondary),
            ) {
                Text(Loc.t("Reset"))
            }
        },
    )
}

/** Edits title, artist and album and writes them into the pack and Opus tags. */
@Composable
private fun MetadataEditDialog(
    track: Track,
    onDismiss: () -> Unit,
    onSave: (String, String, String) -> Unit,
) {
    val palette = floralColors
    var title by remember(track.key) { mutableStateOf(track.title) }
    var artist by remember(track.key) { mutableStateOf(track.artist) }
    var album by remember(track.key) { mutableStateOf(track.album) }
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(26.dp),
        containerColor = palette.surface,
        titleContentColor = palette.textPrimary,
        textContentColor = palette.textPrimary,
        title = {
            Text(
                text = Loc.t("Edit song info"),
                style = MaterialTheme.typography.headlineMedium,
                color = palette.textPrimary,
            )
        },
        text = {
            Column {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    singleLine = true,
                    label = { Text(Loc.t("Title")) },
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = artist,
                    onValueChange = { artist = it },
                    singleLine = true,
                    label = { Text(Loc.t("Artist")) },
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = album,
                    onValueChange = { album = it },
                    singleLine = true,
                    label = { Text(Loc.t("Album")) },
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(10.dp))
                Text(
                    text = if (track.key.endsWith(".opus", ignoreCase = true)) {
                        Loc.t("Saved in the song pack and embedded into the Opus file.")
                    } else {
                        Loc.t("Saved in the song pack beside the song.")
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.textTertiary,
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onSave(title, artist, album) },
                enabled = title.isNotBlank(),
            ) {
                Text(Loc.t("Save"), fontWeight = FontWeight.SemiBold)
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
