package ly.anoma.hex.speech

/** A model the user can pick in Settings › Dictation › Speech model. The four values are the whole picker: the fields
 * below are all the app shows, so a row answers size, accuracy and language without opening a benchmark. */
internal enum class DictationModel(
    val label: String,
    val origin: String,
    val size: String,
    val accuracy: String,
    val language: String,
    val store: ModelStore?,
    val engine: Engine,
    /** Whisper's shortened encoder window. Measured for small; tiny and base keep the full window. */
    val shortWindow: Boolean = false) {
    WhisperTiny("Whisper tiny", "ggml Q5_1", "32 MB", "17.54%", "Multilingual", null, Engine.Standard),
    WhisperBase("Whisper base", "ggml Q5_1", "60 MB", "10.53%", "Multilingual", ModelStore.base, Engine.Standard),
    WhisperSmall("Whisper small", "ggml Q5_1", "190 MB", "5.26%", "Multilingual", ModelStore.small, Engine.Standard, true),
    Parakeet("Parakeet 110M", "TDT-CTC Q8_0", "135 MB", "0.00%", "English", ModelStore.english, Engine.English);

    /** Whether this model is ready to use: the bundled one always is, the others need a verified download. */
    fun installed(context: android.content.Context) = store?.verified(context) != null

    companion object {
        fun matching(name: String?) = entries.firstOrNull { it.name == name } ?: WhisperSmall
    }
}
