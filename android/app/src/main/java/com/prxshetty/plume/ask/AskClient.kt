package com.prxshetty.plume.ask

import android.os.Handler
import android.os.Looper
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import org.json.JSONArray
import org.json.JSONObject

/** What one request came to. [reason] is a stable code the page turns into words. */
internal sealed interface AskOutcome {
    data class Reply(val items: List<AskResultItem>) : AskOutcome
    data class Failed(val reason: String, val detail: String? = null) : AskOutcome
    data object Cancelled : AskOutcome
}

/** One request asks for three reply options separated by a delimiter when the person wants a message to send,
 * or one answer when they asked a question. A model that ignores the format still gives one usable item. */
internal fun parseAskReply(text: String): List<String> {
    // Models write the separator as dashes, stars or underscores, on its own line or between paragraphs.
    val separator = Regex("(?m)^\\s*[-*_]{3,}\\s*$")
    val inline = Regex("\\s+[-*_]{3,}\\s+")
    val label = Regex("^(?:Option\\s*\\d+\\s*[:.)-]\\s*|\\d+\\s*[:.)]\\s*)", RegexOption.IGNORE_CASE)
    val parts = if (separator.containsMatchIn(text)) text.split(separator) else text.split(inline)
    return parts.map { it.trim().replace(label, "") }.filter { it.isNotEmpty() }
}

/** One OpenAI-compatible chat completion, off the main thread, cancellable, and never logged. The person can
 * have at most one in flight. No `n`: many compatible endpoints reject it above one. */
internal class AskClient {
    private val main = Handler(Looper.getMainLooper())
    @Volatile private var connection: HttpURLConnection? = null
    /** Retires the callback of a request that was cancelled but is still winding down. */
    private val epoch = RequestEpoch()

    private companion object {
        /** Plain HTTP is for a model on this phone (or the emulator's host), never the network. */
        val LOCAL_HOSTS = setOf("localhost", "127.0.0.1", "::1", "[::1]", "10.0.2.2")
    }

    fun send(preferences: AskPreferences, messages: List<AskMessage>, onDone: (AskOutcome) -> Unit): Boolean {
        // A cancelled request may still be winding down; its token makes it harmless, so a new one can start.
        val token = epoch.begin()
        val url = runCatching { URL(preferences.chatUrl) }.getOrNull()
        if (url == null) {
            main.post { if (epoch.isCurrent(token)) onDone(AskOutcome.Failed("bad-url")) }
            return true
        }
        if (url.protocol == "http" && url.host !in LOCAL_HOSTS) {
            main.post { if (epoch.isCurrent(token)) onDone(AskOutcome.Failed("cleartext")) }
            return true
        }
        val key = preferences.apiKey
        val body = requestBody(preferences.model, messages)
        Thread({
            val outcome = try {
                post(url, key, body)
            } catch (e: IOException) {
                if (epoch.isCurrent(token)) AskOutcome.Failed("unreachable") else AskOutcome.Cancelled
            } catch (e: Exception) {
                if (epoch.isCurrent(token)) AskOutcome.Failed("bad-answer") else AskOutcome.Cancelled
            }
            if (epoch.isCurrent(token)) main.post { if (epoch.isCurrent(token)) onDone(outcome) }
        }, "Hex ask").apply { isDaemon = true; start() }
        return true
    }

    fun cancel() {
        epoch.cancel()
        connection?.disconnect()
        connection = null
    }

    private fun post(url: URL, key: String, body: ByteArray): AskOutcome {
        val connection = url.openConnection() as HttpURLConnection
        this.connection = connection
        try {
            connection.requestMethod = "POST"
            connection.connectTimeout = 15_000
            connection.readTimeout = 60_000
            connection.doOutput = true
            connection.useCaches = false
            connection.instanceFollowRedirects = false
            connection.setRequestProperty("Content-Type", "application/json; charset=utf-8")
            connection.setRequestProperty("Accept", "application/json")
            if (key.isNotBlank()) connection.setRequestProperty("Authorization", "Bearer $key")
            connection.setFixedLengthStreamingMode(body.size)
            connection.outputStream.use { it.write(body) }
            val status = connection.responseCode
            val stream = if (status >= 400) connection.errorStream else connection.inputStream
            val answer = stream?.use { readCapped(it, 4 shl 20) }.orEmpty()
            return when {
                status == 401 || status == 403 -> AskOutcome.Failed("unauthorized", serverError(answer))
                status == 404 -> AskOutcome.Failed("not-found", serverError(answer))
                status == 429 -> AskOutcome.Failed("rate", serverError(answer))
                status >= 400 -> AskOutcome.Failed("http-$status", serverError(answer))
                else -> replyTexts(answer).firstOrNull()?.let { body ->
                    AskOutcome.Reply(parseAskReply(body).map { AskResultItem.Text(it) })
                } ?: AskOutcome.Failed("empty")
            }
        } finally {
            // A newer request may have replaced the shared connection; leave theirs alone.
            if (this.connection === connection) this.connection = null
            connection.disconnect()
        }
    }

    private fun requestBody(model: String, messages: List<AskMessage>): ByteArray {
        val list = JSONArray()
        for (message in messages) {
            list.put(JSONObject().put("role", message.role).put("content", content(message.content)))
        }
        return JSONObject().put("model", model).put("messages", list).put("stream", false)
            .toString().toByteArray(Charsets.UTF_8)
    }

    /** Android's org.json does not turn an arbitrary List into a JSONArray in put(), so build parts here. */
    private fun content(value: Any): Any = when (value) {
        is String -> value
        is List<*> -> JSONArray().apply {
            for (part in value) {
                @Suppress("UNCHECKED_CAST")
                put(JSONObject(part as Map<String, Any>))
            }
        }
        else -> value
    }

    private fun readCapped(stream: java.io.InputStream, max: Int): String {
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(16 * 1024)
        while (out.size() < max) {
            val read = stream.read(buffer, 0, minOf(buffer.size, max - out.size()))
            if (read <= 0) break
            out.write(buffer, 0, read)
        }
        return out.toString(Charsets.UTF_8.name())
    }
}

/** The replies from a chat completion body, in the order the endpoint gave them. */
internal fun replyTexts(body: String): List<String> = runCatching {
    val choices = JSONObject(body).optJSONArray("choices") ?: return emptyList()
    buildList {
        for (index in 0 until choices.length()) {
            val message = choices.optJSONObject(index)?.optJSONObject("message") ?: continue
            val text = when (val content = message.opt("content")) {
                is String -> content
                is JSONArray -> buildString {
                    for (part in 0 until content.length()) {
                        content.optJSONObject(part)?.optString("text")?.takeIf { it.isNotEmpty() }?.let(::append)
                    }
                }
                else -> null
            }?.trim()
            if (!text.isNullOrEmpty()) add(text)
        }
    }
}.getOrDefault(emptyList())

/** The endpoint's own error text, for the person; capped and never stored. */
internal fun serverError(body: String): String? = runCatching {
    JSONObject(body).optJSONObject("error")?.optString("message")?.trim()?.take(200)?.takeIf { it.isNotEmpty() }
}.getOrNull()
