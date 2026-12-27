package com.datazone.tooth.presentation.chart.model3d

import com.datazone.tooth.domain.chart.*
import kotlin.math.*

/** Input to the renderer. Do not retain patient identifiers, notes or previous revisions here. */
internal data class Mark(val condition: Condition, val faces: Set<Face>, val completed: Boolean, val flagged: Boolean)

internal data class Site(val tooth: Tooth, val marks: List<Mark>) {
    fun has(condition: Condition) = marks.any { it.condition == condition }
    val implant = has(Condition.IMPLANT)
    val gap = (has(Condition.MISSING) || has(Condition.EXTRACTED)) && !implant && !has(Condition.BRIDGE)
    val buried = has(Condition.UNERUPTED) || has(Condition.IMPACTED)
    val retained = has(Condition.RETAINED_ROOT)
    val markerOnly = gap || buried
    val crown = !gap && !retained && (!implant || has(Condition.CROWN) || has(Condition.BRIDGE))
    val description = marks.joinToString { mark ->
        val type = if (mark.completed) RecordType.COMPLETED else RecordType.OBSERVED
        type.label + " " + mark.condition.labelFor(type) +
            if (mark.faces.isEmpty()) "" else " " + mark.faces.joinToString(" · ")
    }.ifEmpty { "Unassessed" } + if (marks.any { it.flagged }) ", flagged" else ""
}

internal enum class ViewMode(val title: String) { BOTH("Both"), UPPER("Upper"), LOWER("Lower"), SINGLE("Tooth") }

internal fun Chart.sites(primary: Boolean, view: ViewMode, focused: Int?): List<Site> =
    exam.dentition.teeth.filter {
        when (view) {
            ViewMode.SINGLE -> it.fdi == focused
            ViewMode.BOTH -> it.primary == primary
            ViewMode.UPPER -> it.primary == primary && it.upper
            ViewMode.LOWER -> it.primary == primary && !it.upper
        }
    }.map { tooth ->
        Site(tooth, byTooth[tooth.fdi].orEmpty().mapNotNull { revision ->
            revision.finding?.let { Mark(it.condition, it.faces, it.type == RecordType.COMPLETED, it.attention) }
        })
    }

internal data class Vec(val x: Float, val y: Float, val z: Float) {
    operator fun plus(b: Vec) = Vec(x + b.x, y + b.y, z + b.z)
    operator fun minus(b: Vec) = Vec(x - b.x, y - b.y, z - b.z)
    operator fun times(k: Float) = Vec(x * k, y * k, z * k)
    fun cross(b: Vec) = Vec(y * b.z - z * b.y, z * b.x - x * b.z, x * b.y - y * b.x)
    fun unit() = this * (1f / sqrt(x * x + y * y + z * z).coerceAtLeast(.000001f))
}

internal class Mesh(
    val fdi: Int, val points: Array<Vec>, val normals: Array<Vec>, val colors: IntArray, val indices: IntArray,
)

internal class Model(val meshes: List<Mesh>, val anchors: Map<Int, Vec>, val center: Vec, val span: Vec)

/** Join adjacent rings, sharing vertices for continuous normals across the seam. */
internal fun surface(
    id: Int, rows: Int, sides: Int, winding: Float, point: (row: Int, angle: Float) -> Pair<Vec, Int>,
): Mesh {
    val count = sides * rows
    val colors = IntArray(count)
    val points = Array(count) { i ->
        val sample = point(i / sides, (i % sides) * (2f * PI.toFloat() / sides))
        colors[i] = sample.second
        sample.first
    }
    val indices = IntArray((rows - 1) * sides * 6)
    fun next(i: Int) = if (i % sides == sides - 1) i - sides + 1 else i + 1
    val normals = Array(count) { i ->
        val before = if (i % sides == 0) i + sides - 1 else i - 1
        val around = points[next(i)] - points[before]
        val along = points[if (i + sides < count) i + sides else i] - points[if (i >= sides) i - sides else i]
        if (i + sides < count) {
            val j = i * 6
            indices[j] = i
            indices[j + 1] = next(i)
            indices[j + 2] = i + sides
            indices[j + 3] = next(i)
            indices[j + 4] = next(i) + sides
            indices[j + 5] = i + sides
        }
        around.cross(along).unit() * winding
    }
    return Mesh(id, points, normals, colors, indices)
}

internal fun blend(from: Int, to: Int, weight: Float): Int {
    val k = weight.coerceIn(0f, 1f)
    fun channel(shift: Int) = (((from shr shift) and 255) * (1 - k) + ((to shr shift) and 255) * k).roundToInt()
    return (channel(16) shl 16) or (channel(8) shl 8) or channel(0)
}

internal fun radians(degrees: Float) = degrees * (PI.toFloat() / 180f)

internal data class Shape(val width: Float, val depth: Float, val height: Float, val root: Float)

// Relative mesiodistal width, facial depth, crown and root lengths. Schematic templates only.
internal fun Tooth.shape(): Shape = when {
    primary && upper -> upperPrimary
    primary -> lowerPrimary
    upper -> upperPermanent
    else -> lowerPermanent
}[position - 1]

private val upperPermanent = listOf(
    Shape(8.6f, 7.2f, 10.5f, 13f), Shape(6.7f, 6.4f, 9f, 13f), Shape(7.6f, 8.2f, 10.1f, 17f),
    Shape(7.2f, 9.4f, 8.6f, 14f), Shape(7f, 9.1f, 8f, 14f), Shape(10.5f, 11.4f, 7.8f, 13f),
    Shape(10f, 11f, 7.3f, 12f), Shape(8.9f, 10.1f, 6.8f, 11f),
)
private val lowerPermanent = listOf(
    Shape(5.4f, 6.1f, 9f, 12f), Shape(5.9f, 6.4f, 9.5f, 13f), Shape(6.9f, 7.6f, 10.3f, 16f),
    Shape(7f, 7.7f, 8.5f, 14f), Shape(7.1f, 8.2f, 8.2f, 14f), Shape(11.1f, 10.4f, 7.8f, 14f),
    Shape(10.6f, 10.1f, 7.4f, 13f), Shape(9.8f, 9.5f, 7f, 12f),
)
private val upperPrimary = listOf(
    Shape(6.6f, 5.2f, 6f, 10f), Shape(5.2f, 5f, 5.6f, 11f), Shape(6.8f, 7f, 7.1f, 13f),
    Shape(7.3f, 8.6f, 5.4f, 10f), Shape(8.8f, 9.9f, 5.8f, 11f),
)
private val lowerPrimary = listOf(
    Shape(4.3f, 4f, 5.6f, 9f), Shape(4.9f, 4.6f, 5.9f, 10f), Shape(5.7f, 5.4f, 6.9f, 12f),
    Shape(7.9f, 7.2f, 5.6f, 10f), Shape(9.8f, 8.9f, 5.7f, 11f),
)
