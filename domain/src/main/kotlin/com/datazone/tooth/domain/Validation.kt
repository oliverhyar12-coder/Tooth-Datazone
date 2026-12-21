package com.datazone.tooth.domain

import java.time.LocalDate
import java.time.format.DateTimeParseException

// Keep Unicode letters and normal RTL writing. Reject hidden direction overrides,
// invalid UTF-16, and control characters instead of silently changing a clinical record.
fun String.safeText(multiline: Boolean = false): Boolean {
    var index = 0
    while (index < length) {
        val point = codePointAt(index)
        if (point in 0xD800..0xDFFF || point in 0x202A..0x202E || point in 0x2066..0x2069 ||
            point == 0xFEFF || point == 0x200B || point == 0x2028 || point == 0x2029) return false
        if (Character.isISOControl(point) && !(multiline && (point == 9 || point == 10 || point == 13))) return false
        index += Character.charCount(point)
    }
    return true
}

private const val CONTROL_ERROR = "Remove unsupported or invisible control characters."

private fun nameError(input: String): String? = when {
    !input.safeText() -> CONTROL_ERROR
    input.trim().length !in 2..120 || input.none(Char::isLetter) ->
        "Enter a name with 2 to 120 characters."
    else -> null
}

private fun phoneError(input: String): String? = when {
    !input.safeText() -> CONTROL_ERROR
    input.length > 32 || input.digits().length !in 7..15 ||
        !input.trim().matches(Regex("\\+?[0-9() .-]+")) ->
        "Enter a phone number with 7 to 15 digits."
    else -> null
}

fun birthDateError(input: String, today: LocalDate = LocalDate.now()): String? {
    if (!input.safeText()) return CONTROL_ERROR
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

enum class Field {
    NAME, DENTIST, PHONE, ADDRESS, DOB, EMERGENCY, NOTES, EMAIL,
    ALLERGIES, CHRONIC, MEDICATIONS, SURGERIES, HISTORY, DENTAL, ALERTS,
}

private val emailLocal = Regex("[A-Za-z0-9_+.!#$%&'*=/^{}|~?-]+")
private val emailLabel = Regex("[A-Za-z0-9](?:[A-Za-z0-9-]{0,61}[A-Za-z0-9])?")

private fun validEmail(value: String): Boolean {
    if (value.isEmpty()) return true
    if (value.length > 254 || value.count { it == '@' } != 1) return false
    val (local, domain) = value.split('@')
    val labels = domain.split('.')
    return local.length in 1..64 && emailLocal.matches(local) &&
        !local.startsWith('.') && !local.endsWith('.') && ".." !in local &&
        labels.size >= 2 && labels.all(emailLabel::matches) &&
        labels.last().length >= 2 && labels.last().any(Char::isLetter)
}

fun Clinic.errors(): Map<Field, String> = buildMap {
    nameError(name)?.let { put(Field.NAME, it) }
    nameError(dentist)?.let { put(Field.DENTIST, it) }
    phoneError(phone)?.let { put(Field.PHONE, it) }
    if (!address.safeText(true)) put(Field.ADDRESS, CONTROL_ERROR)
    if (address.trim().length !in 2..300) put(Field.ADDRESS, "Enter a clinic address (2 to 300 characters).")
}

fun PatientInfo.errors(today: LocalDate = LocalDate.now()): Map<Field, String> = buildMap {
    nameError(name)?.let { put(Field.NAME, it) }
    birthDateError(birthDate, today)?.let { put(Field.DOB, it) }
    phoneError(phone)?.let { put(Field.PHONE, it) }
    if (!address.safeText(true)) put(Field.ADDRESS, CONTROL_ERROR)
    if (!emergencyContact.safeText(true)) put(Field.EMERGENCY, CONTROL_ERROR)
    if (!alerts.safeText(true)) put(Field.ALERTS, CONTROL_ERROR)
    if (address.length > 300) put(Field.ADDRESS, "Use up to 300 characters.")
    if (emergencyContact.length > 160) put(Field.EMERGENCY, "Use up to 160 characters.")
    if (!email.safeText() || !validEmail(email.trim())) put(Field.EMAIL, "Enter a valid email address or leave it blank.")
    fun checkLength(field: Field, value: String) {
        if (!value.safeText(true)) put(field, CONTROL_ERROR)
        if (value.length > 4000) put(field, "Use up to 4,000 characters.")
    }
    checkLength(Field.NOTES, notes)
    checkLength(Field.ALLERGIES, allergies)
    checkLength(Field.CHRONIC, chronicDiseases)
    checkLength(Field.MEDICATIONS, medications)
    checkLength(Field.SURGERIES, surgeries)
    checkLength(Field.HISTORY, medicalHistory)
    checkLength(Field.DENTAL, dentalHistory)
    if (alerts.length > 500) put(Field.ALERTS, "Use up to 500 characters.")
}

fun pinError(pin: String, confirm: String): String? = when {
    pin.length !in 6..12 || pin != pin.digits() -> "Use 6 to 12 digits."
    pin.toSet().size == 1 || pin in "01234567890123456789" || pin in "98765432109876543210" ->
        "Choose a less predictable PIN."
    pin != confirm -> "The PINs don’t match."
    else -> null
}
