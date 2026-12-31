package com.dragon.floral.ui

import com.dragon.floral.data.Loc
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.dragon.floral.data.LrcParser
import com.dragon.floral.data.LyricLine
import com.dragon.floral.data.Track
import com.dragon.floral.data.formatDuration
import com.dragon.floral.playback.PlaybackState
import kotlinx.coroutines.flow.StateFlow
import kotlin.math.abs

/**
 * AMOLED idle/AOD screen. Pure black, minimal information and only the
 * transport controls. It adapts to the available space: portrait is a centred
 * column, landscape is a wide two-column player that fills the whole screen.
 * Taps on the controls keep this screen open; any other tap wakes the full
 * interface. Swipe up to show the lyrics of the current song, swipe down to
 * hide them again.
 */
@Composable
fun AmbientScreen(
    state: PlaybackState,
    positionFlow: StateFlow<Long>,
    track: Track?,
    lyrics: LyricsUiState,
    lyricsOffsetMs: Long = 0L,
    onExit: () -> Unit,
    onTogglePlay: () -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val accent = Color(0xFFD992A4)
    val accentSoft = Color(0xFF2A1218)
    val primary = Color(0xFFF4ECE8)
    val secondary = Color(0xFF8E8380)
    val backdropInteraction = remember { MutableInteractionSource() }
    var showLyrics by remember { mutableStateOf(false) }
    // AOD keeps the cover, but muted: about 90% desaturated so it fits the
    // black always-on screen without a colourful glow.
    val aodArtworkFilter = remember {
        ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(0.1f) })
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black)
            .windowInsetsPadding(WindowInsets.displayCutout)
            .pointerInput(Unit) {
                val threshold = 64.dp.toPx()
                val slop = viewConfiguration.touchSlop
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    val downId = down.id
                    val startY = down.position.y
                    val startX = down.position.x
                    var lastY = startY
                    var lastX = startX
                    var dragging = false
                    var pressed = true
                    while (pressed) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        val change = event.changes.firstOrNull { it.id == downId } ?: break
                        lastY = change.position.y
                        lastX = change.position.x
                        val dy = lastY - startY
                        val dx = lastX - startX
                        if (!dragging && (abs(dy) > slop || abs(dx) > slop)) dragging = true
                        if (dragging) {
                            // Consume only the direction that changes the state,
                            // so plain lyrics can still scroll in the opposite direction.
                            val vertical = abs(lastY - startY) >= abs(lastX - startX)
                            val consume = vertical && ((dy < 0f && !showLyrics) || (dy > 0f && showLyrics))
                            if (consume) change.consume()
                        }
                        pressed = change.pressed
                    }
                    if (dragging) {
                        val totalY = lastY - startY
                        val totalX = lastX - startX
                        if (abs(totalY) >= abs(totalX)) {
                            if (totalY < -threshold) {
                                showLyrics = true
                            } else if (totalY > threshold) {
                                showLyrics = false
                            }
                        } else if (!showLyrics && abs(totalX) > threshold) {
                            // Swipe left for the next song, right for the previous one.
                            if (totalX < 0f) onNext() else onPrevious()
                        }
                    }
                }
            }
            .clickable(
                interactionSource = backdropInteraction,
                indication = null,
                onClickLabel = Loc.t("Wake Floral"),
                onClick = onExit,
            ),
    ) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val landscape = maxWidth > maxHeight * 1.12f
            AnimatedContent(
                targetState = showLyrics,
                transitionSpec = { fadeIn(tween(280)) togetherWith fadeOut(tween(220)) },
                label = "ambientLyricsToggle",
            ) { lyricsVisible ->
                if (lyricsVisible) {
                    AmbientLyricsView(
                        lyrics = lyrics,
                        positionFlow = positionFlow,
                        lyricsOffsetMs = lyricsOffsetMs,
                        accent = accent,
                        primary = primary,
                        secondary = secondary,
                        landscape = landscape,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else if (landscape) {
                    LandscapeNowPlaying(
                        state = state,
                        positionFlow = positionFlow,
                        track = track,
                        lyrics = lyrics,
                        lyricsOffsetMs = lyricsOffsetMs,
                        accent = accent,
                        accentSoft = accentSoft,
                        primary = primary,
                        secondary = secondary,
                        aodArtworkFilter = aodArtworkFilter,
                        maxWidth = maxWidth,
                        maxHeight = maxHeight,
                        onTogglePlay = onTogglePlay,
                        onNext = onNext,
                        onPrevious = onPrevious,
                    )
                } else {
                    PortraitNowPlaying(
                        state = state,
                        positionFlow = positionFlow,
                        track = track,
                        accent = accent,
                        accentSoft = accentSoft,
                        primary = primary,
                        secondary = secondary,
                        aodArtworkFilter = aodArtworkFilter,
                        maxWidth = maxWidth,
                        maxHeight = maxHeight,
                        onTogglePlay = onTogglePlay,
                        onNext = onNext,
                        onPrevious = onPrevious,
                    )
                }
            }
        }
        Text(
            text = if (showLyrics) Loc.t("Swipe down to hide lyrics") else Loc.t("Swipe up for lyrics · swipe sideways for songs · tap to wake"),
            style = MaterialTheme.typography.bodySmall,
            color = Color.White.copy(alpha = 0.3f),
            textAlign = TextAlign.Center,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = 18.dp),
        )
    }
}

