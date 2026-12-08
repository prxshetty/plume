package com.prxshetty.plume.speech

import kotlinx.coroutines.flow.MutableStateFlow

/** Live state shared between the recognizer and the UI while a dictation is in progress. */
internal object LiveTranscript {
    /** Committed prefix plus tentative suffix from a streaming model, or empty when not streaming. */
    val text = MutableStateFlow("")
    /** The stable prefix of [text], so a dictation cut short by an edit can insert only what was said afterwards. */
    val committed = MutableStateFlow("")
    /** The dictation that published [text]. The keyboard, Home and the sheet share this process, so a view must only
     * use a snapshot from its own dictation; after a dictation completes the job returns to 0. */
    val job = MutableStateFlow(0L)
    val place = MutableStateFlow<DictationPlace?>(null)

    /** Publishes a rolling snapshot, tagged with the dictation it belongs to. */
    fun publish(job: Long, place: DictationPlace, text: String, committed: String) {
        this.job.value = job
        this.place.value = place
        this.text.value = text
        this.committed.value = committed
    }

    /** Clears only the snapshot of [job], never one a different dictation just published. */
    fun clear(job: Long) {
        if (this.job.value != job) return
        this.job.value = 0L
        this.place.value = null
        this.text.value = ""
        this.committed.value = ""
    }

    /** Process PSS in MB when Dictate was tapped, for the RAM delta on the live stats line. */
    val ramBaselineMb = MutableStateFlow(0L)
    /** Peaks while a dictation runs, turned into the line shown under its final transcript. */
    val peakCores = MutableStateFlow(0.0)
    val peakRamMb = MutableStateFlow(0L)
    val elapsedMs = MutableStateFlow(0L)
    val summary = MutableStateFlow("")
}
