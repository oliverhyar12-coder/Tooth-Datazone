package com.datazone.tooth

import com.datazone.tooth.domain.chart.*
import com.datazone.tooth.presentation.chart.model3d.*
import android.graphics.Bitmap
import java.io.File
import java.time.LocalDate
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.junit.Assert.*
import org.junit.Test

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class DentalModelTest {
    private val exam = Exam(1, 7, LocalDate.of(2025, 4, 1), Dentition.MIXED, 1, "", 0, 0, emptyList())
    private val blank = Chart(exam, emptyList())

    @Test fun allPositionsRenderWithCorrectOrientationAndVisibleHitTargets() {
        for (primary in listOf(false, true)) {
            for (view in listOf(ViewMode.BOTH, ViewMode.UPPER, ViewMode.LOWER)) {
                val sites = blank.sites(primary, view, null)
                val expected = (if (primary) 20 else 32) / (if (view == ViewMode.BOTH) 1 else 2)
                assertEquals(expected, sites.size)
                val model = model(sites, view)
                val renderer = DentalRenderer(model)
                val map = renderer.render(Camera(), 720, 780, emptySet())
                for (site in sites) {
                    val tooth = site.tooth
                    val center = map.centers.getValue(tooth.fdi)
                    assertEquals(tooth.right, center.x < 360)
                    if (view == ViewMode.BOTH) assertEquals(tooth.upper, center.y < 390)
                    assertEquals("FDI ${tooth.fdi} in $view", tooth.fdi, map.pick(center.x, center.y))
                }
                assertNull(map.pick(-.5f, 0f))
                assertNull(map.pick(720f, 0f))
                assertNull(map.pick(0f, 780f))
                preview(renderer, map, "$view-$primary")
            }
        }
    }

    @Test fun eachToothCanBeIsolatedAndRotatedThroughAllSides() {
        for (tooth in Tooth.all) {
            val sites = blank.sites(tooth.primary, ViewMode.SINGLE, tooth.fdi)
            val single = model(sites, ViewMode.SINGLE)
            val renderer = DentalRenderer(single)
            for (angle in listOf(0f, 90f, 180f, 270f)) {
                val map = renderer.render(Camera(yaw = angle, pitch = 24f), 128, 160, setOf(tooth.fdi))
                assertEquals(setOf(0, tooth.fdi), map.ids.map { it.toInt() }.toSet())
                assertTrue(renderer.pixels.any { it == 0xFFFFCB52.toInt() })
            }
            if (System.getenv("TDZ_LAYOUT_REVIEW") == "1" && tooth.fdi in listOf(11, 12, 13, 14, 16, 36, 55, 84)) {
                val map = renderer.render(Camera(yaw = 25f, pitch = if (tooth.upper) -35f else 35f), 550, 700, emptySet())
                preview(renderer, map, "tooth-${tooth.fdi}")
            }
        }
    }

    @Test fun activePatientFindingsDriveGeometryAndCorrectionsUndoWithoutChangingOtherTeeth() {
        val before = blank.sites(false, ViewMode.BOTH, null)
        val draft = ChartDraft(blank).add(setOf(16), Finding(Condition.MISSING))
            .add(setOf(21), Finding(Condition.MESIAL_OUT))
            .add(setOf(47), Finding(Condition.CARIES, setOf(Face.O), attention = true))
        val sites = draft.shown.sites(false, ViewMode.BOTH, null)
        val shown = model(sites, ViewMode.BOTH)
        val original = model(before, ViewMode.BOTH)
        fun Model.tooth(id: Int) = meshes.single { it.fdi == id }
        assertFalse(shown.meshes.any { it.fdi == 16 })
        assertTrue(16 in shown.anchors)
        assertFalse(shown.tooth(21).points.contentEquals(original.tooth(21).points))
        assertTrue(shown.tooth(11).points.contentEquals(original.tooth(11).points))
        assertFalse(shown.tooth(47).colors.contentEquals(original.tooth(47).colors))
        assertTrue(sites.single { it.tooth.fdi == 47 }.description.contains("flagged"))
        assertEquals(before, blank.copy(exam = exam.copy(patientId = 8)).sites(false, ViewMode.BOTH, null))
        val replacement = draft.add(setOf(16), Finding(Condition.IMPLANT))
        assertTrue(replacement.shown.sites(false, ViewMode.SINGLE, 16).single().implant)
        val revised = replacement.revise(-2, ChangeKind.EDIT, Finding(Condition.DISTAL_OUT), "")
        val current = revised.shown.sites(false, ViewMode.SINGLE, 21).single()
        assertTrue(current.has(Condition.DISTAL_OUT))
        assertFalse(current.has(Condition.MESIAL_OUT))
        assertEquals(before, ChartDraft(blank).shown.sites(false, ViewMode.BOTH, null))
    }

    @Test fun motionMeshRetainsToothPositionsAndPicking() {
        for (primary in listOf(false, true)) {
            val sites = blank.sites(primary, ViewMode.BOTH, null)
            val detailed = model(sites, ViewMode.BOTH)
            val moving = model(sites, ViewMode.BOTH, moving = true)
            assertTrue(moving.meshes.sumOf { it.indices.size } < detailed.meshes.sumOf { it.indices.size } / 2)
            val stillFrame = DentalRenderer(detailed).render(Camera(), 420, 380, emptySet())
            val motionFrame = DentalRenderer(moving, fit = detailed).render(Camera(), 420, 380, emptySet())
            assertEquals(stillFrame.centers, motionFrame.centers)
            for ((fdi, point) in motionFrame.centers) {
                assertEquals(fdi, motionFrame.pick(point.x, point.y))
            }
        }
    }

    @Test fun hiddenSitesAndReplacementsFollowTheExam() {
        val chart = ChartDraft(blank).add(setOf(18), Finding(Condition.IMPACTED))
            .add(setOf(21), Finding(Condition.MISSING)).add(setOf(11), Finding(Condition.EXTRACTED))
            .add(setOf(11), Finding(Condition.IMPLANT)).add(setOf(45), Finding(Condition.UNERUPTED))
            .add(setOf(36), Finding(Condition.RETAINED_ROOT)).shown
        val sites = chart.sites(false, ViewMode.BOTH, null)
        val renderer = DentalRenderer(model(sites, ViewMode.BOTH))
        val map = renderer.render(Camera(), 512, 512, emptySet())
        for (id in listOf(18, 21, 45)) {
            assertFalse(id.toByte() in map.ids)
            assertTrue(id in map.markers)
        }
        assertTrue(11.toByte() in map.ids)
        assertFalse(sites.single { it.tooth.fdi == 11 }.crown)
        assertFalse(sites.single { it.tooth.fdi == 36 }.crown)
        // Side-on, the visible third molar precisely overlaps its contralateral marker.
        val side = renderer.render(Camera(yaw = -90f), 512, 512, emptySet())
        val covered = side.centers.getValue(18)
        assertEquals(28, side.pick(covered.x, covered.y))
        assertFalse(18 in side.markers)
    }

    @Test fun cameraBoundsPanAndRotationAndResetsAtFit() {
        assertEquals(Camera(zoom = 2f, x = -.25f, y = .125f), Camera().move(2f, pivotX = .25f, pivotY = -.125f))
        val moved = Camera().orbit(.5f, -8f).move(5f, 10f, -10f)
        assertEquals(Camera(90f, -90f, 4f, 1.5f, -1.5f), moved)
        assertEquals(Camera(90f, -90f), moved.move(.01f))
        val model = model(blank.sites(false, ViewMode.BOTH, null), ViewMode.BOTH)
        val renderer = DentalRenderer(model)
        val rotated = renderer.render(Camera().orbit(.11f, -.06f).move(1.3f, .04f, .02f), 560, 580, setOf(11))
        val point = rotated.centers.getValue(11)
        assertEquals(11, rotated.pick(point.x, point.y))
        preview(renderer, rotated, "rotated")
    }

    private fun preview(renderer: DentalRenderer, map: PickingMap, name: String) {
        if (System.getenv("TDZ_LAYOUT_REVIEW") != "1") return
        val file = File("build/layout-review/model-$name.png")
        file.parentFile!!.mkdirs()
        val image = Bitmap.createBitmap(renderer.pixels, map.width, map.height, Bitmap.Config.ARGB_8888)
        file.outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}
