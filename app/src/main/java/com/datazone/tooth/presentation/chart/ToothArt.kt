package com.datazone.tooth.presentation.chart

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.graphics.vector.PathParser
import com.datazone.tooth.domain.chart.*

internal fun Condition.ink(): Color = when (this) {
    Condition.HEALTHY -> Color(0xFF007765)
    Condition.CARIES, Condition.FRACTURE -> Color(0xFFBD3648)
    Condition.MISSING, Condition.EXTRACTED -> Color(0xFF49586C)
    Condition.FILLING, Condition.CROWN, Condition.ROOT_CANAL, Condition.SEALANT -> Color(0xFF2266B8)
    Condition.IMPLANT, Condition.BRIDGE -> Color(0xFF7554AC)
    else -> Color(0xFFA14E12)
}

private fun vector(d: String) = PathParser().parsePathString(d).toPath()

// Occlusal view. Local -X is mesial and -Y is facial, before quadrant reflection.
// The outline, ridges and fissures share one normalized coordinate system.
private class Anatomy(outline: String, ridges: String, fissures: String) {
    val outline = vector(outline)
    val ridges = vector(ridges)
    val fissures = vector(fissures)
}

private val incisor = Anatomy(
    "M-20,-8 Q-20,-15 -13,-15 Q0,-17 14,-14 Q22,-12 20,-5 C18,5 9,15 2,17 C-7,18 -20,6 -20,-8Z",
    "M-17,-9 Q-4,-14 16,-9 M-14,-5 Q-9,3 -6,7 Q0,11 7,7 Q12,2 15,-5",
    "M-14,-6 Q0,-10 14,-5 M-6,9 Q0,5 6,9",
)
private val canine = Anatomy(
    "M-20,-2 Q-19,-12 -6,-19 Q0,-23 7,-18 Q22,-9 20,0 Q18,11 5,19 Q0,23 -6,19 Q-20,10 -20,-2Z",
    "M-15,-4 Q-10,-11 -3,-15 Q0,-17 4,-14 L15,-4 M-14,1 Q-10,9 -6,10 M13,1 Q9,9 6,10",
    "M-14,-1 L-2,-10 Q0,-12 3,-10 L14,-1 M0,-8 L0,6 M-7,11 Q0,5 7,11",
)
private val premolar = Anatomy(
    "M-18,-9 Q-17,-18 -3,-21 Q5,-22 15,-16 Q21,-11 18,3 Q17,15 7,20 Q-2,23 -13,17 Q-21,11 -18,-9Z",
    "M-13,-9 Q-6,-18 4,-16 Q13,-14 14,-8 M-13,7 Q-6,17 3,16 Q13,14 14,6 M-6,-6 L0,-12 L6,-6",
    "M-11,-4 L-8,0 L-11,5 M-8,0 Q0,2 8,0 L12,-5 M8,0 L11,4 M-2,2 L-4,6",
)
private val maxillaryMolar = Anatomy(
    "M-22,-8 Q-22,-19 -12,-21 Q-5,-23 0,-20 Q12,-23 19,-16 Q24,-10 20,-1 L18,10 Q15,21 5,20 Q0,19 -5,22 Q-15,24 -20,16 Q-24,11 -22,-8Z",
    "M-18,-7 Q-17,-19 -6,-16 L-4,-10 M5,-15 Q14,-18 16,-9 L10,-5 M-17,6 Q-17,18 -7,17 L-4,10 M6,15 Q15,14 14,5 M-10,7 L10,-9",
    "M-15,-5 L-10,-3 L-6,2 L0,-2 L-2,-14 M0,-2 L7,-5 L12,-3 M-4,14 L0,7 L8,3 L14,6 M0,7 L5,11 M-11,-3 L-14,1",
)
private val mandibularMolar = Anatomy(
    "M-23,-7 Q-22,-18 -12,-19 Q-7,-21 -3,-17 Q6,-22 13,-16 Q22,-15 23,-4 Q26,5 18,11 Q13,21 2,17 Q-10,22 -18,15 Q-25,10 -23,-7Z",
    "M-18,-6 Q-17,-15 -10,-14 L-7,-9 M1,-11 Q7,-17 12,-9 M15,-7 Q22,-4 18,3 M-17,6 Q-13,15 -6,12 M4,12 Q12,15 15,7",
    "M-17,-3 L-12,1 L-6,-2 L-4,-13 M-6,-2 L1,2 L9,-2 L11,-11 M9,-2 L15,2 L18,0 M1,2 L0,13 M-12,1 L-14,6",
)
private val fourCusps = Anatomy(
    "M-21,-8 Q-20,-20 -10,-20 Q-4,-21 1,-18 Q9,-21 16,-17 Q23,-12 20,0 Q23,15 13,18 Q6,21 0,18 Q-12,22 -18,15 Q-23,9 -21,-8Z",
    "M-16,-6 Q-15,-16 -7,-15 M6,-14 Q16,-16 16,-6 M-16,6 Q-13,16 -5,13 M5,13 Q15,16 16,6",
    "M-16,-3 L-11,1 L-15,5 M-11,1 L0,0 L-1,-14 M0,0 L1,14 M0,0 L11,-1 L15,-5 M11,-1 L15,4",
)

private val zones = mapOf(
    Face.M to vector("M-30,-30 L-8,-8 L-8,8 L-30,30Z"),
    Face.D to vector("M30,-30 L8,-8 L8,8 L30,30Z"),
    Face.B to vector("M-30,-30 L30,-30 L8,-8 L-8,-8Z"),
    Face.L to vector("M-30,30 L-8,8 L8,8 L30,30Z"),
    Face.O to vector("M-8,-8 H8 V8 H-8Z"),
)

