package ly.anoma.hex.ask

import android.os.Handler
import android.os.Looper
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import org.json.JSONArray
import org.json.JSONObject

internal const val ASK_CANDIDATES = 3

/** What one request came to. [reason] is a stable code the page turns into words. */
internal sealed interface AskOutcome {
    data class Replies(val texts: List<String>, val note: String? = null) : AskOutcome
    data class Failed(val reason: String, val detail: String? = null) : AskOutcome
    data object Cancelled : AskOutcome
}

/** OpenAI-compatible chat completions, off the main thread, cancellable, and never logged. A person can
 * have at most one Ask in flight. Many endpoints cap `n` at one, so alternatives come from separate turns. */
internal class AskClient {
    private val main = Handler(Looper.getMainLooper())
    @Volatile private var connection: HttpURLConnection? = null
    @Volatile private var cancelled = false
    private var thread: Thread? = null

    private companion object {
        /** Plain HTTP is for a model on this phone (or the emulator's host), never the network. */
        val LOCAL_HOSTS = setOf("localhost", "127.0.0.1", "::1", "[::1]", "10.0.2.2")
    }

    /** Up to [count] turns, each carrying the earlier replies in the conversation. [onProgress] gets the number
     * of turns answered and the total; [onDone] gets the collected alternatives, or the first hard failure. */
    fun send(preferences: AskPreferences, messages: List<AskMessage>, useVision: Boolean, count: Int = ASK_CANDIDATES,
             onProgress: (Int, Int) -> Unit = { _, _ -> }, onDone: (AskOutcome) -> Unit): Boolean {
        if (thread?.isAlive == true) return false
        cancelled = false
        val url = runCatching { URL(preferences.chatUrl) }.getOrNull()
        if (url == null) {
            main.post { if (!cancelled) onDone(AskOutcome.Failed("bad-url")) }
            return true
        }
        if (url.protocol == "http" && url.host !in LOCAL_HOSTS) {
            main.post { if (!cancelled) onDone(AskOutcome.Failed("cleartext")) }
            return true
        }
        val key = preferences.apiKey
        val model = if (useVision && preferences.visionModel.isNotBlank()) preferences.visionModel else preferences.model
        thread = Thread({
            val replies = ArrayList<String>()
            var failure: AskOutcome.Failed? = null
            var answered = 0
            for (index in 0 until count) {
                if (cancelled) break
                val turn = if (index == 0) messages else askFollowUp(messages, replies)
                val outcome = try {
                    post(url, key, requestBody(model, turn))
                } catch (e: IOException) {
                    if (cancelled) AskOutcome.Cancelled else AskOutcome.Failed("unreachable")
                } catch (e: Exception) {
                    if (cancelled) AskOutcome.Cancelled else AskOutcome.Failed("bad-answer")
                }
                when (outcome) {
                    is AskOutcome.Replies -> {
                        answered++
                        outcome.texts.forEach { if (it !in replies) replies.add(it) }
                        main.post { if (!cancelled) onProgress(answered, count) }
                        if (replies.size >= count) break
                    }
                    is AskOutcome.Failed -> { failure = outcome; break }
                    AskOutcome.Cancelled -> break
                }
            }
            // A later turn may fail after we already have an alternative: keep what the person can use.
            val result = when {
                cancelled -> AskOutcome.Cancelled
                replies.isNotEmpty() -> AskOutcome.Replies(replies, if (failure != null) "partial" else null)
                else -> failure ?: AskOutcome.Failed("empty")
            }
            if (!cancelled) main.post { if (!cancelled) onDone(result) }
        }, "Hex ask").apply { isDaemon = true; start() }
        return true
    }

    fun cancel() {
        cancelled = true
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
                else -> replyTexts(answer).takeIf { it.isNotEmpty() }?.let { AskOutcome.Replies(it) }
                    ?: AskOutcome.Failed("empty")
            }
        } finally {
            this.connection = null
            connection.disconnect()
        }
    }

    private fun requestBody(model: String, messages: List<AskMessage>): ByteArray {
        val list = JSONArray()
        for (message in messages) {
            list.put(JSONObject().put("role", message.role).put("content", content(message.content)))
        }
        // No n: many OpenAI-compatible endpoints reject anything above one.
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

/** The next turn for an alternative: the same request, the replies already given, and a nudge to differ. */
internal fun askFollowUp(messages: List<AskMessage>, replies: List<String>): List<AskMessage> = buildList {
    addAll(messages)
    replies.forEach { add(AskMessage("assistant", it)) }
    add(AskMessage("user", "Give one clearly different alternative for the same request. " +
        "Output only the message itself: no numbering, labels or explanation."))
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
