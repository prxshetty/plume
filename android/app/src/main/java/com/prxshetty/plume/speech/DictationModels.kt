package com.prxshetty.plume.speech

/** How a model can stream while audio is still arriving. */
internal enum class StreamKind { None, CacheAware }

/** A model the user can pick in Settings › Dictation › Speech model. The fields below are all the app shows, so a row
 * answers size, accuracy and language without opening a benchmark. */
internal enum class DictationModel(
    val label: String,
    val origin: String,
    val size: String,
    val accuracy: String,
    val language: String,
    val store: ModelStore?,
    val engine: Engine,
    /** Whisper's shortened encoder window. Measured for small; tiny and base keep the full window. */
    val shortWindow: Boolean = false,
    val stream: StreamKind = StreamKind.None,
    /** Fast / Balanced / Accurate lookahead in milliseconds, used by the native stream opener. */
    val latencyMs: List<Int> = emptyList()) {
    WhisperTiny("Whisper tiny", "ggml Q5_1", "32 MB", "17.54%", "Multilingual", null, Engine.Standard),
    WhisperBase("Whisper base", "ggml Q5_1", "60 MB", "10.53%", "Multilingual", ModelStore.base, Engine.Standard),
    WhisperSmall("Whisper small", "ggml Q5_1", "190 MB", "5.26%", "Multilingual", ModelStore.small, Engine.Standard, true),
    Parakeet("Parakeet 110M", "TDT-CTC Q8_0", "135 MB", "0.00%", "English", ModelStore.english, Engine.English),
    // Parakeet Unified's buffered streaming has no cache: small chunks recompute the whole left context, which is
    // far slower on a phone than Nemotron's cache-aware stream. Plain Parakeet (above) stays for offline dictation.
    NemotronStream("Nemotron streaming", "cache-aware RNN-T", "730 MB", "2.31%", "English",
        ModelStore.nemotronStream, Engine.English, stream = StreamKind.CacheAware,
        latencyMs = listOf(80, 480, 1040));

    /** Whether this model is ready to use: the bundled one always is, the others need a verified download. */
    fun installed(context: android.content.Context) = store?.verified(context) != null

    /** The latency choice index, clamped to this model's options. */
    fun latencyIndex(index: Int) = index.coerceIn(0, (latencyMs.size - 1).coerceAtLeast(0))

    companion object {
        /** An install saved with the removed Parakeet streaming model keeps streaming, on Nemotron. */
        fun matching(name: String?) = when (name) {
            "ParakeetUnified" -> NemotronStream
            else -> entries.firstOrNull { it.name == name } ?: WhisperBase
        }
    }
}
