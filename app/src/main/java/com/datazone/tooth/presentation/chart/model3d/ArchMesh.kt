package com.datazone.tooth.presentation.chart.model3d

import com.datazone.tooth.domain.chart.Tooth
import kotlin.math.*

private val Tooth.side get() = if (right) -1f else 1f
private val Tooth.jaw get() = if (upper) 1f else -1f
private data class Slot(val site: Site, val x: Float, val z: Float, val angle: Float)

// Walk outwards from the midline along the tangent of each contact. The two sides are mirrors.
private fun slots(sites: List<Site>): List<Slot> {
    val halfArches = sites.groupBy { it.tooth.right }
    return halfArches.values.flatMap { row ->
        val sample = row.first().tooth
        val angles = when {
            sample.primary -> listOf(8, 29, 54, 73, 83)
            sample.upper -> listOf(6, 24, 48, 65, 74, 80, 85, 88)
            else -> listOf(6, 22, 43, 60, 71, 78, 84, 88)
        }
        var x = 0f
        var z = 0f
        row.sortedBy { it.tooth.position }.map { site ->
            val tooth = site.tooth
            val angle = radians(angles[tooth.position - 1].toFloat())
            val radius = tooth.shape().width * .5f + .11f
            val dx = cos(angle) * radius
            val dz = sin(angle) * radius
            val slot = Slot(site, tooth.side * (x + dx), z - dz, angle * tooth.side)
            x += dx * 2f
            z -= dz * 2f
            slot
        }
    }.sortedBy { it.angle }
}

private fun gum(slots: List<Slot>, moving: Boolean, place: (Vec) -> Vec): Mesh {
    val steps = if (moving) 4 else 10
    val last = slots.lastIndex
    val jaw = slots.first().site.tooth.jaw
    val primary = slots.first().site.tooth.primary
    val height = if (primary) 3.6f else 4.8f
    // Smooth centreline through all sites, including missing ones. Round off each distal end.
    fun sample(i: Int, value: (Slot) -> Float): Float = when {
        i < 0 -> 2 * value(slots.first()) - value(slots[1])
        i > last -> 2 * value(slots.last()) - value(slots[last - 1])
        else -> value(slots[i])
    }
    return surface(0, steps * (last + 2) + 1, if (moving) 16 else 32, jaw) { row, a ->
        val at = row.toFloat() / steps - 1f
        val i = floor(at).toInt().coerceIn(0, last - 1)
        val t = (at - i).coerceIn(0f, 1f)
        fun interpolate(value: (Slot) -> Float): Float {
            val p = sample(i - 1, value)
            val q = sample(i, value)
            val r = sample(i + 1, value)
            val s = sample(i + 2, value)
            return q + .5f * t * ((r - p) + t * ((2 * p - 5 * q + 4 * r - s) + t * (3 * (q - r) + s - p)))
        }
        val angle = interpolate { it.angle }
        val extension = at - at.coerceIn(0f, last.toFloat())
        val end = sqrt(1.00001f - extension * extension)
        val taper = extension * interpolate { it.site.tooth.shape().width * .89f }
        val scallop = (cos(at * 2f * PI.toFloat()) + 1f) * .5f
        val radius = interpolate { it.site.tooth.shape().depth * .59f } + scallop * .48f
        val z = end * radius * rounded(cos(a), .72f)
        val h = end * (height - scallop * .72f) * rounded(sin(a), .71f) - height + 2.2f
        val x = interpolate { it.x } + sin(angle) * z + cos(angle) * taper
        val depth = interpolate { it.z } + cos(angle) * z - sin(angle) * taper
        val tone = blend(0xA94852, 0xF6A6A1, .46f + .26f * scallop + .2f * sin(a))
        place(Vec(x, h, depth)) to blend(tone, 0x863642, max(0f, sin(a)).pow(8) * .36f)
    }
}

/** An open-book view exposes both biting surfaces. Mixed charts show one generation at a time. */
internal fun model(sites: List<Site>, view: ViewMode, moving: Boolean = false): Model {
    require(sites.isNotEmpty())
    val meshes = mutableListOf<Mesh>()
    val anchors = mutableMapOf<Int, Vec>()
    val single = view == ViewMode.SINGLE
    for ((upper, arch) in sites.groupBy { it.tooth.upper }) {
        val jaw = if (upper) 1f else -1f
        val slots = slots(arch)
        val angle = radians(if (view == ViewMode.BOTH) 29f else 63f)
        val archCos = cos(angle)
        val archSin = sin(angle)
        val rear = slots.minOf { it.z } - 5.5f
        val base = if (arch.first().tooth.primary) 8.2f else 10.3f
        fun place(p: Vec): Vec {
            if (single) return Vec(p.x, -jaw * p.y, p.z)
            val dz = p.z - rear
            val dy = base - p.y
            return Vec(p.x, jaw * (dy * archCos + dz * archSin + 1f), dz * archCos - dy * archSin)
        }
        if (!single) meshes.add(gum(slots, moving, ::place))
        for (slot in slots) {
            val tooth = slot.site.tooth
            val c = cos(slot.angle)
            val s = sin(slot.angle)
            fun map(p: Vec): Vec {
                val x = tooth.side * p.x
                if (single) return place(Vec(x, p.y, p.z))
                return place(Vec(slot.x + c * x + s * p.z, p.y, slot.z - s * x + c * p.z))
            }
            meshes += ToothMesh(slot.site, single, moving, tooth.side * jaw, ::map).meshes()
            anchors[tooth.fdi] = map(Vec(0f, tooth.shape().height * .68f, 0f))
        }
    }
    // Include anchors so an empty socket still has a selectable position.
    var low = anchors.values.first()
    var high = low
    fun include(p: Vec) {
        low = Vec(min(low.x, p.x), min(low.y, p.y), min(low.z, p.z))
        high = Vec(max(high.x, p.x), max(high.y, p.y), max(high.z, p.z))
    }
    anchors.values.forEach(::include)
    meshes.forEach { it.points.forEach(::include) }
    return Model(meshes, anchors, (low + high) * .5f, high - low)
}
