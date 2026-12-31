package com.dragon.floral.ui

import com.dragon.floral.data.Loc
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.BorderStroke
import com.dragon.floral.R
import com.dragon.floral.data.ArtworkLoader
import com.dragon.floral.data.Track
import com.dragon.floral.playback.PlaybackState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Runs [action] with a short haptic tick unless the user turned haptics off. */
@Composable
internal fun rememberHapticClick(): (() -> Unit) -> Unit {
    val enabled = LocalFloralHaptics.current
    val feedback = LocalHapticFeedback.current
    return remember(enabled, feedback) {
        { action ->
            if (enabled) feedback.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            action()
        }
    }
}

/** Small status badge used on song rows (lyrics, artwork, new). */
@Composable
fun TrackBadge(text: String, modifier: Modifier = Modifier) {
    val palette = floralColors
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(50),
        color = palette.accentSoft,
        contentColor = palette.accent,
    ) {
        Text(
            text = text,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
            style = androidx.compose.material3.MaterialTheme.typography.labelSmall.copy(
                fontSize = 9.sp,
                letterSpacing = 0.6.sp,
                lineHeight = 11.sp,
            ),
            maxLines = 1,
        )
    }
}

/** Shows the useful facts about a song: lyrics, artwork, favorite, new. */
@Composable
fun TrackBadges(
    track: Track,
    isFavorite: Boolean = false,
    modifier: Modifier = Modifier,
    showNew: Boolean = true,
) {
    val palette = floralColors
    val isNew = showNew && track.dateAddedSec > 0L &&
        (System.currentTimeMillis() / 1000L - track.dateAddedSec) < 7L * 24L * 60L * 60L
    if (!track.hasCustomLyrics && !track.hasCustomArtwork && !isFavorite && !isNew) return
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        if (track.hasSyncedLyrics) {
            TrackBadge(Loc.t("SYNCED"))
        } else if (track.hasCustomLyrics) {
            TrackBadge(Loc.t("LYRICS"))
        }
        if (track.hasCustomArtwork) TrackBadge(Loc.t("ART"))
        if (isNew) TrackBadge(Loc.t("NEW"))
        if (isFavorite) {
            Icon(
                imageVector = Icons.Rounded.Favorite,
                contentDescription = Loc.t("Favorite"),
                tint = palette.heart,
                modifier = Modifier.size(12.dp),
            )
        }
    }
}

@Composable
fun FloralMark(
    modifier: Modifier = Modifier,
    tint: Color = floralColors.accent,
) {
    Image(
        painter = painterResource(R.drawable.ic_floryn_mark),
        contentDescription = null,
        modifier = modifier,
        colorFilter = ColorFilter.tint(tint),
    )
}

