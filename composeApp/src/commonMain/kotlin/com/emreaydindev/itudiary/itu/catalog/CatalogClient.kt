package com.emreaydindev.itudiary.itu.catalog

import com.emreaydindev.itudiary.data.FileStore
import com.emreaydindev.itudiary.itu.ItuException
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import kotlin.coroutines.cancellation.CancellationException
import kotlin.time.Clock
import kotlin.time.Duration.Companion.hours
import kotlin.time.Instant

/** This term's public CRN list. No sign-in needed; the last download is kept for offline use. */
class CatalogClient(private val http: HttpClient, private val files: FileStore) {
    private var lessons: List<CatalogLesson> = emptyList()
    private var loadedAt: Instant? = null

    suspend fun lessons(): List<CatalogLesson> {
        val age = loadedAt?.let { Clock.System.now() - it }
        if (age != null && age < 12.hours) return lessons
        val (courses, sections) = try {
            (download("courses.psv") to download("lessons.psv")).also { (c, l) ->
                files.write(CACHE + "courses.psv", c.encodeToByteArray())
                files.write(CACHE + "lessons.psv", l.encodeToByteArray())
                loadedAt = Clock.System.now()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val cachedCourses = files.read(CACHE + "courses.psv")
            val cachedLessons = files.read(CACHE + "lessons.psv")
            if (cachedCourses == null || cachedLessons == null) throw e as? ItuException ?: ItuException.Network(e)
            cachedCourses.decodeToString() to cachedLessons.decodeToString()
        }
        return CatalogParser.lessons(sections, CatalogParser.titles(courses)).also { lessons = it }
    }

    private suspend fun download(name: String): String {
        val response = http.get("https://raw.githubusercontent.com/itu-helper/data/main/$name")
        if (response.status.value != 200) throw ItuException.Unexpected("ITU Helper answered HTTP ${response.status.value}")
        return response.bodyAsText()
    }

    private companion object {
        const val CACHE = "catalog/"
    }
}
