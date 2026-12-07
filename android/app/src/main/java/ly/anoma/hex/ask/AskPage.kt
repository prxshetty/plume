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
import java.net.URL
import kotlin.math.roundToInt

/** The Hex menu's Ask page. Nothing leaves the phone until the person has seen the context and tapped Send;
 * the reply is inserted only when they tap Insert. The page reads the screen on the main thread and asks off
 * it, and keeps neither the context nor the reply after the menu closes. */
internal class AskPage(private val context: Context, private val body: LinearLayout, private val ime: HexKeyboard,
                       private val redraw: () -> Unit, private val close: () -> Unit,
                       private val openSettings: () -> Unit, private val insert: (String) -> Unit) {
    private sealed interface State {
        data object Idle : State
        data object Reading : State
        data class Preview(val snapshot: ScreenSnapshot?, val shown: String) : State
        data object Sending : State
        data class Failed(val reason: String, val detail: String?) : State
        data class Done(val text: String) : State
        data object Unconfigured : State
    }

    private val client = AskClient()
    private var state: State = State.Idle
    private var open = false
    private var messages: List<AskMessage> = emptyList()
    private val density = context.resources.displayMetrics.density
    private fun dp(n: Float) = (density * n).roundToInt()
    private fun s(id: Int) = context.getString(id)
    private fun color(id: Int) = context.getColor(id)

    /** The strip's Ask tool: a fresh page, nothing from an earlier showing. */
    fun begin() {
        client.cancel()
        open = true
        state = if (ime.ask.ready) State.Idle else State.Unconfigured
        messages = emptyList()
    }

    /** The menu closed or the keyboard went away: the request, if any, is dropped and its words forgotten. */
    fun cancel() {
        open = false
        client.cancel()
        messages = emptyList()
        state = State.Idle
    }

    fun fill() {
        when (val current = state) {
            State.Unconfigured -> unconfigured()
            State.Idle -> idle()
            State.Reading -> busy(s(R.string.ask_reading), cancelable = false)
            is State.Preview -> preview(current)
            State.Sending -> busy(context.getString(R.string.ask_sending, ime.ask.host), cancelable = true)
            is State.Failed -> failed(current)
            is State.Done -> done(current.text)
        }
    }

    private fun unconfigured() {
        body.addView(label(s(R.string.ask_setup_hint), 14f, 450, R.color.quiet, Int.MAX_VALUE).apply {
            setPadding(dp(16f), dp(18f), dp(16f), dp(8f))
        }, LinearLayout.LayoutParams(-1, -2))
        body.addView(primary(s(R.string.ask_open_settings)) { openSettings() }, buttonParams())
    }

    private fun idle() {
        val reading = ime.ask.readScreen
        val granted = reading && ScreenReader.enabled(context)
        val screen = when {
            !reading -> s(R.string.ask_screen_off_note)
            !granted -> s(R.string.ask_screen_needs_permission)
            else -> s(R.string.ask_screen_ready)
        }
        body.addView(label(screen, 13f, 450, R.color.quiet, Int.MAX_VALUE).apply {
            setPadding(dp(16f), dp(16f), dp(16f), dp(4f))
        }, LinearLayout.LayoutParams(-1, -2))
        if (!granted) {
            body.addView(action(s(R.string.ask_settings)) { openSettings() }, actionParams())
        }
        body.addView(primary(s(R.string.ask_reply)) { draft() }, buttonParams())
    }

    private fun draft() {
        if (ime.engine.secure) return
        val ic = ime.currentInputConnection
        if (ic == null) { state = State.Failed("no-field", null); redraw(); return }
        val field = AskContext(
            before = ic.getTextBeforeCursor(AskPrompt.MAX_BEFORE * 2, 0)?.toString().orEmpty(),
            after = ic.getTextAfterCursor(AskPrompt.MAX_AFTER * 2, 0)?.toString().orEmpty(),
            selected = ic.getSelectedText(0)?.toString(),
        )
        if (!ime.ask.readScreen) {
            if (field.empty) { state = State.Failed("nothing", null); redraw() } else showPreview(null, field)
            return
        }
        state = State.Reading
        redraw()
        ScreenReader.read(context) { read ->
            if (!open) return@read
            showPreview(read, field)
        }
    }

    private fun showPreview(read: ScreenSnapshot?, field: AskContext) {
        val merged = field.copy(screen = read?.text, app = read?.appLabel)
        if (merged.empty) { state = State.Failed("nothing", null); redraw(); return }
        val built = AskPrompt.messages(merged)
        messages = built
        val shown = built.lastOrNull()?.content.orEmpty()
        state = State.Preview(read, shown)
        redraw()
    }

    /** Exactly what the request will carry, the destination, and Send. */
    private fun preview(current: State.Preview) {
        val app = current.snapshot?.appLabel
        val title = context.getString(R.string.ask_preview_title, ime.ask.host)
        body.addView(label(title, 14f, 500, R.color.ink, 2).apply {
            setPadding(dp(16f), dp(14f), dp(16f), dp(4f))
        }, LinearLayout.LayoutParams(-1, -2))
        if (app != null) body.addView(label(context.getString(R.string.ask_screen_app, app), 13f, 450, R.color.quiet, 1)
            .apply { setPadding(dp(16f), 0, dp(16f), dp(4f)) }, LinearLayout.LayoutParams(-1, -2))
        if (current.snapshot == null && ime.ask.readScreen) {
            val note = if (!ScreenReader.enabled(context)) R.string.ask_screen_unavailable else R.string.ask_screen_nothing
            body.addView(label(s(note), 13f, 450, R.color.quiet, 2)
                .apply { setPadding(dp(16f), 0, dp(16f), dp(4f)) }, LinearLayout.LayoutParams(-1, -2))
        }
        // The buttons stay above the words, so Send is reachable without scrolling through a long screen.
        val buttons = LinearLayout(context).apply { gravity = Gravity.CENTER_VERTICAL }
        buttons.addView(action(s(R.string.ask_back)) { state = State.Idle; redraw() }, LinearLayout.LayoutParams(0, dp(48f), 1f))
        buttons.addView(primary(s(R.string.ask_send)) { send() }, LinearLayout.LayoutParams(0, dp(48f), 1f))
        body.addView(buttons, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(4f) })
        body.addView(copyBlock(current.shown), blockParams())
        body.addView(label(context.getString(R.string.ask_preview_chars, current.shown.length), 12f, 450, R.color.quiet, 1)
            .apply { setPadding(dp(2f), dp(6f), 0, 0) }, LinearLayout.LayoutParams(-1, -2))
        body.addView(action(s(R.string.ask_settings)) { openSettings() }, actionParams())
    }

    private fun send() {
        if (ime.engine.secure) return
        if (!ime.ask.ready) { state = State.Unconfigured; redraw(); return }
        if (messages.isEmpty()) { draft(); return }
        if (runCatching { URL(ime.ask.chatUrl) }.isFailure) {
            state = State.Failed("bad-url", null); redraw(); return
        }
        state = State.Sending
        redraw()
        val started = client.send(ime.ask, messages) { outcome ->
            if (!open) return@send
            state = when (outcome) {
                is AskOutcome.Reply -> State.Done(outcome.text)
                is AskOutcome.Failed -> State.Failed(outcome.reason, outcome.detail)
                AskOutcome.Cancelled -> State.Idle
            }
            redraw()
        }
        if (!started) { state = State.Failed("busy", null); redraw() }
    }

    private fun busy(message: String, cancelable: Boolean) {
        val row = LinearLayout(context).apply {
            gravity = Gravity.CENTER_VERTICAL; setPadding(dp(16f), dp(18f), dp(16f), dp(6f))
        }
        row.addView(ProgressBar(context).apply {
            isIndeterminate = true
            indeterminateTintList = ColorStateList.valueOf(color(R.color.quiet))
        }, LinearLayout.LayoutParams(dp(22f), dp(22f)))
        row.addView(label(message, 14f, 450, R.color.quiet, 2).apply { setPadding(dp(10f), 0, 0, 0) },
            LinearLayout.LayoutParams(0, -2, 1f))
        body.addView(row, LinearLayout.LayoutParams(-1, -2))
        if (cancelable) body.addView(action(s(R.string.ask_cancel)) {
            client.cancel(); state = State.Idle; redraw()
        }, actionParams())
    }

    private fun failed(current: State.Failed) {
        val text = when {
            current.reason == "unauthorized" -> s(R.string.ask_failed_unauthorized)
            current.reason == "rate" -> s(R.string.ask_failed_rate)
            current.reason == "not-found" -> s(R.string.ask_failed_not_found)
            current.reason == "empty" -> s(R.string.ask_failed_empty)
            current.reason == "bad-url" -> s(R.string.ask_failed_bad_url)
            current.reason == "bad-answer" -> s(R.string.ask_failed_bad_answer)
            current.reason == "no-field" -> s(R.string.ask_failed_no_field)
            current.reason == "nothing" -> s(R.string.ask_failed_nothing)
            current.reason == "busy" -> s(R.string.ask_failed_busy)
            current.reason == "cleartext" -> s(R.string.ask_failed_cleartext)
            current.reason.startsWith("http-") -> s(R.string.ask_failed_http)
            else -> s(R.string.ask_failed_unreachable)
        }
        body.addView(label(text, 14f, 500, R.color.ink, 3).apply {
            setPadding(dp(16f), dp(18f), dp(16f), dp(4f))
        }, LinearLayout.LayoutParams(-1, -2))
        current.detail?.let {
            body.addView(label(it, 13f, 450, R.color.quiet, 3).apply {
                setPadding(dp(16f), 0, dp(16f), dp(4f))
            }, LinearLayout.LayoutParams(-1, -2))
        }
        val buttons = LinearLayout(context).apply { gravity = Gravity.CENTER_VERTICAL }
        buttons.addView(action(s(R.string.ask_back)) { state = State.Idle; redraw() }, LinearLayout.LayoutParams(0, dp(48f), 1f))
        buttons.addView(primary(s(R.string.ask_try_again)) { send() }, LinearLayout.LayoutParams(0, dp(48f), 1f))
        body.addView(buttons, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(6f) })
        body.addView(action(s(R.string.ask_settings)) { openSettings() }, actionParams())
    }

    private fun done(text: String) {
        body.addView(label(s(R.string.ask_result), 13f, 500, R.color.quiet, 1).apply {
            setPadding(dp(16f), dp(16f), dp(16f), dp(4f))
        }, LinearLayout.LayoutParams(-1, -2))
        body.addView(copyBlock(text, selectable = true), blockParams())
        val buttons = LinearLayout(context).apply { gravity = Gravity.CENTER_VERTICAL }
        buttons.addView(action(s(R.string.ask_try_again)) { send() }, LinearLayout.LayoutParams(0, dp(48f), 1f))
        buttons.addView(primary(s(R.string.ask_insert)) { insert(text) }, LinearLayout.LayoutParams(0, dp(48f), 1f))
        body.addView(buttons, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8f) })
        body.addView(action(s(R.string.ask_settings)) { openSettings() }, actionParams())
    }

    /** The person's exact words, so the preview is what will leave; the reply is selectable. */
    private fun copyBlock(text: String, selectable: Boolean = false) = TextView(context).apply {
        this.text = text
        setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14f); useInter(450); includeFontPadding = false
        setTextColor(color(R.color.ink)); setLineSpacing(0f, 1.1f)
        if (selectable) setTextIsSelectable(true)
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
        marginStart = side; marginEnd = side; topMargin = dp(8f)
    }
}
