package com.prxshetty.plume.keyboard

/** How long a suspected external clear waits before deciding. A partial transcript can arrive in this window and
 * write itself back into the field; writes are frozen until the probe confirms or the suspicion is dropped. */
internal const val EXTERNAL_CLEAR_DELAY_MS = 300L

/** Counts only for Labs › Diagnostics; no text, no app names. Every change happens on the IME's main thread. */
internal object ExternalClearStats {
    @Volatile var suspected = 0
        private set
    @Volatile var confirmed = 0
        private set
    @Volatile var cleared = 0
        private set
    @Volatile var resumed = 0
        private set
    @Volatile var owned = 0
        private set
    @Volatile var cancelled = 0
        private set

    fun suspect() { suspected++ }
    fun confirm() { confirmed++ }
    fun clear() { cleared++ }
    fun resume() { resumed++ }
    fun own() { owned++ }
    fun drop() { cancelled++ }
    fun reset() { suspected = 0; confirmed = 0; cleared = 0; resumed = 0; owned = 0; cancelled = 0 }

    fun line() = "External clear: $suspected suspected, $confirmed confirmed ($cleared cleared, $resumed resumed), " +
        "$owned our own edit, $cancelled dropped"
}

/** One suspected clear of the field a dictation is writing into. [probe] returns true only for a confirmed empty
 * field, false for text still there, and null when the editor gives no answer (a WebView or Compose can be briefly
 * unreadable) — only an empty field ends the dictation. The caller freezes its own writes for the whole suspicion. */
internal class ExternalClear(
    private val probe: () -> Boolean?,
    private val freeze: () -> Unit,
    private val resume: () -> Unit,
    private val cleared: () -> Unit,
    private val schedule: (Runnable, Long) -> Unit,
    private val unschedule: (Runnable) -> Unit,
    private val delayMs: Long = EXTERNAL_CLEAR_DELAY_MS,
) {
    private var suspecting = false
    private val confirm = Runnable {
        if (!suspecting) return@Runnable
        suspecting = false
        ExternalClearStats.confirm()
        if (probe() == true) {
            ExternalClearStats.clear()
            cleared()
        } else {
            ExternalClearStats.resume()
            resume()
        }
    }

    fun suspect() {
        if (suspecting) return
        suspecting = true
        ExternalClearStats.suspect()
        freeze()
        schedule(confirm, delayMs)
    }

    /** We ended the composing region ourselves (Enter, a cut, an insertion): it is not an external clear. */
    fun own() = drop(ExternalClearStats::own)

    /** The dictation ended for another reason; forget any pending suspicion. */
    fun cancel() = drop(ExternalClearStats::drop)

    private fun drop(count: () -> Unit) {
        if (!suspecting) return
        unschedule(confirm)
        suspecting = false
        count()
        resume()
    }
}
