package dev.onelenyk.laas.network.interceptor

import io.ktor.client.plugins.api.*
import io.ktor.client.request.*
import io.ktor.client.statement.*
import io.ktor.http.*
import io.ktor.util.*
import android.util.Log

val RequestResponseLogging = createClientPlugin("RequestResponseLogging") {
    onRequest { request, _ ->
        Log.d("Network", "→ ${request.method.value} ${request.url}")
        val contentType = request.headers[HttpHeaders.ContentType]
        Log.d("Network", "→ Content-Type: $contentType")
    }

    onResponse { response ->
        Log.d("Network", "← ${response.status.value} ${response.request.url}")
        val contentType = response.headers[HttpHeaders.ContentType]
        Log.d("Network", "← Content-Type: $contentType")
    }
}
