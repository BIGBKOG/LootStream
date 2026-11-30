package com.example.data.remote

import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor

internal object HttpLoggingConfigurator {
    private val sensitiveQueryRegex =
        Regex("([?&](?:apikey|api_key|token|access_token|secret|pin|quickCode)=)[^&\\s]+", RegexOption.IGNORE_CASE)

    fun sanitizeLogMessage(message: String): String {
        return sensitiveQueryRegex.replace(message) { match ->
            "${match.groupValues[1]}<REDACTED>"
        }
    }

    fun configure(builder: OkHttpClient.Builder): OkHttpClient.Builder {
        val interceptor = HttpLoggingInterceptor { message ->
            okhttp3.internal.platform.Platform.get().log(sanitizeLogMessage(message))
        }.apply {
            level = HttpLoggingInterceptor.Level.BASIC
            redactHeader("Authorization")
            redactHeader("Cookie")
            redactHeader("Set-Cookie")
            redactHeader("X-Api-Key")
        }
        return builder.addInterceptor(interceptor)
    }
}
