package com.doodleflow.core.data.remote

import com.doodleflow.core.domain.access.ServerConfig
import com.doodleflow.core.domain.engine.StorePurchase
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import javax.inject.Inject
import org.json.JSONObject

/** Identifies this installation to the server. Random, and unrelated to the phone or its owner. */
data class Installation(val id: String, val secret: String)

/** The few requests the app makes; the protocol is described in `docs/SERVER.md`. Blocking: call on an IO thread. */
class ServerClient @Inject constructor(private val config: ServerConfig) {

    class Catalogue(val text: String, val etag: String?)

    /** Null when the catalogue still is the one [etag] stands for. */
    fun templates(etag: String?): Catalogue? = request("GET", "/v1/templates") { connection ->
        etag?.let { connection.setRequestProperty("If-None-Match", it) }
        when (val status = connection.responseCode) {
            HttpURLConnection.HTTP_OK ->
                Catalogue(connection.inputStream.use { it.readBytes().decodeToString() }, connection.getHeaderField("ETag"))
            HttpURLConnection.HTTP_NOT_MODIFIED -> null
            else -> throw IOException("templates: HTTP $status")
        }
    }

    /** Sends [report] (JSON). The server ignores events it already has, so a repeated report does no harm. */
    fun report(installation: Installation, report: String) = request("POST", "/v1/usage") { connection ->
        connection.authorize(installation)
        connection.send(report)
        connection.expectSuccess()
    }

    /** False when the server knows that nothing was paid. Says nothing about who asks. */
    fun checkPurchase(purchase: StorePurchase): Boolean = request("POST", "/v1/purchases") { connection ->
        connection.send(JSONObject().put("receipt", purchase.receipt).put("signature", purchase.signature).toString())
        when (val status = connection.responseCode) {
            HttpURLConnection.HTTP_NO_CONTENT -> true
            HttpURLConnection.HTTP_PAYMENT_REQUIRED -> false
            else -> throw IOException("purchases: HTTP $status")
        }
    }

    /** Deletes the installation and everything it ever sent. */
    fun forget(installation: Installation) = request("DELETE", "/v1/usage") { connection ->
        connection.authorize(installation)
        connection.expectSuccess()
    }

    private fun HttpURLConnection.authorize(installation: Installation) =
        setRequestProperty("Authorization", "Bearer ${installation.id}.${installation.secret}")

    private fun HttpURLConnection.send(json: String) {
        doOutput = true
        setRequestProperty("Content-Type", "application/json")
        outputStream.use { it.write(json.encodeToByteArray()) }
    }

    private fun HttpURLConnection.expectSuccess() {
        val status = responseCode
        if (status !in 200..299) throw IOException("HTTP $status")
    }

    private fun <T> request(method: String, path: String, block: (HttpURLConnection) -> T): T {
        val connection = URL(config.url + path).openConnection() as HttpURLConnection
        try {
            connection.requestMethod = method
            connection.connectTimeout = TIMEOUT_MILLIS
            connection.readTimeout = TIMEOUT_MILLIS
            connection.useCaches = false
            return block(connection)
        } finally {
            connection.disconnect()
        }
    }

    private companion object {
        const val TIMEOUT_MILLIS = 15_000
    }
}
