package com.emreaydindev.itudiary

import com.emreaydindev.itudiary.data.*
import com.emreaydindev.itudiary.data.model.DeadlineType
import com.emreaydindev.itudiary.itu.ItuException
import com.emreaydindev.itudiary.itu.auth.*
import com.emreaydindev.itudiary.itu.kepler.KeplerClient
import com.emreaydindev.itudiary.itu.ninova.NinovaClient
import io.ktor.client.engine.mock.*
import io.ktor.client.request.HttpRequestData
import io.ktor.http.*
import io.ktor.http.content.OutgoingContent
import kotlin.test.*
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext

/** Signing in against a stand-in for girisv3, Kepler and Ninova. */
class SessionTest {
    private class FakeItu(val password: String = "right", val identities: Boolean = false) {
        val requests = mutableListOf<HttpRequestData>()
        var keplerAlive = false
        var ssoAlive = false
        var rejectTokenOnce = false
        var finalsHang = false
        val posts get() = requests.filter { it.method == HttpMethod.Post }

        private val login = "https://girisv3.itu.edu.tr/Login.aspx?subSessionId=1&currentURL=https%3a%2f%2fobs.itu.edu.tr%2fback"

        val engine = MockEngine { request ->
            requests += request
            val url = request.url
            // ITU mixes up a repeated parameter, and one page's parameters don't belong on the next.
            url.parameters.names().forEach { assertTrue(url.parameters.getAll(it)!!.size <= 1, "repeated $it in $url") }
            if (url.host != "girisv3.itu.edu.tr") assertNull(url.parameters["subSessionId"], "leftover in $url")
            fun redirect(to: String, cookie: String? = null) = respond("", HttpStatusCode.Found, headers {
                append(HttpHeaders.Location, to)
                cookie?.let { append(HttpHeaders.SetCookie, "$it; expires=someday; path=/; secure; HttpOnly") }
            })
            fun html(body: String) = respond(body, HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "text/html; charset=utf-8"))
            val cookies = request.headers[HttpHeaders.Cookie].orEmpty()
            when {
                url.host == "girisv3.itu.edu.tr" && request.method == HttpMethod.Post -> {
                    val form = (request.body as OutgoingContent.ByteArrayContent).bytes().decodeToString().replace("+", "%20").parseUrlEncodedParameters()
                    if (form["ctl00\$ContentPlaceHolder1\$tbPassword"] != password) html(LOGIN_PAGE.replace("%ERROR%", "Kullanıcı adı veya şifre hatalı"))
                    else {
                        assertEquals("abc+/=", form["__VIEWSTATE"])
                        assertNull(form["remember"])
                        assertEquals("Öğrenci", form["ctl00\$ContentPlaceHolder1\$hfAppName"])
                        assertEquals("Giriş / Login", form["ctl00\$ContentPlaceHolder1\$btnLogin"])
                        assertEquals("1", url.parameters["subSessionId"])
                        ssoAlive = true
                        redirect("http://obs.itu.edu.tr/back", "sso=1")
                    }
                }
                url.host == "girisv3.itu.edu.tr" ->
                    if (ssoAlive) redirect("https://ninova.itu.edu.tr/back") else html(LOGIN_PAGE.replace("%ERROR%", ""))
                url.host == "obs.itu.edu.tr" -> when {
                    url.encodedPath == "/back" -> if (identities) redirect("/login/SelectIdentity") else redirect("/ogrenci/", "obs=yes").also { keplerAlive = true }
                    url.encodedPath == "/login/SelectIdentity" -> html(IDENTITY_PAGE)
                    url.encodedPath == "/login/SetIdentity" -> { keplerAlive = true; redirect("/ogrenci/", "obs=${url.parameters["id"]}") }
                    !keplerAlive -> redirect(login)
                    "obs=" !in cookies -> error("Kepler's cookie was not sent back")
                    url.encodedPath == "/ogrenci/" -> html("home")
                    url.encodedPath == "/ogrenci/auth/jwt" -> html("\"a.b.c\"")
                    request.headers[HttpHeaders.Authorization] != "Bearer a.b.c" -> respond("", HttpStatusCode.Unauthorized)
                    rejectTokenOnce -> { rejectTokenOnce = false; respond("", HttpStatusCode.Unauthorized) }
                    "DonemListesi" in url.encodedPath -> html(SEMESTERS)
                    url.encodedPath.endsWith("/DersTakvimi/806") -> html(SCHEDULE)
                    // Next semester is listed already, without classes.
                    url.encodedPath.endsWith("/DersTakvimi/817") -> html("""{"kayitSinifResultList":[]}""")
                    finalsHang && url.encodedPath.endsWith("/FinalTakvimi") -> awaitCancellation()
                    url.encodedPath.endsWith("/FinalTakvimi") && url.parameters["donemId"] == "806" -> html(FINALS)
                    else -> respond("", HttpStatusCode.NotFound)
                }
                url.host == "ninova.itu.edu.tr" -> when {
                    url.encodedPath == "/back" -> redirect("/kampus", "nin=1")
                    "nin=1" !in cookies -> redirect(login)
                    url.encodedPath == "/Kampus1" -> html(NINOVA_HOME)
                    url.encodedPath.endsWith("DersDosyalari") && url.encodedQuery.isEmpty() -> html(NINOVA_FILES)
                    url.encodedPath.endsWith("DersDosyalari") && url.encodedQuery == "g2" -> html(NINOVA_FILES.replace("klasor", "ikon-zip"))
                    else -> html("page")
                }
                else -> error("Request left ITU: $url")
            }
        }

