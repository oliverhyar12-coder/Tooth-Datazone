package com.datazone.tooth.presentation.chart

import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.*
import com.datazone.tooth.R
import com.datazone.tooth.domain.chart.*
import com.datazone.tooth.presentation.components.*
import kotlin.math.*

/** Both hit testing and drawing use the same chart-space coordinates. */
internal data class Position(val tooth: Tooth, val center: Offset, val angle: Float, val scale: Float) {
    val sx = if (tooth.right) -1f else 1f
    val sy = if (tooth.upper) 1f else -1f
    val normal = Math.toRadians(angle.toDouble()).let { Offset(sx * sin(it).toFloat(), -sy * cos(it).toFloat()) }
    val label = center + normal * (37f * scale)
}

private data class Point(val x: Int, val y: Int, val degrees: Int)
private val permanentArc = listOf(
    Point(27, 55, 3), Point(79, 61, 12), Point(129, 78, 26), Point(173, 105, 39),
    Point(210, 142, 54), Point(238, 189, 66), Point(255, 242, 79), Point(262, 298, 87),
)
private val primaryArc = listOf(
    Point(34, 78, 6), Point(99, 93, 22), Point(156, 128, 43), Point(197, 184, 65), Point(218, 254, 79),
)
private val innerArc = listOf(
    Point(24, 151, 6), Point(71, 159, 18), Point(113, 181, 38), Point(147, 218, 58), Point(165, 266, 77),
)

internal fun positions(mode: Dentition) = mode.teeth.map { tooth ->
    val (arc, scale) = when {
        mode == Dentition.PRIMARY -> primaryArc to 1.27f
        tooth.primary -> innerArc to .87f
        else -> permanentArc to 1f
    }
    val p = arc[tooth.position - 1]
    val x = 320f + if (tooth.right) -p.x else p.x
    val y = if (tooth.upper) p.y.toFloat() else 660f - p.y
    Position(tooth, Offset(x, y), p.degrees.toFloat(), scale)
}

internal fun List<Position>.hit(point: Offset): Int? {
    val target = minByOrNull { min((it.center - point).getDistance(), (it.label - point).getDistance()) }
    return target?.takeIf {
        (it.center - point).getDistance() <= 32f * it.scale || (it.label - point).getDistance() < 21f
    }?.tooth?.fdi
}

@Stable
internal class ChartViewport {
    var zoom by mutableFloatStateOf(1f)
        private set
    var pan by mutableStateOf(Offset.Zero)
        private set
    fun update(factor: Float, delta: Offset = Offset.Zero) {
        val next = (zoom * factor).coerceIn(1f, 4f)
        val shift = pan * (next / zoom) + delta
        zoom = next
        val extra = next - 1f
        pan = Offset(shift.x.coerceIn(-320f * extra, 320f * extra), shift.y.coerceIn(-330f * extra, 330f * extra))
    }
    fun reset() {
        pan = Offset.Zero
        zoom = 1f
    }
}

@Composable
internal fun ZoomControls(viewport: ChartViewport) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        IconButton({ viewport.update(.8f) }, enabled = viewport.zoom > 1f) {
            Glyph(R.drawable.ic_zoom_out, description = "Zoom out")
        }
        Text("${(viewport.zoom * 100).roundToInt()}%", style = type.labelMedium)
        IconButton({ viewport.update(1.25f) }, enabled = viewport.zoom < 4f) {
            Glyph(R.drawable.ic_zoom_in, description = "Zoom in")
        }
        IconButton(viewport::reset) {
            Glyph(R.drawable.ic_scan, description = "Fit chart")
        }
    }
}

private val origin = Offset(320f, 330f)