@Composable
fun TrackArtwork(
    track: Track?,
    artworkBytes: ByteArray? = null,
    size: Dp,
    modifier: Modifier = Modifier,
    cornerRadius: Dp = size * 0.16f,
    colorFilter: ColorFilter? = null,
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val targetPx = remember(size, density) {
        with(density) { size.toPx() }.toInt().coerceIn(96, 640)
    }
    var bitmap by remember(track?.key, track?.artworkStamp, artworkBytes) {
        mutableStateOf(
            if (artworkBytes == null && track != null && track.uri != Uri.EMPTY) {
                ArtworkLoader.cachedBitmap(track, targetPx)
            } else {
                null
            },
        )
    }

    LaunchedEffect(track?.key, track?.artworkStamp, artworkBytes, targetPx) {
        // Prefetched row artwork is already in memory; skip the extra IO.
        if (bitmap != null && artworkBytes == null) return@LaunchedEffect
        bitmap = when {
            artworkBytes != null -> withContext(Dispatchers.IO) {
                runCatching { BitmapFactory.decodeByteArray(artworkBytes, 0, artworkBytes.size) }.getOrNull()
            }

            track != null && track.uri != Uri.EMPTY && track.uri.toString().isNotBlank() ->
                ArtworkLoader.loadBitmap(context, track, targetPx)

            else -> null
        }
    }

    Box(
        modifier = modifier
            .size(size)
            .clip(RoundedCornerShape(cornerRadius)),
    ) {
        val image = bitmap
        if (image != null) {
            Image(
                bitmap = image.asImageBitmap(),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                colorFilter = colorFilter,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            FloralArtworkPlaceholder(
                title = track?.title.orEmpty(),
                modifier = Modifier.fillMaxSize(),
                showInitial = size >= 46.dp,
                initialFontSize = (size.value * 0.23f).coerceAtMost(58f).sp,
                initialPadding = size * 0.08f,
            )
        }
    }
}

@Composable
private fun FloralArtworkPlaceholder(
    title: String,
    modifier: Modifier,
    showInitial: Boolean,
    initialFontSize: TextUnit,
    initialPadding: Dp,
) {
    val palette = floralColors
    Box(modifier) {
        Canvas(Modifier.fillMaxSize()) {
            drawRect(
                brush = Brush.linearGradient(
                    colors = listOf(palette.heroStart, palette.heroEnd),
                    start = Offset.Zero,
                    end = Offset(size.width, size.height),
                ),
            )
            val unit = minOf(size.width, size.height)
            val cream = Color(0xFFFFF7F0)
            drawCircle(
                color = Color.White.copy(alpha = 0.06f),
                radius = unit * 0.52f,
                center = Offset(size.width * 0.9f, size.height * 0.08f),
            )
            drawCircle(
                color = Color.White.copy(alpha = 0.045f),
                radius = unit * 0.38f,
                center = Offset(size.width * 0.04f, size.height * 0.98f),
            )
            drawArc(
                color = cream.copy(alpha = 0.2f),
                startAngle = 110f,
                sweepAngle = 190f,
                useCenter = false,
                topLeft = Offset(size.width * 0.56f, -unit * 0.18f),
                size = Size(unit * 0.8f, unit * 0.8f),
                style = Stroke(width = unit * 0.014f, cap = StrokeCap.Round),
            )
            val center = Offset(size.width * 0.77f, size.height * 0.72f)
            val petalLength = unit * 0.17f
            val petalWidth = unit * 0.095f
            val distance = unit * 0.085f
            for (index in 0 until 5) {
                rotate(degrees = index * 72f, pivot = center) {
                    drawOval(
                        color = cream.copy(alpha = 0.86f),
                        topLeft = Offset(center.x - petalWidth / 2f, center.y - distance - petalLength / 2f),
                        size = Size(petalWidth, petalLength),
                    )
                }
            }
            drawCircle(
                color = Color(0xFFF0D3C0),
                radius = unit * 0.03f,
                center = center,
            )
        }
        val initial = title.trim().firstOrNull()?.uppercaseChar()?.toString()
        if (showInitial && !initial.isNullOrEmpty()) {
            Text(
                text = initial,
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(initialPadding),
                color = Color(0xFFFFF7F0).copy(alpha = 0.94f),
                fontFamily = FontFamily.Serif,
                fontWeight = FontWeight.SemiBold,
                fontSize = initialFontSize,
                maxLines = 1,
            )
        }
    }
}

@Composable
fun EqualizerBars(
    playing: Boolean,
    color: Color,
    modifier: Modifier = Modifier,
    barWidth: Dp = 2.dp,
    barHeight: Dp = 11.dp,
) {
    if (playing) {
        AnimatedEqualizerBars(color, modifier, barWidth, barHeight)
    } else {
        EqualizerBarRow(
            heights = RestingBars,
            color = color,
            modifier = modifier,
            barWidth = barWidth,
            barHeight = barHeight,
        )
    }
}

private val RestingBars = listOf(0.5f, 0.78f, 0.4f)

@Composable
private fun AnimatedEqualizerBars(
    color: Color,
    modifier: Modifier,
    barWidth: Dp,
    barHeight: Dp,
) {
    val transition = rememberInfiniteTransition(label = "equalizer")
    val first by transition.animateFloat(
        initialValue = 0.35f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(380, easing = LinearEasing), RepeatMode.Reverse),
        label = "bar1",
    )
    val second by transition.animateFloat(
        initialValue = 0.55f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(510, easing = LinearEasing), RepeatMode.Reverse),
        label = "bar2",
    )
    val third by transition.animateFloat(
        initialValue = 0.3f,
        targetValue = 0.9f,
        animationSpec = infiniteRepeatable(tween(450, easing = LinearEasing), RepeatMode.Reverse),
        label = "bar3",
    )
    EqualizerBarRow(listOf(first, second, third), color, modifier, barWidth, barHeight)
}