        fun session(password: String = "right", studentNo: String? = null, onIdentity: (Identity) -> Unit = {}) =
            ItuSession(ItuSession.client(engine), { Credentials("user", password, studentNo) }, { onIdentity(it) })
    }

    private fun OutgoingContent.ByteArrayContent.text() = bytes().decodeToString()

    @Test fun signsInAndReadsKepler() = runTest {
        val itu = FakeItu()
        val kepler = KeplerClient(itu.session())
        assertEquals(listOf("21345", "21400"), kepler.schedule().map { it.crn })
        assertEquals(1, kepler.finals().size)
        assertEquals(1, itu.posts.size)
        assertTrue(itu.requests.all { it.url.protocol == URLProtocol.HTTPS }, "http:// redirects are upgraded")
    }

    @Test fun hangingFinalsCostNothingElse() = runTest { withContext(Dispatchers.Default) { // Real time: the limit must not race the test clock.
        val itu = FakeItu().apply { finalsHang = true }
        val platform = MemoryFiles()
        val repository = AppRepository(platform)
        val secrets = object : SecretStore {
            val kept = mutableMapOf<String, String?>()
            override fun get(key: String) = kept[key]
            override fun set(key: String, value: String?) { kept[key] = value }
        }
        val documents = object : DocumentAccess {
            override suspend fun pick() = null
            override fun open(path: String) = false
            override suspend fun pdfText(path: String) = null
        }
        val sync = SyncService(repository, secrets, Library(repository, platform, documents), itu.engine, 500.milliseconds)
        var told = 0
        val result = sync.signIn("user", "right") {
            told = repository.state.value.courses.size
        }
        assertEquals(2, told, "the program is in before the rest finishes")
        assertNull(result.error, "$result")
        assertIs<ItuException.Slow>(result.finals)
        val state = repository.state.value
        assertNotNull(state.settings.lastSync)
        assertTrue(state.ninovaFiles.isNotEmpty())
        itu.finalsHang = false
        assertNull(sync.sync().finals)
        assertTrue(repository.state.value.deadlines.any { it.type == DeadlineType.FINAL })
    } }

    private class MemoryFiles : FileStore {
        val kept = mutableMapOf<String, ByteArray>()
        override suspend fun read(path: String) = kept[path]
        override suspend fun write(path: String, bytes: ByteArray) { kept[path] = bytes }
        override suspend fun delete(path: String) { kept.remove(path) }
    }

    @Test fun wrongPasswordIsPostedOnceWithItusMessage() = runTest {
        val itu = FakeItu()
        val error = assertFailsWith<ItuException.WrongCredentials> { KeplerClient(itu.session("wrong")).schedule() }
        assertEquals("Kullanıcı adı veya şifre hatalı", error.detail)
        assertEquals(1, itu.posts.size)
    }

    @Test fun noAccountMeansNoRequests() = runTest {
        val itu = FakeItu()
        assertFailsWith<ItuException.NotSignedIn> {
            KeplerClient(ItuSession(ItuSession.client(itu.engine), { null })).schedule()
        }
        assertTrue(itu.requests.isEmpty())
    }

    @Test fun severalStudentRecordsNeedAChoice() = runTest {
        val open = assertFailsWith<ItuException.IdentityChoiceRequired> {
            KeplerClient(FakeItu(identities = true).session()).schedule()
        }
        assertEquals(2, open.identities.size)
        var used: Identity? = null
        val chosen = FakeItu(identities = true)
        KeplerClient(chosen.session(studentNo = "150240111") { used = it }).schedule()
        assertEquals("Bilgisayar Mühendisliği", used?.programme)
        assertTrue(chosen.requests.any { it.headers[HttpHeaders.Cookie].orEmpty().contains("obs=2") })
    }

    @Test fun expiredTokenAndSessionAreRenewed() = runTest {
        val itu = FakeItu()
        val kepler = KeplerClient(itu.session())
        kepler.schedule()
        itu.rejectTokenOnce = true
        kepler.schedule()
        itu.keplerAlive = false
        itu.ssoAlive = false
        kepler.schedule()
        assertEquals(2, itu.posts.size)
    }

    @Test fun secondSiteReusesTheSignIn() = runTest {
        val itu = FakeItu()
        val session = itu.session()
        KeplerClient(session).schedule()
        val ninova = NinovaClient(session)
        assertEquals(3, ninova.courses().size)
        assertEquals(1, itu.posts.size)
        val files = ninova.files("/Sinif/100.200")
        assertEquals(listOf("", "Slaytlar", "Slaytlar"), files.map { it.folder })
        assertFailsWith<ItuException.Unexpected> { ninova.download("/Sinif/100.200/DersDosyalari?g9") }
    }

    @Test fun aDroppedPageIsReadAgainButThePasswordIsNotSentAgain() = runTest {
        val sent = mutableListOf<HttpMethod>()
        var dropped = false
        val engine = MockEngine { request ->
            sent += request.method
            if (request.method == HttpMethod.Post) error("reset [url=https://girisv3.itu.edu.tr/Login.aspx?ticket=secret, x]")
            if (!dropped) { dropped = true; error("reset") }
            if (request.url.host == "girisv3.itu.edu.tr") respond(LOGIN_PAGE)
            else respond("", HttpStatusCode.Found, headersOf(HttpHeaders.Location, "https://girisv3.itu.edu.tr/Login.aspx"))
        }
        val session = ItuSession(ItuSession.client(engine), { Credentials("u", "p", null) })
        val error = assertFailsWith<ItuException.Network> { session.signIn(KeplerClient.SITE) }
        assertEquals(listOf(HttpMethod.Get, HttpMethod.Get, HttpMethod.Get, HttpMethod.Post), sent)
        assertTrue(error.message!!.startsWith("girisv3.itu.edu.tr/Login.aspx: "), error.message)
        assertFalse("secret" in error.message!!)
    }

    @Test fun linksResolveAsInABrowser() {
        val page = "https://girisv3.itu.edu.tr/a/Login.aspx?subSessionId=1&currentURL=https%3a%2f%2fobs.itu.edu.tr%2f"
        fun check(link: String, expected: String) = assertEquals(expected, resolveUrl(page, link), link)
        check("./Login.aspx?subSessionId=1&currentURL=https%3a%2f%2fobs.itu.edu.tr%2f", page)
        check("/kampus", "https://girisv3.itu.edu.tr/kampus")
        check("../x?y=../z", "https://girisv3.itu.edu.tr/x?y=../z")
        check("b/c", "https://girisv3.itu.edu.tr/a/b/c")
        check("..", "https://girisv3.itu.edu.tr/")
        check("?g2", "https://girisv3.itu.edu.tr/a/Login.aspx?g2")
        check("https://obs.itu.edu.tr/ogrenci/", "https://obs.itu.edu.tr/ogrenci/")
        check("//obs.itu.edu.tr/q", "https://obs.itu.edu.tr/q")
        check("", page)
        check("#top", page)
        assertEquals("https://obs.itu.edu.tr/x", resolveUrl("https://obs.itu.edu.tr", "x"))
    }

    @Test fun neverLeavesItu() {
        assertFailsWith<ItuException.Unexpected> { secureItuUrl("https://itu.edu.tr.example.com/") }
        assertFailsWith<ItuException.Unexpected> { secureItuUrl("https://example.com/") }
        assertEquals("https://obs.itu.edu.tr/a?b=1", secureItuUrl("http://obs.itu.edu.tr/a?b=1"))
    }

    @Test fun passwordIsNotSentToAnotherItuHost() = runTest {
        var posted = false
        val engine = MockEngine { request ->
            if (request.method == HttpMethod.Post) posted = true
            if (request.url.host == "girisv3.itu.edu.tr") respond(LOGIN_PAGE.replace("./Login.aspx", "https://web.itu.edu.tr/x").also { assertTrue("web.itu.edu.tr" in it) })
            else respond("", HttpStatusCode.Found, headersOf(HttpHeaders.Location, "https://girisv3.itu.edu.tr/Login.aspx"))
        }
        val session = ItuSession(ItuSession.client(engine), { Credentials("u", "p", null) })
        assertFailsWith<ItuException.Unexpected> { session.signIn(KeplerClient.SITE) }
        assertFalse(posted)
    }
}
