package com.nomedia.gallery.ui

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateRotation
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntSize
import coil.compose.AsyncImage
import coil.compose.AsyncImagePainter
import coil.request.ImageRequest
import com.nomedia.gallery.data.MediaItem
import java.io.File
import kotlin.math.min

private const val MIN_SCALE = 1f
private const val MAX_SCALE = 5f
private const val DOUBLE_TAP_SCALE = 2.5f

@Composable
fun ZoomableImage(
    item: MediaItem,
    onZoomChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    var scale by remember(item.path) { mutableFloatStateOf(MIN_SCALE) }
    var offset by remember(item.path) { mutableStateOf(Offset.Zero) }
    var viewSize by remember { mutableStateOf(IntSize.Zero) }
    var imageSize by remember(item.path) { mutableStateOf(Size.Zero) }

    val request = remember(item.path, item.lastModified) {
        val cacheKey = "${item.path}@${item.lastModified}"
        ImageRequest.Builder(context)
            .data(File(item.path))
            .memoryCacheKey(cacheKey)
            .diskCacheKey(cacheKey)
            .build()
    }

    LaunchedEffect(scale) { onZoomChange(scale > 1.01f) }

    fun boundsFor(targetScale: Float): Offset {
        if (viewSize.width == 0 || viewSize.height == 0 ||
            imageSize.width <= 0f || imageSize.height <= 0f
        ) {
            return Offset.Zero
        }
        val fit = min(viewSize.width / imageSize.width, viewSize.height / imageSize.height)
        val drawnWidth = imageSize.width * fit
        val drawnHeight = imageSize.height * fit
        return Offset(
            x = ((drawnWidth * targetScale - viewSize.width).coerceAtLeast(0f)) / 2f,
            y = ((drawnHeight * targetScale - viewSize.height).coerceAtLeast(0f)) / 2f,
        )
    }

    fun clamp(value: Offset, targetScale: Float): Offset {
        val bounds = boundsFor(targetScale)
        return Offset(
            x = value.x.coerceIn(-bounds.x, bounds.x),
            y = value.y.coerceIn(-bounds.y, bounds.y),
        )
    }

    Box(
        modifier = modifier
            .clipToBounds()
            .onSizeChanged { viewSize = it }
            // Hand-rolled instead of detectTransformGestures: that helper consumes every
            // pan past touch slop, which would swallow horizontal swipes and stop the
            // pager from changing photos at 1x zoom. Here we only consume once the
            // gesture is actually zooming/panning a zoomed image.
            .pointerInput(item.path) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    var pressed: Boolean
                    do {
                        val event = awaitPointerEvent()
                        val zoomChange = event.calculateZoom()
                        val rotationChange = event.calculateRotation()
                        val panChange = event.calculatePan()
                        val multiTouch = event.changes.count { it.pressed } > 1
                        val zooming = multiTouch || zoomChange != 1f || rotationChange != 0f
                        val panning = scale > 1.001f && panChange != Offset.Zero
                        if (zooming || panning) {
                            event.changes.forEach { change ->
                                if (change.pressed) change.consume()
                            }
                            val nextScale = (scale * zoomChange).coerceIn(MIN_SCALE, MAX_SCALE)
                            scale = nextScale
                            offset =
                                if (nextScale <= 1.001f) Offset.Zero
                                else clamp(offset + panChange, nextScale)
                        }
                        pressed = event.changes.any { it.pressed }
                    } while (pressed)
                }
            }
            .pointerInput(item.path) {
                detectTapGestures(
                    onDoubleTap = { tap ->
                        if (scale > 1.01f) {
                            scale = MIN_SCALE
                            offset = Offset.Zero
                        } else {
                            scale = DOUBLE_TAP_SCALE
                            val focus = Offset(
                                x = tap.x - viewSize.width / 2f,
                                y = tap.y - viewSize.height / 2f,
                            )
                            offset = clamp(
                                Offset(
                                    x = -focus.x * (DOUBLE_TAP_SCALE - 1f),
                                    y = -focus.y * (DOUBLE_TAP_SCALE - 1f),
                                ),
                                DOUBLE_TAP_SCALE,
                            )
                        }
                    },
                )
            },
    ) {
        AsyncImage(
            model = request,
            contentDescription = null,
            contentScale = ContentScale.Fit,
            onState = { state ->
                if (state is AsyncImagePainter.State.Success) {
                    val intrinsic = state.painter.intrinsicSize
                    if (intrinsic.width > 0f && intrinsic.height > 0f) imageSize = intrinsic
                }
            },
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                    translationX = offset.x
                    translationY = offset.y
                },
        )
    }
}