@Composable
private fun PortraitNowPlaying(
    state: PlaybackState,
    positionFlow: StateFlow<Long>,
    track: Track?,
    accent: Color,
    accentSoft: Color,
    primary: Color,
    secondary: Color,
    aodArtworkFilter: ColorFilter,
    maxWidth: Dp,
    maxHeight: Dp,
    onTogglePlay: () -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
) {
    val artSize = minOf(maxWidth * 0.44f, maxHeight * 0.25f).coerceIn(104.dp, 240.dp)
    val corner = artSize * 0.175f
    val gap = (maxHeight * 0.028f).coerceIn(12.dp, 38.dp)
    val playSize = (maxHeight * 0.082f).coerceIn(60.dp, 88.dp)
    val sideSize = playSize * 0.78f
    val barWidth = (maxWidth * 0.58f).coerceIn(160.dp, 460.dp)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = maxWidth * 0.09f),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        FloralMark(
            modifier = Modifier.size(24.dp),
            tint = accent.copy(alpha = 0.78f),
        )
        Spacer(Modifier.height(gap))
        TrackArtwork(
            track = track,
            artworkBytes = if (track != null && track.key == state.currentId) state.artworkBytes else null,
            size = artSize,
            cornerRadius = corner,
            colorFilter = aodArtworkFilter,
            modifier = Modifier
                .clip(RoundedCornerShape(corner))
                .border(1.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(corner)),
        )
        Spacer(Modifier.height(gap))
        AmbientTitle(
            track = track,
            state = state,
            landscape = false,
            maxHeight = maxHeight,
            primary = primary,
            secondary = secondary,
        )
        Spacer(Modifier.height(gap * 0.85f))
        AmbientProgress(
            positionFlow = positionFlow,
            durationMs = state.durationMs,
            accent = accent,
            secondary = secondary,
            barWidth = barWidth,
        )
        Spacer(Modifier.height(gap * 0.8f))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            AmbientButton(
                icon = Icons.Rounded.SkipPrevious,
                contentDescription = Loc.t("Previous track"),
                onClick = onPrevious,
                size = sideSize,
                iconSize = sideSize * 0.6f,
                tint = primary.copy(alpha = 0.88f),
            )
            Spacer(Modifier.width(gap * 0.5f))
            AmbientPlayButton(
                isPlaying = state.isPlaying,
                onClick = onTogglePlay,
                size = playSize,
                iconSize = playSize * 0.53f,
                background = accentSoft,
                accent = accent,
            )
            Spacer(Modifier.width(gap * 0.5f))
            AmbientButton(
                icon = Icons.Rounded.SkipNext,
                contentDescription = Loc.t("Next track"),
                onClick = onNext,
                enabled = state.hasNext,
                size = sideSize,
                iconSize = sideSize * 0.6f,
                tint = primary.copy(alpha = 0.88f),
            )
        }
    }
}

