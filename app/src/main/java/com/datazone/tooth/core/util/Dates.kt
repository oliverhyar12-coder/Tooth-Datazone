package com.datazone.tooth.core.util

import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

fun LocalDate.display(): String = format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM))
fun LocalDate.longDisplay(): String = format(DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL))
fun String.displayDate(): String = runCatching { LocalDate.parse(this).display() }.getOrDefault("Check date")

fun Long.displayTimestamp(): String = java.time.Instant.ofEpochMilli(this)
    .atZone(java.time.ZoneId.systemDefault())
    .format(DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT))
