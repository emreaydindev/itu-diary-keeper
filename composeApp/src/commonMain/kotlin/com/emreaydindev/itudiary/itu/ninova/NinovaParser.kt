package com.emreaydindev.itudiary.itu.ninova

import com.emreaydindev.itudiary.data.fold
import com.emreaydindev.itudiary.itu.parseNamedDate
import com.fleeksoft.ksoup.Ksoup
import com.fleeksoft.ksoup.nodes.Document
import com.fleeksoft.ksoup.nodes.Element
import com.fleeksoft.ksoup.nodes.TextNode
import kotlinx.datetime.LocalDateTime

// Page structure ported from AtaTrkgl/itu-sdk (MIT), sites/ninova.py. Ninova has no API, only HTML pages.

data class NinovaCourse(val code: String, val crn: String?, val path: String)
data class NinovaHomework(val title: String, val path: String, val coursePath: String?, val due: LocalDateTime?)
data class NinovaTopic(val title: String, val week: Int?)
data class NinovaEntry(val name: String, val url: String, val size: String, val date: String, val isFolder: Boolean)

object NinovaParser {
    private val COURSE_PATH = Regex("""/Sinif/\d+\.\d+""")
    private val CRN = Regex("""CRN:\s*(\d+)""")

    /** `/Kampus1`: the course tree in the left menu, one entry per class. */
    fun courses(html: String): List<NinovaCourse> =
        Ksoup.parse(html).select("div.menuErisimAgaci > ul > li").flatMap { item ->
            val code = item.selectFirst("strong")?.text()?.trim().orEmpty()
            item.select("ul a[href^=/Sinif/]").mapNotNull { link ->
                val path = COURSE_PATH.find(link.attr("href"))?.value ?: return@mapNotNull null
                NinovaCourse(code, CRN.find(link.text())?.groupValues?.get(1), path)
            }
        }.distinctBy { it.path }

    /** `/Kampus?1/Odevler`: homework of every course. */
    fun homework(html: String): List<NinovaHomework> {
        val table = Ksoup.parse(html).getElementById("ctl00_ContentPlaceHolder1_gvOdevListesi") ?: return emptyList()
        return table.select("tr > td").mapNotNull { cell ->
            val link = cell.selectFirst("h2 a") ?: return@mapNotNull null
            val dueLabel = cell.select("strong").firstOrNull { fold(it.text()).trim(' ', ':') in DUE_LABELS }
            NinovaHomework(
                title = link.text().trim(),
                path = link.attr("href"),
                coursePath = COURSE_PATH.find(link.attr("href"))?.value,
                due = dueLabel?.let { parseNamedDate(textAfter(it)) },
            )
        }
    }

    private val DUE_LABELS = setOf("teslim bitisi", "due date", "submission end")

    /**
     * Weekly topics from `/SinifBilgileri`. Ninova has no fixed place for a syllabus, so this takes any
     * table whose header names a week and a topic column. Courses without one return nothing.
     */
    fun topics(html: String): List<NinovaTopic> {
        for (table in content(Ksoup.parse(html)).select("table")) {
            val rows = table.select("tr").filter { row -> row.closest("table") === table }.map(::cells)
            val headerAt = rows.indexOfFirst { topicColumn(it) >= 0 && weekColumn(it) >= 0 }
            if (headerAt < 0) continue
            val topicAt = topicColumn(rows[headerAt])
            val weekAt = weekColumn(rows[headerAt])
            return rows.drop(headerAt + 1).mapNotNull { row ->
                val title = row.getOrNull(topicAt)?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                NinovaTopic(title, row.getOrNull(weekAt)?.filter { it.isDigit() }?.toIntOrNull())
            }
        }
        return emptyList()
    }

    private fun weekColumn(cells: List<String>) = cells.indexOfFirst { fold(it).trim() in setOf("hafta", "week") }
    private fun topicColumn(cells: List<String>) =
        cells.indexOfFirst { cell -> fold(cell).trim().let { it in setOf("konu", "konular", "topic", "topics", "ders konusu", "haftalik konu") } }

    private fun cells(row: Element): List<String> =
        row.children().filter { it.tagName() == "td" || it.tagName() == "th" }.map { it.text().trim() }

    /** `/DersDosyalari` and `/SinifDosyalari`, and folders inside them. */
    fun files(html: String): List<NinovaEntry> {
        val table = content(Ksoup.parse(html)).select("table.data")
            .firstOrNull { table -> table.select("th").any { it.text().trim() == "Dosyalar" } } ?: return emptyList()
        return table.select("tr").mapNotNull { row ->
            val link = row.selectFirst("a[href*='?g']") ?: return@mapNotNull null
            val cells = cells(row)
            val icon = row.selectFirst("img")?.attr("src").orEmpty().substringAfterLast('/').lowercase()
            NinovaEntry(
                name = link.text().trim(),
                url = link.attr("href"),
                size = cells.getOrElse(1) { "" },
                date = cells.getOrElse(2) { "" },
                // Folder icon names are a guess, taken over from the SDK.
                isFolder = listOf("klasor", "folder", "dizin").any { it in icon },
            )
        }
    }

    private fun content(page: Document): Element =
        page.selectFirst("div.orta > div.ic") ?: page.selectFirst("div.orta") ?: page

    /** The plain text right after a label such as `<strong>Teslim Bitişi :</strong>`. */
    private fun textAfter(label: Element): String {
        var node = label.nextSibling()
        while (node is TextNode && node.text().isBlank()) node = node.nextSibling()
        return (node as? TextNode)?.text().orEmpty()
    }
}
