package com.prxshetty.plume.ask

import android.content.Context
import android.content.SharedPreferences
import java.net.URI

/** How much of the app in front goes with an Ask request. */
internal enum class AskScreenMode(val label: Int) {
    Off(com.prxshetty.plume.R.string.ask_mode_off),
    Text(com.prxshetty.plume.R.string.ask_mode_text),
    Picture(com.prxshetty.plume.R.string.ask_mode_picture),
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

    /** Optional personal GIPHY key. Stored in the same private, non-backed-up Ask preferences. */
    var giphyKey: String
        get() = prefs.getString(GIPHY_KEY, "").orEmpty()
        set(value) { prefs.edit().putString(GIPHY_KEY, value.trim()).apply() }

    var screenMode: AskScreenMode
        get() = runCatching { AskScreenMode.valueOf(prefs.getString(SCREEN_MODE, "Off").orEmpty()) }
            .getOrDefault(AskScreenMode.Off)
        set(value) { prefs.edit().putString(SCREEN_MODE, value.name).apply() }

    /** The instruction sent when the person taps Ask with an empty field and screen context is on. */
    var emptyPrompt: String
        get() = prefs.getString(EMPTY_PROMPT, AskPrompt.DEFAULT_PROMPT).orEmpty()
        set(value) { prefs.edit().putString(EMPTY_PROMPT, value).apply() }

    /** With an empty field, Text and Picture may ask [emptyPrompt] instead of saying "type first". */
    var emptySuggests: Boolean
        get() = prefs.getBoolean(EMPTY_SUGGESTS, true)
        set(value) { prefs.edit().putBoolean(EMPTY_SUGGESTS, value).apply() }

    /** The Ask button appears in the strip as soon as Ask is configured; this only hides it. */
    var showInStrip: Boolean
        get() = prefs.getBoolean(SHOW_IN_STRIP, true)
        set(value) { prefs.edit().putBoolean(SHOW_IN_STRIP, value).apply() }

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

    /** The one-tap row in the Hex menu: none, text nodes, or a picture. */
    fun cycleScreenMode() {
        screenMode = when (screenMode) {
            AskScreenMode.Off -> AskScreenMode.Text
            AskScreenMode.Text -> AskScreenMode.Picture
            AskScreenMode.Picture -> AskScreenMode.Off
        }
    }

    companion object {
        private const val ENDPOINT = "endpoint"
        private const val MODEL = "model"
        private const val KEY = "key"
        private const val TENOR_KEY = "tenorKey"
        private const val SCREEN_MODE = "screenMode"
        private const val EMPTY_PROMPT = "emptyPrompt"
        private const val EMPTY_SUGGESTS = "emptySuggests"
        private const val SHOW_IN_STRIP = "showInStrip"
        private const val PICTURE_SIZE = "pictureSize"
    }
}
