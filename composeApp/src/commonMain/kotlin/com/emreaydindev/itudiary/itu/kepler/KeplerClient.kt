package com.emreaydindev.itudiary.itu.kepler

import com.emreaydindev.itudiary.itu.ItuException
import com.emreaydindev.itudiary.itu.auth.ItuSession
import com.emreaydindev.itudiary.itu.auth.ItuSite
import io.ktor.http.HttpHeaders

/** Read-only client for Kepler (obs.itu.edu.tr). Ported from AtaTrkgl/itu-sdk (MIT), sites/kepler.py. */
class KeplerClient(private val session: ItuSession) {
    private var token: String? = null

    suspend fun schedule(): List<ScheduledCourse> =
        KeplerParser.schedule(api("/api/ogrenci/Takvim/DersTakvimi/${semester()}"))

    suspend fun finals(): List<FinalExam> =
        KeplerParser.finals(api("/api/ogrenci/Takvim/FinalTakvimi?donemId=${semester()}"))

    private suspend fun semester(): Long = KeplerParser.currentSemester(api("/api/ogrenci/DonemListesi/"))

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
