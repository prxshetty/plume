package ly.anoma.hex.ask

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import ly.anoma.hex.R
import ly.anoma.hex.keyboard.HexKeyboard
import ly.anoma.hex.keyboard.KeyboardMetrics
import ly.anoma.hex.useInter
import kotlin.math.roundToInt

/** The Hex menu's Ask page. The text in the app's field is the instruction; a reply replaces it only when the
 * person taps one of the candidates. Nothing leaves the phone until they tap Ask, and nothing is kept after the
 * menu closes. */
internal class AskPage(private val context: Context, private val body: LinearLayout, private val ime: HexKeyboard,
                       private val redraw: () -> Unit, private val close: () -> Unit,
                       private val openSettings: () -> Unit, private val replace: (String, String, Boolean) -> Boolean) {
    private sealed interface State {
        data object Idle : State
        data object Unconfigured : State
        data class Reading(val picture: Boolean) : State
        data class Sending(val answered: Int) : State
        data class Failed(val reason: String, val detail: String?) : State
        data class Done(val texts: List<String>) : State
    }

    private val client = AskClient()
    private var state: State = State.Idle
    private var open = false
    /** The exact text in the field when Ask was tapped, so a reply can replace only that much. */
    private var prompt = ""
    private var promptWasSelection = false
    private var usedMode = AskScreenMode.Off
    private var replaceNote: String? = null
    private val density = context.resources.displayMetrics.density
    private fun dp(n: Float) = (density * n).roundToInt()
    private fun s(id: Int) = context.getString(id)
    private fun color(id: Int) = context.getColor(id)

    fun begin() {
        client.cancel()
        open = true
        replaceNote = null
        state = if (ime.ask.ready) State.Idle else State.Unconfigured
    }

    /** The menu closed: drop the request and its context, and leave the person's text alone. */
    fun cancel() {
        open = false
        client.cancel()
        prompt = ""
        replaceNote = null
        state = State.Idle
    }

    fun fill() {
        when (val current = state) {
            State.Unconfigured -> unconfigured()
            State.Idle -> idle()
            is State.Reading -> busy(if (current.picture) s(R.string.ask_picture_busy) else s(R.string.ask_reading))
            is State.Sending -> busy(context.getString(R.string.ask_sending_progress, current.answered, ASK_CANDIDATES))
            is State.Failed -> failed(current)
            is State.Done -> done(current.texts)
        }
    }

    private fun intro() {
        body.addView(label(s(R.string.ask_intro_keyboard), 14f, 450, R.color.quiet, Int.MAX_VALUE).apply {
            setPadding(dp(16f), dp(14f), dp(16f), dp(4f))
        }, LinearLayout.LayoutParams(-1, -2))
    }

    private fun unconfigured() {
        intro()
        body.addView(primary(s(R.string.ask_open_settings)) { openSettings() }, buttonParams())
    }

    private fun idle() {
        intro()
        modeRow()
        val mode = effectiveMode()
        val sent = s(when (mode) {
            AskScreenMode.Off -> R.string.ask_sent_text
            AskScreenMode.Text -> R.string.ask_sent_screen
            AskScreenMode.Picture -> R.string.ask_sent_picture
        })
        body.addView(label(sent, 13f, 450, R.color.quiet, Int.MAX_VALUE).apply {
            setPadding(dp(16f), dp(6f), dp(16f), dp(4f))
        }, LinearLayout.LayoutParams(-1, -2))
        if (mode != AskScreenMode.Off) {
            body.addView(label(s(if (ime.ask.emptySuggests) R.string.ask_empty_suggests else R.string.ask_empty_nothing),
                13f, 450, R.color.quiet, Int.MAX_VALUE).apply {
                setPadding(dp(16f), 0, dp(16f), dp(4f))
            }, LinearLayout.LayoutParams(-1, -2))
        }
        body.addView(primary(s(R.string.ask_go)) { draft() }, buttonParams())
        body.addView(action(s(R.string.ask_settings)) { openSettings() }, actionParams())
    }

    /** If Android's grant is off, there is nothing to show for Text or Picture. */
    private fun effectiveMode() = if (ScreenReader.enabled(context)) ime.ask.screenMode else AskScreenMode.Off

    private fun modeRow() {
        if (!ScreenReader.enabled(context)) {
            body.addView(label(s(R.string.ask_screen_needs_permission), 13f, 500, R.color.quiet, Int.MAX_VALUE).apply {
                setPadding(dp(16f), dp(6f), dp(16f), dp(2f))
            }, LinearLayout.LayoutParams(-1, -2))
            return
        }
        val mode = ime.ask.screenMode
        body.addView(action(context.getString(R.string.ask_screen_mode, s(mode.label))) {
            ime.ask.cycleScreenMode(); redraw()
        }, actionParams().apply { topMargin = dp(6f) })
    }

    private fun draft() {
        if (ime.engine.secure) return
        val ic = ime.currentInputConnection
        if (ic == null) { state = State.Failed("no-field", null); redraw(); return }
        val selected = ic.getSelectedText(0)?.toString()
        val before = ic.getTextBeforeCursor(4_000, 0)?.toString().orEmpty()
        promptWasSelection = !selected.isNullOrBlank()
        prompt = if (promptWasSelection) selected!! else before
        val instruction = prompt.trim()
        val mode = effectiveMode()
        if (instruction.isEmpty() && (mode == AskScreenMode.Off || !ime.ask.emptySuggests)) {
            state = State.Failed("empty-field", null); redraw(); return
        }
        usedMode = mode
        val words = instruction.ifEmpty { AskPrompt.DEFAULT_PROMPT }
        when (mode) {
            AskScreenMode.Text -> {
                state = State.Reading(picture = false); redraw()
                ScreenReader.readText(context, ime.ask.maxScreenChars) { snapshot ->
                    if (!open) return@readText
                    if (snapshot == null) send(AskContext(), words)
                    else send(AskContext(screen = snapshot.text, app = snapshot.appLabel), words)
                }
            }
            AskScreenMode.Picture -> {
                state = State.Reading(picture = true); redraw()
                ScreenReader.readPicture(context, ime.ask.pictureSize) { url ->
                    if (!open) return@readPicture
                    if (url == null) { state = State.Failed("picture", null); redraw() }
                    else send(AskContext(imageDataUrl = url), words)
                }
            }
            AskScreenMode.Off -> send(AskContext(), words)
        }
    }

    private fun send(contextData: AskContext, words: String) {
        val messages = AskPrompt.messages(words, contextData)
        state = State.Sending(0)
        redraw()
        client.send(ime.ask, messages, useVision = usedMode == AskScreenMode.Picture,
            onProgress = progress@{ answered, _ ->
                if (!open) return@progress
                state = State.Sending(answered); redraw()
            },
            onDone = done@{ outcome ->
                if (!open) return@done
                state = when (outcome) {
                    is AskOutcome.Replies -> if (outcome.texts.isEmpty()) State.Failed("empty", null) else State.Done(outcome.texts)
                    is AskOutcome.Failed -> State.Failed(outcome.reason, outcome.detail)
                    AskOutcome.Cancelled -> State.Idle
                }
                replaceNote = if (outcome is AskOutcome.Replies && outcome.note == "partial") s(R.string.ask_partial) else null
                redraw()
            })
    }

    private fun busy(message: String) {
        intro()
        val row = LinearLayout(context).apply {
            gravity = Gravity.CENTER_VERTICAL; setPadding(dp(16f), dp(14f), dp(16f), dp(4f))
        }
        row.addView(ProgressBar(context).apply {
            isIndeterminate = true
            indeterminateTintList = ColorStateList.valueOf(color(R.color.quiet))
        }, LinearLayout.LayoutParams(dp(22f), dp(22f)))
        row.addView(label(message, 14f, 450, R.color.quiet, 2).apply { setPadding(dp(10f), 0, 0, 0) },
            LinearLayout.LayoutParams(0, -2, 1f))
        body.addView(row, LinearLayout.LayoutParams(-1, -2))
        body.addView(action(s(R.string.ask_cancel)) {
            client.cancel(); state = State.Idle; redraw()
        }, actionParams())
    }

    private fun failed(current: State.Failed) {
        intro()
        val text = when {
            current.reason == "unauthorized" -> s(R.string.ask_failed_unauthorized)
            current.reason == "rate" -> s(R.string.ask_failed_rate)
            current.reason == "not-found" -> s(R.string.ask_failed_not_found)
            current.reason == "empty" -> s(R.string.ask_failed_empty)
            current.reason == "bad-url" -> s(R.string.ask_failed_bad_url)
            current.reason == "bad-answer" -> s(R.string.ask_failed_bad_answer)
            current.reason == "no-field" -> s(R.string.ask_failed_no_field)
            current.reason == "empty-field" -> s(R.string.ask_failed_empty_field)
            current.reason == "picture" -> s(R.string.ask_failed_picture)
            current.reason == "busy" -> s(R.string.ask_failed_busy)
            current.reason == "cleartext" -> s(R.string.ask_failed_cleartext)
            current.reason.startsWith("http-") -> s(R.string.ask_failed_http)
            else -> s(R.string.ask_failed_unreachable)
        }
        body.addView(label(text, 14f, 500, R.color.ink, 3).apply {
            setPadding(dp(16f), dp(10f), dp(16f), dp(4f))
        }, LinearLayout.LayoutParams(-1, -2))
        current.detail?.let {
            body.addView(label(it, 13f, 450, R.color.quiet, 3).apply {
                setPadding(dp(16f), 0, dp(16f), dp(4f))
            }, LinearLayout.LayoutParams(-1, -2))
        }
        val buttons = LinearLayout(context).apply { gravity = Gravity.CENTER_VERTICAL }
        buttons.addView(action(s(R.string.ask_go)) { state = State.Idle; redraw() }, LinearLayout.LayoutParams(0, dp(48f), 1f))
        buttons.addView(primary(s(R.string.ask_try_again)) { retry() }, LinearLayout.LayoutParams(0, dp(48f), 1f))
        body.addView(buttons, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(6f) })
        body.addView(action(s(R.string.ask_settings)) { openSettings() }, actionParams())
    }

    /** A failed or finished request keeps the person's text; Retry asks again with the same instruction. */
    private fun retry() {
        val words = prompt.trim().ifEmpty { AskPrompt.DEFAULT_PROMPT }
        val mode = effectiveMode()
        when (mode) {
            AskScreenMode.Text -> {
                state = State.Reading(picture = false); redraw()
                ScreenReader.readText(context, ime.ask.maxScreenChars) { snapshot ->
                    if (open) send(AskContext(screen = snapshot?.text, app = snapshot?.appLabel), words)
                }
            }
            AskScreenMode.Picture -> {
                state = State.Reading(picture = true); redraw()
                ScreenReader.readPicture(context, ime.ask.pictureSize) { url ->
                    if (!open) return@readPicture
                    if (url == null) { state = State.Failed("picture", null); redraw() }
                    else send(AskContext(imageDataUrl = url), words)
                }
            }
            AskScreenMode.Off -> send(AskContext(), words)
        }
    }

    private fun done(texts: List<String>) {
        replaceNote?.let {
            body.addView(label(it, 13f, 500, R.color.quiet, Int.MAX_VALUE).apply {
                setPadding(dp(16f), dp(10f), dp(16f), dp(2f))
            }, LinearLayout.LayoutParams(-1, -2))
        }
        body.addView(label(s(R.string.ask_replies_hint), 13f, 450, R.color.quiet, Int.MAX_VALUE).apply {
            setPadding(dp(16f), dp(6f), dp(16f), dp(4f))
        }, LinearLayout.LayoutParams(-1, -2))
        texts.forEachIndexed { index, text ->
            body.addView(replyTile(text, index + 1), blockParams().apply { topMargin = dp(if (index == 0) 8f else 5f) })
        }
        body.addView(action(s(R.string.ask_try_again)) { retry() }, actionParams().apply { topMargin = dp(6f) })
        body.addView(action(s(R.string.ask_settings)) { openSettings() }, actionParams())
    }

    private fun replyTile(text: String, number: Int) = TextView(context).apply {
        this.text = context.getString(R.string.ask_reply_number, number, text)
        setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14f); useInter(450); includeFontPadding = false
        setTextColor(color(R.color.ink)); setLineSpacing(0f, 1.1f)
        setTextIsSelectable(true)
        minHeight = dp(44f)
        setPadding(dp(14f), dp(12f), dp(14f), dp(12f))
        isFocusable = true
        setOnClickListener {
            if (!replace(text, prompt, promptWasSelection)) {
                replaceNote = s(R.string.ask_changed)
                redraw()
            } else close()
        }
        background = GradientDrawable().apply {
            cornerRadius = KeyboardMetrics.CORNER * density; setColor(color(R.color.key))
        }
    }

    private fun primary(text: String, act: () -> Unit) = TextView(context).apply {
        this.text = text; gravity = Gravity.CENTER
        setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15f); useInter(500); includeFontPadding = false
        setTextColor(color(R.color.page)); minHeight = dp(48f); isFocusable = true
        setOnClickListener { act() }
        background = GradientDrawable().apply { cornerRadius = 10 * density; setColor(color(R.color.ink)) }
    }

    private fun action(text: String, act: () -> Unit) = TextView(context).apply {
        this.text = text; gravity = Gravity.CENTER
        setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14f); useInter(500); includeFontPadding = false
        setTextColor(color(R.color.ink)); minHeight = dp(44f); isFocusable = true
        setPadding(dp(12f), 0, dp(12f), 0)
        setOnClickListener { act() }
    }

    private fun label(text: String, size: Float, weight: Int, color: Int, lines: Int) = TextView(context).apply {
        this.text = text
        setTextSize(TypedValue.COMPLEX_UNIT_DIP, size); useInter(weight); includeFontPadding = false
        setTextColor(color(color)); maxLines = lines
        if (lines != Int.MAX_VALUE) ellipsize = TextUtils.TruncateAt.END
    }

    private fun buttonParams() = LinearLayout.LayoutParams(-1, -2).apply {
        val side = dp(KeyboardMetrics.SIDE + 8f)
        marginStart = side; marginEnd = side; topMargin = dp(8f)
    }
    private fun actionParams() = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(2f) }
    private fun blockParams() = LinearLayout.LayoutParams(-1, -2).apply {
        val side = dp(KeyboardMetrics.SIDE + 8f)
        marginStart = side; marginEnd = side
    }
}
