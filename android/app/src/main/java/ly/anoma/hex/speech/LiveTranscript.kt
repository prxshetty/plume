package ly.anoma.hex.speech

import kotlinx.coroutines.flow.MutableStateFlow

/** Live state shared between the recognizer and the Home screen while a dictation is in progress. */
internal object LiveTranscript {
    /** Committed prefix plus tentative suffix from a streaming model, or empty when not streaming. */
    val text = MutableStateFlow("")
    /** Process PSS in MB when Dictate was tapped, for the RAM delta on the live stats line. */
    val ramBaselineMb = MutableStateFlow(0L)
    /** Peaks while a dictation runs, turned into the line shown under its final transcript. */
    val peakCores = MutableStateFlow(0.0)
    val peakRamMb = MutableStateFlow(0L)
    val elapsedMs = MutableStateFlow(0L)
    val summary = MutableStateFlow("")
}
