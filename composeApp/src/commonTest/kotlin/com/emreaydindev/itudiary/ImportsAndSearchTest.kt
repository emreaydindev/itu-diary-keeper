package com.emreaydindev.itudiary

import com.emreaydindev.itudiary.data.*
import com.emreaydindev.itudiary.data.model.*
import com.emreaydindev.itudiary.itu.catalog.CatalogParser
import com.emreaydindev.itudiary.itu.kepler.KeplerParser
import com.emreaydindev.itudiary.itu.ninova.NinovaEntry
import com.emreaydindev.itudiary.itu.ninova.NinovaListedFile
import com.emreaydindev.itudiary.itu.ninova.NinovaParser
import kotlin.test.*
import kotlin.time.Instant
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate

class ImportsAndSearchTest {
    private val schedule = KeplerParser.schedule(SCHEDULE)
    private val imported = AppState().withKeplerSchedule(schedule)

    @Test fun filesOfAClassNinovaClosedStay() {
        fun entry(url: String) = NinovaListedFile(NinovaEntry(url, url, "", "", isFolder = false), "")
        val before = AppState(ninovaFiles = listOf(NinovaFile("a", "c", "a", filePath = "x"), NinovaFile("b", "c", "b"), NinovaFile("z", "other", "z")))
        assertEquals(before, before.withNinovaFiles("c", emptyList()))
        // Gone from the list: only the downloaded one is worth keeping.
        assertEquals(setOf("a", "z", "new"), before.withNinovaFiles("c", listOf(entry("new"))).ninovaFiles.map { it.url }.toSet())
    }

    @Test fun keplerImportSetsCoursesAndTerm() {
        assertEquals(listOf("BLG 223E", "BIT 1"), imported.courses.map { it.code })
        assertEquals(LocalDate(2026, 9, 21), imported.settings.termStart)
        assertEquals(imported, imported.withKeplerSchedule(schedule), "importing twice changes nothing")
    }

    @Test fun reimportKeepsWhatTheUserAdded() {
        val picked = CatalogParser.lessons(LESSONS_PSV, emptyMap()).first { it.crn == "21345" }
        var state = AppState().withCatalogLesson(picked)
        val id = state.courses.single().id
        state = state.copy(courses = listOf(state.courses.single().copy(absenceLimit = 0.2)))
        state = state.withAttendance(lecturesOn(LocalDate(2026, 9, 22), state).single(), AttendanceStatus.MISSED)
        val after = state.withKeplerSchedule(schedule)
        val course = after.courses.first { it.code == "BLG 223E" }
        assertEquals(id, course.id)
        assertEquals(0.2, course.absenceLimit)
        assertEquals(CourseSource.KEPLER, course.source)
        assertEquals(2, absenceSummary(course, after.attendance, after.settings).missedHours)
    }

    @Test fun droppedCoursesAreArchivedNotDeleted() {
        val later = imported.withKeplerSchedule(schedule.take(1))
        assertEquals(listOf("BLG 223E"), later.activeCourses.map { it.code })
        assertEquals(2, later.courses.size)
        assertEquals(imported, imported.withKeplerSchedule(emptyList()), "an empty answer drops nothing")
    }

    @Test fun deadlinesMergeByIdAndKeepTicks() {
        val linked = imported.withNinovaCourses(NinovaParser.courses(NINOVA_HOME))
        assertEquals("/Sinif/100.200", linked.courses.first().ninovaPath)
        val state = linked.withFinals(KeplerParser.finals(FINALS)).withHomework(NinovaParser.homework(NINOVA_HOMEWORK))
        assertEquals(2, state.deadlines.size)
        assertTrue(state.deadlines.all { it.courseId == linked.courses.first().id })
        val ticked = state.copy(deadlines = state.deadlines.map { it.copy(done = true, reminders = listOf(60)) })
        val again = ticked.withFinals(KeplerParser.finals(FINALS)).withHomework(NinovaParser.homework(NINOVA_HOMEWORK))
        assertEquals(ticked.deadlines.toSet(), again.deadlines.toSet())
    }