@Composable
private fun EqualizerBarRow(
    heights: List<Float>,
    color: Color,
    modifier: Modifier,
    barWidth: Dp,
    barHeight: Dp,
) {
    Row(
        modifier = modifier.height(barHeight),
        verticalAlignment = Alignment.Bottom,
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        heights.forEach { fraction ->
            Box(
                modifier = Modifier
                    .width(barWidth)
                    .fillMaxHeight(fraction.coerceIn(0.15f, 1f))
                    .clip(RoundedCornerShape(50))
                    .background(color),
            )
        }
    }
}

@Composable
fun FloralIconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    tint: Color = floralColors.textPrimary,
    containerColor: Color = Color.Transparent,
    size: Dp = 48.dp,
    iconSize: Dp = 24.dp,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val hapticClick = rememberHapticClick()
    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled) 0.86f else 1f,
        animationSpec = spring(dampingRatio = 0.55f, stiffness = 650f),
        label = "pressScale",
    )
    Box(
        modifier = modifier
            .size(size)
            .scale(scale)
            .clip(CircleShape)
            .background(containerColor)
            .clickable(
                interactionSource = interaction,
                indication = null,
                enabled = enabled,
                role = androidx.compose.ui.semantics.Role.Button,
                onClick = { hapticClick(onClick) },
            ),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            modifier = Modifier.size(iconSize),
            tint = if (enabled) tint else tint.copy(alpha = 0.32f),
        )
    }
}

@Composable
fun RosewoodSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    onValueChangeFinished: (Float) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val palette = floralColors
    val density = LocalDensity.current
    val insetPx = with(density) { 12.dp.toPx() }
    var dragging by remember { mutableStateOf(false) }
    var dragValue by remember { mutableStateOf(value.coerceIn(0f, 1f)) }

    LaunchedEffect(value, dragging) {
        if (!dragging) dragValue = value.coerceIn(0f, 1f)
    }

    val fraction = if (dragging) dragValue else value.coerceIn(0f, 1f)
    val thumbRadius by animateDpAsState(
        targetValue = if (dragging) 9.dp else 6.dp,
        animationSpec = spring(dampingRatio = 0.7f, stiffness = 650f),
        label = "sliderThumb",
    )
    val activeFraction = if (enabled) fraction else 0f

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(40.dp)
            .semantics {
                contentDescription = Loc.t("Playback position")
                progressBarRangeInfo = ProgressBarRangeInfo(fraction, 0f..1f)
                if (enabled) {
                    setProgress { target ->
                        val clamped = target.coerceIn(0f, 1f)
                        onValueChange(clamped)
                        onValueChangeFinished(clamped)
                        true
                    }
                }
            }
            .pointerInput(enabled, insetPx) {
                if (enabled) {
                    detectTapGestures { offset ->
                        val usable = (size.width - insetPx * 2f).coerceAtLeast(1f)
                        val next = ((offset.x - insetPx) / usable).coerceIn(0f, 1f)
                        dragValue = next
                        onValueChange(next)
                        onValueChangeFinished(next)
                    }
                }
            }
            .pointerInput(enabled, insetPx) {
                if (enabled) {
                    detectHorizontalDragGestures(
                        onDragStart = { offset ->
                            dragging = true
                            val usable = (size.width - insetPx * 2f).coerceAtLeast(1f)
                            val next = ((offset.x - insetPx) / usable).coerceIn(0f, 1f)
                            dragValue = next
                            onValueChange(next)
                        },
                        onHorizontalDrag = { change, dragAmount ->
                            change.consume()
                            val usable = (size.width - insetPx * 2f).coerceAtLeast(1f)
                            dragValue = (dragValue + dragAmount / usable).coerceIn(0f, 1f)
                            onValueChange(dragValue)
                        },
                        onDragEnd = {
                            dragging = false
                            onValueChangeFinished(dragValue)
                        },
                        onDragCancel = {
                            dragging = false
                            onValueChangeFinished(dragValue)
                        },
                    )
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 12.dp),
        ) {
            val centerY = size.height / 2f
            val trackHeight = 4.dp.toPx()
            val radius = thumbRadius.toPx()
            val thumbX = size.width * activeFraction

            drawRoundRect(
                color = palette.accent.copy(alpha = 0.16f),
                topLeft = Offset(0f, centerY - trackHeight / 2f),
                size = Size(size.width, trackHeight),
                cornerRadius = CornerRadius(trackHeight / 2f),
            )
            if (activeFraction > 0f) {
                drawRoundRect(
                    color = palette.accent.copy(alpha = if (enabled) 1f else 0.4f),
                    topLeft = Offset(0f, centerY - trackHeight / 2f),
                    size = Size(thumbX, trackHeight),
                    cornerRadius = CornerRadius(trackHeight / 2f),
                )
            }
            if (dragging) {
                drawCircle(
                    color = palette.accent.copy(alpha = 0.14f),
                    radius = radius + 8.dp.toPx(),
                    center = Offset(thumbX, centerY),
                )
            }
            drawCircle(
                color = palette.accent.copy(alpha = if (enabled) 1f else 0.4f),
                radius = radius,
                center = Offset(thumbX, centerY),
            )
            drawCircle(
                color = palette.surface,
                radius = radius * 0.36f,
                center = Offset(thumbX, centerY),
            )
        }
    }
}

