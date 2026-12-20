package dev.glissend.ui

import android.content.ContentUris
import android.graphics.ImageDecoder
import android.net.Uri
import android.provider.Telephony.Mms
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.chrisbanes.haze.HazeInput
import dev.chrisbanes.haze.HazeSourceRetention
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

private val mediaParts = Uri.withAppendedPath(Mms.CONTENT_URI, "part")
private val imageDecoding = Dispatchers.IO.limitedParallelism(2)

internal data class ViewerMediaRequest(
    val partIds: List<Long>,
    val initialIndex: Int = 0,
    val caption: String? = null,
)

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun MmsImages(
    parts: List<Long>,
    onOpenViewer: (Int) -> Unit,
    onLongPress: (() -> Unit)? = null,
) {
    val colours = MaterialTheme.colorScheme
    val haptic = LocalHapticFeedback.current
    val maxWidthDp = minOf(248f, LocalConfiguration.current.screenWidthDp * 0.68f).dp
    val corner = RoundedCornerShape(20.dp)

    if (parts.size == 1) {
        val part = parts[0]
        val uri = remember(part) { ContentUris.withAppendedId(mediaParts, part) }
        val preview = rememberPreview(uri, 720)
        val aspect = preview.aspectRatio.coerceIn(0.6f, 1.85f)
        val width = if (aspect >= 1f) maxWidthDp else (maxWidthDp * aspect).coerceAtLeast(148.dp)
        val height = (width / aspect).coerceIn(120.dp, 310.dp)
        val photoInteraction = remember { MutableInteractionSource() }
        val photoPressed by photoInteraction.collectIsPressedAsState()
        val photoScale by animateFloatAsState(
            targetValue = if (photoPressed) 0.96f else 1f,
            animationSpec = spring(dampingRatio = 0.72f, stiffness = 460f),
            label = "Photo press scale",
        )

        Box(
            Modifier.width(width).height(height)
                .graphicsLayer {
                    scaleX = photoScale
                    scaleY = photoScale
                }
                .clip(corner)
                .background(colours.surface.copy(alpha = 0.45f))
                .border(0.6.dp, colours.outlineVariant.copy(alpha = 0.35f), corner)
                .combinedClickable(
                    interactionSource = photoInteraction,
                    indication = null,
                    onClick = { onOpenViewer(0) },
                    onLongClick = onLongPress?.let { lp ->
                        {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            lp()
                        }
                    },
                )
                .semantics { contentDescription = "Open image attachment" },
            contentAlignment = Alignment.Center,
        ) {
            RenderPreview(preview, null, ContentScale.Crop)
        }
    } else {
        // Multi-photo fanned stack with inline horizontal paging
        val pagerState = rememberPagerState(pageCount = { parts.size })
        val stackWidth = maxWidthDp
        val stackHeight = 236.dp
        Box(
            Modifier.width(stackWidth + 14.dp).height(stackHeight + 12.dp),
            contentAlignment = Alignment.Center,
        ) {
            if (parts.size > 2) {
                Box(
                    Modifier.width(stackWidth - 10.dp).height(stackHeight - 10.dp)
                        .graphicsLayer {
                            rotationZ = -4.5f
                            translationX = -8f
                            translationY = 4f
                        }
                        .clip(corner)
                        .background(colours.surface.copy(alpha = 0.65f))
                        .border(0.6.dp, colours.outlineVariant.copy(alpha = 0.35f), corner),
                )
            }
            Box(
                Modifier.width(stackWidth - 6.dp).height(stackHeight - 6.dp)
                    .graphicsLayer {
                        rotationZ = 3.5f
                        translationX = 8f
                        translationY = 2f
                    }
                    .clip(corner)
                    .background(colours.surface.copy(alpha = 0.78f))
                    .border(0.6.dp, colours.outlineVariant.copy(alpha = 0.4f), corner),
            )
            HorizontalPager(
                state = pagerState,
                modifier = Modifier.width(stackWidth).height(stackHeight)
                    .clip(corner)
                    .border(0.8.dp, colours.outlineVariant.copy(alpha = 0.42f), corner),
            ) { page ->
                val uri = remember(parts[page]) { ContentUris.withAppendedId(mediaParts, parts[page]) }
                val preview = rememberPreview(uri, 720)
                Box(
                    Modifier.fillMaxSize()
                        .background(colours.surface.copy(alpha = 0.45f))
                        .combinedClickable(
                            onClick = { onOpenViewer(page) },
                            onLongClick = onLongPress,
                        )
                        .semantics { contentDescription = "Open image attachment" },
                    contentAlignment = Alignment.Center,
                ) {
                    RenderPreview(preview, null, ContentScale.Crop)
                }
            }
            Box(
                Modifier.align(Alignment.TopEnd)
                    .padding(top = 12.dp, end = 16.dp)
                    .clip(GlassPill)
                    .background(Color.Black.copy(alpha = 0.56f))
                    .padding(horizontal = 9.dp, vertical = 3.dp),
            ) {
                Text(
                    "${pagerState.currentPage + 1} / ${parts.size}",
                    color = Color.White,
                    style = MaterialTheme.typography.labelMedium,
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun FullScreenImageViewer(
    request: ViewerMediaRequest,
    onDismiss: () -> Unit,
) {
    BackHandler(onBack = onDismiss)
    val scope = rememberCoroutineScope()
    val pagerState = rememberPagerState(
        initialPage = request.initialIndex.coerceIn(0, (request.partIds.size - 1).coerceAtLeast(0)),
        pageCount = { request.partIds.size },
    )
    var chromeVisible by remember { mutableStateOf(true) }
    val dragOffsetY = remember { Animatable(0f) }
    val backdropAlpha = (1f - kotlin.math.abs(dragOffsetY.value) / 700f).coerceIn(0.25f, 1f)
    val haze = rememberHazeState()
    val input = remember(haze) {
        HazeInput.Sources(state = haze, retention = HazeSourceRetention.ClearWhenUnavailable)
    }

    Box(
        Modifier.fillMaxSize().background(Color.Black.copy(alpha = backdropAlpha)),
    ) {
        HorizontalPager(
            state = pagerState,
            modifier = Modifier.fillMaxSize().hazeSource(haze),
        ) { page ->
            val part = request.partIds[page]
            val uri = remember(part) { ContentUris.withAppendedId(mediaParts, part) }
            val preview = rememberPreview(uri, 1920)
            val scale = remember(page) { Animatable(1f) }
            var offsetX by remember(page) { mutableFloatStateOf(0f) }
            var offsetY by remember(page) { mutableFloatStateOf(0f) }

            Box(
                Modifier.fillMaxSize()
                    .pointerInput(page) {
                        detectTapGestures(
                            onTap = { chromeVisible = !chromeVisible },
                            onDoubleTap = {
                                scope.launch {
                                    if (scale.value > 1.2f) {
                                        offsetX = 0f
                                        offsetY = 0f
                                        scale.animateTo(1f, spring(dampingRatio = 0.78f, stiffness = 420f))
                                    } else {
                                        scale.animateTo(2.5f, spring(dampingRatio = 0.74f, stiffness = 380f))
                                    }
                                }
                            },
                        )
                    }
                    .pointerInput(page) {
                        detectTransformGestures { _, pan, zoom, _ ->
                            val next = (scale.value * zoom).coerceIn(1f, 4f)
                            scope.launch { scale.snapTo(next) }
                            if (next > 1f) {
                                val maxX = (size.width * (next - 1f)) / 2f
                                val maxY = (size.height * (next - 1f)) / 2f
                                offsetX = (offsetX + pan.x).coerceIn(-maxX, maxX)
                                offsetY = (offsetY + pan.y).coerceIn(-maxY, maxY)
                            } else {
                                offsetX = 0f
                                offsetY = 0f
                            }
                        }
                    }
                    .pointerInput(page, scale.value <= 1.02f) {
                        if (scale.value <= 1.02f) {
                            detectVerticalDragGestures(
                                onDragEnd = {
                                    if (kotlin.math.abs(dragOffsetY.value) > 190f) onDismiss()
                                    else scope.launch {
                                        dragOffsetY.animateTo(0f, spring(dampingRatio = 0.72f, stiffness = 380f))
                                    }
                                },
                                onDragCancel = {
                                    scope.launch {
                                        dragOffsetY.animateTo(0f, spring(dampingRatio = 0.72f, stiffness = 380f))
                                    }
                                },
                                onVerticalDrag = { _, delta ->
                                    scope.launch { dragOffsetY.snapTo(dragOffsetY.value + delta) }
                                },
                            )
                        }
                    }
                    .graphicsLayer {
                        scaleX = scale.value
                        scaleY = scale.value
                        translationX = offsetX
                        translationY = offsetY + (if (scale.value <= 1.02f) dragOffsetY.value else 0f)
                    },
                contentAlignment = Alignment.Center,
            ) {
                RenderPreview(preview, "MMS image attachment", ContentScale.Fit)
            }
        }

        AnimatedVisibility(
            visible = chromeVisible,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.TopCenter).fillMaxWidth(),
        ) {
            Row(
                Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 20.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                GlassClearSurface(
                    input = input,
                    modifier = Modifier.size(48.dp),
                    tint = Color.Black.copy(alpha = 0.34f),
                    onClick = onDismiss,
                ) {
                    Glyph(Symbol.Close, "Close image", Color.White)
                }
                if (request.partIds.size > 1) {
                    GlassClearSurface(
                        input = input,
                        tint = Color.Black.copy(alpha = 0.34f),
                    ) {
                        Text(
                            "${pagerState.currentPage + 1} / ${request.partIds.size}",
                            color = Color.White,
                            style = MaterialTheme.typography.labelMedium,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                        )
                    }
                }
            }
        }

        val caption = request.caption?.takeIf(String::isNotBlank)
        if (caption != null) {
            AnimatedVisibility(
                visible = chromeVisible,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth(),
            ) {
                Box(
                    Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 20.dp, vertical = 18.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    GlassClearSurface(
                        input = input,
                        tint = Color.Black.copy(alpha = 0.42f),
                        shape = RoundedCornerShape(20.dp),
                    ) {
                        Text(
                            caption,
                            color = Color.White,
                            style = MaterialTheme.typography.bodyMedium,
                            maxLines = 4,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun DraftMmsImage(uri: Uri) {
    val preview = rememberPreview(uri, 144)
    RenderPreview(preview, "Selected photo", ContentScale.Crop)
}

private data class Preview(
    val bitmap: ImageBitmap? = null,
    val aspectRatio: Float = 4f / 3f,
    val failed: Boolean = false,
)

@Composable
private fun rememberPreview(uri: Uri, maxSide: Int): Preview {
    val provider = LocalContext.current.contentResolver
    val preview by produceState(Preview(), uri, maxSide, provider) {
        value = Preview()
        value = withContext(imageDecoding) {
            try {
                val source = ImageDecoder.createSource(provider, uri)
                var ratio = 4f / 3f
                val image = ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                    val size = info.size
                    if (size.width > 0 && size.height > 0) {
                        ratio = size.width.toFloat() / size.height.toFloat()
                    }
                    val longest = maxOf(size.width, size.height)
                    if (longest > maxSide) {
                        val scale = maxSide.toFloat() / longest
                        decoder.setTargetSize(
                            (size.width * scale).roundToInt().coerceAtLeast(1),
                            (size.height * scale).roundToInt().coerceAtLeast(1),
                        )
                    }
                }
                Preview(image.asImageBitmap(), ratio)
            } catch (_: IOException) {
                Preview(failed = true)
            } catch (_: SecurityException) {
                Preview(failed = true)
            } catch (_: IllegalArgumentException) {
                Preview(failed = true)
            }
        }
    }
    return preview
}

@Composable
private fun RenderPreview(preview: Preview, label: String?, scale: ContentScale) {
    val bitmap = preview.bitmap
    when {
        bitmap != null -> Image(
            bitmap,
            label,
            if (scale == ContentScale.Crop) Modifier.fillMaxSize() else Modifier.fillMaxSize(),
            contentScale = scale,
        )
        preview.failed -> Text("Image unavailable", style = MaterialTheme.typography.labelMedium)
        else -> CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
    }
}
