package com.datazone.tooth.domain

import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test

class DomainTest {
    private val date = LocalDate.of(2025, 5, 1)

    @Test fun patientValidationRejectsInvalidDatesAndMissingContactDetails() {
        assertEquals(setOf(Field.NAME, Field.PHONE, Field.DOB), PatientInfo().errors(date).keys)
        assertNotNull(birthDateError("2023-02-29", date))
        assertNotNull(birthDateError("2025-05-02", date))
        assertNull(birthDateError("2024-02-29", date))
        val patient = PatientInfo("Example One", "2001-01-01", phone = "+1 (202) 555-0101")
        assertTrue(patient.errors(date).isEmpty())
        assertTrue(Field.PHONE in patient.copy(phone = "call 1234567").errors(date))
        assertTrue(Field.NOTES in patient.copy(notes = "x".repeat(4001)).errors(date))
        assertEquals("TD-000007", patientNumber(7))
    }

    @Test fun clinicRequiresAllFields() {
        assertEquals(4, Clinic().errors().size)
        assertTrue(Clinic("Sample Clinic", "Example One", "202-555-0100", "Example Street").errors().isEmpty())
    }

    @Test fun newPinRejectsObviousSequencesAndMistypedConfirmation() {
        listOf("1", "abcdef", "123456", "999999", "1234567890123").forEach {
            assertNotNull(pinError(it, it))
        }
        assertNotNull(pinError("752941", "752940"))
        assertNull(pinError("752941", "752941"))
    }

    @Test fun lockoutEscalatesAndUsesMonotonicTimeWithinOneBoot() {
        val now = DeviceTime(1_000_000, 200_000, 3)
        var attempts = Attempts()
        repeat(4) { attempts = attempts.failed(now) }
        assertEquals(0L, attempts.remainingMillis(now))
        attempts = attempts.failed(now)
        assertEquals(30_000L, attempts.remainingMillis(now.copy(wall = 9_000_000)))
        assertEquals(0L, attempts.remainingMillis(now.copy(elapsed = 230_000)))
        assertEquals(20_000L, attempts.remainingMillis(DeviceTime(1_010_000, 10, 4)))
        repeat(12) { attempts = attempts.failed(now) }
        assertEquals(900_000L, attempts.remainingMillis(now))
    }

    @Test fun interactionResetsTimerButCannotReopenExpiredSession() {
        val timer = IdleTimer(0L)
        assertTrue(timer.touch(59_900L, 1))
        assertEquals(60_000L, timer.remaining(59_900L, 1))
        assertFalse(timer.touch(119_900L, 1))
        assertEquals(0L, timer.remaining(125_000L, 1))
    }
}
