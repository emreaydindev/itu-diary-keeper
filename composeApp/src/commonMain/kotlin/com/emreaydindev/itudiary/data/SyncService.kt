package com.emreaydindev.itudiary.data

import com.emreaydindev.itudiary.itu.ItuException
import com.emreaydindev.itudiary.itu.auth.Credentials
import com.emreaydindev.itudiary.itu.auth.Identity
import com.emreaydindev.itudiary.itu.auth.ItuSession
import com.emreaydindev.itudiary.itu.kepler.KeplerClient
import com.emreaydindev.itudiary.itu.ninova.NinovaClient
import io.ktor.client.engine.HttpClientEngine
import kotlin.coroutines.cancellation.CancellationException
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withTimeoutOrNull

/** How a sync went. Parts are independent: Ninova can fail while Kepler works. */
data class SyncResult(val kepler: ItuException? = null, val ninova: ItuException? = null, val finals: ItuException? = null) {
    val error: ItuException? get() = kepler ?: ninova
}

/** Signs in to ITU and brings the schedule, finals, homework, topics and file lists into the app. */
class SyncService(
    private val repository: AppRepository,
    private val secrets: SecretStore,
    private val library: Library,
    private val engine: HttpClientEngine,
    private val finalsLimit: Duration = 25.seconds,
) {
    private class Clients(session: ItuSession) {
        val kepler = KeplerClient(session)
        val ninova = NinovaClient(session)
    }

    private val lock = Mutex()
    private var clients: Clients? = null

    val hasAccount: Boolean get() = secrets.get(PASSWORD) != null

    /** Saves the account and syncs. A refused password is not kept. */
    suspend fun signIn(username: String, password: String, onSchedule: () -> Unit = {}): SyncResult {
        secrets.set(PASSWORD, password)
        repository.update {
            it.copy(settings = it.settings.copy(username = username, studentNo = null, signInNeeded = false))
        }
        lock.withLock { clients = null }
        return sync(onSchedule).also { if (it.error is ItuException.WrongCredentials) secrets.set(PASSWORD, null) }
    }

    /** Continues after [ItuException.IdentityChoiceRequired]. */
    suspend fun chooseIdentity(identity: Identity): SyncResult {
        repository.update { it.copy(settings = it.settings.copy(studentNo = identity.studentNo)) }
        return sync()
    }

    /** Forgets the account. Courses, attendance and notes stay. */
    suspend fun signOut() = lock.withLock {
        secrets.set(PASSWORD, null)
        clients = null
        repository.update {
            it.copy(settings = it.settings.copy(username = null, studentNo = null, signInNeeded = false, lastSync = null))
        }
    }

    /** [onSchedule] is told as soon as the program is in; the rest can take a while longer. */
    suspend fun sync(onSchedule: () -> Unit = {}): SyncResult = lock.withLock {
        val now = clients ?: Clients(newSession()).also { clients = it }
        val kepler = attempt {
            val schedule = now.kepler.schedule()
            repository.update { it.withKeplerSchedule(schedule) }
            onSchedule()
        }
        // After a refused password or an open question, asking Ninova would only repeat it.
        val stop = kepler is ItuException.WrongCredentials || kepler is ItuException.IdentityChoiceRequired ||
            kepler is ItuException.NotSignedIn
        val (finals, ninova) = coroutineScope {
            // Kepler's exam page can hang for minutes. It must not hold up or undo anything else.
            val exams = async {
                if (kepler != null) return@async null
                withTimeoutOrNull(finalsLimit) {
                    Answer(attempt { now.kepler.finals().let { found -> repository.update { it.withFinals(found) } } })
                }.let { if (it == null) ItuException.Slow("FinalTakvimi") else it.error }
            }
            val rest = if (stop) null else attempt { syncNinova(now.ninova) }
            exams.await() to rest
        }
        if (kepler is ItuException.WrongCredentials || ninova is ItuException.WrongCredentials) {
            clients = null
            repository.update { it.copy(settings = it.settings.copy(signInNeeded = true)) }
        } else if (kepler == null || (!stop && ninova == null)) {
            repository.update { it.copy(settings = it.settings.copy(signInNeeded = false, lastSync = Clock.System.now())) }
        }
        SyncResult(kepler, ninova, finals)
    }

    private suspend fun syncNinova(ninova: NinovaClient) {
        val listed = ninova.courses()
        val homework = ninova.homework()
        val state = repository.update { it.withNinovaCourses(listed).withHomework(homework) }
        // A few courses at a time: quick, without leaning on ITU's server.
        val free = Semaphore(3)
        coroutineScope {
            for (course in state.activeCourses) {
                val path = course.ninovaPath ?: continue
                launch {
                    free.withPermit {
                        // One course's odd page must not hide the others.
                        attempt {
                            val topics = ninova.topics(path)
                            repository.update { it.withNinovaTopics(course.id, topics) }
                        }
                        attempt {
                            val files = ninova.files(path)
                            repository.update { it.withNinovaFiles(course.id, files) }
                        }
                    }
                }
            }
        }
    }

    /** Downloads a Ninova file for offline use and search. Returns its stored path. */
    suspend fun downloadNinovaFile(url: String): String? = lock.withLock {
        val now = clients ?: Clients(newSession()).also { clients = it }
        library.saveNinovaFile(url, now.ninova.download(url))
    }

    private fun newSession() = ItuSession(
        http = ItuSession.client(engine),
        credentials = {
            val settings = repository.load().settings
            val username = settings.username
            val password = secrets.get(PASSWORD)
            if (username == null || password == null || settings.signInNeeded) null
            else Credentials(username, password, settings.studentNo)
        },
        onIdentity = { identity -> repository.update { it.copy(settings = it.settings.copy(studentNo = identity.studentNo)) } },
    )

    private class Answer(val error: ItuException?)

    private suspend fun attempt(block: suspend () -> Unit): ItuException? = try {
        block()
        null
    } catch (e: CancellationException) {
        throw e
    } catch (e: ItuException) {
        e
    } catch (e: Exception) {
        ItuException.Unexpected(e.message ?: e::class.simpleName.orEmpty())
    }

    private companion object {
        const val PASSWORD = "itu-password"
    }
}
