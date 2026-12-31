package com.emreaydindev.itudiary.itu

import com.emreaydindev.itudiary.data.fold
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime

private val DAYS = listOf(
    listOf("pazartesi", "monday"),
    listOf("sali", "tuesday"),
    listOf("carsamba", "wednesday"),
    listOf("persembe", "thursday"),
    listOf("cuma", "friday"),
    listOf("cumartesi", "saturday"),
    listOf("pazar", "sunday"),
)

/** "Salı" or "Tuesday" -> 2 (ISO day number). */
fun parseDay(text: String): Int? {
    val name = fold(text).trim()
    return DAYS.indexOfFirst { name in it }.takeIf { it >= 0 }?.plus(1)
}

private val CLOCK = Regex("""(\d{1,2})[:.]?(\d{2})(?::\d{2})?""")

/** "08:30", "8.30", "0830" or "08:30:00" -> minutes since midnight. */
fun parseClock(text: String): Int? {
    val (hour, minute) = (CLOCK.matchEntire(text.trim()) ?: return null).destructured
    return (hour.toInt() * 60 + minute.toInt()).takeIf { hour.toInt() < 24 && minute.toInt() < 60 }
}

private val ISO_DATE = Regex("""(\d{4})-(\d{2})-(\d{2})(?:[T ](\d{2}):(\d{2}))?""")
private val DOTTED_DATE = Regex("""(\d{1,2})[./](\d{1,2})[./](\d{4})(?:\s+(\d{1,2}):(\d{2}))?""")

/** ISO ("2027-01-05T09:00:00") or Turkish numeric ("05.01.2027 09:00") dates. */
fun parseDateTime(text: String): LocalDateTime? {
    ISO_DATE.find(text)?.destructured?.let { (y, m, d, h, min) -> return dateTime(y, m, d, h, min) }
    DOTTED_DATE.find(text)?.destructured?.let { (d, m, y, h, min) -> return dateTime(y, m, d, h, min) }
    return null
}

private val MONTHS = listOf(
    listOf("ocak", "january"), listOf("subat", "february"), listOf("mart", "march"),
    listOf("nisan", "april"), listOf("mayis", "may"), listOf("haziran", "june"),
    listOf("temmuz", "july"), listOf("agustos", "august"), listOf("eylul", "september"),
    listOf("ekim", "october"), listOf("kasim", "november"), listOf("aralik", "december"),
)
private val NAMED_DATE = Regex("""(\d{1,2})\s+(\p{L}+)\s+(\d{4})(?:\s+(\d{1,2}):(\d{2}))?""")

/** Ninova writes "22 Ekim 2026 11:00". */
fun parseNamedDate(text: String): LocalDateTime? {
    val (d, name, y, h, min) = (NAMED_DATE.find(text) ?: return null).destructured
    val month = MONTHS.indexOfFirst { fold(name) in it }.takeIf { it >= 0 } ?: return null
    return dateTime(y, (month + 1).toString(), d, h, min)
}

private fun dateTime(y: String, m: String, d: String, h: String, min: String): LocalDateTime? = runCatching {
    val date = LocalDate(y.toInt(), m.toInt(), d.toInt())
    LocalDateTime(date.year, m.toInt(), d.toInt(), h.ifEmpty { "0" }.toInt(), min.ifEmpty { "0" }.toInt())
}.getOrNull()
