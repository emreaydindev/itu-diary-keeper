package com.emreaydindev.itudiary.itu.kepler

import com.emreaydindev.itudiary.data.model.ClassSession
import com.emreaydindev.itudiary.itu.ItuException
import com.emreaydindev.itudiary.itu.parseClock
import com.emreaydindev.itudiary.itu.parseDateTime
import com.emreaydindev.itudiary.itu.parseDay
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

// Field names come from the endpoint catalog in AtaTrkgl/itu-sdk (MIT), docs/kepler-api.md.
// The catalog lists names and types but no sample values, so values are read leniently.

data class ScheduledCourse(
    val crn: String,
    val code: String,
    val name: String,
    val sessions: List<ClassSession>,
    val termStart: LocalDate?,
    val termEnd: LocalDate?,
)

data class FinalExam(
    val crn: String,
    val code: String,
    val name: String,
    val start: LocalDateTime,
    val place: String,
)

object KeplerParser {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    /** `DonemListesi`: the student's semesters, newest first. */
    fun semesters(body: String): List<Long> =
        root(body).list("ogrenciDonemListesi").mapNotNull { it.text("akademikDonemId").toLongOrNull() }.sortedDescending()
            .ifEmpty { throw ItuException.Unexpected("Kepler returned no semesters") }

    /** `Takvim/DersTakvimi`: the weekly timetable. */
    fun schedule(body: String): List<ScheduledCourse> =
        root(body).list("kayitSinifResultList").mapNotNull { item ->
            val code = item.text("dersKodu").ifBlank { return@mapNotNull null }
            ScheduledCourse(
                crn = item.text("crn"),
                code = code,
                name = item.text("dersAdiTR").ifBlank { item.text("dersAdiEN") }.ifBlank { code },
                sessions = item.list("sinifYerZaman").mapNotNull(::session).distinctBy { it.id }
                    .sortedWith(compareBy({ it.day }, { it.start })),
                termStart = parseDateTime(item.text("donemBaslangicTarihi"))?.date,
                termEnd = parseDateTime(item.text("donemBitisTarihi"))?.date,
            )
        }

    private fun session(slot: JsonObject): ClassSession? {
        val day = parseDay(slot.text("gunAdiTR")) ?: parseDay(slot.text("gunAdiEN")) ?: return null
        val start = parseClock(slot.text("baslangicSaati")) ?: return null
        val end = parseClock(slot.text("bitisSaati")) ?: return null
        if (end <= start) return null
        return ClassSession(
            day = day,
            start = start,
            end = end,
            building = slot.text("binaKodu"),
            room = slot.text("mekanAdi").ifBlank { slot.text("mekanKapiTabelasi") },
        )
    }

    /** `Takvim/FinalTakvimi`: final exams. Exams without a date yet are left out. */
    fun finals(body: String): List<FinalExam> =
        root(body).list("finalBilgiList").mapNotNull { item ->
            val start = parseDateTime(item.text("baslangicTarihi")) ?: return@mapNotNull null
            FinalExam(
                crn = item.text("crn"),
                code = item.text("dersKodu"),
                name = item.text("dersAdiTR").ifBlank { item.text("dersAdiEN") },
                start = start,
                place = item.list("finalMekanList")
                    .map { "${it.text("binaAdi")} ${it.text("derslikKodu")}".trim() }
                    .filter { it.isNotEmpty() }.distinct().joinToString(", "),
            )
        }

    private fun root(body: String): JsonObject =
        runCatching { json.parseToJsonElement(body) as JsonObject }
            .getOrElse { throw ItuException.Unexpected("Kepler did not return JSON") }

    private fun JsonObject.list(key: String): List<JsonObject> =
        (this[key] as? JsonArray).orEmpty().filterIsInstance<JsonObject>()

    private fun JsonObject.text(key: String): String =
        (this[key] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
}
