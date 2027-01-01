package com.prxshetty.plume.keyboard

import android.content.Context
import android.content.Intent
import android.graphics.drawable.GradientDrawable
import android.media.AudioManager
import android.provider.Settings
import android.util.TypedValue
import android.view.Gravity
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.prxshetty.plume.R
import com.prxshetty.plume.ask.AskOutcome
import com.prxshetty.plume.ask.ImageCommit
import com.prxshetty.plume.ask.ScreenReader
import com.prxshetty.plume.ask.text
import com.prxshetty.plume.label
import com.prxshetty.plume.speech.DictationLanguage
import com.prxshetty.plume.speech.Style
import com.prxshetty.plume.useInter
import kotlin.math.abs
import kotlin.math.roundToInt

/** Stays inside the IME window; opening a choice never changes the active editor. Its text uses the theme
 * palette ([paints]) because the menu sits on the themed panel, where system day/night colours can vanish. */
internal class SpeechMenu(context: Context, private val ime: HexKeyboard, private val paints: KeyPaints,
                          private val title: (String) -> Unit, private val close: () -> Unit,
                          private val onClipboardPage: (Boolean) -> Unit = {}) : ScrollView(context) {
    private enum class Page(val title: Int) {
        Home(R.string.keyboard_menu), Style(R.string.keyboard_menu_style), Language(R.string.keyboard_menu_language),
        NextDictation(R.string.keyboard_menu_next_dictation), Feedback(R.string.keyboard_menu_feedback),
        Accents(R.string.keyboard_menu_accents), Clipboard(R.string.keyboard_menu_clipboard),
        Ask(R.string.settings_ask), Reply(R.string.ask_result_title), Gif(R.string.gif_search),
    }
    private val body = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
    private var page = Page.Home
    /** Labs › Keyboard › Clipboard history's page; [direct]: opened from the strip's tool, so going back leaves the menu. */
    private val gif = GifSearchPage(context, ime, paints)
    private val clipboard = ClipboardPage(context, body, paints, paste = { close(); ime.pasteCopied(it) },
        pasteImage = { close(); ime.pasteCopiedImage(it) }, redraw = { show(Page.Clipboard) })
    private var result: AskOutcome.Reply? = null
    private var changed = false
    private var direct = false
    private val prefs get() = ime.preferences
    init { addView(body); isFillViewport = true }
    private fun dp(n: Int) = (resources.displayMetrics.density * n).roundToInt()
    private fun s(id: Int) = context.getString(id)
    private fun more(value: String) = context.getString(R.string.keyboard_menu_more_value, value)
    private fun onOff(on: Boolean) = s(if (on) R.string.keyboard_on else R.string.keyboard_off)
    private val chosen get() = s(R.string.keyboard_menu_chosen)
    fun home() = show(Page.Home)
    fun gifSearchPage() { direct = true; show(Page.Gif) }
    fun language() = show(Page.Language)
    fun accents(values: List<String>, pick: (String) -> Unit) {
        page = Page.Accents; title(s(page.title)); body.removeAllViews(); scrollTo(0, 0)
        values.forEach { v -> row(v, "") { pick(v) } }
    }
    /** Automatic with the language it dictates in now, in that language's own name ("Automatic · English"): it
     * follows the keyboard layout or the phone, never the speech, so the menu says which one it is. With Labs › Automatic
     * listens for the language choosing among several, it names none ("Automatic"), and its entry in the list names
     * them all ([choices]: "Automatic · English, Español"). */
    private fun automatic(choices: Boolean = false): String {
        val among = prefs.automaticCandidates
        if (among.size <= 1) return s(R.string.keyboard_menu_automatic) + " · " + among.first().label
        return s(R.string.keyboard_menu_automatic) + if (choices) " · " + among.joinToString(s(R.string.language_list_separator)) { it.label } else ""
    }
    /** More characters came from a key, so going back leaves the menu. */
    fun back() {
        if (page == Page.Home || page == Page.Accents || page == Page.Clipboard && direct ||
            page == Page.Ask && direct || page == Page.Reply && direct || page == Page.Gif && direct) close() else home()
    }
    fun clipboardPage(direct: Boolean) {
        this.direct = direct; clipboard.holding = null; show(Page.Clipboard)
    }
    /** The Clipboard page redraws in place (a pin, a swipe, Clear in the strip): its scroll stays. */
    fun refreshClipboard() { if (page == Page.Clipboard) show(Page.Clipboard) }
    /** The Hex menu's Ask entry: settings for what goes with the next Ask, not the feature itself. */
    fun askSettingsPage(direct: Boolean) {
        this.direct = direct; show(Page.Ask)
    }
    /** The result from the strip's sparkle opens here for approval. */
    fun askResult(next: AskOutcome.Reply) {
        this.direct = true; result = next; changed = false; show(Page.Reply)
    }
    /** The menu closed; the request is cancelled by KeyboardView. */
    fun askClosed() = Unit

    private fun show(next: Page) {
        // The Clipboard page redraws in place after a hold, Pin or Clear: it keeps its scroll.
        val again = next == Page.Clipboard && page == Page.Clipboard
        page = next; onClipboardPage(next == Page.Clipboard)
        title(s(next.title)); body.removeAllViews(); if (!again) scrollTo(0, 0)
        when (next) {
            Page.Home -> {
                // Labs › Keyboard › Clipboard history; never in a password field.
                if (ime.feedback.clipboardHistory && !ime.engine.secure)
                    row(s(R.string.keyboard_menu_clipboard), s(R.string.keyboard_menu_arrow)) { clipboardPage(direct = false) }
                // Settings › Ask, once an endpoint and a model are set: the sparkle uses them directly.
                if (ime.ask.ready) row(s(R.string.settings_ask), s(R.string.keyboard_menu_arrow)) { askSettingsPage(direct = false) }
                row(s(R.string.keyboard_menu_style), more(s(prefs.style.label))) { show(Page.Style) }
                row(s(R.string.keyboard_menu_language), more(prefs.language?.label ?: automatic())) { show(Page.Language) }
                if (prefs.translation && prefs.translatable)
                    row(s(R.string.keyboard_menu_next_dictation),
                        more(s(if (ime.nextEnglish != false) R.string.keyboard_paste_english else R.string.keyboard_paste_spoken))) {
                        show(Page.NextDictation)
                    }
                row(s(R.string.keyboard_menu_feedback), s(R.string.keyboard_menu_arrow)) { show(Page.Feedback) }
                row(s(R.string.keyboard_menu_clean), onOff(prefs.clean)) { prefs.clean = !prefs.clean; home() }
                row(s(R.string.keyboard_menu_translate), onOff(prefs.translation)) {
                    prefs.translation = !prefs.translation; ime.nextEnglish = null; home()
                }
                // Labs › Keyboard › Volume in the Hex menu: Android's own volume panel, as a volume key shows it. The
                // volume stays as it is until the person moves a slider; the keyboard and its field stay open.
                if (ime.feedback.volumeInMenu) row(s(R.string.keyboard_menu_volume), "") { close(); showVolumePanel() }
                // Labs › Keyboard › Voice bar from the Hex menu: the keys collapse into a dictation bar in this field.
                if (ime.feedback.voiceBarFromMenu && !ime.engine.secure)
                    row(s(R.string.voice_only), "") { close(); ime.collapseKeys() }
                // The system's own switcher sits in the navigation bar; this reaches the next keyboard without it.
                row(s(R.string.keyboard_next), "") { close(); ime.nextIme() }
            }
            Page.Feedback -> {
                val f = ime.feedback
                row(s(R.string.keyboard_menu_popups), onOff(f.popups)) { f.popups = !f.popups; show(next) }
                row(s(R.string.keyboard_menu_haptics), onOff(f.haptics)) { f.haptics = !f.haptics; show(next) }
            }
            Page.Style -> Style.entries.forEach { value -> row(s(value.label), if (prefs.style == value) chosen else "") {
                prefs.style = value; home()
            } }
            Page.Language -> (listOf(null) + DictationLanguage.entries).forEach { value ->
                row(value?.label ?: automatic(choices = true), if (prefs.language == value) chosen else "") {
                    prefs.language = value; ime.nextEnglish = null; close()
                }
            }
            Page.NextDictation -> listOf(true, false).forEach { english ->
                row(s(if (english) R.string.keyboard_paste_english else R.string.keyboard_paste_spoken),
                    if ((ime.nextEnglish ?: true) == english) chosen else "") {
                    ime.nextEnglish = english; close()
                }
            }
            Page.Accents -> Unit
            Page.Clipboard -> clipboard.fill()
            Page.Ask -> askSettings()
            Page.Reply -> askResultPage()
            Page.Gif -> gif.show(body)
        }
    }

    /** Settings for the next Ask: the input context and whether an empty field uses the saved prompt. */
    /** The Hex menu's Ask page: context on the right, and a link to the full settings. */
    private fun askSettings() {
        val granted = ScreenReader.enabled(context)
        val mode = ime.ask.screenMode
        row(s(R.string.ask_mode_title), s(if (granted) mode.label else R.string.ask_permission_off)) {
            if (granted) { ime.ask.cycleScreenMode(); show(Page.Ask) }
            else context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
        row(s(R.string.ask_settings), s(R.string.keyboard_menu_arrow)) { close(); ime.openAskSettings() }
        header(s(R.string.ask_slide_hint))
    }

    private fun askResultPage() {
        val items = result?.items.orEmpty()
        if (changed) header(s(R.string.ask_changed))
        items.forEach { item ->
            val text = item.text ?: return@forEach
            resultCard(text) {
                if (ime.applyAskText(text) != null) close()
                else { changed = true; show(Page.Reply) }
            }
        }
    }

    /** A key-coloured card for a result: tap applies it; sliding left and lifting regenerates. */
    private fun resultCard(text: String, action: () -> Unit) {
        val reveal = TextView(context).apply {
            this.text = s(R.string.ask_regenerate)
            gravity = Gravity.CENTER_VERTICAL or Gravity.END
            setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14f); useInter(500); includeFontPadding = false
            setTextColor(paints.quiet); setPadding(dp(16), 0, dp(16), 0)
            alpha = 0f
        }
        val slid = booleanArrayOf(false)
        val card = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = dp(56)
            isFocusable = true
            setPadding(dp(16), dp(12), dp(16), dp(12))
            background = GradientDrawable().apply {
                cornerRadius = KeyboardMetrics.CORNER * resources.displayMetrics.density
                setColor(paints.key)
            }
            setOnClickListener { if (!slid[0]) { tap(context, ime.feedback.haptics, Tap.Press); action() } }
        }
        // The card follows the finger; only lifting past the threshold regenerates.
        var downX = 0f
        // Read on touch: card.width is 0 while the card is being built.
        var threshold = dp(48).toFloat()
        fun settle() {
            card.animate().translationX(0f).alpha(1f).setDuration(180)
                .setInterpolator(DecelerateInterpolator()).start()
            reveal.animate().alpha(0f).setDuration(180).setInterpolator(DecelerateInterpolator()).start()
        }
        card.setOnTouchListener { _, e ->
            when (e.actionMasked) {
                android.view.MotionEvent.ACTION_DOWN -> {
                    downX = e.x; slid[0] = false
                    threshold = maxOf(dp(48), card.width / 3).toFloat()
                    false
                }
                android.view.MotionEvent.ACTION_MOVE -> {
                    val dx = e.x - downX
                    if (dx < 0f) {
                        card.translationX = maxOf(dx, -card.width.toFloat())
                        reveal.alpha = (-dx / threshold).coerceIn(0f, 1f)
                        if (abs(dx) > dp(8)) slid[0] = true
                    }
                    false
                }
                android.view.MotionEvent.ACTION_UP -> {
                    val dx = e.x - downX
                    if (dx < -threshold) {
                        slid[0] = true
                        card.animate().translationX(-card.width.toFloat()).alpha(0f).setDuration(180)
                            .setInterpolator(DecelerateInterpolator()).withEndAction {
                                tap(context, ime.feedback.haptics, Tap.Press)
                                close(); ime.askNow()
                            }.start()
                        reveal.animate().alpha(1f).setDuration(180).setInterpolator(DecelerateInterpolator()).start()
                    } else settle()
                    slid[0]
                }
                android.view.MotionEvent.ACTION_CANCEL -> { settle(); false }
                else -> false
            }
        }
        card.addView(TextView(context).apply {
            this.text = text
            setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15f); useInter(450); includeFontPadding = false
            setTextColor(paints.ink); setLineSpacing(0f, 1.1f)
        }, LinearLayout.LayoutParams(0, -2, 1f))
        val wrap = FrameLayout(context).apply {
            addView(reveal, FrameLayout.LayoutParams(-1, -1))
            addView(card, FrameLayout.LayoutParams(-1, -2))
        }
        body.addView(wrap, LinearLayout.LayoutParams(-1, -2).apply {
            marginStart = dp(12); marginEnd = dp(12); topMargin = dp(8)
        })
    }


    /** An image result uses Android's content-commit route where the editor accepts it. One that lands in the
     * field is registered for Ask, so asking about it can attach the picture itself. */
    private fun insertImage(uri: android.net.Uri, label: String) {
        val ic = ime.currentInputConnection ?: return
        if (ImageCommit.commit(context, ic, uri, label, targetPackage = ime.editorPackageName)) {
            if (uri.scheme == "file") uri.path?.let { ime.fieldImages.register(java.io.File(it)) }
        } else ImageCommit.copyToClipboard(context, uri, label, ime.editorPackageName)
        close()
    }

    private fun header(text: String) {
        body.addView(TextView(context).apply {
            this.text = text
            setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13f); useInter(500); includeFontPadding = false
            setTextColor(paints.quiet); setPadding(dp(16), dp(10), dp(16), dp(2))
        }, LinearLayout.LayoutParams(-1, -2))
    }

    /** Android chooses the stream (media while something plays, else its default), as a volume key would; ADJUST_SAME
     * changes nothing, so it needs no permission or Do Not Disturb access. */
    private fun showVolumePanel() {
        context.getSystemService(AudioManager::class.java)?.adjustSuggestedStreamVolume(
            AudioManager.ADJUST_SAME, AudioManager.USE_DEFAULT_STREAM_TYPE, AudioManager.FLAG_SHOW_UI)
    }

    private fun row(label: String, value: String, click: () -> Unit) {
        val line = LinearLayout(context).apply {
            gravity = Gravity.CENTER_VERTICAL; setPadding(dp(16), dp(4), dp(16), dp(4))
            minimumHeight = dp(44); isFocusable = true
            contentDescription = if (value.isEmpty()) label else label + ", " + value.trimEnd(' ', '›')
            setOnClickListener { click() }
        }
        fun text(s: String, weight: Int, color: Int) = TextView(context).apply {
            text = s; setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15f); useInter(weight); includeFontPadding = false
            setTextColor(color); importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        line.addView(text(label, 500, paints.ink), LinearLayout.LayoutParams(0, -2, 1f))
        line.addView(text(value, 450, paints.quiet))
        body.addView(line)
    }
}
