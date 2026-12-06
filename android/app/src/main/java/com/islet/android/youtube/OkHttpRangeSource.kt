package com.islet.android.youtube

import java.io.IOException
import java.util.concurrent.atomic.AtomicReference
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * Fetches byte ranges from a URL using OkHttp. Supports range requests with fallback
 * to full-file download if the server doesn't support ranges.
 */
class OkHttpRangeSource(
    private val url: String,
    private val httpClient: OkHttpClient,
    private val userAgent: String? = null
) : RangeSource {
    
    /**
     * The last HTTP status code received, for error handling.
     * 403/404/410 indicate the URL has expired and should be refreshed.
     */
    private val lastCode = AtomicReference(0)
    
    override fun open(start: Long, endInclusive: Long?): RangeResponse {
        val request = Request.Builder()
            .url(url)
            .apply {
                // Add Range header for this chunk
                val rangeHeader = if (endInclusive != null) {
                    "bytes=$start-$endInclusive"
                } else {
                    "bytes=$start-"
                }
                header("Range", rangeHeader)
                
                // Send the User-Agent that YouTube issued the URL for
                if (userAgent != null) {
                    header("User-Agent", userAgent)
                }
            }
            .build()
        
        val response = try {
            httpClient.newCall(request).execute()
        } catch (e: IOException) {
            throw IOException("Failed to open range $start-$endInclusive: ${e.message}", e)
        }
        
        lastCode.set(response.code)
        
        // Check for URL rejection (expired, forbidden, etc)
        if (response.code in setOf(401, 403, 404, 410)) {
            response.close()
            throw StreamRejectedException(response.code)
        }
        
        // Check for other errors
        if (!response.isSuccessful) {
            response.close()
            throw IOException("HTTP ${response.code}: ${response.message}")
        }
        
        val body = response.body ?: run {
            response.close()
            throw IOException("Empty response body")
        }
        
        return OkHttpRangeResponse(
            code = response.code,
            contentType = response.header("Content-Type"),
            contentRange = response.header("Content-Range"),
            contentLength = body.contentLength(),
            body = body.byteStream(),
            response = response
        )
    }
    
    /**
     * The HTTP code from the last [open] attempt. Used for error reporting.
     * Returns 0 if never opened, or the last code if the stream was rejected.
     */
    fun lastStatusCode(): Int = lastCode.get()
}

/**
 * One byte-range response from OkHttp.
 */
private class OkHttpRangeResponse(
    override val code: Int,
    override val contentType: String?,
    override val contentRange: String?,
    override val contentLength: Long,
    override val body: java.io.InputStream,
    private val response: okhttp3.Response
) : RangeResponse {
    
    @Volatile
    private var cancelled = false
    
    override fun cancel() {
        cancelled = true
        try {
            response.close()
        } catch (_: Exception) {
            // Already closed or error
        }
    }
    
    override fun close() {
        cancel()
    }
}
