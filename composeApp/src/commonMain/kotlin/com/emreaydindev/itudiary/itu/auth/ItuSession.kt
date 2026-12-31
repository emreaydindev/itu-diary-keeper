package com.emreaydindev.itudiary.itu.auth

import com.emreaydindev.itudiary.itu.ItuException
import com.fleeksoft.ksoup.Ksoup
import io.ktor.client.HttpClient
import io.ktor.client.HttpClientConfig
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.HttpRequestTimeoutException
import io.ktor.client.plugins.cookies.AcceptAllCookiesStorage
import io.ktor.client.request.forms.FormDataContent
import io.ktor.client.request.header
import io.ktor.client.request.request
import io.ktor.client.request.setBody
import io.ktor.client.request.url
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.Cookie
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.URLBuilder
import io.ktor.http.URLProtocol
import io.ktor.http.Url
import io.ktor.http.parameters
import io.ktor.http.parseServerSetCookieHeader
import io.ktor.http.renderCookieHeader
import io.ktor.http.takeFrom
import io.ktor.client.network.sockets.SocketTimeoutException
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

// Signing in to ITU sites without a browser. Ported from AtaTrkgl/itu-sdk (MIT),
// src/itu_sdk/session.py and sites/base.py.

data class Credentials(val username: String, val password: String, val studentNo: String?)

/** One ITU website that signs in through girisv3. */
data class ItuSite(
    val name: String,
    val baseUrl: String,
    val loginUrl: String,
    /** Pages on the site itself that still belong to signing in. */
    val loginPaths: List<String> = emptyList(),
) {
    fun isLoginPage(url: String): Boolean =
        LOGIN_HOST in url || "/login/SelectIdentity" in url || (url.startsWith(baseUrl) && loginPaths.any { it in url })

    fun isSignedIn(url: String): Boolean = url.startsWith(baseUrl) && !isLoginPage(url)
}

const val LOGIN_HOST = "girisv3.itu.edu.tr"
private const val MAX_LOGIN_PAGES = 8
private const val MAX_REDIRECTS = 10
private const val USER_AGENT =
    "Mozilla/5.0 (Linux; Android 14; Mobile) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/130.0.0.0 Mobile Safari/537.36"

class ItuResponse(val url: String, val http: HttpResponse) {
    val status: Int get() = http.status.value
    suspend fun text(): String = http.bodyAsText()
}

/**
 * One ITU account and one cookie jar for all ITU sites. The password goes out only to girisv3 over
 * HTTPS, at most once per sign-in, and is never retried once refused.
 */