@Composable
private fun LandscapeNowPlaying(
    state: PlaybackState,
    positionFlow: StateFlow<Long>,
    track: Track?,
    lyrics: LyricsUiState,
    lyricsOffsetMs: Long,
    accent: Color,
    accentSoft: Color,
    primary: Color,
    secondary: Color,
    aodArtworkFilter: ColorFilter,
    maxWidth: Dp,
    maxHeight: Dp,
    onTogglePlay: () -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
) {
    val artSize = minOf(maxHeight * 0.82f, maxWidth * 0.35f).coerceAtLeast(120.dp)
    val corner = artSize * 0.14f
    val gap = (maxWidth * 0.045f).coerceIn(18.dp, 64.dp)
    val playSize = (maxHeight * 0.15f).coerceIn(54.dp, 88.dp)
    val sideSize = playSize * 0.78f
    val barWidth = (maxWidth * 0.34f).coerceIn(200.dp, 560.dp)

    Row(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = maxHeight * 0.085f, vertical = maxHeight * 0.05f),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        TrackArtwork(
            track = track,
            artworkBytes = if (track != null && track.key == state.currentId) state.artworkBytes else null,
            size = artSize,
            cornerRadius = corner,
            colorFilter = aodArtworkFilter,
            modifier = Modifier
                .clip(RoundedCornerShape(corner))
                .border(1.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(corner)),
        )
        Spacer(Modifier.width(gap))
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceEvenly,
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                FloralMark(
                    modifier = Modifier.size((maxHeight * 0.045f).coerceIn(14.dp, 24.dp)),
                    tint = accent.copy(alpha = 0.78f),
                )
                Spacer(Modifier.height(maxHeight * 0.025f))
                AmbientTitle(
                    track = track,
                    state = state,
                    landscape = true,
                    maxHeight = maxHeight,
                    primary = primary,
                    secondary = secondary,
                )
            }
            AmbientProgress(
                positionFlow = positionFlow,
                durationMs = state.durationMs,
                accent = accent,
                secondary = secondary,
                barWidth = barWidth,
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
            ) {
                AmbientButton(
                    icon = Icons.Rounded.SkipPrevious,
                    contentDescription = Loc.t("Previous track"),
                    onClick = onPrevious,
                    size = sideSize,
                    iconSize = sideSize * 0.6f,
                    tint = primary.copy(alpha = 0.88f),
                )
                Spacer(Modifier.width(gap * 0.35f))
                AmbientPlayButton(
                    isPlaying = state.isPlaying,
                    onClick = onTogglePlay,
                    size = playSize,
                    iconSize = playSize * 0.53f,
                    background = accentSoft,
                    accent = accent,
                )
                Spacer(Modifier.width(gap * 0.35f))
                AmbientButton(
                    icon = Icons.Rounded.SkipNext,
                    contentDescription = Loc.t("Next track"),
                    onClick = onNext,
                    enabled = state.hasNext,
                    size = sideSize,
                    iconSize = sideSize * 0.6f,
                    tint = primary.copy(alpha = 0.88f),
                )
            }
            LiveLyricStrip(
                lyrics = lyrics,
                positionFlow = positionFlow,
                lyricsOffsetMs = lyricsOffsetMs,
                accent = accent,
                primary = primary,
                secondary = secondary,
                maxWidth = maxWidth * 0.42f,
                landscape = true,
            )
        }
    }
}

