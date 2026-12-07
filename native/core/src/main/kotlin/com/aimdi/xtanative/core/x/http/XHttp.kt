package com.aimdi.xtanative.core.x.http

import com.aimdi.xtanative.core.net.AppProxy
import java.io.IOException
import java.io.InterruptedIOException
import java.net.SocketTimeoutException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

/**
 * One HTTP answer, read whole: X's pages and JSON, and the other networks'
 * feeds, are small enough. [OkHttpXHttp] reads no more than
 * [OkHttpXHttp.MAX_BODY_BYTES] of it.
 */
class XResponse(val code: Int, val body: String, private val headers: Map<String, List<String>> = emptyMap()) {
    val isSuccessful: Boolean get() = code in 200..299

    fun header(name: String): String? =
        headers.entries.firstOrNull { it.key.equals(name, ignoreCase = true) }?.value?.firstOrNull()

    /** Every value of a header sent more than once, such as Set-Cookie. */
    fun headers(name: String): List<String> =
        headers.entries.filter { it.key.equals(name, ignoreCase = true) }.flatMap { it.value }
}

/** The requests XTA Native makes. An interface, so tests can stand in for x.com. */
fun interface XHttp {
    suspend fun get(url: HttpUrl, headers: Map<String, String>, followRedirects: Boolean): XResponse

    /** An empty POST: X hands out guest tokens no other way. */
    suspend fun post(url: HttpUrl, headers: Map<String, String>): XResponse =
        throw UnsupportedOperationException("POST $url")

    /** A POST carrying [body] as [contentType]: some networks read through POST (GraphQL forms). */
    suspend fun post(url: HttpUrl, headers: Map<String, String>, body: String, contentType: String): XResponse =
        throw UnsupportedOperationException("POST $url")
}

/**
 * [XHttp] over one shared OkHttp client, so every request reuses the
 * connection pool. A GET that fails before an answer, or that X answers with
 * 502–504, is tried once more, as XTA's getXResponse does; not one that timed
 * out, nor when the read's [XRequestBudget] has no time left for it. Each call
 * waits no longer than what is left of that budget. An answer longer than
 * [MAX_BODY_BYTES] fails with [ResponseTooLargeException] and is not asked
 * for again: the same server would send it again.
 */
class OkHttpXHttp(client: OkHttpClient = defaultClient) : XHttp {
    // A redirect to another site never carries the reader's cookies or tokens there.
    private val client = CredentialGuard.on(client)
    private val noRedirects = client.newBuilder().followRedirects(false).followSslRedirects(false).build()

    override suspend fun get(url: HttpUrl, headers: Map<String, String>, followRedirects: Boolean): XResponse {
        val budget = coroutineContext[XRequestBudget]
        val caller = if (followRedirects) client else noRedirects
        val request = Request.Builder().url(url).apply { headers.forEach { (name, value) -> header(name, value) } }.build()
        try {
            val first = caller.send(request, budget)
            if (first.code !in 502..504 || !hasTimeToRetry(budget)) return first
        } catch (error: InterruptedIOException) {
            throw error
        } catch (error: ResponseTooLargeException) {
            throw error
        } catch (error: IOException) {
            if (!hasTimeToRetry(budget)) throw error
        }
        delay(RETRY_DELAY_MILLIS)
        return caller.send(request, budget)
    }

    override suspend fun post(url: HttpUrl, headers: Map<String, String>): XResponse {
        val request = Request.Builder().url(url).post(ByteArray(0).toRequestBody(null))
            .apply { headers.forEach { (name, value) -> header(name, value) } }.build()
        return client.send(request, coroutineContext[XRequestBudget])
    }

    override suspend fun post(url: HttpUrl, headers: Map<String, String>, body: String, contentType: String): XResponse {
        val request = Request.Builder().url(url).post(body.toRequestBody(contentType.toMediaType()))
            .apply { headers.forEach { (name, value) -> header(name, value) } }.build()
        return client.send(request, coroutineContext[XRequestBudget])
    }

    private suspend fun OkHttpClient.send(request: Request, budget: XRequestBudget?): XResponse = withContext(Dispatchers.IO) {
        val call = newCall(request)
        if (budget != null) {
            val left = budget.remainingMillis
            if (left < 1) throw SocketTimeoutException("The request's time is spent")
            val timeout = call.timeout()
            val millis = if (timeout.timeoutNanos() == 0L) left else minOf(left, TimeUnit.NANOSECONDS.toMillis(timeout.timeoutNanos()))
            timeout.timeout(millis, TimeUnit.MILLISECONDS)
        }
        // execute() blocks this thread; a caller that leaves cancels the call instead of waiting out its timeout.
        val leaving = launch(start = CoroutineStart.UNDISPATCHED) {
            try { awaitCancellation() } finally { call.cancel() }
        }
        try {
            call.execute().use { it.toXResponse() }
        } catch (error: IOException) {
            ensureActive()
            throw error
        } finally {
            leaving.cancel()
        }
    }

    private fun hasTimeToRetry(budget: XRequestBudget?) = budget == null || budget.remainingMillis > RETRY_DELAY_MILLIS

    private fun okhttp3.Response.toXResponse() = XResponse(code, body?.textUpTo(MAX_BODY_BYTES).orEmpty(), headers.toMultimap())

    companion object {
        private const val RETRY_DELAY_MILLIS = 200L

        /**
         * The longest answer a read takes, in bytes: far above the longest the
         * app reads (a page of X's timeline or a booru's JSON is a few MB, a
         * long podcast's feed some tens), and short of what would exhaust a
         * phone's memory when a server sends without end.
         */
        const val MAX_BODY_BYTES: Long = 64L * 1024 * 1024

        /** The client XTA's requests share; it derives from [AppProxy.client], so it takes the proxy the reader set. */
        val defaultClient: OkHttpClient = CredentialGuard.on(
            AppProxy.client.newBuilder()
                .connectTimeout(15, TimeUnit.SECONDS)
                .readTimeout(30, TimeUnit.SECONDS)
                .callTimeout(30, TimeUnit.SECONDS)
                .build(),
        )
    }
}