class ItuSession(
    private val http: HttpClient,
    private val credentials: suspend () -> Credentials?,
    /** Told which student record a sign-in used, so later ones pick the same. */
    private val onIdentity: suspend (Identity) -> Unit = {},
) {
    private val signedIn = mutableSetOf<String>()
    private val cookies = AcceptAllCookiesStorage()
    private val lock = Mutex()

    suspend fun signIn(site: ItuSite) = lock.withLock { signInLocked(site) }

    /** Sends a request, signing in first if needed and once more if the site's session has expired. */
    suspend fun send(
        site: ItuSite,
        url: String,
        headers: Map<String, String> = emptyMap(),
    ): ItuResponse {
        lock.withLock { if (site.name !in signedIn) signInLocked(site) }
        val first = follow(url, null, headers)
        if (!site.isLoginPage(first.url)) return first
        lock.withLock {
            signedIn -= site.name
            signInLocked(site)
        }
        return follow(url, null, headers)
    }

    private suspend fun signInLocked(site: ItuSite) {
        val account = credentials() ?: throw ItuException.NotSignedIn()
        var response = follow(site.loginUrl, null)
        var posted = false
        repeat(MAX_LOGIN_PAGES) {
            if (site.isSignedIn(response.url)) {
                signedIn += site.name
                return
            }
            val page = Ksoup.parse(response.text(), response.url)
            response = when {
                site.isLoginPage(response.url) && hasPasswordForm(page) -> {
                    if (posted) throw ItuException.WrongCredentials(loginError(page))
                    val form = loginForm(page, response.url, account.username, account.password)
                        ?: throw ItuException.Unexpected("The ITU login form has changed")
                    // The password may only ever go to ITU's login host.
                    if (!form.url.startsWith("https://$LOGIN_HOST/")) {
                        throw ItuException.Unexpected("The ITU login form points to an unknown address")
                    }
                    posted = true
                    follow(form.url, form.fields)
                }
                "/login/SelectIdentity" in response.url -> {
                    val identity = chooseIdentity(parseIdentities(page, response.url), account.studentNo)
                    onIdentity(identity)
                    follow(identity.href, null)
                }
                else -> {
                    val next = automaticStep(page, response.url)
                        ?: throw ItuException.Unexpected("Sign-in stopped at ${response.url.substringBefore('?')}")
                    follow(next.url, next.fields)
                }
            }
        }
        if (site.isSignedIn(response.url)) signedIn += site.name
        else throw ItuException.Unexpected("Sign-in to ${site.name} did not finish")
    }

    private fun chooseIdentity(identities: List<Identity>, studentNo: String?): Identity {
        if (identities.isEmpty()) throw ItuException.Unexpected("Kepler's student record page could not be read")
        return identities.firstOrNull { it.studentNo == studentNo }
            ?: identities.singleOrNull()
            ?: throw ItuException.IdentityChoiceRequired(identities)
    }

    /** Follows redirects by hand: the final address tells whether a session is alive. */
    private suspend fun follow(
        startUrl: String,
        fields: Map<String, String>?,
        headers: Map<String, String> = emptyMap(),
    ): ItuResponse {
        var url = secureItuUrl(startUrl)
        var form = fields
        var extra = headers
        try {
            repeat(MAX_REDIRECTS) {
                val response = try {
                    exchange(url, form, extra)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    // Reading a page again is harmless; the password form is never sent twice.
                    if (form != null || e is SocketTimeoutException || e is HttpRequestTimeoutException) throw e
                    exchange(url, null, extra)
                }
                val location = response.headers[HttpHeaders.Location]
                if (response.status.value !in 300..399 || location == null) return ItuResponse(url, response)
                url = secureItuUrl(resolveUrl(url, location))
                // Browsers turn a redirected POST into a GET; tokens never travel to the next address.
                form = null
                extra = emptyMap()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: ItuException) {
            throw e
        } catch (e: Exception) {
            val at = url.substringBefore('?').substringAfter("://")
            throw if (e is SocketTimeoutException || e is HttpRequestTimeoutException) ItuException.Slow(at) else ItuException.Network(e, at)
        }
        throw ItuException.Unexpected("Too many redirects at ${url.substringBefore('?')}")
    }

    private suspend fun exchange(url: String, form: Map<String, String>?, headers: Map<String, String>): HttpResponse {
        val address = Url(url)
        val sent = cookies.get(address)
        val response = http.request {
            url(url)
            method = if (form == null) HttpMethod.Get else HttpMethod.Post
            header(HttpHeaders.UserAgent, USER_AGENT)
            header(HttpHeaders.AcceptLanguage, "tr-TR,tr;q=0.9,en;q=0.5")
            if (sent.isNotEmpty()) header(HttpHeaders.Cookie, sent.joinToString("; ", transform = ::renderCookieHeader))
            headers.forEach { (name, value) -> header(name, value) }
            form?.let { data -> setBody(FormDataContent(parameters { data.forEach { (k, v) -> append(k, v) } })) }
        }
        response.headers.getAll(HttpHeaders.SetCookie).orEmpty().mapNotNull(::readCookie).forEach { cookies.addCookie(address, it) }
        return response
    }

    /**
     * Ktor's HttpCookies plugin fails the whole request over one cookie it can't read, e.g. for an odd date.
     * Browsers keep such a cookie and ignore the date.
     */
    private fun readCookie(header: String): Cookie? =
        runCatching { parseServerSetCookieHeader(header) }.getOrNull()
            ?: runCatching {
                parseServerSetCookieHeader(header.split(';').filterNot { it.trim().startsWith("expires", ignoreCase = true) }.joinToString(";"))
            }.getOrNull()

    companion object {
        fun client(engine: HttpClientEngine): HttpClient = HttpClient(engine) { setUp() }

        private fun HttpClientConfig<*>.setUp() {
            followRedirects = false
            expectSuccess = false
            install(HttpTimeout) {
                connectTimeoutMillis = 15_000
                requestTimeoutMillis = 90_000
                // Kepler can stay silent for a while before it answers; the engines give up after 10 seconds by default.
                socketTimeoutMillis = 60_000
            }
        }
    }
}

/** ITU addresses only, always over HTTPS (some ITU redirects still say http://). */
fun secureItuUrl(url: String): String {
    val builder = URLBuilder().takeFrom(url)
    if (builder.host != "itu.edu.tr" && !builder.host.endsWith(".itu.edu.tr")) {
        throw ItuException.Unexpected("Refused to leave ITU for ${builder.host}")
    }
    if (builder.protocol == URLProtocol.HTTP) {
        builder.protocol = URLProtocol.HTTPS
        builder.port = URLProtocol.HTTPS.defaultPort
    }
    return builder.buildString()
}
