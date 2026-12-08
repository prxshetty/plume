package com.prxshetty.plume.ask

import android.content.Context
import com.prxshetty.plume.R
import com.prxshetty.plume.keyboard.HexKeyboard

/** The Ask request itself: reads the field and the chosen context, sends once, and reports back. It holds no
 * views, so the strip and the Hex menu can both drive it. */
internal class AskRunner(private val context: Context) {
    private val client = AskClient()
    /** Bumped per request so a slow screen or picture callback from an old request cannot send for a new one. */
    private val epoch = RequestEpoch()
    /** What the field held when Ask was tapped: the text to edit, the instruction and what a Replace swaps. */
    var input: AskInput = AskInput("", "", "", false)
        private set
    @Volatile private var live = false

    val busy: Boolean get() = live

    fun cancel() {
        live = false
        epoch.cancel()
        client.cancel()
    }

    fun start(ime: HexKeyboard, onStatus: (String?) -> Unit, onDone: (AskOutcome) -> Unit) {
        if (ime.engine.secure) { onDone(AskOutcome.Failed("secure")); return }
        val ic = ime.currentInputConnection
        if (ic == null) { onDone(AskOutcome.Failed("no-field")); return }
        input = splitAskInput(
            before = ic.getTextBeforeCursor(ASK_FIELD_CAP, 0)?.toString().orEmpty(),
            selected = ic.getSelectedText(0)?.toString(),
            after = ic.getTextAfterCursor(ASK_FIELD_CAP, 0)?.toString().orEmpty(),
        )
        val mode = if (ScreenReader.enabled(context)) ime.ask.screenMode else AskScreenMode.Off
        val typed = input.text.isNotBlank() || input.instruction.isNotBlank()
        if (!typed) {
            // Without text to work from, Ask needs the screen to say what to reply to.
            if (mode == AskScreenMode.Off) { onDone(AskOutcome.Failed("needs-context")); return }
            if (!ime.ask.emptySuggests) { onDone(AskOutcome.Failed("empty-field")); return }
        }
        val words = if (typed) input else AskInput(
            "", ime.ask.emptyPrompt.trim().ifEmpty { AskPrompt.DEFAULT_PROMPT }, "", false)
        val token = epoch.begin()
        live = true
        when (mode) {
            AskScreenMode.Text -> {
                onStatus(context.getString(R.string.ask_reading))
                ScreenReader.readText(context) { snapshot ->
                    if (!epoch.isCurrent(token)) return@readText
                    send(ime.ask, AskContext(screen = snapshot?.text, app = snapshot?.appLabel), words, token, onStatus, onDone)
                }
            }
            AskScreenMode.Picture -> {
                onStatus(context.getString(R.string.ask_picture_busy))
                ScreenReader.readPicture(context, ime.ask.pictureSize) { url ->
                    if (!epoch.isCurrent(token)) return@readPicture
                    if (url == null) {
                        live = false; onStatus(null); onDone(AskOutcome.Failed("picture")); return@readPicture
                    }
                    send(ime.ask, AskContext(imageDataUrl = url), words, token, onStatus, onDone)
                }
            }
            AskScreenMode.Off -> send(ime.ask, AskContext(), words, token, onStatus, onDone)
        }
    }

    private fun send(prefs: AskPreferences, contextData: AskContext, words: AskInput, token: Int,
                     onStatus: (String?) -> Unit, onDone: (AskOutcome) -> Unit) {
        if (!epoch.isCurrent(token)) return
        onStatus(context.getString(R.string.ask_sending))
        client.send(prefs, AskPrompt.messages(words, contextData)) result@{ outcome ->
            if (!epoch.isCurrent(token)) return@result
            live = false
            onStatus(null)
            onDone(outcome)
        }
    }
}
