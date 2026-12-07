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

/** The Hex menu's Ask page: what the feature does, the context it will use, and one Ask button. That button sends
 * the text in the app's field straight to the endpoint; a reply replaces that text only when the person picks it. */
internal class AskPage(private val context: Context, private val body: LinearLayout, private val ime: HexKeyboard,
                       private val redraw: () -> Unit, private val close: () -> Unit,
                       private val openSettings: () -> Unit, private val replace: (String, String, Boolean) -> Boolean) {
    private sealed interface State {
        data object Idle : State
        data object Unconfigured : State
        data object Reading : State
        data object Sending : State
        data class Failed(val reason: String, val detail: String?) : State
        data class Done(val text: String) : State
    }

    private val client = AskClient()
    private var state: State = State.Idle
    private var open = false
    /** The exact text in the field when Ask was tapped, so a reply can replace only that much. */
    private var prompt = ""
    private var promptWasSelection = false
    private val density = context.resources.displayMetrics.density
    private fun dp(n: Float) = (density * n).roundToInt()
    private fun s(id: Int) = context.getString(id)
    private fun color(id: Int) = context.getColor(id)

    fun begin() {
        client.cancel()
        open = true
        prompt = ""
        state = if (ime.ask.ready) State.Idle else State.Unconfigured
    }

    /** The menu closed: drop the request and its context, and leave the person's text alone. */
    fun cancel() {
        open = false
        client.cancel()
        prompt = ""
        state = State.Idle
    }

    fun fill() {
        when (val current = state) {
            State.Unconfigured -> unconfigured()
            State.Idle -> idle()
            State.Reading -> busy(s(R.string.ask_reading))
            State.Sending -> busy(s(R.string.ask_sending))
            is State.Failed -> failed(current)
            is State.Done -> done(current.text)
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

    /** The context toggles live in the Hex menu; here the page only says what is in force. */
    private fun effectiveMode() = if (ScreenReader.enabled(context)) ime.ask.screenMode else AskScreenMode.Off

    private fun idle() {
        intro()
        val mode = effectiveMode()
        body.addView(label(context.getString(R.string.ask_screen_mode, s(mode.label)), 14f, 500, R.color.ink, 1).apply {
            setPadding(dp(16f), dp(8f), dp(16f), dp(2f))
        }, LinearLayout.LayoutParams(-1, -2))
        body.addView(label(s(when (mode) {
            AskScreenMode.Off -> R.string.ask_sent_text
            AskScreenMode.Text -> R.string.ask_sent_screen
            AskScreenMode.Picture -> R.string.ask_sent_picture
        }), 13f, 450, R.color.quiet, Int.MAX_VALUE).apply {
            setPadding(dp(16f), 0, dp(16f), dp(6f))
        }, LinearLayout.LayoutParams(-1, -2))
        if (mode != AskScreenMode.Off && ime.ask.emptySuggests) {
            body.addView(label(s(R.string.ask_empty_suggests), 13f, 450, R.color.quiet, Int.MAX_VALUE).apply {
                setPadding(dp(16f), 0, dp(16f), dp(4f))
            }, LinearLayout.LayoutParams(-1, -2))
        }
        body.addView(primary(s(R.string.ask_go)) { draft() }, buttonParams())
        body.addView(action(s(R.string.ask_settings)) { openSettings() }, actionParams())
    }

    private fun draft() {
        if (ime.engine.secure) return
        val ic = ime.currentInputConnection
        if (ic == null) { state = State.Failed("no-field", null); redraw(); return }
        val selected = ic.getSelectedText(0)?.toString()
        val before = ic.getTextBeforeCursor(4_000, 0)?.toString().orEmpty()
        promptWasSelection = !selected.isNullOrBlank()
        prompt = if (promptWasSelection) selected!! else before
        val mode = effectiveMode()
        val typed = prompt.trim()
        if (typed.isEmpty() && (mode == AskScreenMode.Off || !ime.ask.emptySuggests)) {
            state = State.Failed("empty-field", null); redraw(); return
        }
        val words = typed.ifEmpty { ime.ask.emptyPrompt.trim().ifEmpty { AskPrompt.DEFAULT_PROMPT } }
        when (mode) {
            AskScreenMode.Text -> {
                state = State.Reading; redraw()
                ScreenReader.readText(context) { snapshot ->
                    if (!open) return@readText
                    send(AskContext(screen = snapshot?.text, app = snapshot?.appLabel), words)
                }
            }
            AskScreenMode.Picture -> {
                state = State.Reading; redraw()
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
        state = State.Sending
        redraw()
        client.send(ime.ask, messages) done@{ outcome ->
            if (!open) return@done
            state = when (outcome) {
                is AskOutcome.Reply -> State.Done(outcome.text)
                is AskOutcome.Failed -> State.Failed(outcome.reason, outcome.detail)
                AskOutcome.Cancelled -> State.Idle
            }
            redraw()
        }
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
            current.reason == "changed" -> s(R.string.ask_changed)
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

    /** A retry keeps the person's text; it asks again with the same instruction and context. */
    private fun retry() {
        val words = prompt.trim().ifEmpty { ime.ask.emptyPrompt.trim().ifEmpty { AskPrompt.DEFAULT_PROMPT } }
        when (effectiveMode()) {
            AskScreenMode.Text -> {
                state = State.Reading; redraw()
                ScreenReader.readText(context) { snapshot ->
                    if (open) send(AskContext(screen = snapshot?.text, app = snapshot?.appLabel), words)
                }
            }
            AskScreenMode.Picture -> {
                state = State.Reading; redraw()
                ScreenReader.readPicture(context, ime.ask.pictureSize) { url ->
                    if (!open) return@readPicture
                    if (url == null) { state = State.Failed("picture", null); redraw() }
                    else send(AskContext(imageDataUrl = url), words)
                }
            }
            AskScreenMode.Off -> send(AskContext(), words)
        }
    }

    private fun done(text: String) {
        body.addView(label(s(R.string.ask_replies_hint), 13f, 450, R.color.quiet, Int.MAX_VALUE).apply {
            setPadding(dp(16f), dp(6f), dp(16f), dp(4f))
        }, LinearLayout.LayoutParams(-1, -2))
        body.addView(replyTile(text), blockParams().apply { topMargin = dp(8f) })
        val buttons = LinearLayout(context).apply { gravity = Gravity.CENTER_VERTICAL }
        buttons.addView(action(s(R.string.ask_try_again)) { retry() }, LinearLayout.LayoutParams(0, dp(48f), 1f))
        buttons.addView(primary(s(R.string.ask_replace)) {
            if (!replace(text, prompt, promptWasSelection)) {
                state = State.Failed("changed", null); redraw()
            } else close()
        }, LinearLayout.LayoutParams(0, dp(48f), 1f))
        body.addView(buttons, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(6f) })
        body.addView(action(s(R.string.ask_settings)) { openSettings() }, actionParams())
    }

    private fun replyTile(text: String) = TextView(context).apply {
        this.text = text
        setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14f); useInter(450); includeFontPadding = false
        setTextColor(color(R.color.ink)); setLineSpacing(0f, 1.1f)
        setTextIsSelectable(true)
        minHeight = dp(44f)
        setPadding(dp(14f), dp(12f), dp(14f), dp(12f))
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
