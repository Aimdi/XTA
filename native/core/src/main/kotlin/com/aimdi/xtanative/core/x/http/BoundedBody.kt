package com.aimdi.xtanative.core.x.http

import java.io.IOException
import okhttp3.ResponseBody
import okhttp3.ResponseBody.Companion.asResponseBody
import okio.Buffer
import okio.ForwardingSource
import okio.Source
import okio.buffer

/**
 * An answer longer than [limit] bytes, given up on as it passed the limit
 * instead of read into memory whole: what a broken or hostile server sends
 * without end. An [IOException], so the read fails as one that lost its
 * connection does.
 */
class ResponseTooLargeException(val limit: Long) : IOException("The answer is longer than $limit bytes")

/**
 * The body as text, decoded as [ResponseBody.string] decodes it, read no
 * further than [limit] bytes: [ResponseTooLargeException] as soon as it
 * announces more or sends more.
 */
fun ResponseBody.textUpTo(limit: Long): String {
    val announced = contentLength()
    if (announced > limit) throw ResponseTooLargeException(limit)
    return LimitedSource(source(), limit).buffer().asResponseBody(contentType(), announced).string()
}

/** [source]'s bytes, failing once more than [limit] of them have come. */
private class LimitedSource(source: Source, private val limit: Long) : ForwardingSource(source) {
    private var read = 0L

    override fun read(sink: Buffer, byteCount: Long): Long {
        val count = super.read(sink, byteCount)
        if (count > 0) read += count
        if (read > limit) throw ResponseTooLargeException(limit)
        return count
    }
}
