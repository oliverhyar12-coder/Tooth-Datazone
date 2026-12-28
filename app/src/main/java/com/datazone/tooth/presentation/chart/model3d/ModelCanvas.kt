package com.datazone.tooth.presentation.chart.model3d

import android.graphics.Bitmap
import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.*
import com.datazone.tooth.presentation.chart.ink
import com.datazone.tooth.presentation.theme.BrandGold
import com.datazone.tooth.presentation.theme.BrandInk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.withContext
import kotlin.math.*

private class Frame(val image: ImageBitmap, val map: PickingMap, val camera: Camera, val size: IntSize)
private data class Request(val camera: Camera, val size: IntSize, val dragging: Boolean, val ids: Set<Int>)

private fun DentalRenderer.frame(request: Request): Frame {
    val size = request.size
    // Limit memory on high-density tablets. Coalesce motion and refine the stationary frame.
    val limit = if (request.dragging) 420 else 1152
    val scale = min(if (request.dragging) 1f else 1.8f, limit.toFloat() / max(size.width, size.height))
    val width = max(1, (scale * size.width).roundToInt())
    val height = max(1, (scale * size.height).roundToInt())
    val picking = render(request.camera, width, height, request.ids)
    val bitmap = Bitmap.createBitmap(pixels, width, height, Bitmap.Config.ARGB_8888)
    return Frame(bitmap.asImageBitmap(), picking, request.camera, size)
}