@Composable
internal fun Odontogram(
    chart: Chart,
    selection: Selection,
    viewport: ChartViewport,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val mode = chart.exam.dentition
    val layout = remember(mode) { positions(mode) }
    val palette = colors
    val text = remember { Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Typeface.DEFAULT_BOLD
    } }
    val markings = remember(chart) { chart.byTooth.mapValues { it.value.mapNotNull(Revision::finding) } }
    val callback by rememberUpdatedState(onSelect)
    val density = LocalDensity.current
    val extent = remember { mutableStateOf(IntSize.Zero) }
    val fit = min(extent.value.width / 640f, extent.value.height / 660f)
    val currentFit by rememberUpdatedState(fit)
    val transform = rememberTransformableState { factor, delta, _ ->
        if (currentFit > 0f) viewport.update(factor, delta / currentFit)
    }
    val labelSize = if (fit > 0) (12f * density.density / fit).coerceIn(16f, 23f) else 16f
    // FDI left/right stays fixed regardless of system language direction.
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Box(
            modifier.clipToBounds().testTag("odontogram-${chart.exam.id}")
                .onSizeChanged { extent.value = it }
                .transformable(state = transform, canPan = { viewport.zoom > 1f })
                .pointerInput(mode, viewport) {
                    detectTapGestures { tap ->
                        if (currentFit <= 0f) return@detectTapGestures
                        val local = ((tap - size.center.toOffset()) / currentFit - viewport.pan) / viewport.zoom + origin
                        layout.hit(local)?.let(callback)
                    }
                },
        ) {
            if (fit <= 0f) return@Box
            val scale = fit * viewport.zoom
            val chartCenter = extent.value.center.toOffset() + viewport.pan * fit
            val selectedStrength = layout.map { slot ->
                animateFloatAsState(
                    if (slot.tooth.fdi in selection.ids) 1f else 0f, tween(140), label = "Tooth selection",
                )
            }
            Canvas(Modifier.fillMaxSize()) {
                translate(chartCenter.x, chartCenter.y) {
                    scale(scale, scale, Offset.Zero) {
                        translate(-origin.x, -origin.y) {
                            for (arc in layout.groupBy { it.tooth.primary to it.tooth.upper }.values) {
                                val line = Path()
                                arc.sortedBy { it.center.x }.forEachIndexed { i, slot ->
                                    if (i == 0) line.moveTo(slot.center.x, slot.center.y)
                                    else line.lineTo(slot.center.x, slot.center.y)
                                }
                                drawPath(line, palette.surfaceVariant, style = Stroke(
                                    54f * arc.first().scale, cap = StrokeCap.Round, join = StrokeJoin.Round,
                                ))
                            }
                            val rule = palette.outlineVariant
                            drawLine(rule, Offset(90f,330f), Offset(550f,330f), 1.5f,
                                pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 7f)))
                            drawLine(rule, Offset(320f,310f), Offset(320f,350f), 2f)
                            caption("UPPER", Offset(320f,274f), text, palette.onSurfaceVariant, labelSize)
                            caption("LOWER", Offset(320f,386f), text, palette.onSurfaceVariant, labelSize)
                            layout.forEachIndexed { i, slot ->
                                drawPosition(slot, markings[slot.tooth.fdi].orEmpty(), selectedStrength[i].value,
                                    text, labelSize, palette.primary, palette.onPrimary, palette.onSurface)
                            }
                        }
                    }
                }
            }
            // Individually focusable accessibility nodes follow the panned and scaled crowns.
            layout.forEach { slot ->
                val id = slot.tooth.fdi
                val center = chartCenter + (slot.center - origin) * scale
                val minTarget = with(density) { 48.dp.toPx() }
                val edge = max(minTarget, slot.scale * scale * 46f)
                if (center.x in 0f..extent.value.width.toFloat() && center.y in 0f..extent.value.height.toFloat()) {
                    val findings = markings[id].orEmpty()
                    Box(Modifier.offset { IntOffset((center.x - edge / 2).roundToInt(), (center.y - edge / 2).roundToInt()) }
                        .size(with(density) { edge.toDp() }).testTag("tooth-$id").semantics {
                            role = Role.Button
                            selected = id in selection.ids
                            contentDescription = "FDI $id, " + slot.tooth.name
                            stateDescription = findings.joinToString { it.type.label + " " + it.label + " " + it.site +
                                if (it.attention) ", flagged" else "" }.ifEmpty { "Unassessed" }
                            onClick("Select tooth") { callback(id); true }
                        })
                }
            }
        }
    }
}

private fun DrawScope.caption(value: String, point: Offset, paint: Paint, ink: Color, size: Float) {
    paint.color = ink.toArgb()
    paint.textSize = size
    val baseline = point.y - (paint.ascent() + paint.descent()) / 2
    drawIntoCanvas { it.nativeCanvas.drawText(value, point.x, baseline, paint) }
}

private fun DrawScope.drawPosition(
    slot: Position, findings: List<Finding>, selected: Float, text: Paint, font: Float,
    accent: Color, onAccent: Color, ink: Color,
) {
    if (selected > 0f) {
        drawCircle(accent.copy(alpha = .16f * selected), 29f * slot.scale, slot.center)
        drawCircle(accent.copy(alpha = selected), (25f + 2f * selected) * slot.scale, slot.center, style = Stroke(3f))
        drawRoundRect(accent.copy(alpha = selected), slot.label - Offset(17f, 13f),
            androidx.compose.ui.geometry.Size(34f,26f), CornerRadius(8f))
    }
    translate(slot.center.x, slot.center.y) {
        scale(slot.sx * slot.scale, slot.sy * slot.scale, Offset.Zero) {
            rotate(slot.angle, Offset.Zero) { drawCrown(slot.tooth, findings) }
        }
    }
    caption(slot.tooth.fdi.toString(), slot.label, text, if (selected > .5f) onAccent else ink, font)
    if (findings.isEmpty()) return
    val first = findings.first()
    val code = first.condition.code + if (findings.size > 1) "+" else ""
    val pt = slot.center - slot.normal * (23f * slot.scale)
    val width = if (code.length > 2) 36f else 28f
    drawRoundRect(first.condition.ink(), pt - Offset(width / 2, 10f),
        androidx.compose.ui.geometry.Size(width, 20f), CornerRadius(6f))
    caption(code, pt, text, Color.White, max(14f, font * .8f))
    if (findings.any { it.type == RecordType.COMPLETED }) {
        val tick = slot.center + Offset(-15f, 13f) * slot.scale
        drawCircle(Color(0xFF154D87), 9f, tick)
        drawLine(Color.White, tick + Offset(-4f,0f), tick + Offset(-1f,3f), 2.5f, StrokeCap.Round)
        drawLine(Color.White, tick + Offset(-1f,3f), tick + Offset(4f,-3f), 2.5f, StrokeCap.Round)
    }
    if (findings.any { it.attention }) {
        val badge = slot.center + Offset(16f, -16f) * slot.scale
        drawCircle(Color(0xFFA01E32), 10f, badge)
        caption("!", badge, text, Color.White, 16f)
    }
}
