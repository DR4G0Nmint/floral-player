package com.dragon.floral.ui

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

/** The five-petal Floryn mark, drawn in a 1000-unit centred coordinate space. */
internal fun createPetalPath(): Path = Path().apply {
    moveTo(0f, -450f)
    cubicTo(43.16f, -421.37f, 76.23f, -381.66f, 96.76f, -336.28f)
    cubicTo(117.29f, -290.90f, 125.28f, -239.85f, 118.28f, -188.53f)
    cubicTo(50.76f, -151.83f, 0.10f, -90.41f, -23.07f, -17.14f)
    cubicTo(-162.44f, -132.68f, -150.86f, -349.93f, 0f, -450f)
    close()
}

private const val PETAL_COUNT = 5
private const val STEP_CYCLE_SECONDS = 0.85f
private val FastOutSlowIn = CubicBezierEasing(0.4f, 0f, 0.2f, 1f)

private fun decelCubic(t: Float): Float {
    val inv = 1f - t.coerceIn(0f, 1f)
    return 1f - inv * inv * inv
}

private fun accelCubic(t: Float): Float {
    val c = t.coerceIn(0f, 1f)
    return c * c * c
}

internal data class StepIrisPose(
    val rotation: Float,
    val pulse: Float,
)

/**
 * Step Iris pose at [seconds] (reference: 850 ms cycle, 72 degree snap in
 * 700 ms with fast-out-slow-in, all petals lift 52 units outward for 350 ms
 * and settle back for 350 ms).
 */
internal fun stepIrisPose(seconds: Float): StepIrisPose {
    val t = seconds.coerceAtLeast(0f)
    val cycleIndex = (t / STEP_CYCLE_SECONDS).toInt()
    val localMs = ((t % STEP_CYCLE_SECONDS) * 1000f).coerceIn(0f, 850f)
    val spin = FastOutSlowIn.transform((localMs / 700f).coerceIn(0f, 1f))
    val rotation = (cycleIndex % PETAL_COUNT) * 72f + spin * 72f
    val pulse = when {
        localMs < 350f -> -52f * decelCubic(localMs / 350f)
        localMs < 700f -> -52f * (1f - accelCubic((localMs - 350f) / 350f))
        else -> 0f
    }
    return StepIrisPose(rotation, pulse)
}

/**
 * Shared low-cost clock for small decorative animations. It only updates
 * state every [frameMillis], so a small flower does not redraw at the full
 * display refresh rate.
 */
@Composable
internal fun rememberAnimationSeconds(frameMillis: Long = 33L): Float {
    var time by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(frameMillis) {
        val start = System.nanoTime()
        while (isActive) {
            delay(frameMillis)
            time = (System.nanoTime() - start) / 1_000_000_000f
        }
    }
    return time
}

private fun DrawScope.drawPetal(
    petalPath: Path,
    center: Offset,
    rotationDegrees: Float,
    unit: Float,
    shift: Float,
    color: Color,
) {
    withTransform({
        translate(left = center.x, top = center.y)
        rotate(degrees = rotationDegrees, pivot = Offset.Zero)
        scale(scaleX = unit, scaleY = unit, pivot = Offset.Zero)
        translate(left = 0f, top = shift)
    }) {
        drawPath(petalPath, color)
    }
}

/** Step Iris loader: one 72-degree snap with a shared radial pulse per cycle. */
@Composable
fun StepIrisSpinner(
    modifier: Modifier = Modifier,
    size: Dp = 24.dp,
    color: Color = floralColors.accent,
) {
    val time = rememberAnimationSeconds(48L)
    val petalPath = remember { createPetalPath() }
    Canvas(modifier = modifier.then(Modifier.size(size))) {
        val pose = stepIrisPose(time)
        val width = this.size.width
        val height = this.size.height
        val unit = min(width, height) / 1000f * 0.82f
        val center = Offset(width / 2f, height / 2f)
        for (index in 0 until PETAL_COUNT) {
            drawPetal(
                petalPath = petalPath,
                center = center,
                rotationDegrees = pose.rotation + index * 72f,
                unit = unit,
                shift = pose.pulse,
                color = color,
            )
        }
    }
}

enum class FlowerMood { Idle, Playing, Paused }

/**
 * Living Floryn flower: the same five-petal mark with its life carried by
 * motion, not by a face.
 * - Playing: a lively swirling wave runs around the petals while the flower
 *   turns and bounces.
 * - Idle: a slow breath and sway with a gentle ripple over the petals.
 * - Paused: the petals fold inward and rest with a slow, calm breath.
 */
@Composable
fun LivingFlower(
    modifier: Modifier = Modifier,
    size: Dp = 28.dp,
    tint: Color = floralColors.accent,
    mood: FlowerMood = FlowerMood.Idle,
) {
    // Idle is a slow breath: 12 fps is enough. Playing moves faster but still
    // does not need the full display refresh rate.
    val t = rememberAnimationSeconds(if (mood == FlowerMood.Playing) 48L else 100L)
    val petalPath = remember { createPetalPath() }
    Canvas(modifier = modifier.then(Modifier.size(size))) {
        val unit = min(this.size.width, this.size.height) / 1000f
        val center = Offset(this.size.width / 2f, this.size.height / 2f)

        when (mood) {
            FlowerMood.Playing -> {
                // Smooth swirl: the flower turns slowly while a wave lifts each
                // petal in turn, and the whole mark bounces with the music.
                val bounce = -46f * abs(sin(t * 3.1f))
                val spin = t * 170f
                val base = 0.94f + 0.03f * sin(t * 4.4f)
                for (index in 0 until PETAL_COUNT) {
                    val wave = sin(t * 4.2f - index * 1.256f)
                    val lift = -(wave * 0.5f + 0.5f) * 44f
                    val alpha = 0.55f + 0.45f * (wave * 0.5f + 0.5f)
                    drawPetal(
                        petalPath = petalPath,
                        center = Offset(center.x, center.y + bounce * unit),
                        rotationDegrees = spin + index * 72f,
                        unit = unit * base,
                        shift = lift,
                        color = tint.copy(alpha = alpha.coerceIn(0f, 1f)),
                    )
                }
            }

            FlowerMood.Paused -> {
                // Resting bud: petals fold toward the centre and breathe slowly.
                val sway = 2.5f * sin(t * 0.45f)
                val base = 0.86f * (1f + 0.03f * sin(t * 1.1f))
                for (index in 0 until PETAL_COUNT) {
                    val fold = 20f + 3f * sin(t * 1.1f - index * 0.6f)
                    drawPetal(
                        petalPath = petalPath,
                        center = center,
                        rotationDegrees = sway + index * 72f,
                        unit = unit * base,
                        shift = fold,
                        color = tint.copy(alpha = 0.86f),
                    )
                }
            }

            FlowerMood.Idle -> {
                // Gentle life: soft sway, slow breath, a small ripple across petals.
                val sway = 5.5f * sin(t * 0.75f)
                val base = 0.93f * (1f + 0.035f * sin(t * 1.7f))
                for (index in 0 until PETAL_COUNT) {
                    val ripple = 4f * sin(t * 1.9f - index * 1.0f)
                    val petalScale = base * (1f + 0.025f * sin(t * 1.6f - index * 0.9f))
                    drawPetal(
                        petalPath = petalPath,
                        center = center,
                        rotationDegrees = sway + index * 72f,
                        unit = unit * petalScale,
                        shift = ripple,
                        color = tint,
                    )
                }
            }
        }
    }
}
