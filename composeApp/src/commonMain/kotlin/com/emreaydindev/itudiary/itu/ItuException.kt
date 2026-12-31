package com.emreaydindev.itudiary.itu

import com.emreaydindev.itudiary.itu.auth.Identity

sealed class ItuException(message: String, cause: Throwable? = null) : Exception(message, cause) {
    /** No saved ITU account. */
    class NotSignedIn : ItuException("Not signed in to ITU")

    /** girisv3 showed the form again after the password was posted. [detail] is ITU's own message, if any. */
    class WrongCredentials(val detail: String?) : ItuException(detail ?: "ITU rejected the login")

    /** The account has several student records (transfer, double major) and none was chosen yet. */
    class IdentityChoiceRequired(val identities: List<Identity>) : ItuException("Choose a student record")

    class Network(cause: Throwable) : ItuException("Network error: ${cause.message}", cause)

    /** ITU answered with something this app doesn't understand. */
    class Unexpected(message: String) : ItuException(message)
}
