package com.datazone.tooth.presentation.chart

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.datazone.tooth.domain.chart.*
import com.datazone.tooth.presentation.components.colors
import com.datazone.tooth.presentation.components.type

@Composable
internal fun FacePicker(selection: Selection, faces: Set<Face>, change: (Set<Face>) -> Unit) {
    val tooth = Tooth.require(selection.ids.first())
    fun toggle(face: Face) = change(if (face in faces) faces - face else faces + face)
    Text(if (selection.ids.size > 1) "Surfaces shared by all selected teeth" else "Surfaces", style = type.labelLarge)
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val showMap = maxWidth >= 400.dp && selection.ids.size == 1
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            if (showMap) SurfaceMap(tooth, faces, ::toggle)
            FlowRow(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                FilterChip(faces.isEmpty(), { change(emptySet()) }, { Text("Whole tooth") })
                selection.commonFaces.forEach { face ->
                    val mixedFacial = face == Face.B && selection.ids.any { Tooth.require(it).anterior } &&
                        selection.ids.any { !Tooth.require(it).anterior }
                    val label = if (mixedFacial) "Facial" else face.labelFor(tooth)
                    FilterChip(face in faces, { toggle(face) }, label = { Text("$face · $label") })
                }
            }
        }
    }
}

/** Enlarge the crown in the same patient-right / patient-left convention as the chart. */
@Composable
private fun SurfaceMap(tooth: Tooth, faces: Set<Face>, toggle: (Face) -> Unit) {
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Box(Modifier.size(168.dp)) {
            Canvas(Modifier.fillMaxSize()) {
                val sx = if (tooth.right) -1 else 1
                val sy = if (tooth.upper) 1 else -1
                val scale = size.width / 49f
                translate(center.x, center.y) {
                    scale(scale * sx, scale * sy, Offset.Zero) { drawCrown(tooth, emptyList(), faces) }
                }
            }
            tooth.faces.forEach { face ->
                val alignment = when (face) {
                    Face.M -> if (tooth.right) Alignment.CenterEnd else Alignment.CenterStart
                    Face.D -> if (tooth.right) Alignment.CenterStart else Alignment.CenterEnd
                    Face.B -> if (tooth.upper) Alignment.TopCenter else Alignment.BottomCenter
                    Face.P, Face.L -> if (tooth.upper) Alignment.BottomCenter else Alignment.TopCenter
                    Face.I, Face.O -> Alignment.Center
                }
                val selected = face in faces
                Box(
                    Modifier.align(alignment).size(48.dp)
                        .semantics { contentDescription = face.labelFor(tooth) }
                        .toggleable(selected, role = Role.Checkbox, onValueChange = { toggle(face) }),
                    contentAlignment = Alignment.Center,
                ) {
                    Box(Modifier.size(29.dp).background(
                        if (selected) colors.primary else colors.surface, CircleShape,
                    ), contentAlignment = Alignment.Center) {
                        Text(face.name, color = if (selected) colors.onPrimary else colors.onSurface, style = type.labelLarge)
                    }
                }
            }
        }
    }
}
