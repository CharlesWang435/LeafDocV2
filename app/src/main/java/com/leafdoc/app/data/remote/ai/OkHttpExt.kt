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
 * Retries [block] on network failures and retryable HTTP statuses with exponential backoff.
 * Anything else (bad API key, malformed request, parse errors) fails immediately.
 */
suspend fun <T> retryWithBackoff(
    times: Int = 2,
    initialDelayMs: Long = 1_500,
    block: suspend () -> T
): T {
    var delayMs = initialDelayMs
    repeat(times) { attempt ->
        try {
            return block()
        } catch (e: IOException) {
            Timber.w("AI request attempt ${attempt + 1} failed (${e.message}); retrying in ${delayMs}ms")
        }
        delay(delayMs)
        delayMs *= 2
    }
    return block()
}
