package com.datazone.tooth.presentation.chart.model3d

import androidx.compose.ui.graphics.toArgb
import com.datazone.tooth.domain.chart.*
import com.datazone.tooth.presentation.chart.ink
import kotlin.math.*

internal fun rounded(t: Float, exponent: Float) = sign(t) * abs(t).pow(exponent)
private fun bell(t: Float) = exp(-t * t)

/** Local axes follow distal, facial and biting directions before reflection into the quadrant. */
internal class ToothMesh(
    private val site: Site,
    private val detail: Boolean,
    private val moving: Boolean,
    private val handedness: Float,
    private val place: (Vec) -> Vec,
) {
    private val tooth = site.tooth
    private val size = tooth.shape()
    private val id = tooth.fdi
    private val sides = when {
        moving -> if (detail) 32 else 16
        detail -> 64
        else -> 28
    }
    private val canine = tooth.kind == ToothKind.CANINE
    private val fiveCusps = tooth.molar && !tooth.upper &&
        tooth.kind == if (tooth.primary) ToothKind.SECOND_MOLAR else ToothKind.FIRST_MOLAR
    private val rotation = radians(when {
        site.has(Condition.MESIAL_OUT) -> -24f
        site.has(Condition.DISTAL_OUT) -> 24f
        else -> 0f
    })
    private val c = cos(rotation)
    private val s = sin(rotation)
    private val distal = when {
        site.has(Condition.DISTAL_TILT) -> .19f
        site.has(Condition.MESIAL_TILT) -> -.19f
        else -> 0f
    }
    private val facial = when {
        site.has(Condition.FACIAL_TILT) -> .28f
        site.has(Condition.INNER_TILT) -> -.28f
        else -> 0f
    }

    private fun vertex(x: Float, z: Float, h: Float): Vec {
        val u = x * size.width * .5f
        val v = z * size.depth * .5f
        return place(Vec(c * u - s * v + h * distal, h, c * v + s * u + h * facial))
    }

    fun meshes() = buildList {
        if (site.gap || site.buried && !detail) return@buildList
        if (site.implant) add(implant())
        else if (detail && !site.has(Condition.BRIDGE)) addAll(roots())
        if (site.crown) add(crown())
        else if (site.retained) add(stump())
    }

    // Render the same anatomical face codes and palette as the 2D chart.
    private val visible = site.marks.filter { it.condition.axis == null &&
        it.condition != Condition.MISSING && it.condition != Condition.EXTRACTED && it.condition != Condition.IMPLANT }
    private val tint = tooth.faces.associateWith { face ->
        (visible.lastOrNull { face in it.faces } ?: visible.lastOrNull { it.faces.isEmpty() })
            ?.condition?.ink()?.toArgb()
    }

    private fun crown(): Mesh {
        val sideSteps = if (moving) 6 else if (detail) 24 else 10
        val capSteps = if (moving) 7 else if (detail) 22 else 11
        val squareness = when {
            tooth.molar -> .65f
            tooth.anterior && !canine -> .79f
            else -> .93f
        }
        return surface(id, sideSteps + capSteps + 3, sides, handedness) { ring, angle ->
            // Close the cervical end, including for a pontic or implant without a natural root.
            val row = (ring - 2).coerceAtLeast(0)
            val t = (row.toFloat() / sideSteps).coerceAtMost(1f)
            val cap = ((row - sideSteps).toFloat() / capSteps).coerceAtLeast(0f)
            val radius = when (ring) {
                0 -> .001f
                1 -> .9f
                else -> cos(cap * 1.569f)
            }
            val u = rounded(cos(angle), squareness) * radius
            val v = rounded(sin(angle), squareness) * radius
            val cervical = (1f - t).pow(3)
            val edge = t.pow(4)
            val bulge = sin(t * PI.toFloat())
            val anterior = tooth.anterior
            val fullness = if (tooth.primary) 1.13f else 1f
            val wx = when {
                anterior && !canine -> .66f + .32f * sin(t * 1.52f) + .02f * bulge
                canine -> .73f + .27f * sin(t * 2.3f) - .14f * edge
                else -> .89f - .13f * cervical + .11f * fullness * bulge - .025f * edge
            }
            val wz = when {
                anterior -> .87f + .11f * fullness * sin(t * 5.1f) - (if (canine) .47f else .61f) * t * t
                else -> .92f - .08f * cervical + .08f * fullness * bulge - .07f * edge
            }
            var x = u * wx
            var z = v * wz
            var h = if (ring < 2) -.025f else t
            var groove = 0f
            if (anterior) {
                // A broad, slightly curved incisal edge, lingual fossa and cervical cingulum.
                val ridge = if (canine) .24f else .075f
                h -= edge * (ridge * abs(u + .09f).pow(if (canine) 1.35f else 4f) + .033f * v * v)
                h += .018f * sin(cap * 1.57f)
                z += .27f * t + .12f * bulge - .16f * x * x * t
                if (v < 0) z += .17f * bell((t - .58f) * 5f) * (1f - u * u)
                if (v > 0) z -= .028f * bell((abs(u) - .49f) * 9f) * bulge
                if (canine) z += .09f * bell(u * 3f) * bulge
            } else {
                val molar = tooth.molar
                if (molar && tooth.upper) {
                    x -= .115f * v
                    z *= 1f - .15f * max(0f, u) * max(0f, -v)
                }
                val fissure = v + .079f * sin(u * 6f) + .04f * sin(u * 13f)
                val cross = if (fiveCusps && v > 0) abs(u + .04f) - .33f else u - .13f * sin(5f * v)
                val centre = bell(fissure * 11f) * bell(u * 1.4f)
                val lateral = if (molar) bell(cross * 10f) * bell(v * 1.2f) else
                    bell((abs(u) - .62f) * 19f) * bell(v * 4f)
                groove = (centre + lateral).coerceAtMost(1f) * edge
                // Rounded marginal ridges surround the cusp slopes and central fissure.
                val peak = if (fiveCusps && v > 0) .31f else .45f
                val cusp = if (molar) bell((abs(cross) - peak) * 2.9f) else bell(u * 1.75f)
                val slope = bell((abs(v) - .55f) * 3.25f)
                val height = if (!molar && v < 0 && !tooth.upper && tooth.position == 4) .10f else .185f
                h += edge * (-.20f + .073f * (1f - (1f - cap).pow(3)) +
                    height * slope * (.22f + .78f * cusp) - .043f * groove +
                    .06f * bell((abs(u) - .78f) * 7f))
                if (molar) z *= 1f - .055f * bell(cross * 10f) * t * t
            }
            val face = when {
                cap > 0 || (!anterior && t > .96f) -> tooth.edge
                abs(u) > abs(v) -> if (u > 0) Face.D else Face.M
                else -> if (v > 0) Face.B else tooth.inner
            }
            val enamel = blend(0xD7BD99, if (tooth.primary) 0xFCFCFF else 0xFFF9ED, .26f + t * 1.28f)
            val contact = .28f * abs(u).pow(5) * (1f - cap) + .42f * groove + (if (detail) 0f else .32f * cervical)
            val base = blend(enamel, 0x543F35, contact)
            vertex(x, z, h * size.height) to (tint[face]?.let { blend(base, it, .76f) } ?: base)
        }
    }

    private fun roots(): List<Mesh> {
        val roots = when {
            tooth.molar && tooth.upper -> listOf(-.49f to .42f, .49f to .39f, 0f to -.51f)
            tooth.molar -> listOf(-.53f to 0f, .53f to 0f)
            tooth.upper && tooth.kind == ToothKind.FIRST_PREMOLAR -> listOf(0f to -.49f, 0f to .49f)
            else -> listOf(0f to 0f)
        }
        return roots.mapIndexed { index, (x, z) ->
            val length = size.root * if (index == 1) .92f else 1f
            val split = if (tooth.primary) .12f else .24f
            val spread = if (tooth.primary) 1.83f else 1.42f
            val steps = if (moving) 14 else 32
            surface(id, steps + 1, if (moving) 16 else 32, -handedness) { row, a ->
                val t = row.toFloat() / steps
                val branch = ((t - split) / (1f - split)).coerceAtLeast(0f)
                val f = (1 - t * t).pow(.53f) * (1 - .29f * t) + .001f
                val trunk = (1 - t / split).coerceAtLeast(0f)
                val w = if (roots.size == 1) .67f else if (x == 0f) .66f else .43f
                val d = if (z == 0f) .82f else .42f
                // All branches emerge from one neck within the crown's cervical rim.
                val neck = when {
                    canine -> .69f
                    tooth.anterior -> .62f
                    else -> .71f
                }
                val divergence = .67f * (1f - trunk) + (spread - .67f) * sin(branch * 1.78f)
                val u = x * divergence + .16f * t.pow(3) + cos(a) * (w + (neck - w) * trunk) * f
                val v = z * divergence + sin(a) * (d + (.79f - d) * trunk) * f
                val shade = blend(0xE9D6B8, 0xBC956E, .48f * t + .24f * sin(t * 3.14f))
                vertex(u, v, .22f - length * t) to shade
            }
        }
    }

    private fun stump() = surface(id, 6, sides, handedness) { row, a ->
        val radius = if (row < 4) .76f else if (row == 4) .68f else .001f
        vertex(radius * cos(a), radius * sin(a), min(4, row) * .45f) to 0xBB855C
    }

    private fun implant(): Mesh {
        val steps = if (moving) 48 else 100
        return surface(id, steps + 1, if (moving) 16 else 32, -handedness) { row, a ->
            val t = row.toFloat() / steps
            val radius = when {
                row == 0 || row == steps -> .001f
                t < .24f -> 1.55f + t * 2.1f
                else -> (2.15f + .26f * cos(t * 92f - a)) * (1f - .27f * t)
            }
            vertex(2f * radius * cos(a) / size.width, 2f * radius * sin(a) / size.depth, 4.5f - 16f * t) to 0xAB9BC9
        }
    }
}
