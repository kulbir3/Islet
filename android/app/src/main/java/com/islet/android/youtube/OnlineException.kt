package com.islet.android.youtube

import org.schabi.newpipe.extractor.exceptions.ContentNotAvailableException
import org.schabi.newpipe.extractor.exceptions.ExtractionException
import org.schabi.newpipe.extractor.exceptions.ReCaptchaException
import java.io.IOException

/**
 * An error with a message that is safe to show to the user.
 * [retryable] tells background work whether trying again could help.
 */
class OnlineException(
    message: String,
    val retryable: Boolean = false,
    cause: Throwable? = null
) : Exception(message, cause)

/**
 * Maps low-level failures to a short, readable [OnlineException].
 * [subject] is what was being loaded ("track", "playlist") so the message reads naturally.
 */
fun Throwable.toOnlineException(subject: String = "track"): OnlineException = when (this) {
    is OnlineException -> this
    is ContentNotAvailableException -> OnlineException(
        "This $subject isn't available. It may be private, deleted or blocked in your region.",
        retryable = false,
        cause = this
    )
    is ReCaptchaException -> OnlineException(
        "YouTube asked for a verification check. Try again in a few minutes.",
        retryable = true,
        cause = this
    )
    is IOException -> OnlineException(
        "Network problem. Check your connection and try again.",
        retryable = true,
        cause = this
    )
    is ExtractionException -> OnlineException(
        "Couldn't read this item from YouTube. The app may need an update.",
        retryable = false,
        cause = this
    )
    // An error we don't recognise is more likely a hiccup than a verdict on the track, so it is
    // never remembered as permanent and the next try is allowed to go through.
    else -> OnlineException(message ?: "Something went wrong", retryable = true, cause = this)
}
