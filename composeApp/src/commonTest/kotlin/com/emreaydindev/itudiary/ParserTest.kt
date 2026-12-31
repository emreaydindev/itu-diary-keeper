package com.emreaydindev.itudiary

import com.emreaydindev.itudiary.itu.*
import com.emreaydindev.itudiary.itu.auth.parseIdentities
import com.emreaydindev.itudiary.itu.catalog.CatalogParser
import com.emreaydindev.itudiary.itu.kepler.KeplerParser
import com.emreaydindev.itudiary.itu.ninova.NinovaParser
import com.fleeksoft.ksoup.Ksoup
import kotlin.test.*
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime

class ParserTest {
    @Test fun daysAndTimes() {
        assertEquals((1..7).toList(), listOf("Pazartesi", "SALI", "Çarşamba", "Perşembe", "Cuma", "Cumartesi", "Pazar").map(::parseDay))
        assertEquals((1..7).toList(), listOf("Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday", "Sunday").map(::parseDay))
        assertNull(parseDay("-"))
        assertEquals(listOf(510, 510, 510, 510, null, null), listOf("08:30", "8.30", "0830", "08:30:00", "25:00", "").map(::parseClock))
    }

    @Test fun dates() {
        assertEquals(LocalDateTime(2026, 10, 22, 11, 0), parseNamedDate("22 Ekim 2026 11:00"))
        assertEquals(LocalDateTime(2026, 8, 5, 0, 0), parseNamedDate("Son: 5 AĞUSTOS 2026"))
        assertNull(parseNamedDate("31 Şubat 2026"))
        assertEquals(LocalDateTime(2027, 1, 5, 9, 0), parseDateTime("05.01.2027 09:00"))
        assertNull(parseDateTime(""))
    }

    @Test fun keplerSchedule() {
        val (first, second) = KeplerParser.schedule(SCHEDULE)
        assertEquals("21345", first.crn)
        assertEquals("Veri Yapıları", first.name)
        assertEquals(listOf(2, 4), first.sessions.map { it.day })
        assertEquals(510, first.sessions[0].start)
        assertEquals("BBF", first.sessions[0].building)
        assertEquals("D5102", first.sessions[0].room)
        assertEquals(LocalDate(2026, 12, 27), first.termEnd)
        assertEquals("21400", second.crn)
        assertEquals("Graduation Project", second.name)
        assertTrue(second.sessions.isEmpty())
    }

    @Test fun keplerFinalsSkipUndatedExams() {
        val exam = KeplerParser.finals(FINALS).single()
        assertEquals(LocalDateTime(2027, 1, 5, 9, 0), exam.start)
        assertEquals("Merkezi Derslik A12, Merkezi Derslik A13", exam.place)
    }

    @Test fun keplerSemesterAndErrors() {
        assertEquals(listOf(817L, 806L, 795L), KeplerParser.semesters(SEMESTERS))
        assertFailsWith<ItuException.Unexpected> { KeplerParser.schedule("<html>503</html>") }
    }

    @Test fun ninovaCourses() {
        val courses = NinovaParser.courses(NINOVA_HOME)
        assertEquals(listOf("/Sinif/100.200", "/Sinif/101.201", "/Sinif/101.202"), courses.map { it.path })
        assertEquals("BLG 223E" to "21345", courses[0].code to courses[0].crn)
    }

    @Test fun ninovaHomework() {
        val (first, second) = NinovaParser.homework(NINOVA_HOMEWORK)
        assertEquals("Ödev 1 & Rapor", first.title)
        assertEquals(LocalDateTime(2026, 10, 22, 23, 59), first.due)
        assertEquals("/Sinif/100.200", first.coursePath)
        assertNull(second.due)
        assertTrue(NinovaParser.homework("<html></html>").isEmpty())
    }

    @Test fun ninovaTopics() {
        assertEquals(listOf("Diziler ve bağlı listeler" to 1, "Yığınlar" to 2), NinovaParser.topics(NINOVA_INFO).map { it.title to it.week })
        assertTrue(NinovaParser.topics(NINOVA_FILES).isEmpty())
    }

    @Test fun ninovaFiles() {
        val (file, folder) = NinovaParser.files(NINOVA_FILES)
        assertEquals("Hafta1.pdf", file.name)
        assertEquals("1 MB", file.size)
        assertFalse(file.isFolder)
        assertTrue(folder.isFolder)
    }

    @Test fun identities() {
        val (first, second) = parseIdentities(Ksoup.parse(IDENTITY_PAGE), "https://obs.itu.edu.tr/login/SelectIdentity")
        assertEquals("070230329", first.studentNo)
        assertEquals("Bilgisayar Mühendisliği", second.programme)
        assertEquals("https://obs.itu.edu.tr/login/SetIdentity?id=2", second.href)
    }

    @Test fun catalogLessons() {
        val lessons = CatalogParser.lessons(LESSONS_PSV, CatalogParser.titles(COURSES_PSV)).associateBy { it.crn }
        assertEquals(setOf("10141", "10173", "10761", "21345"), lessons.keys)
        val maths = lessons.getValue("10173")
        assertEquals("Mathematics I", maths.title)
        assertEquals(listOf("MED" to "A12", "INB" to "A13"), maths.sessions.map { it.building to it.room })
        assertEquals(690, maths.sessions[1].start)
        val online = lessons.getValue("10141")
        assertTrue(online.online)
        assertEquals(listOf("" to "", "" to ""), online.sessions.map { it.building to it.room })
        assertTrue(lessons.getValue("10761").sessions.isEmpty())
        assertEquals("", lessons.getValue("10761").instructor)
        assertEquals("Data Structures & Algorithms", lessons.getValue("21345").title)
    }

    @Test fun catalogSearch() {
        val lessons = CatalogParser.lessons(LESSONS_PSV, CatalogParser.titles(COURSES_PSV))
        fun found(query: String) = CatalogParser.search(lessons, query).map { it.crn }
        assertEquals(listOf("21345"), found("21345"))
        assertEquals(listOf("21345"), found("blg223"))
        assertEquals(listOf("21345"), found("yilmaz"))
        assertEquals(listOf("10173"), found("mathem"))
        assertTrue(found("x").isEmpty())
    }
}
