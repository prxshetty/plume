package com.prxshetty.plume.keyboard

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Rect
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.LinearLayout
import androidx.core.view.children
import androidx.core.view.doOnPreDraw
import com.prxshetty.plume.R
import com.prxshetty.plume.ask.AskOutcome
import com.prxshetty.plume.speech.SpeechPhase
import com.prxshetty.plume.typing.Suggestion

/** The keyboard's root view: the strip, then the keys or the Hex menu in their place. */
internal class KeyboardView(context: Context, private val ime: HexKeyboard) : LinearLayout(context), KeyboardSurface {
    /** Labs › Keyboard › Key colors and Appearance's key style as these keys were built: another choice builds a view. */
    val paints = KeyPaints(context, ime.feedback.drawnKeyColor, ime.feedback.keyStyle)
    private val feedback = LetterFeedback(this, paints)
    /** The rows' height these keys were built at (Settings › Keyboard › Height on this screen). */
    private val size = KeySize.of(resources, ime.feedback.height)
    private val strip = StripView(context, ime, this)
    private val keys = KeyPlaneView(context, ime, this, feedback, size)
    private val menu: SpeechMenu
    private var phase = SpeechPhase.Idle
    /** Where the key held for More characters was, so TalkBack's focus can go back to it. */
    private var heldAt: IntArray? = null
    /** The Clipboard page is showing in the menu (so the strip offers Clear beside Done), and Clear's asking. */
    private var clipboardShowing = false
    private var clipboardClearArmed = false

    init {
        orientation = VERTICAL
        layoutDirection = View.LAYOUT_DIRECTION_LTR
        // On edge-to-edge IME windows the system draws its back and switcher buttons and the
        // gesture handle over the bottom of our window: 48 dp, which Android 14 and later report
        // as the caption bar inside systemBars (navigationBars alone is the 24 dp handle). Keys stay
        // above it. Where the window already ends above the navigation bar (Android 12) it is 0.
        setOnApplyWindowInsetsListener { _, insets ->
            val bars = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
            if (paddingLeft != bars.left || paddingRight != bars.right || paddingBottom != bars.bottom) {
                setPadding(bars.left, 0, bars.right, bars.bottom)
                // Insets can arrive inside the layout pass that sized the window without them (a new view after
                // a rotation): measure again after it, or the window keeps that height and clips the bottom row.
                post { requestLayout() }
            }
            insets
        }
        // The panel owns the background (solid, gradient or photo): one drawable, and keys stay opaque over it.
        background = panelBackground(context, paints)
        addView(strip, LayoutParams(LayoutParams.MATCH_PARENT, strip.stripHeight))
        addView(keys, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        menu = SpeechMenu(context, ime, paints, strip::title, ::closeMenu) { shown -> clipboardPageShown(shown) }
            .apply { visibility = GONE }
        addView(menu, LayoutParams(-1, keys.menuHeight))
        status(SpeechPhase.Idle, context.getString(R.string.keyboard_hint_hold))
    }

    private companion object {
        private var cachedPhoto: Bitmap? = null
        private var cachedModified = -1L

        /** The panel behind the keys: the saved photo under a luminance scrim when one is set, else the
         * palette's solid or gradient panel. The photo is decoded once per file version, not per keyboard. */
        fun panelBackground(context: Context, paints: KeyPaints): Drawable {
            if (paints.panelImage) {
                val file = PanelPhoto.file(context)
                val modified = if (file.exists()) file.lastModified() else -1L
                val bmp = cachedPhoto?.takeIf { cachedModified == modified && modified >= 0 }
                    ?: BitmapFactory.decodeFile(file.path)?.also { cachedPhoto = it; cachedModified = modified }
                if (bmp != null) {
                    val photo = BitmapDrawable(context.resources, bmp).apply { gravity = Gravity.FILL }
                    val alpha = (paints.style.panelScrim.coerceIn(0f, 0.75f) * 255).toInt()
                    val scrim = Color.argb(alpha, Color.red(paints.panel), Color.green(paints.panel),
                        Color.blue(paints.panel))
                    return LayerDrawable(arrayOf(photo, ColorDrawable(scrim)))
                }
            }
            return if (paints.panelEnd == null) ColorDrawable(paints.panel)
            else GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(paints.panel, paints.panelEnd!!))
        }
    }

