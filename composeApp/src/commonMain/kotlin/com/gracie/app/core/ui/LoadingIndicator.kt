package com.gracie.app.core.ui

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.util.lerp

private val LoadingEasing = CubicBezierEasing(0.333f, 0f, 0.667f, 1f)

@Composable
fun NuvioLoadingIndicator(
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified,
    size: Dp = NuvioTokens.Space.s40,
    active: Boolean = LocalScreenActive.current,
) {
    val brush = if (color == Color.Unspecified) MaterialTheme.themePalette.accentBrush() else SolidColor(color)
    Box(
        modifier = modifier.size(size),
        contentAlignment = Alignment.Center,
    ) {
        val frame = rememberLoadingIndicatorFrame(active)

        Spacer(
            modifier = Modifier
                .fillMaxSize()
                .drawWithCache {
                    val scale = this.size.minDimension * 0.75f / 350f
                    val center = Offset(this.size.width / 2f, this.size.height / 2f)
                    val radius = 150f * scale
                    val topLeft = center - Offset(radius, radius)
                    val arcSize = Size(radius * 2f, radius * 2f)
                    val stroke = Stroke(width = 50f * scale, cap = StrokeCap.Round)
                    onDrawBehind {
                        val currentFrame = frame.value.coerceIn(0f, 60f)
                        val start = lerp(0f, 99f, LoadingEasing.transform(((currentFrame - 10f) / 50f).coerceIn(0f, 1f)))
                        val end = lerp(1f, 100f, LoadingEasing.transform((currentFrame / 50f).coerceIn(0f, 1f)))
                        drawArc(
                            brush = brush,
                            startAngle = -90f + currentFrame / 60f * 363f + start * 3.6f,
                            sweepAngle = (end - start) * 3.6f,
                            useCenter = false,
                            topLeft = topLeft,
                            size = arcSize,
                            style = stroke,
                        )
                    }
                },
        )
    }
}

/** One shared clock for every loading circle, so a new screen continues the spin instead of restarting it. */
private var loadingClockOriginNanos = Long.MIN_VALUE
private var lastLoadingFrame = 0f
private const val LoadingCycleNanos = 2_000_000_000L

@Composable
internal fun rememberLoadingIndicatorFrame(active: Boolean): State<Float> {
    val frame = remember { mutableFloatStateOf(if (active) lastLoadingFrame else 0f) }
    LaunchedEffect(active) {
        if (!active) {
            frame.floatValue = 0f
            return@LaunchedEffect
        }
        while (true) {
            withFrameNanos { now ->
                if (loadingClockOriginNanos == Long.MIN_VALUE) loadingClockOriginNanos = now
                val elapsed = ((now - loadingClockOriginNanos) % LoadingCycleNanos + LoadingCycleNanos) % LoadingCycleNanos
                val value = elapsed / LoadingCycleNanos.toFloat() * 60f
                lastLoadingFrame = value
                frame.floatValue = value
            }
        }
    }
    return frame
}
