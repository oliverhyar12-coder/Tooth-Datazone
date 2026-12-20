package com.datazone.tooth.domain

import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test

class PatientValidationTest {
    private val patient = PatientInfo("Jamie Sample", "2000-03-10", phone = "2025550100")
    private val date = LocalDate.of(2026, 3, 10)

    @Test fun ageIsDerivedAndChangesOnTheBirthday() {
        assertEquals(25, patient.ageOn(date.minusDays(1)))
        assertEquals(26, patient.ageOn(date))
        assertEquals(0, patient.copy(birthDate = date.toString()).ageOn(date))
        assertNull(patient.copy(birthDate = "bad date").ageOn(date))
        assertNull(patient.copy(birthDate = "2026-03-11").ageOn(date))
    }

    @Test fun medicalDetailsAndEmailAreOptionalAndValidatedIfEntered() {
        assertEquals(BloodType.UNKNOWN, patient.bloodType)
        assertTrue(patient.errors(date).isEmpty())
        listOf("missing", "abc@.com", "ab..c@test.org", "abc@host", "@example.com", "a@b..com", "a b@c.org").forEach {
            assertTrue(Field.EMAIL in patient.copy(email = it).errors(date))
        }
        assertTrue(patient.copy(email = "name+work@example.org").errors(date).isEmpty())
        val long = "a".repeat(4001)
        assertEquals(
            setOf(Field.ALLERGIES, Field.CHRONIC, Field.MEDICATIONS, Field.SURGERIES, Field.HISTORY),
            patient.copy(allergies = long, chronicDiseases = long, medications = long, surgeries = long, medicalHistory = long).errors(date).keys,
        )
    }
}
