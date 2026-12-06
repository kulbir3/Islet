package com.islet.android.youtube

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withTimeout

/** Who is waiting for a stream. Playback never queues behind a batch of downloads. */
enum class ResolvePriority { INTERACTIVE, BACKGROUND }

/**
 * Turns a video id into a playable [YoutubeAudio], and makes sure that is done once, not once per
 * caller.
 *
 * Extracting a stream from YouTube takes several sequential requests, so it is slow compared to
 * the 8 second HTTP timeouts of the media player. Everything here exists so that cost is paid
 * once, early and off the player's clock:
 *
 * - **De-duplication:** simultaneous requests for one video share a single extraction. The player
 *   asks for the same file several times (probe, seek, retry), and every ask used to start its own.
 * - **Real expiry:** results are cached until shortly before the expiry YouTube put in the URL,
 *   not for a fixed few minutes, so replaying a song is instant.
 * - **Priority gates:** playback and downloads have separate concurrency limits, so a playlist
 *   download cannot delay the song you just tapped, and cannot hammer YouTube either.
 * - **Retries:** transient failures are retried with a growing delay; permanent ones
 *   ("private video") fail immediately and are remembered briefly.
 * - **Rejected URLs:** a caller that got HTTP 403/410 for a URL passes it back as [rejectedUrl], which
 *   evicts exactly that URL (and never a newer one) before a fresh extraction.
 */