@Composable
fun MiniPlayer(
    track: Track?,
    artworkBytes: ByteArray?,
    state: PlaybackState,
    positionMs: Long,
    onOpen: () -> Unit,
    onTogglePlay: () -> Unit,
    onNext: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = floralColors
    val fraction = if (state.durationMs > 0L) {
        (positionMs.toFloat() / state.durationMs.toFloat()).coerceIn(0f, 1f)
    } else {
        0f
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .navigationBarsPadding()
            .padding(bottom = 10.dp),
        shape = RoundedCornerShape(24.dp),
        color = palette.surface,
        shadowElevation = 12.dp,
        border = BorderStroke(1.dp, palette.divider.copy(alpha = 0.7f)),
    ) {
        Column {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(2.dp)
                    .background(palette.accent.copy(alpha = 0.12f)),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(fraction)
                        .fillMaxHeight()
                        .background(palette.accent),
                )
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(
                        role = androidx.compose.ui.semantics.Role.Button,
                        onClickLabel = Loc.t("Open now playing"),
                        onClick = onOpen,
                    )
                    .padding(start = 12.dp, end = 6.dp, top = 10.dp, bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TrackArtwork(
                    track = track,
                    artworkBytes = if (track != null && track.key == state.currentId) artworkBytes else null,
                    size = 46.dp,
                    cornerRadius = 12.dp,
                )
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = track?.title ?: Loc.t("Nothing playing"),
                        style = androidx.compose.material3.MaterialTheme.typography.titleMedium,
                        color = palette.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = track?.artist ?: "",
                        style = androidx.compose.material3.MaterialTheme.typography.bodySmall,
                        color = palette.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                FloralIconButton(
                    icon = if (state.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                    contentDescription = if (state.isPlaying) Loc.t("Pause") else Loc.t("Play"),
                    onClick = onTogglePlay,
                    tint = palette.accent,
                    size = 44.dp,
                    iconSize = 28.dp,
                )
                FloralIconButton(
                    icon = Icons.Rounded.SkipNext,
                    contentDescription = Loc.t("Next track"),
                    onClick = onNext,
                    enabled = state.hasNext,
                    tint = palette.textPrimary,
                    size = 44.dp,
                )
            }
        }
    }
}
