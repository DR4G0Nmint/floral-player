package com.dragon.floral.ui

import androidx.compose.animation.AnimatedContent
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
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.dragon.floral.data.LrcParser
import com.dragon.floral.data.Track
import com.dragon.floral.data.formatDuration
import com.dragon.floral.playback.PlaybackState
import kotlinx.coroutines.flow.StateFlow
import kotlin.math.abs

/**
 * AMOLED idle screen. Pure black, minimal information and only the transport
 * controls. Taps on the controls keep this screen open; any other tap wakes
 * the full interface. Swipe up to show the lyrics of the current song, swipe
 * down to hide them again.
 */
@Composable
fun AmbientScreen(
    state: PlaybackState,
    positionFlow: StateFlow<Long>,
    track: Track?,
    lyrics: LyricsUiState,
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
                    var lastY = startY
                    var dragging = false
                    var pressed = true
                    while (pressed) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        val change = event.changes.firstOrNull { it.id == downId } ?: break
                        lastY = change.position.y
                        val dy = lastY - startY
                        if (!dragging && abs(dy) > slop) dragging = true
                        if (dragging) {
                            // Consume only the direction that changes the state,
                            // so the tap detector cancels and plain lyrics can
                            // still scroll in the opposite direction.
                            val consume = (dy < 0f && !showLyrics) || (dy > 0f && showLyrics)
                            if (consume) change.consume()
                        }
                        pressed = change.pressed
                    }
                    if (dragging) {
                        val total = lastY - startY
                        if (total < -threshold) {
                            showLyrics = true
                        } else if (total > threshold) {
                            showLyrics = false
                        }
                    }
                }
            }
            .clickable(
                interactionSource = backdropInteraction,
                indication = null,
                onClickLabel = "Wake Floral",
                onClick = onExit,
            ),
    ) {
        AnimatedContent(
            targetState = showLyrics,
            transitionSpec = { fadeIn(tween(280)) togetherWith fadeOut(tween(220)) },
            label = "ambientLyricsToggle",
        ) { lyricsVisible ->
            if (lyricsVisible) {
                AmbientLyricsView(
                    lyrics = lyrics,
                    positionFlow = positionFlow,
                    accent = accent,
                    primary = primary,
                    secondary = secondary,
                )
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .statusBarsPadding()
                        .navigationBarsPadding()
                        .padding(horizontal = 36.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    // Static mark: the AOD must not redraw at 30 fps all night.
                    FloralMark(
                        modifier = Modifier.size(24.dp),
                        tint = accent.copy(alpha = 0.78f),
                    )
                    Spacer(Modifier.height(26.dp))
                    TrackArtwork(
                        track = track,
                        artworkBytes = if (track != null && track.key == state.currentId) state.artworkBytes else null,
                        size = 148.dp,
                        cornerRadius = 26.dp,
                        colorFilter = aodArtworkFilter,
                        modifier = Modifier
                            .clip(RoundedCornerShape(26.dp))
                            .border(1.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(26.dp)),
                    )
                    Spacer(Modifier.height(28.dp))
                    Text(
                        text = track?.title ?: state.currentTitle ?: "Nothing playing",
                        style = MaterialTheme.typography.headlineMedium,
                        color = primary,
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(7.dp))
                    Text(
                        text = track?.artist ?: state.currentArtist ?: "Unknown artist",
                        style = MaterialTheme.typography.bodyMedium,
                        color = secondary,
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(26.dp))
                    AmbientProgress(
                        positionFlow = positionFlow,
                        durationMs = state.durationMs,
                        accent = accent,
                        secondary = secondary,
                    )
                    Spacer(Modifier.height(24.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center,
                    ) {
                        AmbientButton(
                            icon = Icons.Rounded.SkipPrevious,
                            contentDescription = "Previous track",
                            onClick = onPrevious,
                            size = 54.dp,
                            iconSize = 32.dp,
                            tint = primary.copy(alpha = 0.88f),
                        )
                        Spacer(Modifier.width(14.dp))
                        AmbientPlayButton(
                            isPlaying = state.isPlaying,
                            onClick = onTogglePlay,
                            size = 68.dp,
                            iconSize = 36.dp,
                            background = accentSoft,
                            accent = accent,
                        )
                        Spacer(Modifier.width(14.dp))
                        AmbientButton(
                            icon = Icons.Rounded.SkipNext,
                            contentDescription = "Next track",
                            onClick = onNext,
                            enabled = state.hasNext,
                            size = 54.dp,
                            iconSize = 32.dp,
                            tint = primary.copy(alpha = 0.88f),
                        )
                    }
                }
            }
        }
        Text(
            text = if (showLyrics) "Swipe down to hide lyrics" else "Swipe up for lyrics · tap to wake",
            style = MaterialTheme.typography.bodySmall,
            color = Color.White.copy(alpha = 0.3f),
            textAlign = TextAlign.Center,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = 26.dp),
        )
    }
}

