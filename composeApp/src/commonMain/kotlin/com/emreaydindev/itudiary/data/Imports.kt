package com.emreaydindev.itudiary.data

import com.emreaydindev.itudiary.data.model.AppState
import com.emreaydindev.itudiary.data.model.Course
import com.emreaydindev.itudiary.data.model.CourseSource
import com.emreaydindev.itudiary.data.model.Deadline
import com.emreaydindev.itudiary.data.model.DeadlineSource
import com.emreaydindev.itudiary.data.model.DeadlineType
import com.emreaydindev.itudiary.data.model.NinovaFile
import com.emreaydindev.itudiary.data.model.Topic
import com.emreaydindev.itudiary.itu.catalog.CatalogLesson
import com.emreaydindev.itudiary.itu.kepler.FinalExam
import com.emreaydindev.itudiary.itu.kepler.ScheduledCourse
import com.emreaydindev.itudiary.itu.ninova.NinovaCourse
import com.emreaydindev.itudiary.itu.ninova.NinovaHomework
import com.emreaydindev.itudiary.itu.ninova.NinovaListedFile
import com.emreaydindev.itudiary.itu.ninova.NinovaTopic

// Bringing ITU's data into the user's. Imports update what ITU owns (times, rooms, dates) and never
// touch what the user owns (attendance, ticks, notes, limits, reminders).

fun AppState.withKeplerSchedule(imported: List<ScheduledCourse>): AppState {
    if (imported.isEmpty()) return this
    val matched = mutableSetOf<String>()
    val updated = imported.map { item ->
        val old = courses.firstOrNull { it.id !in matched && it.crn != null && it.crn == item.crn }
            ?: courses.firstOrNull { it.id !in matched && !it.archived && codeKey(it.code) == codeKey(item.code) }
        old?.let { matched += it.id }
        (old ?: Course(id = "c-${item.crn.ifBlank { codeKey(item.code) }}", code = item.code, name = item.name, source = CourseSource.KEPLER))
            .copy(
                code = item.code,
                name = item.name,
                crn = item.crn.ifBlank { null },
                sessions = item.sessions,
                source = CourseSource.KEPLER,
                archived = false,
            )
    }
    // Courses from an earlier Kepler import that are gone now were dropped or belong to a past term.
    val rest = courses.filter { it.id !in matched }
        .map { if (it.source == CourseSource.KEPLER) it.copy(archived = true) else it }
    val start = imported.mapNotNull { it.termStart }.minOrNull()
    val end = imported.mapNotNull { it.termEnd }.maxOrNull()
    return copy(
        courses = updated + rest,
        settings = settings.copy(termStart = start ?: settings.termStart, termEnd = end ?: settings.termEnd),
    )
}

fun AppState.withCatalogLesson(lesson: CatalogLesson): AppState {
    val old = courses.firstOrNull { it.crn == lesson.crn }
    val course = (old ?: Course(id = "c-${lesson.crn}", code = lesson.code, name = lesson.title, source = CourseSource.CATALOG))
        .copy(crn = lesson.crn, instructor = lesson.instructor, sessions = lesson.sessions, archived = false)
    return copy(courses = courses.filter { it.id != course.id } + course)
}

fun AppState.withFinals(finals: List<FinalExam>): AppState = withImported(
    finals.map { exam ->
        Deadline(
            id = "final-${exam.crn.ifBlank { codeKey(exam.code) }}-${exam.start.year}",
            title = exam.name.ifBlank { exam.code },
            type = DeadlineType.FINAL,
            due = exam.start,
            courseId = courseFor(exam.crn, exam.code)?.id,
            place = exam.place,
            source = DeadlineSource.KEPLER,
        )
    },
)

fun AppState.withHomework(homework: List<NinovaHomework>): AppState = withImported(
    homework.mapNotNull { item ->
        Deadline(
            id = "ninova-${item.path}",
            title = item.title,
            type = DeadlineType.HOMEWORK,
            due = item.due ?: return@mapNotNull null,
            courseId = courses.firstOrNull { it.ninovaPath != null && it.ninovaPath == item.coursePath }?.id,
            source = DeadlineSource.NINOVA,
        )
    },
)

private fun AppState.withImported(imported: List<Deadline>): AppState {
    val old = deadlines.associateBy { it.id }
    val merged = imported.distinctBy { it.id }.map { item ->
        old[item.id]?.let { item.copy(done = it.done, reminders = it.reminders) } ?: item
    }
    val ids = merged.map { it.id }.toSet()
    return copy(deadlines = deadlines.filter { it.id !in ids } + merged)
}

/** Links courses to their Ninova pages. Ninova lists past classes too, so only known courses are linked. */
fun AppState.withNinovaCourses(listed: List<NinovaCourse>): AppState = copy(
    courses = courses.map { course ->
        val match = listed.firstOrNull { it.crn != null && it.crn == course.crn }
            ?: listed.filter { codeKey(it.code) == codeKey(course.code) }.singleOrNull()
        if (match == null) course else course.copy(ninovaPath = match.path)
    },
)

fun AppState.withNinovaTopics(courseId: String, listed: List<NinovaTopic>): AppState {
    if (listed.isEmpty()) return this
    val old = topics.filter { it.courseId == courseId }
    val ticked = old.filter { it.done }.map { fold(it.title) }.toSet()
    val known = old.filter { it.fromNinova }.associateBy { fold(it.title) }
    val imported = listed.distinctBy { fold(it.title) }.mapIndexed { i, topic ->
        Topic(
            id = known[fold(topic.title)]?.id ?: "n-$courseId-$i-${fold(topic.title).hashCode()}",
            courseId = courseId,
            title = topic.title,
            week = topic.week,
            done = fold(topic.title) in ticked,
            fromNinova = true,
        )
    }
    val titles = imported.map { fold(it.title) }.toSet()
    val own = old.filter { !it.fromNinova && fold(it.title) !in titles }
    return copy(topics = topics.filter { it.courseId != courseId } + imported + own)
}

/** A class that Ninova has closed lists nothing; what was found before stays, as does anything already downloaded. */
fun AppState.withNinovaFiles(courseId: String, listed: List<NinovaListedFile>): AppState {
    if (listed.isEmpty()) return this
    val old = ninovaFiles.associateBy { it.url }
    val updated = listed.distinctBy { it.entry.url }.map { (entry, folder) ->
        val kept = old[entry.url]?.takeIf { it.date == entry.date }
        NinovaFile(entry.url, courseId, entry.name, folder, entry.size, entry.date, kept?.filePath, kept?.textPath)
    }
    val urls = updated.map { it.url }.toSet()
    return copy(ninovaFiles = ninovaFiles.filter { it.url !in urls && (it.courseId != courseId || it.filePath != null) } + updated)
}

private fun AppState.courseFor(crn: String, code: String): Course? =
    courses.firstOrNull { it.crn != null && it.crn == crn }
        ?: activeCourses.firstOrNull { codeKey(it.code) == codeKey(code) }

/** Removes a course with its attendance and topics. Notes and deadlines stay, without a course. */
fun AppState.withoutCourse(id: String): AppState = copy(
    courses = courses.filter { it.id != id },
    attendance = attendance.filter { it.courseId != id },
    topics = topics.filter { it.courseId != id },
    ninovaFiles = ninovaFiles.filter { it.courseId != id },
    deadlines = deadlines.map { if (it.courseId == id) it.copy(courseId = null) else it },
    folders = folders.map { if (it.courseId == id) it.copy(courseId = null) else it },
    notes = notes.map { if (it.courseId == id) it.copy(courseId = null) else it },
)