    @Test fun topicsMergeAndKeepTicksAndOwnTopics() {
        val id = imported.courses.first().id
        val topics = NinovaParser.topics(NINOVA_INFO)
        val own = Topic("mine", id, "Ağaçlar", done = true)
        var state = imported.copy(topics = listOf(own)).withNinovaTopics(id, topics)
        state = state.copy(topics = state.topics.map { if (it.week == 1) it.copy(done = true) else it }).withNinovaTopics(id, topics)
        assertEquals(3, state.topics.size)
        assertEquals(listOf(true, false, true), state.topics.map { it.done })
        assertEquals(state, state.withNinovaTopics(id, emptyList()))
    }

    @Test fun repositorySurvivesRestartAndKeepsUnreadableFiles() = runTest {
        val files = MemoryFiles()
        AppRepository(files).update { imported }
        assertEquals(imported, AppRepository(files).load())
        files.content["state.json"] = "{broken".encodeToByteArray()
        assertEquals(AppState(), AppRepository(files).load())
        assertEquals("{broken", files.content["state.unreadable.json"]?.decodeToString())
    }

    private val files = MemoryFiles().apply { content["t"] = "Yığın ve KUYRUK yapıları, İkili arama ağacı".encodeToByteArray() }
    private val library = imported.copy(
        folders = listOf(NoteFolder("f", "Vize", imported.courses[0].id), NoteFolder("g", "Eski", imported.courses[0].id, "f")),
        notes = listOf(
            Note("n1", "Bağlı listeler", imported.courses[0].id, "g", "Düğüm ekleme ve silme", updatedAt = Instant.fromEpochSeconds(0)),
            Note("n2", "Rastgele", null, null, "bağlı değil", updatedAt = Instant.fromEpochSeconds(0)),
        ),
        ninovaFiles = listOf(NinovaFile("u", imported.courses[0].id, "Hafta1.pdf", "Slaytlar", textPath = "t")),
    )
    private val sources = listOf(OwnNoteSource({ library }, files), NinovaFileSource({ library }, files))

    private suspend fun find(text: String, courseId: String? = null) = NoteSearch(sources).search(SearchQuery(text, courseId))

    @Test fun searchCoversNotesAndCourseFiles() = runTest {
        assertEquals(listOf("Bağlı listeler", "Rastgele"), find("bagli").map { it.title })
        assertEquals("BLG 223E / Vize / Eski", find("dugum").single().place)
        val file = find("ikili ARAMA").single()
        assertEquals(SearchHit.Target.CourseFile("u"), file.target)
        assertTrue("İkili arama" in file.snippet)
        assertEquals(1, find("hafta1").size)
        assertEquals(1, find("bagli", imported.courses[0].id).size)
        assertTrue(find("yok boyle").isEmpty())
        assertTrue(find(" ").isEmpty())
    }

    @Test fun otherSourcesPlugInAndMayFail() = runTest {
        val broken = object : NoteSource {
            override val id = "broken"
            override suspend fun search(query: SearchQuery): List<SearchHit> = error("offline")
        }
        val web = object : NoteSource {
            override val id = "web"
            override suspend fun search(query: SearchQuery) =
                listOf(SearchHit(id, "Paylaşılan not", "", "", 99, SearchHit.Target.Web("https://example.org")))
        }
        assertEquals(listOf("Paylaşılan not", "Hafta1.pdf"), NoteSearch(sources + broken + web).search(SearchQuery("ikili")).map { it.title })
    }

    @Test fun foldersAndFileNames() {
        assertEquals(setOf("f", "g"), subfolders("f", library))
        assertEquals("a_b.pdf", safeName("a/b.pdf"))
        assertEquals("file", safeName(".."))
    }
}
