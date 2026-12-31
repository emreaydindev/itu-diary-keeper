package com.emreaydindev.itudiary.itu.kepler

import com.emreaydindev.itudiary.itu.ItuException
import com.emreaydindev.itudiary.itu.auth.ItuSession
import com.emreaydindev.itudiary.itu.auth.ItuSite
import io.ktor.http.HttpHeaders

/** Read-only client for Kepler (obs.itu.edu.tr). Ported from AtaTrkgl/itu-sdk (MIT), sites/kepler.py. */
class KeplerClient(private val session: ItuSession) {
    private var token: String? = null

    private var semester: Long? = null

    /** The latest semester's timetable. ITU may list the next semester before it has any classes, so empty ones are skipped. */
    suspend fun schedule(): List<ScheduledCourse> {
        val semesters = KeplerParser.semesters(api("/api/ogrenci/DonemListesi/"))
        for (id in semesters.take(3)) {
            val found = KeplerParser.schedule(api("/api/ogrenci/Takvim/DersTakvimi/$id"))
            semester = id
            if (found.isNotEmpty()) return found
        }
        throw ItuException.Unexpected("Kepler lists no classes for your last semesters")
    }

    /** Final exams of the semester [schedule] found. */
    suspend fun finals(): List<FinalExam> {
        val id = semester ?: KeplerParser.semesters(api("/api/ogrenci/DonemListesi/")).first()
        return KeplerParser.finals(api("/api/ogrenci/Takvim/FinalTakvimi?donemId=$id"))
    }

    private suspend fun api(path: String): String {
        repeat(2) { attempt ->
            val bearer = token ?: fetchToken().also { token = it }
            val response = session.send(SITE, SITE.baseUrl + path, mapOf(HttpHeaders.Authorization to "Bearer $bearer"))
            when {
                // Tokens last about five hours; a 401 means this one is spent.
                response.status == 401 && attempt == 0 -> token = null
                response.status in 200..299 -> return response.text()
                else -> throw ItuException.Unexpected("Kepler answered HTTP ${response.status}")
            }
        }
        throw ItuException.Unexpected("Kepler refused the token")
    }

    /** Kepler swaps the session cookies for a bearer token. */
    private suspend fun fetchToken(): String {
        val response = session.send(SITE, "${SITE.baseUrl}/ogrenci/auth/jwt")
        val jwt = response.text().trim().trim('"')
        if (response.status != 200 || jwt.split('.').size != 3) {
            throw ItuException.Unexpected("Kepler did not hand out a token")
        }
        return jwt
    }

    companion object {
        val SITE = ItuSite("Kepler", "https://obs.itu.edu.tr", "https://obs.itu.edu.tr/ogrenci/")
    }
}
