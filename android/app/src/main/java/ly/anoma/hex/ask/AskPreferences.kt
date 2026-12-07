package ly.anoma.hex.ask

import android.content.Context
import android.content.SharedPreferences
import java.net.URI

/** How much of the app in front goes with an Ask request. */
internal enum class AskScreenMode(val label: Int) {
    Off(ly.anoma.hex.R.string.ask_mode_off),
    Text(ly.anoma.hex.R.string.ask_mode_text),
    Picture(ly.anoma.hex.R.string.ask_mode_picture),
}

/** Settings › Ask: the endpoint and the choices that decide what leaves the phone. Nothing is sent until the
 * person taps Ask; the key stays in private, non-backed-up storage and is never logged. */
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
    /** A vision-capable model for Picture mode; an empty value means [model] is used. */
    var visionModel: String
        get() = prefs.getString(VISION_MODEL, "").orEmpty()
        set(value) { prefs.edit().putString(VISION_MODEL, value.trim()).apply() }

    var screenMode: AskScreenMode
        get() = runCatching { AskScreenMode.valueOf(prefs.getString(SCREEN_MODE, "Off").orEmpty()) }
            .getOrDefault(AskScreenMode.Off)
        set(value) { prefs.edit().putString(SCREEN_MODE, value.name).apply() }

    /** The one-tap row on the Ask page and in the Hex menu. */
    fun cycleScreenMode() {
        screenMode = when (screenMode) {
            AskScreenMode.Off -> AskScreenMode.Text
            AskScreenMode.Text -> AskScreenMode.Picture
            AskScreenMode.Picture -> AskScreenMode.Off
        }
    }

    /** With an empty field, Text and Picture may draft from the screen instead of saying "type first". */
    var emptySuggests: Boolean
        get() = prefs.getBoolean(EMPTY_SUGGESTS, true)
        set(value) { prefs.edit().putBoolean(EMPTY_SUGGESTS, value).apply() }

    /** The Ask button appears in the strip as soon as Ask is configured; this only hides it. */
    var showInStrip: Boolean
        get() = prefs.getBoolean(SHOW_IN_STRIP, true)
        set(value) { prefs.edit().putBoolean(SHOW_IN_STRIP, value).apply() }

    /** Character cap for the text tree. The 8,000 ceiling is also enforced in code. */
    var maxScreenChars: Int
        get() = prefs.getInt(MAX_SCREEN_CHARS, 6_000).coerceIn(2_000, MAX_SCREEN_CEILING)
        set(value) { prefs.edit().putInt(MAX_SCREEN_CHARS, value.coerceIn(2_000, MAX_SCREEN_CEILING)).apply() }

    /** Longest edge of the JPEG in Picture mode, capped at 1,600 px. */
    var pictureSize: Int
        get() = prefs.getInt(PICTURE_SIZE, 1_024).coerceIn(640, 1_600)
        set(value) { prefs.edit().putInt(PICTURE_SIZE, value.coerceIn(640, 1_600)).apply() }

    /** Whether the person has said what to ask. A key is optional, as a local endpoint needs none. */
    val ready get() = endpoint.isNotBlank() && model.isNotBlank()

    /** The endpoint without trailing slashes, with the chat completions path exactly once. */
    val chatUrl: String
        get() {
            val base = endpoint.trim().trimEnd('/')
            return if (base.endsWith("/chat/completions")) base else "$base/chat/completions"
        }

    /** The endpoint without a scheme, for the settings page. */
    val host: String
        get() = runCatching { URI(endpoint.trim()).host }.getOrNull()?.takeIf { it.isNotBlank() }
            ?: endpoint.trim().removePrefix("https://").removePrefix("http://").substringBefore('/')

    companion object {
        const val MAX_SCREEN_CEILING = 8_000
        private const val ENDPOINT = "endpoint"
        private const val MODEL = "model"
        private const val KEY = "key"
        private const val VISION_MODEL = "visionModel"
        private const val SCREEN_MODE = "screenMode"
        private const val EMPTY_SUGGESTS = "emptySuggests"
        private const val SHOW_IN_STRIP = "showInStrip"
        private const val MAX_SCREEN_CHARS = "maxScreenChars"
        private const val PICTURE_SIZE = "pictureSize"
    }
}
