package com.emreaydindev.itudiary.itu.catalog

import com.emreaydindev.itudiary.data.codeKey
import com.emreaydindev.itudiary.data.fold
import com.emreaydindev.itudiary.data.model.ClassSession
import com.emreaydindev.itudiary.itu.parseClock
import com.emreaydindev.itudiary.itu.parseDay

/** One CRN of the current term. */
data class CatalogLesson(
    val crn: String,
    val code: String,
    val title: String,
    val instructor: String,
    val online: Boolean,
    val sessions: List<ClassSession>,
)

/** Reads the pipe-separated files ITU Helper publishes at github.com/itu-helper/data. */
object CatalogParser {
    /** courses.psv: code|title|language|credits|... -> title by code. */
    fun titles(psv: String): Map<String, String> = rows(psv, 2).associate { codeKey(it[0]) to it[1].clean() }

    /**
     * lessons.psv: crn|code|method|instructor|buildings|days|times|rooms|capacity|enrolled|majors.
     * A lesson with several sessions has parallel, space-separated lists in buildings/days/times/rooms.
     */
    fun lessons(psv: String, titles: Map<String, String>): List<CatalogLesson> = rows(psv, 8).toList().map { row ->
        val online = row[2].contains("Online", ignoreCase = true)
        val buildings = row[4].words()
        val times = row[6].words()
        val rooms = row[7].words()
        val sessions = row[5].words().mapIndexedNotNull { i, dayName ->
            val day = parseDay(dayName) ?: return@mapIndexedNotNull null
            val (from, to) = times.getOrNull(i)?.split('/')?.takeIf { it.size == 2 } ?: return@mapIndexedNotNull null
            val start = parseClock(from) ?: return@mapIndexedNotNull null
            val end = parseClock(to)?.takeIf { it > start } ?: return@mapIndexedNotNull null
            ClassSession(
                day = day,
                start = start,
                end = end,
                // Online classes carry a placeholder building; nobody has to be there.
                building = if (online) "" else buildings.getOrNull(i).orEmpty().known(),
                room = rooms.getOrNull(i).orEmpty().known(),
            )
        }
        CatalogLesson(
            crn = row[0].trim(),
            code = row[1].trim(),
            title = titles[codeKey(row[1])] ?: row[1].trim(),
            instructor = row[3].split(',').map { it.trim() }.filter { it.known().isNotEmpty() }.joinToString(", "),
            online = online,
            sessions = sessions.distinctBy { it.id }.sortedWith(compareBy({ it.day }, { it.start })),
        )
    }

    fun search(lessons: List<CatalogLesson>, query: String, limit: Int = 60): List<CatalogLesson> {
        val wanted = fold(query).trim()
        if (wanted.length < 2) return emptyList()
        val key = wanted.filterNot { it == ' ' }
        fun rank(lesson: CatalogLesson): Int {
            val code = fold(lesson.code).filterNot { it == ' ' }
            return when {
                lesson.crn == key -> 0
                code == key || code == key + "e" -> 1
                code.startsWith(key) || lesson.crn.startsWith(key) -> 2
                wanted in fold(lesson.title) -> 3
                wanted in fold(lesson.instructor) -> 4
                else -> Int.MAX_VALUE
            }
        }
        return lessons.map { it to rank(it) }.filter { it.second != Int.MAX_VALUE }
            .sortedWith(compareBy({ it.second }, { it.first.code }, { it.first.crn }))
            .take(limit).map { it.first }
    }

    private fun rows(psv: String, minFields: Int) =
        psv.lineSequence().map { it.split('|') }.filter { it.size >= minFields }

    private fun String.words() = trim().split(' ').filter { it.isNotEmpty() }
    private fun String.known() = if (all { it == '-' } || this == "undeclared") "" else this
    private fun String.clean() = replace("&amp;", "&").trim()
}
