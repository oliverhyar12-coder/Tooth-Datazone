package com.datazone.tooth.presentation.chart.model3d

import kotlin.math.*

internal data class Camera(
    val yaw: Float = 0f, val pitch: Float = 0f, val zoom: Float = 1f, val x: Float = 0f, val y: Float = 0f,
) {
    fun orbit(horizontal: Float, vertical: Float) = copy(
        yaw = (yaw + horizontal * 180f) % 360f,
        pitch = (pitch + vertical * 180f).coerceIn(-90f, 90f),
    )

    fun move(
        factor: Float, dx: Float = 0f, dy: Float = 0f, pivotX: Float = 0f, pivotY: Float = 0f,
    ): Camera {
        val next = (zoom * factor).coerceIn(1f, 4f)
        if (next == 1f) return Camera(yaw, pitch)
        val limit = (next - 1f) * .5f
        // Keep the point under the fingers in place as magnification changes.
        val ratio = next / zoom
        return copy(zoom = next, x = (pivotX + (x - pivotX) * ratio + dx).coerceIn(-limit, limit),
            y = (pivotY + (y - pivotY) * ratio + dy).coerceIn(-limit, limit))
    }
}

/** FDI lookup is from the visible pixel, including after rotation, overlap and magnification. */
internal class PickingMap(
    val width: Int, val height: Int, val ids: ByteArray, val centers: Map<Int, Vec>, val markers: Set<Int>,
) {
    fun pick(x: Float, y: Float): Int? {
        if (x < 0 || y < 0 || x >= width || y >= height) return null
        return ids[y.toInt() * width + x.toInt()].toInt().takeIf { it != 0 }
    }
}

private class Rotation(camera: Camera) {
    val c = cos(radians(camera.yaw))
    val s = sin(radians(camera.yaw))
    val u = cos(radians(camera.pitch))
    val v = sin(radians(camera.pitch))
}

/**
 * On-demand orthographic rasterizer. No native surface or separate window can outlive the chart.
 * Project once per vertex, then interpolate RGB and depth in screen space. Scratch buffers belong
 * to one render worker. Only the finished bitmap and its immutable pick map reach Compose.
 */
