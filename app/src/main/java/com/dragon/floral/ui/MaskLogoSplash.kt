package com.dragon.floral.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.dragon.floral.R
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun MaskLogoSplash(
    isReady: Boolean,
    onExitFinished: () -> Unit,
    contentScaleState: androidx.compose.runtime.MutableState<Float>? = null,
) {
    val bgColor = colorResource(R.color.splash_bg)
    val logoScale = remember { Animatable(1f) }
    val logoRotation = remember { Animatable(0f) }
    val backdropAlpha = remember { Animatable(1f) }
    var exitStarted by remember { mutableStateOf(false) }

    LaunchedEffect(exitStarted) {
        if (exitStarted) return@LaunchedEffect
        var lastNanos = withFrameNanos { it }
        while (!exitStarted) {
            val now = withFrameNanos { it }
            val deltaSeconds = (now - lastNanos) / 1_000_000_000f
            lastNanos = now
            logoRotation.snapTo((logoRotation.value + 120f * deltaSeconds) % 360f)
        }
    }

    LaunchedEffect(isReady) {
        if (!isReady || exitStarted) return@LaunchedEffect
        exitStarted = true
        contentScaleState?.value = 0.965f
        launch {
            logoScale.animateTo(
                targetValue = 9f,
                animationSpec = tween(durationMillis = 420, easing = FastOutSlowInEasing),
            )
        }
        launch {
            backdropAlpha.animateTo(
                targetValue = 0f,
                animationSpec = tween(durationMillis = 360, easing = LinearEasing),
            )
        }
        launch {
            contentScaleState?.let { state ->
                androidx.compose.animation.core.animate(
                    initialValue = 0.965f,
                    targetValue = 1f,
                    animationSpec = tween(durationMillis = 420, easing = FastOutSlowInEasing),
                ) { value, _ ->
                    state.value = value
                }
            }
        }
        delay(440L)
        onExitFinished()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer {
                alpha = backdropAlpha.value
                compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen
            },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(bgColor),
        )
        Image(
            painter = painterResource(R.drawable.ic_floryn_mark),
            contentDescription = null,
            modifier = Modifier
                .size(96.dp)
                .graphicsLayer {
                    scaleX = logoScale.value
                    scaleY = logoScale.value
                    rotationZ = logoRotation.value
                    blendMode = BlendMode.DstOut
                },
        )
    }
}
