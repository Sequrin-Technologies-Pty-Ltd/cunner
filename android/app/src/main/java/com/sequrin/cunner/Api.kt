package com.sequrin.cunner

import android.content.Context
import android.util.Base64
import com.google.android.play.core.integrity.IntegrityManagerFactory
import com.google.android.play.core.integrity.IntegrityTokenRequest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

class ApiException(message: String, val status: Int = 0) : Exception(message)

/** Talks to Cunner's API (api/cunner/server.py). Three calls: a nonce, an install, a trigger. */
object Api {
    val base: String = BuildConfig.API_BASE

    private suspend fun call(method: String, path: String, body: ByteArray? = null, headers: Map<String, String> = emptyMap()): JSONObject =
        withContext(Dispatchers.IO) {
            val c = URL("$base$path").openConnection() as HttpURLConnection
            try {
                c.requestMethod = method
                c.connectTimeout = 15_000
                c.readTimeout = 30_000
                c.setRequestProperty("Content-Type", "application/json")
                headers.forEach { (k, v) -> c.setRequestProperty(k, v) }
                if (body != null) {
                    c.doOutput = true
                    c.outputStream.use { it.write(body) }
                }
                val status = c.responseCode
                val text = try { (if (status < 400) c.inputStream else c.errorStream)?.bufferedReader()?.readText() ?: "" } catch (e: IOException) { "" }
                val json = try { if (text.isBlank()) JSONObject() else JSONObject(text) } catch (e: Exception) { JSONObject() }
                if (status >= 400) throw ApiException(json.optString("error", "request failed"), status)
                json
            } catch (e: IOException) {
                throw ApiException("no connection")  // connect, write or read failed: status 0, the worker retries
            } finally {
                c.disconnect()
            }
        }

    /** A Play Integrity token bound to nonce (the classic request; the server checks the nonce). Debug builds made
     *  with -Pintegrity=off send a placeholder, for an API running with INTEGRITY_MODE=off. */
    private suspend fun integrityToken(context: Context, nonce: String): String {
        if (!BuildConfig.INTEGRITY) return "dev"
        val manager = IntegrityManagerFactory.create(context)
        val response = manager.requestIntegrityToken(IntegrityTokenRequest.builder().setNonce(nonce).build()).await()
        return response.token()
    }

    /** The install credential, issued once and kept; asked for again only if the server no longer knows it. */
    suspend fun installToken(context: Context, store: Store): String {
        store.installToken?.let { return it }
        val nonce = call("GET", "/install/nonce").getString("nonce")
        val body = JSONObject().put("nonce", nonce).put("integrity_token", integrityToken(context, nonce))
        val token = call("POST", "/install", body.toString().toByteArray()).getString("install_token")
        store.installToken = token
        return token
    }

    /** SHA-256 of the exact bytes sent, base64url without padding: what the server computes as request_hash. */
    fun requestHash(body: ByteArray): String =
        Base64.encodeToString(MessageDigest.getInstance("SHA-256").digest(body), Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)

    /** Places the trigger. The body is built once and hashed; the integrity token is bound to that hash and travels
     *  in a header, so the bytes hashed are exactly the bytes sent. Returns the server's call id. Throws
     *  ApiException on refusal; a 401 clears the install credential so the next attempt re-registers. */
    suspend fun trigger(context: Context, store: Store, name: String, contacts: List<Contact>, test: Boolean): String {
        val install = installToken(context, store)
        val body = JSONObject().put("install_token", install).put("name", name).put("test", test)
            .put("contacts", JSONArray().apply { contacts.forEach { put(JSONObject().put("name", it.name).put("phone", it.phone)) } })
            .toString().toByteArray()
        val integrity = integrityToken(context, requestHash(body))
        return try {
            call("POST", "/trigger", body, mapOf("X-Integrity-Token" to integrity)).getString("id")
        } catch (e: ApiException) {
            if (e.status == 401) store.installToken = null
            throw e
        }
    }
}