@Composable
internal fun ModelCanvas(
    sites: List<Site>, view: ViewMode, viewport: ModelViewport, ids: Set<Int>, select: (Int) -> Unit,
    modifier: Modifier,
) {
    val selection by rememberUpdatedState(ids)
    val onSelect by rememberUpdatedState(select)
    var extent by remember { mutableStateOf(IntSize.Zero) }
    var frame by remember(sites, view) { mutableStateOf<Frame?>(null) }
    // Motion frames are read in Canvas, so tooth accessibility targets do not relayout on every drag.
    var preview by remember(sites, view) { mutableStateOf<Frame?>(null) }
    var dragging by remember(sites, view) { mutableStateOf(false) }
    LaunchedEffect(sites, view, viewport) {
        val detailed = withContext(Dispatchers.Default) { model(sites, view) }
        val renderer = DentalRenderer(detailed)
        val moving by lazy { DentalRenderer(model(sites, view, moving = true), fit = detailed) }
        snapshotFlow { Request(viewport.camera, extent, dragging, selection) }.conflate().collect { request ->
            if (request.size.width > 0 && request.size.height > 0) {
                val next = withContext(Dispatchers.Default) {
                    (if (request.dragging) moving else renderer).frame(request)
                }
                if (request.dragging) {
                    preview = next
                } else {
                    frame = next
                    preview = null
                }
            }
        }
    }
    val text = remember { Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Typeface.DEFAULT_BOLD
    } }
    val density = LocalDensity.current
    val current = frame
    val map = current?.map
    val scaleX = extent.width.toFloat() / (map?.width ?: 1)
    val scaleY = extent.height.toFloat() / (map?.height ?: 1)
    val settled by remember(sites, view, viewport) {
        derivedStateOf {
            !dragging && preview == null && frame?.camera == viewport.camera && frame?.size == extent
        }
    }
    fun action(label: String, x: Float, y: Float) = CustomAccessibilityAction(label) {
        viewport.camera = viewport.camera.orbit(x, y)
        true
    }
    val single = view == ViewMode.SINGLE
    val markers = sites.filter { it.markerOnly && it.tooth.fdi in map?.markers.orEmpty() }
    val taps by rememberUpdatedState<(Offset) -> Unit> { tap ->
        if (map != null && !single && settled) {
            val marker = markers.minByOrNull { site ->
                val p = map.centers.getValue(site.tooth.fdi)
                (Offset(p.x * scaleX, p.y * scaleY) - tap).getDistanceSquared()
            }?.takeIf { site ->
                val p = map.centers.getValue(site.tooth.fdi)
                (Offset(p.x * scaleX, p.y * scaleY) - tap).getDistance() <= with(density) { 10.dp.toPx() }
            }
            (marker?.tooth?.fdi ?: map.pick(tap.x / scaleX, tap.y / scaleY))?.let(onSelect)
        }
    }
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Box(
            modifier.clipToBounds().onSizeChanged { extent = it }.testTag("dental-model")
                .semantics {
                    contentDescription = "Illustrative 3D dental model"
                    customActions = listOf(action("Turn left", -.16f, 0f), action("Turn right", .16f, 0f),
                        action("Tilt up", 0f, -.12f), action("Tilt down", 0f, .12f))
                }
                .pointerInput(view, sites) {
                    detectTapGestures { taps(it) }
                }
                .pointerInput(view, sites) {
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = false)
                        try {
                            var total = Offset.Zero
                            do {
                                val event = awaitPointerEvent()
                                val delta = event.calculatePan()
                                val multi = event.changes.count { it.pressed } > 1
                                total += delta
                                if (multi || total.getDistance() > viewConfiguration.touchSlop) dragging = true
                                if (dragging) {
                                    val dx = delta.x / size.width.coerceAtLeast(1)
                                    val dy = delta.y / size.height.coerceAtLeast(1)
                                    viewport.camera = if (multi) {
                                        val pivot = event.calculateCentroid(useCurrent = false)
                                            .takeIf { it.isSpecified } ?: size.center.toOffset()
                                        viewport.camera.move(event.calculateZoom(), dx, dy,
                                            pivot.x / size.width.coerceAtLeast(1) - .5f,
                                            pivot.y / size.height.coerceAtLeast(1) - .5f)
                                    } else viewport.camera.orbit(dx, dy)
                                    event.changes.forEach { it.consume() }
                                }
                            } while (event.changes.any { it.pressed })
                        } finally {
                            dragging = false
                        }
                    }
                },
            contentAlignment = Alignment.Center,
        ) {
            if (current == null || map == null) {
                CircularProgressIndicator(Modifier.size(32.dp), color = BrandGold)
                return@Box
            }
            if (single && sites.single().gap) {
                Text("This position is recorded as missing or extracted.", color = Color.White,
                    modifier = Modifier.padding(horizontal = 20.dp))
                return@Box
            }
            Canvas(Modifier.fillMaxSize().testTag(if (settled) "model-ready" else "model-moving")) {
                val displayed = preview ?: current
                drawImage(displayed.image, dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt()),
                    filterQuality = FilterQuality.Low)
                if (!single) {
                    val drawMap = displayed.map
                    val drawScaleX = size.width / drawMap.width
                    val drawScaleY = size.height / drawMap.height
                    for (site in sites) {
                        val id = site.tooth.fdi
                        if (!site.gap && site.marks.isEmpty() && id !in selection) continue
                        val p = drawMap.centers.getValue(id)
                        val pt = Offset(p.x * drawScaleX, p.y * drawScaleY)
                        if (site.markerOnly && id !in drawMap.markers) continue
                        if (!site.markerOnly && drawMap.pick(p.x, p.y) != id) continue
                        val selected = id in selection
                        val mark = site.marks.firstOrNull { it.flagged } ?: site.marks.firstOrNull()
                        val label = when {
                            selected -> id.toString()
                            site.gap -> "×"
                            mark != null -> mark.condition.code + when {
                                mark.flagged -> "!"
                                site.marks.size > 1 -> "+"
                                mark.completed -> "✓"
                                else -> ""
                            }
                            else -> continue
                        }
                        text.textSize = (if (site.gap && !selected) 18.dp else 11.dp).toPx()
                        val w = max(10.dp.toPx(), text.measureText(label) * .5f + 4.dp.toPx())
                        val h = 10.dp.toPx()
                        val fill = if (selected) BrandGold else mark?.condition?.ink() ?: BrandInk
                        val edge = if (site.marks.any { it.flagged }) Color(0xFFFF7777) else Color.White
                        val radius = androidx.compose.ui.geometry.CornerRadius(h)
                        val pad = 1.dp.toPx()
                        drawRoundRect(edge, pt - Offset(w + pad, h + pad),
                            androidx.compose.ui.geometry.Size(2 * (w + pad), 2 * (h + pad)), radius)
                        drawRoundRect(fill, pt - Offset(w, h), androidx.compose.ui.geometry.Size(2 * w, 2 * h), radius)
                        text.color = (if (selected) BrandInk else Color.White).toArgb()
                        drawIntoCanvas {
                            it.nativeCanvas.drawText(label, pt.x, pt.y - (text.ascent() + text.descent()) / 2, text)
                        }
                    }
                }
            }
            // Offer accessible targets from the same settled projection used for touch picking.
            if (!settled) return@Box
            sites.forEach { site ->
                val id = site.tooth.fdi
                val p = map.centers.getValue(id)
                val x = p.x * scaleX
                val y = p.y * scaleY
                if (x in 0f..extent.width.toFloat() && y in 0f..extent.height.toFloat()) {
                    Box(Modifier.align(Alignment.TopStart).offset {
                        IntOffset(x.roundToInt() - 24.dp.roundToPx(), y.roundToInt() - 24.dp.roundToPx())
                    }.size(48.dp).testTag("model-tooth-$id").semantics {
                        selected = id in ids
                        contentDescription = "FDI $id, ${site.tooth.name}"
                        stateDescription = site.description
                        if (!single) {
                            role = Role.Button
                            onClick("Select tooth") { onSelect(id); true }
                        }
                    })
                }
            }
        }
    }
}
