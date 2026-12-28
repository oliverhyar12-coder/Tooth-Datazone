package com.datazone.tooth.domain.chart

import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test

class ChartTest {
    private val date = LocalDate.of(2025, 5, 10)
    private val exam = Exam(9, 3, date, Dentition.MIXED, 1, "", 0, 0, emptyList())
    private val chart = Chart(exam, emptyList())
    private val cavity = Finding(Condition.CARIES, setOf(Face.M, Face.O))

    @Test fun allFDINumbersAreValidOnlyInTheirDentition() {
        val permanent = setOf(
            18,17,16,15,14,13,12,11,21,22,23,24,25,26,27,28,
            48,47,46,45,44,43,42,41,31,32,33,34,35,36,37,38,
        )
        val primary = setOf(55,54,53,52,51,61,62,63,64,65,85,84,83,82,81,71,72,73,74,75)
        assertEquals(52, Tooth.all.size)
        for (id in -10..120) {
            assertEquals(id in permanent, Dentition.PERMANENT.contains(id))
            assertEquals(id in primary, Dentition.PRIMARY.contains(id))
            assertEquals(id in primary || id in permanent, Dentition.MIXED.contains(id))
            assertEquals(id in primary || id in permanent, Tooth.from(id) != null)
        }
        assertEquals("Upper right first premolar", Tooth.require(14).name)
        assertEquals("Upper right primary first molar", Tooth.require(54).name)
        assertEquals("Lower left primary canine", Tooth.require(73).name)
        assertEquals("Lower right third molar", Tooth.require(48).name)
        assertThrows(IllegalArgumentException::class.java) { Tooth.require(89) }
    }

    @Test fun everyToothUsesTheApplicableInnerAndBitingSurfaces() {
        for (tooth in Tooth.all) {
            val upper = tooth.fdi in 11..28 || tooth.fdi in 51..65
            val anterior = tooth.fdi % 10 <= 3
            val valid = setOf(Face.M, Face.D, Face.B, if (upper) Face.P else Face.L,
                if (anterior) Face.I else Face.O)
            assertEquals(valid, tooth.faces.toSet())
            for (face in Face.entries) {
                val finding = Finding(Condition.CARIES, setOf(face))
                val input = listOf(Change(tooth.fdi, finding))
                if (face in valid) validateChanges(chart, input)
                else assertThrows(InvalidChart::class.java) { validateChanges(chart, input) }
            }
        }
    }

    @Test fun mixedSelectionUsesCommonFacesAndKeepsTheLastFocusedTooth() {
        val mode = Dentition.MIXED
        val one = Selection().tap(11, mode).tap(55, mode)
        assertEquals(setOf(55), one.ids)
        val both = one.toggleMultiple().tap(41, mode)
        assertEquals(listOf(Face.M, Face.D, Face.B), both.commonFaces)
        assertEquals(41, both.focused)
        assertEquals(setOf(41), both.toggleMultiple().ids)
        assertEquals(setOf(55), both.tap(41, mode).ids)
        assertThrows(IllegalArgumentException::class.java) { one.tap(81, Dentition.PERMANENT) }
    }

    @Test fun recordedProceduresAndObservationsAreExplicit() {
        for (condition in Condition.entries) {
            val observed = Finding(condition, notes = "Test finding")
            validateChanges(chart, listOf(Change(16, observed)))
            val completed = listOf(Change(16, observed.copy(type = RecordType.COMPLETED)))
            if (condition.canRecordProcedure) validateChanges(chart, completed)
            else assertThrows(InvalidChart::class.java) { validateChanges(chart, completed) }
        }
        assertThrows(InvalidChart::class.java) { validateChanges(chart, listOf(Change(16, Finding(Condition.OTHER)))) }
        assertThrows(InvalidChart::class.java) {
            validateChanges(chart, listOf(Change(16, Finding(Condition.IMPLANT, setOf(Face.O)))))
        }
    }

    @Test fun bulkDraftDoesNotMutateSavedFindingsAndRejectsConflicts() {
        val first = ChartDraft(chart).add(setOf(16,55), cavity)
        val second = first.add(setOf(16), Finding(Condition.FILLING, setOf(Face.D)))
        assertEquals(3, second.shown.current.size)
        assertEquals(2, first.shown.current.size)
        assertTrue(chart.current.isEmpty())
        assertEquals(2, second.revise(-3, ChangeKind.INVALIDATE, null, "").shown.current.size)
        listOf(Condition.HEALTHY, Condition.MISSING, Condition.IMPLANT, Condition.CARIES).forEach {
            assertThrows(InvalidChart::class.java) { second.add(setOf(16), Finding(it)) }
        }
        assertThrows(InvalidChart::class.java) { first.add(setOf(26, 11), cavity) }
        assertThrows(InvalidChart::class.java) { ChartDraft(chart.copy(exam = exam.copy(dentition = Dentition.PRIMARY)))
            .add(setOf(11), cavity) }
    }

    @Test fun correctionsPreserveOriginalAndRequireAnExplanation() {
        val prior = Revision(4, Change(16, cavity), 10)
        val base = ChartDraft(chart.copy(revisions = listOf(prior)))
        assertThrows(InvalidChart::class.java) { base.revise(4, ChangeKind.INVALIDATE, null, " ") }
        val edit = base.revise(4, ChangeKind.CORRECT, cavity.copy(faces = setOf(Face.D)), "Wrong surface")
        assertEquals(prior, edit.shown.revisions.first())
        assertEquals(setOf(Face.D), edit.shown.current.single().finding!!.faces)
        assertTrue(base.revise(4, ChangeKind.INVALIDATE, null, "Entered in error").shown.current.isEmpty())
        assertEquals(prior, base.shown.current.single())
        assertThrows(ChartConflict::class.java) { edit.revise(4, ChangeKind.EDIT, cavity, "") }
    }

    @Test fun crownPositionIsAnObservationAndOppositeDirectionsCannotCoexist() {
        val positions = Condition.entries.filter { it.axis != null }
        assertEquals(6, positions.size)
        for (condition in positions) {
            val draft = ChartDraft(chart).add(setOf(11, 55), Finding(condition))
            assertThrows(InvalidChart::class.java) {
                draft.add(setOf(21), Finding(condition, type = RecordType.COMPLETED))
            }
            val opposite = positions.single { it.axis == condition.axis && it != condition }
            for (other in listOf(condition, opposite, Condition.MISSING, Condition.EXTRACTED, Condition.RETAINED_ROOT)) {
                assertThrows(InvalidChart::class.java) { draft.add(setOf(11), Finding(other)) }
            }
        }
        val linked = ChartDraft(chart).add(setOf(11), Finding(Condition.MESIAL_TILT))
            .add(setOf(11), Finding(Condition.INNER_TILT)).add(setOf(11), Finding(Condition.DISTAL_OUT))
            .add(setOf(11), Finding(Condition.CARIES))
        assertEquals(4, linked.shown.byTooth[11]!!.size)
    }

    @Test fun datesRespectBirthAndToday() {
        assertNull(examDateError(date, date, date))
        assertNotNull(examDateError(date.minusDays(1), date, date))
        assertNotNull(examDateError(date.plusDays(1), date, date))
    }
}