    /** Whether these keys are still the size Settings asks for: a new height needs a new view. */
    fun sized(height: KeyboardHeight) = size.height == height
    fun colored(color: KeyColor) = paints.color == color
    fun styled(style: KeyStyle) = paints.style == style

    override fun showPage(page: KeyboardPage) {
        keys.showPage(page)
        resizeMenu()
        // What TalkBack names the keyboard as it appears, as Gboard's "English (US) (QWERTY)".
        val title = context.getString(R.string.keyboard_pane, page.language.label)
        if (accessibilityPaneTitle != title) accessibilityPaneTitle = title
    }
    override fun shown(slots: List<Suggestion?>) = strip.suggestions(slots)
    override fun undoDictation(shown: Boolean) = strip.undo(shown)
    override fun toolsChanged() = strip.update()
    /** Settings › Tools › Suggestions changed: the strip's slots are rebuilt at the new count. */
    fun suggestionsCountChanged() = strip.suggestionsCountChanged()
    fun askBusy(on: Boolean, message: String = "") = strip.askBusy(on, message)
    fun notice(notice: StripNotice?) = strip.notice(notice)
    /** The strip's notice showing now, if any. */
    val shownNotice get() = strip.shownNotice
    /** Android's inline autofill suggestions (the service's own views) in the strip's word slots. */
    fun inlineSuggestions(unpinned: List<View>, pinned: List<View>) =
        strip.inlineSuggestions(unpinned, pinned)

