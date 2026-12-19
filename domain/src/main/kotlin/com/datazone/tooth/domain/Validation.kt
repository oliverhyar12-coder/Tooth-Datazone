package com.datazone.tooth.domain

import java.time.LocalDate
import java.time.format.DateTimeParseException

private fun nameError(input: String): String? = when {
    input.trim().length !in 2..120 || input.none(Char::isLetter) ->
        "Enter a name with 2 to 120 characters."
    else -> null
}

private fun phoneError(input: String): String? = when {
    input.length > 32 || input.digits().length !in 7..15 ||
        !input.trim().matches(Regex("\\+?[0-9() .-]+")) ->
        "Enter a phone number with 7 to 15 digits."
    else -> null
}

fun birthDateError(input: String, today: LocalDate = LocalDate.now()): String? {
    val date = try {
        LocalDate.parse(input.trim())
    } catch (_: DateTimeParseException) {
        return "Use a real date in YYYY-MM-DD format."
    }
    return when {
        date > today -> "Date of birth cannot be in the future."
        date < today.minusYears(130) -> "Check the year of birth."
        else -> null
    }
}

enum class Field { NAME, DENTIST, PHONE, ADDRESS, DOB, EMERGENCY, NOTES }

fun Clinic.errors(): Map<Field, String> = buildMap {
    nameError(name)?.let { put(Field.NAME, it) }
    nameError(dentist)?.let { put(Field.DENTIST, it) }
    phoneError(phone)?.let { put(Field.PHONE, it) }
    if (address.trim().length !in 2..300) put(Field.ADDRESS, "Enter a clinic address (2 to 300 characters).")
}

fun PatientInfo.errors(today: LocalDate = LocalDate.now()): Map<Field, String> = buildMap {
    nameError(name)?.let { put(Field.NAME, it) }
    birthDateError(birthDate, today)?.let { put(Field.DOB, it) }
    phoneError(phone)?.let { put(Field.PHONE, it) }
    if (address.length > 300) put(Field.ADDRESS, "Use up to 300 characters.")
    if (emergencyContact.length > 160) put(Field.EMERGENCY, "Use up to 160 characters.")
    if (notes.length > 4000) put(Field.NOTES, "Use up to 4,000 characters.")
}

fun pinError(pin: String, confirm: String): String? = when {
    pin.length !in 6..12 || pin != pin.digits() -> "Use 6 to 12 digits."
    pin.toSet().size == 1 || pin in "01234567890123456789" || pin in "98765432109876543210" ->
        "Choose a less predictable PIN."
    pin != confirm -> "The PINs don’t match."
    else -> null
}
