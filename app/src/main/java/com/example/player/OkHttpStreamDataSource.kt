package com.example.player

import android.content.Context
import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.BaseDataSource
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.HttpDataSource
import com.example.data.remote.ApiClient
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.io.IOException
import java.io.InputStream
import java.util.concurrent.TimeUnit

@UnstableApi
class OkHttpStreamDataSource(
    private val context: Context,
    private val client: OkHttpClient
) : BaseDataSource(/* isNetwork = */ true) {

    class Factory(context: Context) : DataSource.Factory {
        private val appContext = context.applicationContext
        private val streamClient: OkHttpClient by lazy {
            ApiClient.getNoCacheOkHttpClient(appContext).newBuilder()
                .connectTimeout(12_000L, TimeUnit.MILLISECONDS)
                .readTimeout(35_000L, TimeUnit.MILLISECONDS)
                .writeTimeout(25_000L, TimeUnit.MILLISECONDS)
                .followRedirects(true)
                .followSslRedirects(true)
                .retryOnConnectionFailure(true)
                .build()
        }

        override fun createDataSource(): DataSource = OkHttpStreamDataSource(appContext, streamClient)
    }

    private var activeDataSpec: DataSpec? = null
    private var response: Response? = null
    private var responseByteStream: InputStream? = null
    private var opened = false
    private var bytesToRead = 0L
    private var bytesRead = 0L

    override fun open(dataSpec: DataSpec): Long {
        activeDataSpec = dataSpec
        bytesRead = 0L
        bytesToRead = 0L
        transferInitializing(dataSpec)

        val resolvedUrl = ApiClient.resolveActiveUrl(context, dataSpec.uri.toString())
        val requestBuilder = Request.Builder().url(resolvedUrl)

        var hasRangeHeader = false
        var hasUserAgent = false
        for ((key, value) in dataSpec.httpRequestHeaders) {
            if (key.equals("Range", ignoreCase = true)) {
                hasRangeHeader = true
            } else if (key.equals("User-Agent", ignoreCase = true)) {
                hasUserAgent = true
            }
            requestBuilder.header(key, value)
        }
        if (!hasUserAgent) {
            requestBuilder.header("User-Agent", "LootStream-Android/2.2.0")
        }
        if (!hasRangeHeader && (dataSpec.position > 0L || dataSpec.length != C.LENGTH_UNSET.toLong())) {
            val rangeValue = if (dataSpec.length != C.LENGTH_UNSET.toLong()) {
                val end = dataSpec.position + dataSpec.length - 1L
                "bytes=${dataSpec.position}-$end"
            } else {
                "bytes=${dataSpec.position}-"
            }
            requestBuilder.header("Range", rangeValue)
        }

        val method = dataSpec.httpMethodString
        val bodyBytes = dataSpec.httpBody
        val requestBody = when {
            bodyBytes != null -> bodyBytes.toRequestBody(null)
            method.equals("POST", ignoreCase = true) || method.equals("PUT", ignoreCase = true) ->
                ByteArray(0).toRequestBody(null)
            else -> null
        }
        requestBuilder.method(method, requestBody)

        val executedResponse = try {
            client.newCall(requestBuilder.build()).execute()
        } catch (e: IOException) {
            throw HttpDataSource.HttpDataSourceException.createForIOException(
                e,
                dataSpec,
                HttpDataSource.HttpDataSourceException.TYPE_OPEN
            )
        }

        response = executedResponse
        val body = executedResponse.body
        if (!executedResponse.isSuccessful) {
            val headerFields = executedResponse.headers.toMultimap()
            val errorBody = runCatching { body?.bytes() ?: ByteArray(0) }.getOrDefault(ByteArray(0))
            closeConnectionQuietly()
            throw HttpDataSource.InvalidResponseCodeException(
                executedResponse.code,
                executedResponse.message,
                null,
                headerFields,
                dataSpec,
                errorBody
            )
        }

        if (body == null) {
            closeConnectionQuietly()
            throw HttpDataSource.HttpDataSourceException(
                "Empty response body",
                dataSpec,
                PlaybackException.ERROR_CODE_IO_UNSPECIFIED,
                HttpDataSource.HttpDataSourceException.TYPE_OPEN
            )
        }

        val contentLength = body.contentLength()
        bytesToRead = when {
            dataSpec.length != C.LENGTH_UNSET.toLong() -> dataSpec.length
            contentLength != -1L -> contentLength
            else -> C.LENGTH_UNSET.toLong()
        }

        responseByteStream = body.byteStream()
        opened = true
        transferStarted(dataSpec)
        return bytesToRead
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (length == 0) return 0
        val stream = responseByteStream ?: return C.RESULT_END_OF_INPUT
        val spec = activeDataSpec ?: return C.RESULT_END_OF_INPUT

        val maxRead = if (bytesToRead != C.LENGTH_UNSET.toLong()) {
            val remaining = bytesToRead - bytesRead
            if (remaining <= 0L) return C.RESULT_END_OF_INPUT
            minOf(length.toLong(), remaining).toInt()
        } else {
            length
        }

        val read = try {
            stream.read(buffer, offset, maxRead)
        } catch (e: IOException) {
            throw HttpDataSource.HttpDataSourceException.createForIOException(
                e,
                spec,
                HttpDataSource.HttpDataSourceException.TYPE_READ
            )
        }

        if (read == -1) return C.RESULT_END_OF_INPUT
        bytesRead += read
        bytesTransferred(read)
        return read
    }

    override fun getUri(): Uri? =
        response?.request?.url?.toString()?.let { Uri.parse(it) } ?: activeDataSpec?.uri

    override fun getResponseHeaders(): Map<String, List<String>> =
        response?.headers?.toMultimap() ?: emptyMap()

    override fun close() {
        activeDataSpec = null
        closeConnectionQuietly()
        if (opened) {
            opened = false
            transferEnded()
        }
    }

    private fun closeConnectionQuietly() {
        runCatching { responseByteStream?.close() }
        runCatching { response?.close() }
        responseByteStream = null
        response = null
    }
}