internal class DentalRenderer(
    private val model: Model,
    private val fit: Model = model,
) {
    private val stride = 6
    private val vertices = FloatArray((model.meshes.maxOfOrNull { it.points.size } ?: 0) * stride)
    private var depth = FloatArray(0)
    var pixels = IntArray(0)
        private set
    private var width = 0
    private var height = 0

    fun render(camera: Camera, w: Int, h: Int, selected: Set<Int>): PickingMap {
        require(w > 0 && h > 0)
        width = w
        height = h
        val count = w * h
        if (depth.size < count) {
            depth = FloatArray(count)
            pixels = IntArray(count)
        }
        depth.fill(Float.NEGATIVE_INFINITY, 0, count)
        pixels.fill(0, 0, count)
        val ids = ByteArray(count)
        val rotation = Rotation(camera)
        with(rotation) {
            val mid = fit.center
            val span = fit.span
            val horizontal = abs(c) * span.x + abs(s) * span.z
            val vertical = abs(u) * span.y + abs(v) * (abs(s) * span.x + abs(c) * span.z)
            val scale = .95f * camera.zoom * min(w / horizontal.coerceAtLeast(1f), h / vertical.coerceAtLeast(1f))
            val cx = w * (.5f + camera.x)
            val cy = h * (.5f + camera.y)
            for (mesh in model.meshes) {
                val gum = mesh.fdi == 0
                for (i in mesh.points.indices) {
                    val p = mesh.points[i]
                    val x = p.x - mid.x
                    val y = p.y - mid.y
                    val z = p.z - mid.z
                    val rotatedZ = c * z - s * x
                    val offset = i * stride
                    vertices[offset] = cx + scale * (c * x + s * z)
                    vertices[offset + 1] = cy - scale * (u * y - v * rotatedZ)
                    vertices[offset + 2] = v * y + u * rotatedZ

                    val n = mesh.normals[i]
                    val nx = c * n.x + s * n.z
                    val rz = c * n.z - s * n.x
                    val ny = u * n.y - v * rz
                    val nz = v * n.y + u * rz
                    val light = (-.36f * nx + .48f * ny + .80f * nz).coerceAtLeast(0f)
                    val rim = (1f - abs(nz)).coerceIn(0f, 1f)
                    val shade = .50f + .41f * light + .115f * max(0f, nz) + .09f * rim * rim
                    val reflection = (-.19f * nx + .25f * ny + .949f * nz).coerceIn(0f, 1f)
                    val r2 = reflection * reflection
                    val r4 = r2 * r2
                    val r8 = r4 * r4
                    val r16 = r8 * r8
                    val spec = r16 * r16 * (if (gum) 24f else 48f)
                    val fill = max(0f, nx * .55f - ny * .65f + nz * .38f)
                    val color = mesh.colors[i]
                    vertices[offset + 3] = (((color shr 16) and 255) * shade + spec + 10f * fill).coerceAtMost(255f)
                    vertices[offset + 4] = (((color shr 8) and 255) * shade + spec + 17f * fill).coerceAtMost(255f)
                    vertices[offset + 5] = ((color and 255) * shade + spec + 29f * fill + 7f * rim).coerceAtMost(255f)
                }
                val indices = mesh.indices
                var j = 0
                while (j < indices.size) {
                    triangle(indices[j] * stride, indices[j + 1] * stride, indices[j + 2] * stride, mesh.fdi.toByte(), ids)
                    j += 3
                }
            }
            if (selected.isNotEmpty()) outline(selected, ids)
            val centers = model.anchors.mapValues { (_, anchor) ->
                val p = anchor - mid
                val z = c * p.z - s * p.x
                Vec(cx + (c * p.x + s * p.z) * scale, cy - (u * p.y - v * z) * scale, v * p.y + u * z)
            }
            // A hidden socket must never steal a tap from a nearer tooth or the back of the arch.
            val markers = centers.filter { (_, p) ->
                p.x >= 0f && p.x < w && p.y >= 0f && p.y < h &&
                    p.z >= depth[p.y.toInt() * w + p.x.toInt()]
            }.keys
            return PickingMap(w, h, ids, centers, markers)
        }
    }

    private fun outline(selected: Set<Int>, ids: ByteArray) {
        val mask = BooleanArray(86)
        selected.forEach { mask[it] = true }
        val d = (min(width, height) / 220).coerceIn(1, 5)
        for (y in d until height - d) {
            for (i in y * width + d until (y + 1) * width - d) {
                val id = ids[i]
                if (mask[id.toInt()] && (ids[i - d] != id || ids[i + d] != id ||
                        ids[i - width * d] != id || ids[i + width * d] != id)) {
                    pixels[i] = 0xFFFFCB52.toInt()
                }
            }
        }
    }

    private fun triangle(a: Int, b: Int, c: Int, id: Byte, ids: ByteArray) {
        val p = vertices
        val x = p[a]
        val y = p[a + 1]
        val bx = p[b] - x
        val by = p[b + 1] - y
        val cx = p[c] - x
        val cy = p[c + 1] - y
        val det = bx * cy - by * cx
        if (abs(det) < .00001f) return
        val left = max(0, minOf(x, p[b], p[c]).toInt())
        val right = min(width - 1, maxOf(x, p[b], p[c]).toInt())
        val top = max(0, minOf(y, p[b + 1], p[c + 1]).toInt())
        val bottom = min(height - 1, maxOf(y, p[b + 1], p[c + 1]).toInt())
        if (left > right || top > bottom) return
        val du = cy / det
        val dv = -by / det
        val rowU = -cx / det
        val rowV = bx / det
        val dx = left + .5f - x
        val z = p[a + 2]
        val dz1 = p[b + 2] - z
        val dz2 = p[c + 2] - z
        for (row in top..bottom) {
            val dy = row + .5f - y
            var u = dx * du + dy * rowU
            var v = dx * dv + dy * rowV
            var i = row * width + left
            for (col in left..right) {
                if (u >= -.00001f && v >= -.00001f && u + v <= 1.00001f) {
                    val here = z + dz1 * u + dz2 * v
                    if (here > depth[i]) {
                        depth[i] = here
                        ids[i] = id
                        val k = 1f - u - v
                        val red = (k * p[a + 3] + u * p[b + 3] + v * p[c + 3]).toInt()
                        val green = (k * p[a + 4] + u * p[b + 4] + v * p[c + 4]).toInt()
                        val blue = (k * p[a + 5] + u * p[b + 5] + v * p[c + 5]).toInt()
                        pixels[i] = -0x1000000 or (red shl 16) or (green shl 8) or blue
                    }
                }
                u += du
                v += dv
                i++
            }
        }
    }
}
