package ly.anoma.hex.ask

import android.content.Context
import ly.anoma.hex.R
import ly.anoma.hex.keyboard.HexKeyboard

/** The Ask request itself: reads the field and the chosen context, sends once, and reports back. It holds no
 * views, so the strip and the Hex menu can both drive it. */
internal class AskRunner(private val context: Context) {
    private val client = AskClient()
    /** The exact text in the field when Ask was tapped, for Replace. */
    var prompt: String = ""
        private set
    var wasSelection: Boolean = false
        private set
    @Volatile private var live = false

    val busy: Boolean get() = live

    fun cancel() {
        live = false
        client.cancel()
    }

    fun start(ime: HexKeyboard, onStatus: (String?) -> Unit, onDone: (AskOutcome) -> Unit) {
        if (ime.engine.secure) { onDone(AskOutcome.Failed("secure")); return }
        val ic = ime.currentInputConnection
        if (ic == null) { onDone(AskOutcome.Failed("no-field")); return }
        val selected = ic.getSelectedText(0)?.toString()
        val before = ic.getTextBeforeCursor(4_000, 0)?.toString().orEmpty()
        wasSelection = !selected.isNullOrBlank()
        prompt = if (wasSelection) selected!! else before
        val mode = if (ScreenReader.enabled(context)) ime.ask.screenMode else AskScreenMode.Off
        val typed = prompt.trim()
        if (typed.isEmpty()) {
            // Without text to work from, Ask needs the screen to say what to reply to.
            if (mode == AskScreenMode.Off) { onDone(AskOutcome.Failed("needs-context")); return }
            if (!ime.ask.emptySuggests) { onDone(AskOutcome.Failed("empty-field")); return }
        }
        val words = typed.ifEmpty { ime.ask.emptyPrompt.trim().ifEmpty { AskPrompt.DEFAULT_PROMPT } }
        live = true
        when (mode) {
            AskScreenMode.Text -> {
                onStatus(context.getString(R.string.ask_reading))
                ScreenReader.readText(context) { snapshot ->
                    if (live) send(ime.ask, AskContext(screen = snapshot?.text, app = snapshot?.appLabel), words, onStatus, onDone)
                }
            }
            AskScreenMode.Picture -> {
                onStatus(context.getString(R.string.ask_picture_busy))
                ScreenReader.readPicture(context, ime.ask.pictureSize) { url ->
                    if (!live) return@readPicture
                    if (url == null) { live = false; onStatus(null); onDone(AskOutcome.Failed("picture")); return@readPicture }
                    send(ime.ask, AskContext(imageDataUrl = url), words, onStatus, onDone)
                }
            }
            AskScreenMode.Off -> send(ime.ask, AskContext(), words, onStatus, onDone)
        }
    }

    private fun send(prefs: AskPreferences, contextData: AskContext, words: String,
                     onStatus: (String?) -> Unit, onDone: (AskOutcome) -> Unit) {
        if (!live) return
        onStatus(context.getString(R.string.ask_sending))
        client.send(prefs, AskPrompt.messages(words, contextData)) result@{ outcome ->
            if (!live) return@result
            live = false
            onStatus(null)
            onDone(outcome)
        }
    }
}