    /** Emoji in place of the strip and the keys, the window's height unchanged (Gboard's panel
     * replaces its toolbar too); ABC brings both back. */
    fun openEmoji() {
        if (strip.recording) return
        closeMenu(); ime.engine.clearForDictation()
        strip.visibility = GONE; keys.openEmoji(strip.stripHeight)
    }
    /** Labs › Keyboard › Emoji search is open: Back leaves it. */
    val searchingEmoji get() = keys.emojiOpen && keys.searching
    fun closeEmoji() {
        if (!keys.emojiOpen) return
        keys.closeEmoji(); strip.visibility = VISIBLE; strip.update()
    }
    /** The menu takes the keys' height for the page, the number row included: opening it never resizes. */
    private fun resizeMenu() {
        val params = menu.layoutParams ?: return
        if (params.height == keys.menuHeight) return
        params.height = keys.menuHeight
        menu.layoutParams = params
    }
    fun openMenu() {
        if (strip.recording) return
        closeEmoji()
        resizeMenu()
        keys.visibility = GONE; menu.visibility = VISIBLE
        strip.choosing = true; strip.menuOpened(); menu.home(); strip.update()
    }
    fun openLanguageMenu() { openMenu(); menu.language() }
    /** The strip's Clipboard tool: the menu's Clipboard page, which going back closes. */
    fun openClipboard() { openMenu(); if (menu.visibility == VISIBLE) menu.clipboardPage(direct = true) }
    fun openGifSearch() { openMenu(); if (menu.visibility == VISIBLE) menu.gifSearchPage() }
    /** The Ask result arrives with no extra tap: the reply is ready in the menu for approval. */
    fun openAskResult(result: AskOutcome.Reply) {
        if (strip.recording) return
        strip.notice(null)
        openMenu()
        if (menu.visibility == VISIBLE) menu.askResult(result)
    }
    fun openAccents(accents: List<String>, from: View) {
        openMenu(); if (menu.visibility != VISIBLE) return
        heldAt = IntArray(2).also(from::getLocationInWindow).let { intArrayOf(it[0] + from.width / 2, it[1] + from.height / 2) }
        menu.accents(accents) { accent -> closeMenu(); ime.engine.type(accent) }
    }
    fun backInMenu() { if (menu.visibility == VISIBLE) menu.back() }
    /** The menu's page changed: only the Clipboard page carries a Clear button in the strip. */
    private fun clipboardPageShown(shown: Boolean) {
        clipboardShowing = shown
        if (!shown) clipboardClearArmed = false
        strip.update()
    }
    /** Whether the strip shows Clear beside Done now: this page up, with unpinned copies to clear. */
    fun clipboardClearShown(): Boolean =
        clipboardShowing && ClipboardHistory.items(context).any { !it.pinned }
    fun clipboardClearArmedNow(): Boolean = clipboardClearArmed
    /** Clear in the strip: the first tap asks (the button turns to asking), the second deletes the unpinned. */
    fun clipboardClearTap() {
        if (!clipboardClearArmed) clipboardClearArmed = true
        else {
            ClipboardHistory.clearUnpinned(context)
            clipboardClearArmed = false
            menu.refreshClipboard()
        }
        strip.update()
    }
    /** [configure] false: the caller sets typing up next (a new field), so the keys are drawn once. */
    fun closeMenu(configure: Boolean = true) {
        if (menu.visibility != VISIBLE) return
        menu.askClosed()
        ime.askRunner.cancel()
        menu.visibility = GONE; keys.visibility = VISIBLE
        clipboardShowing = false; clipboardClearArmed = false
        strip.choosing = false; strip.menuClosed(); keys.refreshSpace()
        if (configure) ime.engine.configureTyping(keepWord = true)
        strip.update()
        // TalkBack's focus goes back to the key that was held, as on Gboard, not to the first suggestion.
        // By place: typing on a symbol page draws its keys again.
        val at = heldAt ?: return
        heldAt = null
        keys.doOnPreDraw {
            fun find(v: View): View? = if (v is KeyCap && v.isShown && Rect().also { v.getGlobalVisibleRect(it) }.contains(at[0], at[1])) v
                else (v as? ViewGroup)?.children?.firstNotNullOfOrNull(::find)
            find(keys)?.performAccessibilityAction(AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS, null)
        }
    }
    /** [note]: [hint] is a dictation's note, not the idle hint. */
    fun status(phase: SpeechPhase, hint: String, note: Boolean = false) {
        cue(this.phase, phase); this.phase = phase
        val idle = phase == SpeechPhase.Idle
        strip.prepare(phase, hint)
        if (!idle) { heldAt = null; closeMenu() }
        strip.status(phase, hint, menu.visibility == VISIBLE, note)
        // Keep the snapshotted paste language visible until this dictation has finished.
        if (idle) keys.refreshSpace()
        strip.update()
    }
    /** iPhone Hex's light tap as dictation starts; as the microphone closes (done, cancelled or failed), a
     * lighter tick that iPhone Hex doesn't have, so someone using TalkBack, which is quiet while Hex records,
     * feels both ends: a click and a tick, as Android's own pair for a gesture's start and end. */
    private fun cue(from: SpeechPhase, to: SpeechPhase) {
        fun recording(p: SpeechPhase) = p == SpeechPhase.Opening || p == SpeechPhase.Listening
        val cue = when {
            !recording(from) && recording(to) -> Tap.Start
            recording(from) && !recording(to) -> Tap.End
            else -> return
        }
        tap(context, ime.feedback.haptics, cue)
    }
    /** Labs › Keyboard › Hex key on the left changed: the strip moves its Hex key to that end. */
    fun hexKeySideChanged() = strip.placeHexKey()
    fun setLevel(value: Float) = strip.setLevel(value)
    fun flushRollover() = keys.flushRollover()
    fun cancelGestures() { strip.cancelGestures(); keys.cancelGestures() }
    /** The editor went away: the next one starts on the letters. */
    fun reset() { heldAt = null; closeMenu(); closeEmoji() }
}