@Composable
private fun AmbientTitle(
    track: Track?,
    state: PlaybackState,
    landscape: Boolean,
    maxHeight: Dp,
    primary: Color,
    secondary: Color,
) {
    val title = track?.title ?: state.currentTitle ?: Loc.t("Nothing playing")
    val artist = track?.artist ?: state.currentArtist ?: Loc.t("Unknown artist")
    val titleSize = if (landscape) {
        (maxHeight.value * 0.07f).coerceIn(20f, 40f).sp
    } else {
        (maxHeight.value * 0.03f).coerceIn(20f, 34f).sp
    }
    val artistSize = if (landscape) {
        (maxHeight.value * 0.042f).coerceIn(13f, 22f).sp
    } else {
        (maxHeight.value * 0.021f).coerceIn(13f, 20f).sp
    }
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = title,
            style = MaterialTheme.typography.headlineMedium.copy(
                fontSize = titleSize,
                lineHeight = titleSize * 1.16f,
            ),
            color = primary,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(if (landscape) 4.dp else 7.dp))
        Text(
            text = artist,
            style = MaterialTheme.typography.bodyMedium.copy(fontSize = artistSize),
            color = secondary,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** Compact live lyric line shown next to the player in landscape. */
@Composable
private fun LiveLyricStrip(
    lyrics: LyricsUiState,
    positionFlow: StateFlow<Long>,
    lyricsOffsetMs: Long,
    accent: Color,
    primary: Color,
    secondary: Color,
    maxWidth: Dp,
    landscape: Boolean,
) {
    val ready = lyrics as? LyricsUiState.Ready ?: return
    if (!ready.lyrics.synced) return
    val positionMs by positionFlow.collectAsStateWithLifecycle()
    val lines = ready.lyrics.lines
    val active = LrcParser.activeLineIndex(lines, positionMs - lyricsOffsetMs)
    val index = active.coerceIn(0, (lines.size - 1).coerceAtLeast(0))
    val next = lines.getOrNull(index + 1)?.text
    val fontSize = if (landscape) 16f else 18f
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.widthIn(max = maxWidth),
    ) {
        AnimatedContent(
            targetState = index,
            transitionSpec = {
                (fadeIn(tween(300)) + scaleIn(initialScale = 0.94f, animationSpec = tween(300))) togetherWith
                    fadeOut(tween(180))
            },
            label = "aodLiveLyric",
        ) { lineIndex ->
            Text(
                text = lines.getOrNull(lineIndex)?.text.orEmpty(),
                style = MaterialTheme.typography.titleMedium.copy(
                    fontSize = fontSize.sp,
                    fontWeight = FontWeight.Medium,
                    lineHeight = (fontSize * 1.25f).sp,
                ),
                color = accent,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        if (next != null) {
            Spacer(Modifier.height(3.dp))
            Text(
                text = next,
                style = MaterialTheme.typography.bodySmall,
                color = secondary.copy(alpha = 0.7f),
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        if (active < 0) {
            Spacer(Modifier.height(2.dp))
            Text(
                text = "♪",
                style = MaterialTheme.typography.bodySmall,
                color = secondary,
            )
        }
    }
}

@Composable
private fun AmbientLyricsView(
    lyrics: LyricsUiState,
    positionFlow: StateFlow<Long>,
    lyricsOffsetMs: Long,
    accent: Color,
    primary: Color,
    secondary: Color,
    landscape: Boolean,
    modifier: Modifier = Modifier,
) {
    when (lyrics) {
        LyricsUiState.Idle, LyricsUiState.Loading -> {
            Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                StepIrisSpinner(size = 42.dp, color = accent)
            }
        }

        LyricsUiState.Empty -> {
            Column(
                modifier = modifier
                    .fillMaxSize()
                    .padding(horizontal = 32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Text(
                    text = Loc.t("No lyrics yet"),
                    style = MaterialTheme.typography.headlineMedium,
                    color = primary,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = Loc.t("Tap to wake Floral, then fetch or import lyrics for this song."),
                    style = MaterialTheme.typography.bodyMedium,
                    color = secondary,
                    textAlign = TextAlign.Center,
                )
            }
        }

        is LyricsUiState.Ready -> {
            if (lyrics.lyrics.synced) {
                SyncedAmbientLyrics(
                    lines = lyrics.lyrics.lines,
                    positionFlow = positionFlow,
                    lyricsOffsetMs = lyricsOffsetMs,
                    accent = accent,
                    primary = primary,
                    secondary = secondary,
                    landscape = landscape,
                    modifier = modifier,
                )
            } else {
                PlainAmbientLyrics(
                    lines = lyrics.lyrics.lines.map { it.text },
                    primary = primary,
                    secondary = secondary,
                    landscape = landscape,
                    modifier = modifier,
                )
            }
        }
    }
}

/**
 * Scrolling synced lyrics for the AOD. The active line sits in the middle of
 * the screen. Lines above and below fade and scale smoothly with their
 * distance from the centre while the list animates to the new line. A soft
 * accent bar fades in behind the active line, and the top and bottom edges
 * fade to black.
 */
@Composable
private fun SyncedAmbientLyrics(
    lines: List<LyricLine>,
    positionFlow: StateFlow<Long>,
    lyricsOffsetMs: Long,
    accent: Color,
    primary: Color,
    secondary: Color,
    landscape: Boolean,
    modifier: Modifier = Modifier,
) {
    val positionMs by positionFlow.collectAsStateWithLifecycle()
    val active = LrcParser.activeLineIndex(lines, positionMs - lyricsOffsetMs)
    val activeIndex = active.coerceIn(0, (lines.size - 1).coerceAtLeast(0))
    val listState = rememberLazyListState()

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) {
        val horizontalPadding = if (landscape) maxWidth * 0.16f else maxWidth * 0.08f
        val verticalPadding = maxHeight * 0.46f
        val edgeFade = (maxHeight * 0.16f).coerceIn(40.dp, 180.dp)
        val lineSpacing = if (landscape) 10.dp else 14.dp
        val fontSize = if (landscape) {
            (maxHeight.value * 0.085f).coerceIn(18f, 34f).sp
        } else {
            (maxHeight.value * 0.05f).coerceIn(22f, 42f).sp
        }

        LaunchedEffect(activeIndex, lines, maxWidth, maxHeight) {
            if (lines.isEmpty()) return@LaunchedEffect
            // Wait for the new layout frame before measuring item offsets.
            withFrameNanos { }
            fun centerDelta(): Float? {
                val layout = listState.layoutInfo
                val item = layout.visibleItemsInfo.firstOrNull { it.index == activeIndex }
                    ?: return null
                val center = (layout.viewportStartOffset + layout.viewportEndOffset) / 2f
                return item.offset + item.size / 2f - center
            }
            var delta = centerDelta()
            if (delta == null) {
                listState.scrollToItem(activeIndex)
                withFrameNanos { }
                delta = centerDelta()
            }
            if (delta != null && abs(delta) > 0.5f) {
                listState.animateScrollBy(
                    value = delta,
                    animationSpec = tween(durationMillis = 620, easing = FastOutSlowInEasing),
                )
            }
        }

        Box(Modifier.fillMaxSize()) {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    horizontal = horizontalPadding,
                    vertical = verticalPadding,
                ),
                verticalArrangement = Arrangement.spacedBy(lineSpacing),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                itemsIndexed(lines) { index, line ->
                    val isActive = index == activeIndex && active >= 0
                    val color by animateColorAsState(
                        targetValue = if (isActive) accent else primary,
                        animationSpec = tween(320),
                        label = "ambientLyricColor",
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .graphicsLayer {
                                val layout = listState.layoutInfo
                                val center = (layout.viewportStartOffset + layout.viewportEndOffset) / 2f
                                val half = ((layout.viewportEndOffset - layout.viewportStartOffset) / 2f)
                                    .coerceAtLeast(1f)
                                val item = layout.visibleItemsInfo.firstOrNull { it.index == index }
                                val focus = if (item != null) {
                                    (1f - (abs(item.offset + item.size / 2f - center) / half))
                                        .coerceIn(0f, 1f)
                                } else {
                                    0f
                                }
                                val eased = focus * focus * (3f - 2f * focus)
                                alpha = 0.14f + 0.86f * eased
                                val scaleValue = 0.82f + 0.18f * eased
                                scaleX = scaleValue
                                scaleY = scaleValue
                            }
                            .padding(
                                horizontal = 18.dp,
                                vertical = if (landscape) 6.dp else 10.dp,
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = line.text,
                            style = MaterialTheme.typography.headlineLarge.copy(
                                fontWeight = if (isActive) FontWeight.SemiBold else FontWeight.Normal,
                                fontSize = fontSize,
                                lineHeight = fontSize * 1.18f,
                            ),
                            color = color,
                            textAlign = TextAlign.Center,
                            maxLines = if (landscape) 3 else 4,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
            // Edge fade bars: lines fade into the black at the top and bottom.
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(edgeFade)
                    .align(Alignment.TopCenter)
                    .background(
                        Brush.verticalGradient(
                            0f to Color.Black,
                            1f to Color.Transparent,
                        ),
                    ),
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(edgeFade)
                    .align(Alignment.BottomCenter)
                    .background(
                        Brush.verticalGradient(
                            0f to Color.Transparent,
                            1f to Color.Black,
                        ),
                    ),
            )
        }
    }
}

@Composable
private fun PlainAmbientLyrics(
    lines: List<String>,
    primary: Color,
    secondary: Color,
    landscape: Boolean,
    modifier: Modifier = Modifier,
) {
    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) {
        val fontSize = if (landscape) {
            (maxHeight.value * 0.075f).coerceIn(16f, 28f).sp
        } else {
            (maxHeight.value * 0.026f).coerceIn(17f, 24f).sp
        }
        val edgeFade = (maxHeight * 0.14f).coerceIn(40.dp, 160.dp)
        val sidePadding = maxWidth * 0.1f
        Box(Modifier.fillMaxSize()) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    start = sidePadding,
                    end = sidePadding,
                    top = edgeFade + 20.dp,
                    bottom = edgeFade + 40.dp,
                ),
                verticalArrangement = Arrangement.spacedBy(if (landscape) 8.dp else 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                items(lines) { line ->
                    Text(
                        text = line,
                        style = MaterialTheme.typography.titleLarge.copy(
                            fontWeight = FontWeight.Normal,
                            fontSize = fontSize,
                            lineHeight = fontSize * 1.35f,
                        ),
                        color = primary.copy(alpha = 0.88f),
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                item {
                    Spacer(Modifier.height(12.dp))
                    Text(
                        text = Loc.t("Plain lyrics"),
                        style = MaterialTheme.typography.labelSmall,
                        color = secondary.copy(alpha = 0.6f),
                    )
                }
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(edgeFade)
                    .align(Alignment.TopCenter)
                    .background(Brush.verticalGradient(0f to Color.Black, 1f to Color.Transparent)),
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(edgeFade)
                    .align(Alignment.BottomCenter)
                    .background(Brush.verticalGradient(0f to Color.Transparent, 1f to Color.Black)),
            )
        }
    }
}

@Composable
private fun AmbientProgress(
    positionFlow: StateFlow<Long>,
    durationMs: Long,
    accent: Color,
    secondary: Color,
    barWidth: Dp = 188.dp,
) {
    val positionMs by positionFlow.collectAsStateWithLifecycle()
    val fraction = if (durationMs > 0L) {
        (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
    } else {
        0f
    }
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            modifier = Modifier
                .width(barWidth)
                .height(2.dp)
                .clip(RoundedCornerShape(50))
                .background(Color.White.copy(alpha = 0.12f)),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(fraction)
                    .height(2.dp)
                    .background(accent),
            )
        }
        Spacer(Modifier.height(9.dp))
        Row(
            modifier = Modifier.width(barWidth),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = formatDuration(positionMs),
                style = MaterialTheme.typography.labelMedium,
                color = secondary,
            )
            Text(
                text = formatDuration(durationMs),
                style = MaterialTheme.typography.labelMedium,
                color = secondary,
            )
        }
    }
}

