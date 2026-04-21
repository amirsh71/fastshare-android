package com.amirsh71.fastshare.upload

import okhttp3.MediaType
import okhttp3.RequestBody
import okio.BufferedSink
import okio.source
import java.io.InputStream

/**
 * Streams an [InputStream] directly into OkHttp's [BufferedSink]
 * without ever loading the entire file into a byte array.
 *
 * This is the key to supporting large files (e.g. 4K video) without
 * running out of memory.
 */
class StreamingRequestBody(
    private val inputStream: InputStream,
    private val mediaType: MediaType?
) : RequestBody() {

    override fun contentType(): MediaType? = mediaType

    /** -1 signals to OkHttp that the content-length is unknown (chunked transfer). */
    override fun contentLength(): Long = -1L

    override fun writeTo(sink: BufferedSink) {
        inputStream.source().use { source ->
            sink.writeAll(source)
        }
    }
}