@Composable
private fun AmbientLyricsView(
    lyrics: LyricsUiState,
    positionFlow: StateFlow<Long>,
    accent: Color,
    primary: Color,
    secondary: Color,
) {
    when (lyrics) {
        LyricsUiState.Idle, LyricsUiState.Loading -> {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                StepIrisSpinner(size = 42.dp, color = accent)
            }
        }

        LyricsUiState.Empty -> {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Text(
                    text = "No lyrics yet",
                    style = MaterialTheme.typography.headlineMedium,
                    color = primary,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "Tap to wake Floral, then fetch or import lyrics for this song.",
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
                    accent = accent,
                    primary = primary,
                    secondary = secondary,
                )
            } else {
                PlainAmbientLyrics(
                    lines = lyrics.lyrics.lines.map { it.text },
                    primary = primary,
                    secondary = secondary,
                )
            }
        }
    }
}

@Composable
private fun SyncedAmbientLyrics(
    lines: List<com.dragon.floral.data.LyricLine>,
    positionFlow: StateFlow<Long>,
    accent: Color,
    primary: Color,
    secondary: Color,
) {
    val positionMs by positionFlow.collectAsStateWithLifecycle()
    val active = LrcParser.activeLineIndex(lines, positionMs)
    val index = active.coerceAtLeast(0)
    val previous = if (active > 0) lines.getOrNull(active - 1)?.text else null
    val current = lines.getOrNull(index)?.text.orEmpty()
    val next = lines.getOrNull(index + 1)?.text

    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 30.dp, vertical = 72.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        if (previous != null) {
            Text(
                text = previous,
                style = MaterialTheme.typography.titleLarge,
                color = primary.copy(alpha = 0.32f),
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(20.dp))
        }
        AnimatedContent(
            targetState = index,
            transitionSpec = {
                (fadeIn(tween(280)) + scaleIn(initialScale = 0.97f, animationSpec = tween(280))) togetherWith
                    fadeOut(tween(180))
            },
            label = "ambientActiveLyric",
        ) { lineIndex ->
            Text(
                text = lines.getOrNull(lineIndex)?.text.orEmpty(),
                style = MaterialTheme.typography.headlineLarge.copy(fontWeight = FontWeight.SemiBold),
                color = accent,
                textAlign = TextAlign.Center,
                maxLines = 5,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (next != null) {
            Spacer(Modifier.height(20.dp))
            Text(
                text = next,
                style = MaterialTheme.typography.titleLarge,
                color = primary.copy(alpha = 0.52f),
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (active < 0) {
            Spacer(Modifier.height(16.dp))
            Text(
                text = "♪",
                style = MaterialTheme.typography.titleLarge,
                color = secondary,
            )
        }
    }
}

@Composable
private fun PlainAmbientLyrics(
    lines: List<String>,
    primary: Color,
    secondary: Color,
) {
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding(),
        contentPadding = PaddingValues(start = 30.dp, end = 30.dp, top = 84.dp, bottom = 88.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        items(lines) { line ->
            Text(
                text = line,
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Normal),
                color = primary.copy(alpha = 0.88f),
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 7.dp),
            )
        }
        item {
            Spacer(Modifier.height(12.dp))
            Text(
                text = "Plain lyrics",
                style = MaterialTheme.typography.labelSmall,
                color = secondary.copy(alpha = 0.6f),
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
                .width(188.dp)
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
            modifier = Modifier.width(188.dp),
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
                onClick = onClick,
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
                onClickLabel = if (isPlaying) "Pause" else "Play",
                onClick = onClick,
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
                contentDescription = if (playing) "Pause" else "Play",
                modifier = Modifier.size(iconSize),
                tint = if (playing) accent else Color(0xFFF4ECE8),
            )
        }
    }
}
