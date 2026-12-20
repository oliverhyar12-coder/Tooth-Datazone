package com.datazone.tooth

import androidx.compose.ui.geometry.Offset
import com.datazone.tooth.domain.chart.Dentition
import com.datazone.tooth.presentation.chart.ChartViewport
import com.datazone.tooth.presentation.chart.hit
import com.datazone.tooth.presentation.chart.positions
import org.junit.Assert.*
import org.junit.Test

class ChartGeometryTest {
    @Test fun crownAndNumberTargetsFollowFDIOrientationInAllModes() {
        for (mode in Dentition.entries) {
            val layout = positions(mode)
            for (slot in layout) {
                assertEquals(slot.tooth.right, slot.center.x < 320)
                assertEquals(slot.tooth.upper, slot.center.y < 330)
                assertEquals(slot.tooth.fdi, layout.hit(slot.center))
                assertEquals(slot.tooth.fdi, layout.hit(slot.label))
                assertEquals(slot.tooth.fdi, layout.hit(slot.center + Offset(6f, -6f)))
            }
            assertNull(layout.hit(Offset(320f, 330f)))
        }
    }

    @Test fun zoomAndPanStayBoundedAndFitRestoresTheChart() {
        val viewport = ChartViewport()
        viewport.update(8f, Offset(-10_000f, 10_000f))
        assertEquals(4f, viewport.zoom)
        assertEquals(Offset(-960f, 990f), viewport.pan)
        viewport.update(.5f)
        assertEquals(Offset(-320f, 330f), viewport.pan)
        viewport.reset()
        assertEquals(Offset.Zero, viewport.pan)
        assertEquals(1f, viewport.zoom)
    }
}
