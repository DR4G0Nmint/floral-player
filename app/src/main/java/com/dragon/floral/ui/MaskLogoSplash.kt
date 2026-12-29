package com.dragon.floral.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.colorResource
import com.dragon.floral.R
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.pow

/** At least one full Step Iris step is shown before the portal opens. */
private const val MIN_HOLD_SECONDS = 0.72f
private const val EXIT_DURATION_MS = 560

/**
 * Floryn splash, built from the motion references:
 * 1. Hold on a solid adaptive splash surface with the five-petal mark running
 *    the Step Iris loop (72-degree snap with a shared radial pulse).
 * 2. When the app is ready, the mark winds forward one step, scales up and
 *    fades while a five-petal portal opens in the backdrop mask.
 * 3. The live app is revealed through the growing flower mask and settles in.
 */
@Composable
fun MaskLogoSplash(
    isReady: Boolean,
    onExitFinished: () -> Unit,
    contentScaleState: MutableState<Float>? = null,
) {
    val bgColor = colorResource(R.color.splash_bg)
    val fgColor = colorResource(R.color.splash_logo_fg)
    val petalPath = remember { createPetalPath() }
    val exit = remember { Animatable(0f) }
    var time by remember { mutableFloatStateOf(0f) }
    var exiting by remember { mutableStateOf(false) }
    var exitRotationStart by remember { mutableFloatStateOf(0f) }
    var exitPulseStart by remember { mutableFloatStateOf(0f) }
    var finished by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        val start = System.nanoTime()
        while (isActive) {
            delay(33L)
            time = (System.nanoTime() - start) / 1_000_000_000f
        }
    }

    LaunchedEffect(isReady) {
        if (!isReady || exiting) return@LaunchedEffect
        val waitSeconds = MIN_HOLD_SECONDS - time
        if (waitSeconds > 0f) delay((waitSeconds * 1000f).toLong())
        if (exiting) return@LaunchedEffect
        exiting = true
        val pose = stepIrisPose(time)
        exitRotationStart = pose.rotation
        exitPulseStart = pose.pulse
        contentScaleState?.value = 0.965f
        val exitEasing = CubicBezierEasing(0.76f, 0f, 0.24f, 1f)
        exit.animateTo(
            targetValue = 1f,
            animationSpec = tween(durationMillis = EXIT_DURATION_MS, easing = exitEasing),
        ) {
            contentScaleState?.value = 0.965f + 0.035f * exit.value
        }
        contentScaleState?.value = 1f
        finished = true
        onExitFinished()
    }

    if (finished) return

    Box(
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer {
                compositingStrategy = if (exiting) {
                    CompositingStrategy.Offscreen
                } else {
                    CompositingStrategy.Auto
                }
            },
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val e = exit.value
            if (e >= 0.999f) return@Canvas

            val minDim = min(size.width, size.height)
            val diagonal = hypot(size.width, size.height)
            val cx = size.width / 2f
            val cy = size.height / 2f
            // Matches the 288 dp system splash icon: outer radius 0.204 * minDim.
            val baseUnit = minDim * 0.000453f
            val spinning = stepIrisPose(time)

            if (!exiting) {
                drawRect(bgColor)
                for (index in 0 until 5) {
                    withTransform({
                        translate(left = cx, top = cy)
                        rotate(degrees = spinning.rotation + index * 72f, pivot = Offset.Zero)
                        scale(scaleX = baseUnit, scaleY = baseUnit, pivot = Offset.Zero)
                        translate(left = 0f, top = spinning.pulse)
                    }) {
                        drawPath(petalPath, fgColor)
                    }
                }
                return@Canvas
            }

            val rotation = exitRotationStart + 72f * e
            drawRect(bgColor)

            // Five-petal portal cut out of the backdrop: petals grow fast and a
            // circle finishes the reveal so the whole screen opens up.
            val portalCircle = (diagonal * 0.56f * e.pow(2.2f)).coerceAtLeast(0f)
            if (portalCircle > 0f) {
                drawCircle(
                    color = Color.Transparent,
                    radius = portalCircle,
                    center = Offset(cx, cy),
                    blendMode = BlendMode.Clear,
                )
            }
            val portalUnit = baseUnit * (1f + 7f * e.pow(1.7f))
            for (index in 0 until 5) {
                withTransform({
                    translate(left = cx, top = cy)
                    rotate(degrees = rotation + index * 72f, pivot = Offset.Zero)
                    scale(scaleX = portalUnit, scaleY = portalUnit, pivot = Offset.Zero)
                }) {
                    drawPath(
                        path = petalPath,
                        color = Color.Transparent,
                        blendMode = BlendMode.Clear,
                    )
                }
            }

            // The solid logo on top spins outward and fades quickly, so the
            // opening flower mask stays clean and is not veiled by a big
            // half-transparent logo.
            val logoAlpha = (1f - e * 1.8f).coerceIn(0f, 1f)
            if (logoAlpha > 0.001f) {
                val logoUnit = baseUnit * (1f + 3.2f * e)
                val pulse = exitPulseStart * (1f - e)
                for (index in 0 until 5) {
                    withTransform({
                        translate(left = cx, top = cy)
                        rotate(degrees = rotation + index * 72f, pivot = Offset.Zero)
                        scale(scaleX = logoUnit, scaleY = logoUnit, pivot = Offset.Zero)
                        translate(left = 0f, top = pulse)
                    }) {
                        drawPath(petalPath, fgColor.copy(alpha = logoAlpha))
                    }
                }
            }
        }
    }
}
