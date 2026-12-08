package com.prxshetty.plume.speech

/** Faster English dictation (Labs): NVIDIA's Parakeet TDT-CTC 110M through transcribe.cpp, in libhexenglish.so, which
 * is loaded the first time this is used, so never while that switch is off. */
internal object Parakeet {
    init { System.loadLibrary("hexenglish") }
    /** A session, or 0 when it failed ([outOfMemory] says whether memory was why). */
    external fun load(file: String, threads: Int): Long
    external fun outOfMemory(): Boolean
    external fun free(handle: Long)
    /** UTF-8: the text, then one "start\tend\tword" line per word (ms), or null when it failed or [abort] stopped it.
     * [vocabulary] is the person's own words, in order. */
    external fun decode(handle: Long, pcm: ShortArray, count: Int, vocabulary: Array<String>?, job: Long): ByteArray?
    external fun abort(job: Long)

    /** Streaming: [kind] is 1 for cache-aware (Nemotron), 2 for buffered (Parakeet Unified); [latency] is the
     * Fast/Balanced/Accurate index. The returned bytes are `committed \u001f tentative` as UTF-8. */
    external fun streamBegin(handle: Long, kind: Int, latency: Int, vocabulary: Array<String>?, job: Long): Boolean
    external fun streamFeed(handle: Long, pcm: ShortArray, count: Int): ByteArray?
    external fun streamFinalize(handle: Long): ByteArray?
    external fun streamAbort(handle: Long, job: Long)
}

/** Splits a streaming snapshot into its stable prefix and volatile suffix. Top level so it can be tested without
 * loading libhexenglish.so (the object's initializer does that on first use). */
internal fun splitStreamText(bytes: ByteArray): Pair<String, String> {
    val text = bytes.decodeToString()
    val seam = text.indexOf('\u001f')
    return if (seam < 0) text to "" else text.substring(0, seam) to text.substring(seam + 1)
}
