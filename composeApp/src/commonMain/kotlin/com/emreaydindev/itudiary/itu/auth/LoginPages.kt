package com.emreaydindev.itudiary.itu.auth

import com.emreaydindev.itudiary.data.fold
import com.fleeksoft.ksoup.nodes.Document
import com.fleeksoft.ksoup.nodes.Element
import io.ktor.http.Url

// Reading ITU's login pages. Ported from AtaTrkgl/itu-sdk (MIT), src/itu_sdk/session.py.

/** One student record on Kepler's "Kimlik Seçim" page. */
data class Identity(
    val studentNo: String,
    val programme: String,
    val level: String,
    val status: String,
    val href: String,
)

/** A form post or link to follow. [fields] is null for a GET. */
data class NextStep(val url: String, val fields: Map<String, String>?)

private const val USERNAME_FIELD = "tbUserName"
private const val PASSWORD_FIELD = "tbPassword"
private const val LOGIN_BUTTON = "btnLogin"

/** ASP.NET prefixes names: "ctl00$ContentPlaceHolder1$tbPassword" ends in "tbPassword". */
private fun shortName(name: String) = name.substringAfterLast('$')

fun hasPasswordForm(page: Document): Boolean =
    page.select("input[name]").any { shortName(it.attr("name")) == PASSWORD_FIELD }

/** Fills in the girisv3 form, or returns null if the form no longer looks as expected. */
fun loginForm(page: Document, pageUrl: String, username: String, password: String): NextStep? {
    val passwordInput = page.select("input[name]").firstOrNull { shortName(it.attr("name")) == PASSWORD_FIELD } ?: return null
    val form = passwordInput.closest("form") ?: return null
    val inputs = form.select("input[name]").associateBy { shortName(it.attr("name")) }
    val user = inputs[USERNAME_FIELD] ?: return null
    val button = inputs[LOGIN_BUTTON] ?: return null
    val fields = formFields(form).toMutableMap()
    fields[user.attr("name")] = username
    fields[passwordInput.attr("name")] = password
    fields[button.attr("name")] = button.attr("value")
    return NextStep(resolveUrl(pageUrl, form.attr("action").ifBlank { pageUrl }), fields)
}

/** ITU's message after a refused login, if the page shows one. */
fun loginError(page: Document): String? =
    page.select("[id*=lbl], [id*=Message], [id*=Hata], .alert, .error, .validation-summary-errors")
        .map { it.text().trim() }
        .firstOrNull { it.isNotEmpty() }

fun parseIdentities(page: Document, pageUrl: String): List<Identity> =
    page.select("a[href*=SetIdentity]").map { link ->
        val href = resolveUrl(pageUrl, link.attr("href"))
        val card = generateSequence(link.parent()) { it.parent() }.firstOrNull { it.hasClass("card") } ?: link.parent()
        val fields = card?.select("tr").orEmpty().mapNotNull { row ->
            val cells = row.children().filter { it.tagName() == "td" || it.tagName() == "th" }
            if (cells.size < 2) null else fold(cells[0].text()).trim(' ', ':') to cells[1].text().trim()
        }.toMap()
        Identity(
            studentNo = fields["ogrenci no"]?.ifBlank { null } ?: Url(href).parameters["ogrNo"].orEmpty(),
            programme = fields["bolum"] ?: fields["program"] ?: "",
            level = fields["seviye"].orEmpty(),
            status = fields["durum"].orEmpty(),
            href = href,
        )
    }.distinctBy { it.href }

private val META_URL = Regex("""url\s*=\s*['"]?([^'"]+)""", RegexOption.IGNORE_CASE)
private val JS_LOCATION = Regex("""(?:window\.|document\.)?location(?:\.href)?\s*=\s*['"]([^'"]+)['"]""")

/** Pages that only move the browser on: a meta refresh, a script redirect or a self-submitting hidden form. */
fun automaticStep(page: Document, pageUrl: String): NextStep? {
    page.select("meta[http-equiv]").firstOrNull { it.attr("http-equiv").equals("refresh", ignoreCase = true) }
        ?.let { META_URL.find(it.attr("content")) }
        ?.let { return NextStep(resolveUrl(pageUrl, it.groupValues[1].trim()), null) }
    page.select("script:not([src])").firstNotNullOfOrNull { JS_LOCATION.find(it.data()) }
        ?.let { return NextStep(resolveUrl(pageUrl, it.groupValues[1]), null) }
    for (form in page.select("form[action]")) {
        val inputs = form.select("input")
        val onlyHidden = inputs.isNotEmpty() && inputs.all { it.attr("type").lowercase() in setOf("hidden", "submit") }
        if (!onlyHidden || form.attr("action").isBlank()) continue
        val url = resolveUrl(pageUrl, form.attr("action"))
        return NextStep(url, if (form.attr("method").equals("post", ignoreCase = true)) formFields(form) else null)
    }
    return null
}

private fun formFields(form: Element): Map<String, String> = form.select("input[name]")
    .filter { it.attr("type").lowercase() !in setOf("submit", "button", "image", "checkbox", "radio") }
    .associate { it.attr("name") to it.attr("value") }

private val SCHEME = Regex("^[a-zA-Z][a-zA-Z0-9+.-]*:")

/**
 * The address a link on [base] leads to, as browsers resolve it (RFC 3986, section 5.2).
 * Ktor's `URLBuilder.takeFrom` is no use here: it keeps the page's own query and adds the link's to it.
 */
fun resolveUrl(base: String, reference: String): String {
    val link = reference.trim().substringBefore('#')
    val page = base.substringBefore('#')
    val origin = page.substringBefore('?').let { it.substring(0, it.indexOf('/', it.indexOf("://") + 3).let { end -> if (end < 0) it.length else end }) }
    val pagePath = page.substringBefore('?').removePrefix(origin).ifEmpty { "/" }
    return when {
        link.isEmpty() -> page
        SCHEME.containsMatchIn(link) -> link
        link.startsWith("//") -> origin.substringBefore("//") + link
        link.startsWith("?") -> origin + pagePath + link
        else -> {
            val path = link.substringBefore('?')
            val full = if (path.startsWith("/")) path else pagePath.substringBeforeLast('/') + "/" + path
            origin + withoutDots(full) + link.substring(path.length)
        }
    }
}

/** Works out "." and ".." in an absolute path. */
private fun withoutDots(path: String): String {
    val kept = mutableListOf<String>()
    val parts = path.split('/').drop(1)
    parts.forEachIndexed { index, part ->
        when (part) {
            "." -> Unit
            ".." -> kept.removeLastOrNull()
            else -> kept += part
        }
        if (index == parts.lastIndex && (part == "." || part == "..")) kept += ""
    }
    return "/" + kept.joinToString("/")
}