class StreamResolver(
    private val backgroundScope: CoroutineScope,
    private val extract: suspend (videoId: String) -> YoutubeAudio,
    private val clock: () -> Long = System::currentTimeMillis,
    interactiveSlots: Int = 2,
    backgroundSlots: Int = 2,
    private val attemptTimeoutMs: Long = 25_000L,
    private val maxAttempts: Int = 3,
    private val retryBackoffMs: Long = 1_000L,
    private val fallbackTtlMs: Long = 20 * 60_000L,
    private val maxTtlMs: Long = 3 * 60 * 60_000L,
    private val expiryMarginMs: Long = 2 * 60_000L,
    private val permanentFailureMemoryMs: Long = 30_000L,
    private val maxEntries: Int = 64
) {
    private class Entry(val audio: YoutubeAudio, val validUntilMs: Long)
    private class Failure(val error: OnlineException, val untilMs: Long)

    private val lock = Any()
    private val cache = object : LinkedHashMap<String, Entry>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Entry>?) = size > maxEntries
    }
    private val permanentFailures = HashMap<String, Failure>()
    private val lastErrors = object : LinkedHashMap<String, OnlineException>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, OnlineException>?) = size > maxEntries
    }
    private val inFlight = HashMap<String, Deferred<YoutubeAudio>>()
    private val gates = mapOf(
        ResolvePriority.INTERACTIVE to Semaphore(interactiveSlots),
        ResolvePriority.BACKGROUND to Semaphore(backgroundSlots)
    )
    
    /**
     * Internal supervisor scope used for extractions. This scope is isolated from the
     * backgroundScope, so if one extraction fails, it does not cancel other extractions
     * or prevent future lookups.
     */
    private val extractionScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    
    init {
        // When the background scope is cancelled (e.g., on app lifecycle event),
        // also cancel the extraction scope to prevent resource leaks.
        backgroundScope.launch {
            try {
                awaitCancellation()
            } finally {
                extractionScope.cancel()
            }
        }
    }

    /**
     * Returns a playable stream for [videoId].
     *
     * @param rejectedUrl a URL the caller just got rejected (HTTP 403/410); it is dropped from the cache.
     * @param forceRefresh ignore everything remembered and extract again (used by a manual retry).
     * @throws OnlineException with a message that is safe to show to the user.
     */
    suspend fun resolve(
        videoId: String,
        priority: ResolvePriority = ResolvePriority.INTERACTIVE,
        rejectedUrl: String? = null,
        forceRefresh: Boolean = false
    ): YoutubeAudio {
        val pending: Deferred<YoutubeAudio> = synchronized(lock) {
            if (rejectedUrl != null && cache[videoId]?.audio?.url == rejectedUrl) cache.remove(videoId)
            if (forceRefresh) {
                cache.remove(videoId)
                permanentFailures.remove(videoId)
            } else {
                val cached = cache[videoId]
                if (cached != null) {
                    if (cached.validUntilMs > clock()) return cached.audio
                    cache.remove(videoId)
                }
                val failure = permanentFailures[videoId]
                if (failure != null) {
                    if (failure.untilMs > clock()) throw failure.error
                    permanentFailures.remove(videoId)
                }
            }
            inFlight.getOrPut(videoId) { startExtraction(videoId, priority) }
        }
        return pending.await()
    }

    /** A still-valid cached stream, without starting any work. */
    fun peek(videoId: String): YoutubeAudio? = synchronized(lock) {
        cache[videoId]?.takeIf { it.validUntilMs > clock() }?.audio
    }

    /** The most recent failure for [videoId], for showing a specific message. Cleared by a success. */
    fun lastError(videoId: String): OnlineException? = synchronized(lock) { lastErrors[videoId] }

    /** Starts resolving in the background so the result is ready when it is needed. */
    fun prefetch(videoId: String, priority: ResolvePriority = ResolvePriority.INTERACTIVE) {
        if (peek(videoId) != null) return
        backgroundScope.launch {
            try {
                resolve(videoId, priority)
            } catch (_: Exception) {
                // The failure is recorded in lastError and surfaces when the track is actually played.
            }
        }
    }

    /** Drops [url] from the cache if it is still the one stored for [videoId]. */
    fun invalidate(videoId: String, url: String) {
        synchronized(lock) {
            if (cache[videoId]?.audio?.url == url) cache.remove(videoId)
        }
    }

    fun clear() = synchronized(lock) {
        cache.clear()
        permanentFailures.clear()
        lastErrors.clear()
        inFlight.clear()
    }
    
    /**
     * Cancels all in-flight extractions and cleans up. Should be called when the resolver
     * is no longer needed (e.g., on app shutdown or lifecycle change).
     */
    fun shutdown() {
        clear()
        extractionScope.cancel()
    }

    private fun startExtraction(videoId: String, priority: ResolvePriority): Deferred<YoutubeAudio> =
        extractionScope.async {
            try {
                val audio = extractWithRetry(videoId, priority)
                synchronized(lock) {
                    lastErrors.remove(videoId)
                    val ttl = ttlFor(audio)
                    if (ttl > 0) cache[videoId] = Entry(audio, clock() + ttl)
                }
                audio
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                val error = e.toOnlineException()
                synchronized(lock) {
                    lastErrors[videoId] = error
                    if (!error.retryable) {
                        permanentFailures[videoId] = Failure(error, clock() + permanentFailureMemoryMs)
                    }
                }
                throw error
            } finally {
                synchronized(lock) { inFlight.remove(videoId) }
            }
        }

    private fun ttlFor(audio: YoutubeAudio): Long =
        if (audio.expiresAtMs > 0L) {
            minOf(audio.expiresAtMs - clock() - expiryMarginMs, maxTtlMs)
        } else {
            fallbackTtlMs
        }

    private suspend fun extractWithRetry(videoId: String, priority: ResolvePriority): YoutubeAudio {
        var last: OnlineException? = null
        for (attempt in 1..maxAttempts) {
            try {
                return extractOnce(videoId, priority)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                val mapped = e.toOnlineException()
                if (!mapped.retryable) throw mapped
                last = mapped
            }
            if (attempt < maxAttempts) delay(retryBackoffMs * attempt)
        }
        throw last ?: OnlineException("Couldn't load this track. Try again.", retryable = true)
    }

    /**
     * One extraction under the priority's concurrency gate. The timeout starts once a slot is held,
     * so waiting behind other extractions never counts against this one. The blocking network
     * call runs in its own coroutine so the timeout can walk away from it.
     */
    private suspend fun extractOnce(videoId: String, priority: ResolvePriority): YoutubeAudio =
        gates.getValue(priority).withPermit {
            val work = extractionScope.async(Dispatchers.IO) { extract(videoId) }
            try {
                withTimeout(attemptTimeoutMs) { work.await() }
            } catch (e: TimeoutCancellationException) {
                work.cancel()
                throw OnlineException(
                    "YouTube took too long to respond. Check your connection and try again.",
                    retryable = true,
                    cause = e
                )
            }
        }
}
