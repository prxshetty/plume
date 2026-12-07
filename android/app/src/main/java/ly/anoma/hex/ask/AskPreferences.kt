package ly.anoma.hex.ask

import android.content.Context
import android.content.SharedPreferences
import java.net.URI

/** Settings › Ask: the one OpenAI-compatible endpoint the person chooses, and whether Ask may read the
 * screen. Off until an endpoint and a model are saved; a key is optional, as a local endpoint needs none.
 * The key stays in private, non-backed-up storage and is never logged. */
internal class AskPreferences(private val prefs: SharedPreferences) {
    constructor(context: Context) : this(context.getSharedPreferences("ask", Context.MODE_PRIVATE))

    /** The base URL, such as https://api.openai.com/v1; [chatUrl] adds the chat completions path. */
    var endpoint: String
        get() = prefs.getString(ENDPOINT, "").orEmpty()
        set(value) { prefs.edit().putString(ENDPOINT, value.trim()).apply() }
    var model: String
        get() = prefs.getString(MODEL, "").orEmpty()
        set(value) { prefs.edit().putString(MODEL, value.trim()).apply() }
    /** Omitted from the request when empty, as a local endpoint needs no key. */
    var apiKey: String
        get() = prefs.getString(KEY, "").orEmpty()
        set(value) { prefs.edit().putString(KEY, value).apply() }
    /** Settings › Ask › Read the screen: also send the visible text of the app in front. Off by default, and
     * separate from Android's own accessibility grant ([ScreenReader.enabled]). */
    var readScreen: Boolean
        get() = prefs.getBoolean(READ_SCREEN, false)
        set(value) { prefs.edit().putBoolean(READ_SCREEN, value).apply() }

    /** Whether the person has said what to ask. Screen reading and a key are both optional. */
    val ready get() = endpoint.isNotBlank() && model.isNotBlank()

    /** The endpoint without trailing slashes, with the chat completions path exactly once. */
    val chatUrl: String
        get() {
            val base = endpoint.trim().trimEnd('/')
            return if (base.endsWith("/chat/completions")) base else "$base/chat/completions"
        }

    /** The host the request goes to, for the confirmation before anything leaves the phone. */
    val host: String
        get() = runCatching { URI(endpoint.trim()).host }.getOrNull()?.takeIf { it.isNotBlank() }
            ?: endpoint.trim().removePrefix("https://").removePrefix("http://").substringBefore('/')

    companion object {
        private const val ENDPOINT = "endpoint"
        private const val MODEL = "model"
        private const val KEY = "key"
        private const val READ_SCREEN = "readScreen"
    }
}