@Composable
private fun AmbientButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    size: Dp,
    iconSize: Dp,
    tint: Color,
    enabled: Boolean = true,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val hapticClick = rememberHapticClick()
    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled) 0.86f else 1f,
        animationSpec = spring(dampingRatio = 0.55f, stiffness = 650f),
        label = "ambientButtonPress",
    )
    Box(
        modifier = Modifier
            .size(size)
            .scale(scale)
            .clip(CircleShape)
            .clickable(
                interactionSource = interaction,
                indication = null,
                enabled = enabled,
                role = Role.Button,
                onClick = { hapticClick(onClick) },
            ),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            modifier = Modifier.size(iconSize),
            tint = if (enabled) tint else tint.copy(alpha = 0.24f),
        )
    }
}

@Composable
private fun AmbientPlayButton(
    isPlaying: Boolean,
    onClick: () -> Unit,
    size: Dp,
    iconSize: Dp,
    background: Color,
    accent: Color,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val hapticClick = rememberHapticClick()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.9f else 1f,
        animationSpec = spring(dampingRatio = 0.55f, stiffness = 600f),
        label = "ambientPlayPress",
    )
    Box(
        modifier = Modifier
            .size(size)
            .scale(scale)
            .clip(CircleShape)
            .background(background)
            .border(1.dp, accent.copy(alpha = 0.65f), CircleShape)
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
            label = "ambientPlayPauseIcon",
        ) { playing ->
            Icon(
                imageVector = if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                contentDescription = if (playing) Loc.t("Pause") else Loc.t("Play"),
                modifier = Modifier.size(iconSize),
                tint = if (playing) accent else Color(0xFFF4ECE8),
            )
        }
    }
}
