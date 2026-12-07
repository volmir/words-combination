package com.example.sostavslova.ui.game

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random
import kotlinx.coroutines.launch

private const val BURST_INTERVAL_MILLIS = 440
private const val BURST_DURATION_MILLIS = 1_200
private const val PARTICLES_PER_BURST = 22

private data class Spark(val travel: Offset, val radius: Float)
private data class Burst(val center: Offset, val lightColor: Color, val darkColor: Color)

private val bursts = listOf(
    Burst(Offset(0.23f, 0.18f), Color(0xFFFFB300), Color(0xFFFFD166)),
    Burst(Offset(0.76f, 0.82f), Color(0xFFFF4251), Color(0xFFFF6678)),
    Burst(Offset(0.79f, 0.18f), Color(0xFF167EFF), Color(0xFF6EB9FF)),
    Burst(Offset(0.22f, 0.83f), Color(0xFF008C54), Color(0xFF63E7A8)),
    Burst(Offset(0.49f, 0.24f), Color(0xFFA448EE), Color(0xFFD8A0FF)),
)

@Composable
internal fun VictoryFireworks(modifier: Modifier, onStart: () -> Boolean, onFinished: () -> Unit) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val start by rememberUpdatedState(onStart)
    val finish by rememberUpdatedState(onFinished)
    var animationTime by remember { mutableStateOf<State<Float>?>(null) }
    LaunchedEffect(lifecycle) {
        if (start() && (coroutineContext[MotionDurationScale]?.scaleFactor ?: 1f) > 0f &&
            lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) {
            val playback = launch {
                val duration = bursts.lastIndex * BURST_INTERVAL_MILLIS + BURST_DURATION_MILLIS
                val elapsed = Animatable(0f)
                animationTime = elapsed.asState()
                elapsed.animateTo(duration.toFloat(), tween(duration, easing = LinearEasing))
            }
            // В фоне пропускаем остаток салюта в рамках того же посещения.
            val stopInBackground = LifecycleEventObserver { _, event ->
                if (event == Lifecycle.Event.ON_STOP) playback.cancel()
            }
            lifecycle.addObserver(stopInBackground)
            try {
                playback.join()
            } finally {
                lifecycle.removeObserver(stopInBackground)
            }
        }
        animationTime = null
        // При удалении слоя отменяется весь эффект, поэтому старый экран сюда не дойдёт.
        if (lifecycle.currentState != Lifecycle.State.DESTROYED) finish()
    }

    val elapsed = animationTime
    if (elapsed != null) {
        val dark = isSystemInDarkTheme()
        val sparks = remember {
            val random = Random(31)
            List(bursts.size) {
                List(PARTICLES_PER_BURST) { index ->
                    val angle = (index + random.nextFloat()) * 2 * PI / PARTICLES_PER_BURST
                    val speed = 0.35f + 0.65f * random.nextFloat()
                    Spark(Offset(cos(angle).toFloat(), sin(angle).toFloat()) * speed,
                        1.3f + 1.6f * random.nextFloat())
                }
            }
        }
        Canvas(modifier.fillMaxSize().testTag("game_victory_fireworks")) {
            val time = elapsed.value
            val reach = size.minDimension * 0.23f
            val tailLength = 12.dp.toPx()
            bursts.forEachIndexed { index, burst ->
                val age = (time - index * BURST_INTERVAL_MILLIS) / BURST_DURATION_MILLIS
                if (age <= 0f || age >= 1f) return@forEachIndexed

                val remaining = 1f - age
                val distance = reach * (1f - remaining * remaining * remaining)
                val center = Offset(size.width * burst.center.x, size.height * burst.center.y)
                val color = if (dark) burst.darkColor else burst.lightColor
                val opacity = remaining * minOf(age * 20f, 1f)
                sparks[index].forEach { spark ->
                    val head = center + spark.travel * distance
                    val tail = head - spark.travel * (tailLength * remaining)
                    val radius = spark.radius.dp.toPx() * (0.25f + 0.75f * remaining)
                    drawLine(color, tail, head, strokeWidth = radius, cap = StrokeCap.Round,
                        alpha = opacity * 0.65f)
                    drawCircle(color, radius, head, alpha = opacity)
                }
            }
        }
    }
}
