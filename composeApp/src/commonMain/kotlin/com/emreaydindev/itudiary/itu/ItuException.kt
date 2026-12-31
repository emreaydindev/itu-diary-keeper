package com.emreaydindev.itudiary.itu

import com.emreaydindev.itudiary.itu.auth.Identity

sealed class ItuException(message: String, cause: Throwable? = null) : Exception(message, cause) {
    /** No saved ITU account. */
    class NotSignedIn : ItuException("Not signed in to ITU")

    /** girisv3 showed the form again after the password was posted. [detail] is ITU's own message, if any. */
    class WrongCredentials(val detail: String?) : ItuException(detail ?: "ITU rejected the login")

    /** The account has several student records (transfer, double major) and none was chosen yet. */
    class IdentityChoiceRequired(val identities: List<Identity>) : ItuException("Choose a student record")

    /** No usable answer from [at], an address without its query: that can carry sign-in tickets. */
    class Network(cause: Throwable, at: String = "") : ItuException(
        listOf(at, cause::class.simpleName.orEmpty(), cause.message.orEmpty().replace(ADDRESS, "").trim().take(120))
            .filter { it.isNotEmpty() }.joinToString(": "),
        cause,
    )

    /** [at] took too long to answer. */
    class Slow(at: String) : ItuException(at)

    /** ITU answered with something this app doesn't understand. */
    class Unexpected(message: String) : ItuException(message)
}

/** Addresses inside error messages, which may carry a query. */
private val ADDRESS = Regex("""\[?(url=)?https?://[^\s\],]+""")
