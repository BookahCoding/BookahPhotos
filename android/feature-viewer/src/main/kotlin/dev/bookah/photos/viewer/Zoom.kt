package dev.bookah.photos.viewer

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.isUnspecified
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.unit.IntSize
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlin.math.max

/** Pinch-zoom state of one page: scale 1 is "fit to the screen". The offset is the pan in pixels, kept inside the zoomed picture. */
@Stable
class ZoomState {
    var scale by mutableFloatStateOf(1f)
    var offset by mutableStateOf(Offset.Zero)
    var size by mutableStateOf(IntSize.Zero)

    /** Derived, so a page that only asks "zoomed or not" is not rebuilt for every step of a pinch. */
    val zoomed: Boolean by derivedStateOf { scale > 1.02f }

    private var animation: Job? = null

    fun reset() { stopAnimation(); scale = 1f; offset = Offset.Zero }

    /** A finger takes over: the running double-tap animation ends where it is. */
    fun stopAnimation() { animation?.cancel(); animation = null }

    /** Double tap: glides to [target] times the size around the screen point [focus], or back to the whole picture for 1. */
    fun glideTo(target: Float, focus: Offset, scope: CoroutineScope) {
        stopAnimation()
        val s0 = scale; val o0 = offset
        val ratio = target / s0
        val rel = focus - Offset(size.width / 2f, size.height / 2f)
        val o1 = if (target <= 1f) Offset.Zero else clamp(rel * (1f - ratio) + o0 * ratio, target)
        animation = scope.launch {
            animate(0f, 1f, animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = 500f)) { t, _ ->
                scale = s0 + (target - s0) * t
                offset = o0 + (o1 - o0) * t
            }
        }
    }

    /** Keeps the picture from being dragged away from the screen edges. */
    fun clamp(o: Offset, atScale: Float = scale): Offset {
        val maxX = max(0f, size.width * (atScale - 1f) / 2f)
        val maxY = max(0f, size.height * (atScale - 1f) / 2f)
        return Offset(o.x.coerceIn(-maxX, maxX), o.y.coerceIn(-maxY, maxY))
    }

    /** Zooms by [factor] around the screen point [focus] and pans by [pan]. */
    fun transform(focus: Offset, pan: Offset, factor: Float) {
        stopAnimation()
        val newScale = (scale * factor).coerceIn(1f, MAX_SCALE)
        val ratio = newScale / scale
        val centre = Offset(size.width / 2f, size.height / 2f)
        val rel = focus - centre
        offset = clamp(rel * (1f - ratio) + offset * ratio + pan, newScale)
        scale = newScale
        if (scale <= 1.001f) offset = Offset.Zero
    }

    companion object { const val MAX_SCALE = 6f }
}

/**
 * Tap, double-tap to zoom, pinch and pan. Single-finger moves are only taken while zoomed in (so the pager can still swipe when
 * the picture fits). Everything is consumed while two fingers are down.
 */
fun Modifier.zoomable(state: ZoomState, onTap: () -> Unit): Modifier = this
    .pointerInput(Unit) {
        coroutineScope {
            detectTapGestures(
                onTap = { onTap() },
                onDoubleTap = { pos -> state.glideTo(if (state.zoomed) 1f else 2.5f, pos, this@coroutineScope) },
            )
        }
    }
    .pointerInput(Unit) {
        awaitEachGesture {
            awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            do {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                val multi = event.changes.count { it.pressed } >= 2
                if (multi || state.zoomed) {
                    val zoom = if (multi) event.calculateZoom() else 1f
                    val pan = event.calculatePan()
                    val centroid = event.calculateCentroid(useCurrent = false)
                    if (zoom != 1f || pan != Offset.Zero) {
                        state.transform(if (centroid.isUnspecified) Offset.Zero else centroid, pan, zoom)
                        event.changes.forEach { if (it.positionChanged()) it.consume() }
                    }
                }
            } while (event.changes.any { it.pressed })
            if (state.scale < 1.05f) state.reset()
        }
    }
    .graphicsLayer {
        scaleX = state.scale; scaleY = state.scale
        translationX = state.offset.x; translationY = state.offset.y
    }