private fun Face.zone(): Path = zones.getValue(when (this) {
    Face.P -> Face.L
    Face.I -> Face.O
    else -> this
})

private fun Tooth.art() = when {
    position < 3 -> incisor
    position == 3 -> canine
    !molar -> premolar
    upper -> maxillaryMolar
    kind == ToothKind.FIRST_MOLAR && !primary || primary && position == 5 -> mandibularMolar
    else -> fourCusps
}

private val enamel = Brush.radialGradient(
    listOf(Color.White, Color(0xFFEDF5FA), Color(0xFFC0D1DD)), Offset(-4f, -6f), 31f,
)
private val contour = Color(0xFF547289)
private val groove = Color(0xFF8199AA)
private val roundStroke = Stroke(1.35f, cap = StrokeCap.Round, join = StrokeJoin.Round)

internal fun DrawScope.drawCrown(tooth: Tooth, findings: List<Finding>, selectedFaces: Set<Face> = emptySet()) {
    val art = tooth.art()
    val absent = findings.any { it.condition == Condition.MISSING || it.condition == Condition.EXTRACTED }
    val width = when {
        tooth.position == 2 -> .77f
        tooth.position == 1 && !tooth.upper -> .76f
        tooth.position == 1 -> 1.04f
        tooth.position == 3 -> .91f
        tooth.molar -> 1.04f
        else -> .96f
    }
    scale(width, if (tooth.anterior && tooth.position < 3) .88f else 1f, Offset.Zero) {
        drawPath(art.outline, enamel, alpha = if (absent) .56f else 1f)
        drawPath(art.ridges, Color.White, style = Stroke(2.8f, cap = StrokeCap.Round))
        drawPath(art.fissures, groove, style = roundStroke)
        clipPath(art.outline) {
            for (finding in findings) {
                val ink = finding.condition.ink()
                if (finding.faces.isEmpty()) drawPath(art.outline, ink.copy(alpha = .32f))
                else finding.faces.forEach { drawPath(it.zone(), ink.copy(alpha = .85f)) }
            }
            selectedFaces.forEach { drawPath(it.zone(), Color(0xCC008879)) }
        }
        val edge = findings.firstOrNull()?.condition?.ink() ?: contour
        drawPath(art.outline, edge, style = Stroke(if (findings.isEmpty()) 1.55f else 2.55f))
        if (absent) {
            drawLine(edge, Offset(-15f,-15f), Offset(15f,15f), 3.2f, StrokeCap.Round)
            drawLine(edge, Offset(-15f,15f), Offset(15f,-15f), 3.2f, StrokeCap.Round)
        }
    }
}

// Buccal elevation for orientation. Roots are schematic, not a representation of a patient's roots.
private val singleRoot = vector("M-12,3 Q-10,-24 -2,-41 Q2,-51 5,-40 Q11,-24 11,3Z")
private val twoRoots = vector("M-18,4 C-17,-12 -23,-36 -15,-40 C-11,-40 -14,-22 -3,-10 Q1,-6 5,-13 C12,-23 11,-39 16,-39 Q21,-38 17,3Z")
private val palatalRoot = vector("M-9,0 Q-6,-25 3,-41 Q8,-46 8,-37 L10,0Z")
private val incisalFront = vector("M-12,0 Q0,-5 12,0 Q16,15 15,25 Q12,29 -14,27 Q-17,21 -12,0Z")
private val pointedFront = vector("M-12,0 Q0,-6 12,0 Q17,10 14,21 L1,30 Q-2,31 -14,21 Q-17,9 -12,0Z")
private val posteriorFront = vector("M-18,0 Q-1,-4 17,0 Q25,12 21,21 Q17,29 8,23 Q-1,30 -10,23 Q-24,30 -23,15 Q-22,5 -18,0Z")

@Composable
internal fun ToothElevation(tooth: Tooth, modifier: Modifier) {
    Canvas(modifier) {
        val s = minOf(size.width / 52f, size.height / 84f)
        translate(center.x, center.y + if (tooth.upper) s * 7f else -s * 7f) {
            scale(if (tooth.right) -s else s, if (tooth.upper) s else -s, Offset.Zero) {
                fun paint(path: Path, fill: Color) {
                    drawPath(path, fill)
                    drawPath(path, contour, style = roundStroke)
                }
                if (tooth.upper && tooth.molar) paint(palatalRoot, Color(0xFFCBDCE5))
                paint(if (tooth.molar) twoRoots else singleRoot, Color(0xFFE1EBF1))
                scale(if (!tooth.anterior && !tooth.molar) .68f else 1f, 1f, Offset.Zero) {
                    val crown = when {
                        tooth.position < 3 -> incisalFront
                        tooth.position == 3 -> pointedFront
                        else -> posteriorFront
                    }
                    paint(crown, Color(0xFFF6FCFF))
                    if (!tooth.anterior) {
                        drawLine(groove, Offset(-10f,23f), Offset(-7f,14f), 1.3f)
                        drawLine(groove, Offset(8f,23f), Offset(7f,15f), 1.3f)
                    }
                    drawLine(Color(0xFFD4E4EE), Offset(-8f,4f), Offset(-10f,17f), 2.6f, StrokeCap.Round)
                }
            }
        }
    }
}
