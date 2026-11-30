package com.nomedia.gallery.ui

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import com.nomedia.gallery.data.Settings
import kotlin.math.roundToInt

/**
 * Two-finger pinch on a grid: spreading the fingers makes the cards bigger, pinching them
 * together makes them smaller. Single-finger drags are left alone so the grid still scrolls.
 *
 * During the gesture only [onResize] is called, which the caller keeps in cheap local state;
 * [onResizeEnd] fires once when the fingers lift, so the chosen size is written to storage a
 * single time instead of on every dp step.
 */
@Composable
fun rememberPinchToResize(
    currentDp: Int,
    onResize: (Int) -> Unit,
    onResizeEnd: () -> Unit = {},
): Modifier {
    val latestDp by rememberUpdatedState(currentDp)
    val latestResize by rememberUpdatedState(onResize)
    val latestEnd by rememberUpdatedState(onResizeEnd)

    return Modifier.pointerInput(Unit) {
        awaitEachGesture {
            awaitFirstDown(requireUnconsumed = false)
            // Accumulate in float so small finger movements still add up to whole dp.
            var working = latestDp.toFloat()
            var reported = latestDp
            var changed = false
            while (true) {
                val event = awaitPointerEvent()
                if (event.changes.count { it.pressed } >= 2) {
                    val zoom = event.calculateZoom()
                    if (zoom > 0f && zoom != 1f) {
                        working = (working * zoom).coerceIn(
                            Settings.MIN_ALBUM_GRID_DP.toFloat(),
                            Settings.MAX_ALBUM_GRID_DP.toFloat(),
                        )
                        val next = working.roundToInt()
                        if (next != reported) {
                            reported = next
                            changed = true
                            latestResize(next)
                        }
                    }
                    // Two fingers mean resize, so the list must not scroll at the same time.
                    event.changes.forEach { if (it.pressed) it.consume() }
                }
                if (event.changes.none { it.pressed }) break
            }
            // Only a pinch that actually moved the grid needs its size kept.
            if (changed) latestEnd()
        }
    }
}
