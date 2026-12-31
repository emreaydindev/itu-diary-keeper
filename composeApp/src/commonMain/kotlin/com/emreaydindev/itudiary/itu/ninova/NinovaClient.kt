package com.emreaydindev.itudiary.itu.ninova

import com.emreaydindev.itudiary.itu.ItuException
import com.emreaydindev.itudiary.itu.auth.ItuResponse
import com.emreaydindev.itudiary.itu.auth.ItuSession
import com.emreaydindev.itudiary.itu.auth.ItuSite
import com.emreaydindev.itudiary.itu.auth.resolveUrl
import io.ktor.client.statement.bodyAsBytes
import io.ktor.http.HttpHeaders

/** A course file together with the folder it sits in ("" at the top). */
data class NinovaListedFile(val entry: NinovaEntry, val folder: String)

/** Read-only client for Ninova. Ported from AtaTrkgl/itu-sdk (MIT), sites/ninova.py. */
class NinovaClient(private val session: ItuSession) {

    suspend fun courses(): List<NinovaCourse> = NinovaParser.courses(page("/Kampus1"))

    suspend fun homework(): List<NinovaHomework> = NinovaParser.homework(page("/Kampus?1/Odevler"))

    suspend fun topics(coursePath: String): List<NinovaTopic> = NinovaParser.topics(page("$coursePath/SinifBilgileri"))

    /** Course and class files, walking into folders. */
    suspend fun files(coursePath: String): List<NinovaListedFile> =
        listing("$coursePath/DersDosyalari", "", 0) + listing("$coursePath/SinifDosyalari", "", 0)

    private suspend fun listing(url: String, folder: String, depth: Int): List<NinovaListedFile> =
        NinovaParser.files(page(url)).flatMap { entry ->
            when {
                !entry.isFolder -> listOf(NinovaListedFile(entry, folder))
                depth >= MAX_DEPTH -> emptyList()
                else -> listing(entry.url, if (folder.isEmpty()) entry.name else "$folder/${entry.name}", depth + 1)
            }
        }

    /** The file's bytes. Fails if the link turns out to be a page, such as a folder listing. */
    suspend fun download(url: String): ByteArray {
        val response = get(url)
        val headers = response.http.headers
        if (headers[HttpHeaders.ContentDisposition] == null && headers[HttpHeaders.ContentType].orEmpty().contains("text/html")) {
            throw ItuException.Unexpected("This Ninova link is a folder, not a file")
        }
        return response.http.bodyAsBytes()
    }

    private suspend fun page(path: String): String = get(path).text()

    private suspend fun get(path: String): ItuResponse {
        val response = session.send(SITE, resolveUrl(SITE.baseUrl + "/", path))
        if (response.status !in 200..299) throw ItuException.Unexpected("Ninova answered HTTP ${response.status}")
        return response
    }

    companion object {
        private const val MAX_DEPTH = 4
        val SITE = ItuSite(
            name = "Ninova",
            baseUrl = "https://ninova.itu.edu.tr",
            loginUrl = "https://ninova.itu.edu.tr/Login.aspx?ReturnUrl=/kampus",
            loginPaths = listOf("/Login.aspx"),
        )
    }
}
