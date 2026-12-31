package com.emreaydindev.itudiary.data

import kotlin.time.Instant
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atTime
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime

/** Class times and deadlines are Istanbul times wherever the phone is. */
val ITU_ZONE: TimeZone = TimeZone.of("Europe/Istanbul")

fun Instant.inIstanbul(): LocalDateTime = toLocalDateTime(ITU_ZONE)
fun LocalDateTime.istanbulInstant(): Instant = toInstant(ITU_ZONE)
fun LocalDate.atMinute(minute: Int): LocalDateTime = atTime(LocalTime(minute / 60, minute % 60))
fun LocalTime.minuteOfDay(): Int = hour * 60 + minute

/** 510 -> "08:30" */
fun clockText(minute: Int): String =
    "${(minute / 60).toString().padStart(2, '0')}:${(minute % 60).toString().padStart(2, '0')}"
