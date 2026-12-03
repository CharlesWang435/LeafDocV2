package com.leafdoc.app.data.remote.ai

import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.Response
import timber.log.Timber
import java.io.IOException
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Suspending, cancellable OkHttp call. Unlike `execute()`, cancelling the coroutine cancels the
 * HTTP request instead of leaving a blocked thread waiting for the server.
 */
suspend fun Call.await(): Response = suspendCancellableCoroutine { cont ->
    cont.invokeOnCancellation { runCatching { cancel() } }
    enqueue(object : Callback {
        override fun onResponse(call: Call, response: Response) {
            cont.resume(response)
        }

        override fun onFailure(call: Call, e: IOException) {
            if (!cont.isCancelled) cont.resumeWithException(e)
        }
    })
}

/** Thrown for HTTP statuses that are worth retrying (rate limit / transient server errors). */
class RetryableHttpException(val code: Int, message: String) : IOException(message)

private val RETRYABLE_CODES = setOf(408, 429, 500, 502, 503, 504, 529)

fun isRetryableStatus(code: Int) = code in RETRYABLE_CODES

/**
 * Retries [block] on network failures and retryable HTTP statuses with exponential backoff
 * (capped at [maxDelayMs], with jitter so retries don't arrive in lockstep). The defaults keep
 * trying for about 1.5 minutes, which rides out short "model overloaded" (503) spells without
 * switching models. Anything else (bad API key, malformed request, parse errors) fails immediately.
 */
suspend fun <T> retryWithBackoff(
    times: Int = 6,
    initialDelayMs: Long = 2_000,
    maxDelayMs: Long = 20_000,
    block: suspend () -> T
): T {
    var delayMs = initialDelayMs
    repeat(times) { attempt ->
        try {
            return block()
        } catch (e: IOException) {
            val wait = delayMs + (0..delayMs / 4).random()
            Timber.w("AI request attempt ${attempt + 1} failed (${e.message}); retrying in ${wait}ms")
            delay(wait)
        }
        delayMs = (delayMs * 2).coerceAtMost(maxDelayMs)
    }
    return block()
}
