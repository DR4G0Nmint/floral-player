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
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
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
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.flow.StateFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.dragon.floral.data.Track
import com.dragon.floral.data.formatDuration
import com.dragon.floral.playback.PlaybackState

/**
 * AMOLED idle screen. Pure black, minimal information and only the transport
 * controls. Taps on the controls keep this screen open; any other tap wakes
 * the full interface.
 */
@Composable
fun AmbientScreen(
    state: PlaybackState,
    positionFlow: StateFlow<Long>,
    track: Track?,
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

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black)
            .clickable(
                interactionSource = backdropInteraction,
                indication = null,
                onClickLabel = "Wake Floral",
                onClick = onExit,
            ),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 36.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            FloralMark(
                modifier = Modifier.size(22.dp),
                tint = accent.copy(alpha = 0.72f),
            )
            Spacer(Modifier.height(26.dp))
            TrackArtwork(
                track = track,
                artworkBytes = if (track != null && track.key == state.currentId) state.artworkBytes else null,
                size = 148.dp,
                cornerRadius = 26.dp,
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
        Text(
            text = "Tap anywhere to wake",
            style = MaterialTheme.typography.bodySmall,
            color = Color.White.copy(alpha = 0.28f),
            textAlign = TextAlign.Center,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = 26.dp),
        )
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
