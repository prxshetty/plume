package com.prxshetty.plume.keyboard

import android.Manifest
import android.content.BroadcastReceiver
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.database.ContentObserver
import android.graphics.drawable.Icon
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.UserDictionary
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import android.inputmethodservice.InputMethodService
import android.util.Log
import android.util.Size
import android.util.TypedValue
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsetsController
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InlineSuggestionsRequest
import android.view.inputmethod.InlineSuggestionsResponse
import android.view.inputmethod.InputMethodManager
import android.view.inputmethod.InputMethodSubtype
import android.widget.inline.InlinePresentationSpec
import androidx.autofill.inline.UiVersions
import androidx.autofill.inline.common.TextViewStyle
import androidx.autofill.inline.common.ViewStyle
import androidx.autofill.inline.v1.InlineSuggestionUi
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import com.prxshetty.plume.BuildConfig
import com.prxshetty.plume.MainActivity
import com.prxshetty.plume.R
import com.prxshetty.plume.ask.AskPreferences
import com.prxshetty.plume.ask.AskOutcome
import com.prxshetty.plume.ask.instructionRemoval
import com.prxshetty.plume.ask.AskRunner
import com.prxshetty.plume.ask.FieldImageRegistry
import com.prxshetty.plume.ask.ImageCommit
import com.prxshetty.plume.ask.askFailure
import com.prxshetty.plume.diagnostics.Diagnostics
import com.prxshetty.plume.speech.LOW_MEMORY_NOTE
import com.prxshetty.plume.speech.MIC_MUTED_NOTE
import com.prxshetty.plume.speech.LocalSpeech
import com.prxshetty.plume.speech.LiveTranscript
import com.prxshetty.plume.speech.DictationFixStore
import com.prxshetty.plume.speech.DictationPlace
import com.prxshetty.plume.speech.MicCapture
import com.prxshetty.plume.speech.mayPasteTranscript
import com.prxshetty.plume.speech.transcribingTapStartsDictation
import com.prxshetty.plume.speech.transcriptAfterPrefix
import com.prxshetty.plume.speech.Signature
import com.prxshetty.plume.speech.SpeechPhase
import com.prxshetty.plume.speech.SpeechOptions
import com.prxshetty.plume.speech.StreamCursor
import com.prxshetty.plume.speech.cursorAfter
import com.prxshetty.plume.speech.SpeechModel
import com.prxshetty.plume.speech.SpeechPreferences
import com.prxshetty.plume.speech.Spoken
import com.prxshetty.plume.speech.keepAwake
import com.prxshetty.plume.speech.swipeUnreadableIn
import com.prxshetty.plume.speech.typingLayout
import com.prxshetty.plume.typing.AdaptiveTouchStore
import com.prxshetty.plume.typing.FastTaps
import com.prxshetty.plume.typing.ImportedWords
import com.prxshetty.plume.typing.PersonalDictionary
import com.prxshetty.plume.typing.PersonalWords
import com.prxshetty.plume.typing.SpatialDecoder
import com.prxshetty.plume.typing.TypingModel
import com.prxshetty.plume.typing.TypingPreferences
import com.prxshetty.plume.updates.Updates

/** The input method: the editor's lifecycle, the views and dictation. Typing lives in [KeyboardEngine]. */
/** Dictation's notes arrive from MicCapture as English sentences: the ones a person sees, in the phone's
 * language (one not listed here shows as it is). */
internal fun Context.speechNote(note: String?) = when (note) {
    "Allow the microphone in Hex" -> getString(R.string.keyboard_hint_microphone)
    "Microphone unavailable. Try again." -> getString(R.string.keyboard_note_microphone)
    "Couldn’t transcribe. Try again." -> getString(R.string.keyboard_note_transcribe)
    "No speech heard" -> getString(R.string.keyboard_note_no_speech)
    MIC_MUTED_NOTE -> getString(R.string.keyboard_note_mic_muted)
    "Speech model unavailable" -> getString(R.string.keyboard_note_model)
    "Stopped at 1 minute" -> getString(R.string.keyboard_note_minute)
    LOW_MEMORY_NOTE -> getString(R.string.keyboard_note_low_memory)
    else -> note
}

class HexKeyboard : InputMethodService() {
    private var view: KeyboardView? = null
    /** Labs › Keyboard › Voice-only mode's bar, in place of the keyboard while the voice subtype is current. */
    private var bar: VoiceBarView? = null
    /** The subtype the system last announced; a fresh bind may announce none, so [subtypeMode] asks the manager. */
    private var currentSubtype: InputMethodSubtype? = null
    /** The bar asked to go back for this dictation: its note won't ask again, and only ✕ forces a retry. */
    private var left = false
    /** Posted after a failed dictation's note, so the note is read before the keyboard comes back. */
    private val pendingLeave = Runnable { leaveVoiceOnly() }
    /** The current subtype's mode, "voice" for Labs › Keyboard › Voice-only mode's subtype. */
    private fun subtypeMode(): String? {
        val manager = getSystemService(InputMethodManager::class.java).currentInputMethodSubtype
        if (manager != null) currentSubtype = manager
        return (manager ?: currentSubtype)?.mode
    }
    /** The bar's mode, asked only while the lab is on: with it off the system query never runs. */
    private fun voiceOnly(subtype: InputMethodSubtype? = null) =
        feedback.voiceOnly && VoiceOnly.shows(true, subtype?.mode ?: subtypeMode())
    /** Labs › Keyboard › Voice bar from the Hex menu: the menu's Voice only collapsed the keys for this showing. */
    private var collapsed = false
    /** What the input view should be: null for the keys, false for the voice subtype's bar, true for the collapsed bar.
     * The voice subtype's bar wins, and a password field always gets its keys. */
    private fun barKind(subtype: InputMethodSubtype? = null): Boolean? = when {
        voiceOnly(subtype) -> false
        VoiceOnly.collapses(feedback.voiceBarFromMenu, collapsed, engine.secure) -> true
        else -> null
    }
    private lateinit var capture: MicCapture
    /** The field dictations are spoken in, so a text only ever goes back into its own. */
    private val field = DictationField()
    /** The composing region holding the live streaming transcript. [cut] is the committed prefix at a point where the
     * composition was finished (Enter, or an edit inside it): later snapshots show only the words after it. */
    private class LiveSpan(val job: Long, val app: String?, var text: String, val published: String = "")
    /** While the keyboard is hidden, the rolling snapshot is buffered here rather than typed into whatever app
     * happens to be in front. Only the dictation's own app gets it on return. */
    private var hidden = false
    private var hiddenSnapshot = ""
    private var liveSpan: LiveSpan? = null
    /** A suspected external clear freezes live writes so a new partial cannot type itself back into the cleared field. */
    private var frozen = false
    /** When we last ended the composing region ourselves, so its selection callback isn't read as an app clear. */
    private var ownCompositionEndAt = 0L
    private val liveTarget by lazy { InputConnectionTarget(this) }
    /** Labs › Stop when the app clears the field; nothing is watched while the lab is off. */
    private val clearWatch by lazy { ExternalClear(
        probe = ::fieldEmpty,
        freeze = { frozen = true; Log.d("HexSpeech", "external clear suspected: live writes frozen") },
        resume = ::resumeFrozen,
        cleared = ::onExternalClear,
        schedule = { runnable, ms -> main.removeCallbacks(runnable); main.postDelayed(runnable, ms) },
        unschedule = { main.removeCallbacks(it) }) }
    /** The IME is not a LifecycleOwner: its own scope collects live snapshots while the service is alive. */
    private val liveScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    internal val preferences by lazy { SpeechPreferences(this) }
    /** Settings › Ask: the endpoint Ask sends to, and what it may read. Kept in private storage. */
    internal val ask by lazy { AskPreferences(this) }
    /** One Ask request at a time, driven by the strip's sparkle. */
    internal val askRunner by lazy { AskRunner(this) }
    /** Pictures Plume put into the field being edited, so Ask can attach them (see FieldImageRegistry). */
    internal val fieldImages = FieldImageRegistry()
    /** Labs › Learn from my fixes: the word pairs, their counts and when each was last made, and the
     * tracker's reports. */
    private val fixes by lazy { DictationFixStore(this) }
    internal var nextEnglish: Boolean? = null
    /** The options the dictation in flight started with: its language decides mid-sentence case. */
    internal val feedback by lazy { TypingPreferences(this) }
    internal val layoutLanguage get() = feedback.layout ?: preferences.spoken.layout ?: Spoken.English
    /** The keys' typing model, or none when the layout is only English's stand-in for a dictation language
     * without one: English keys and accents, but no English next words or autocorrections for its text. */
    internal val typingLanguage get() = typingLayout(feedback.layout, preferences.spoken)?.layoutCode
    // Android's personal dictionary is read off the main thread, and again whenever it changes.
    private val words = ThreadPoolExecutor(1, 1, 0L, TimeUnit.MILLISECONDS, LinkedBlockingQueue(),
        { Thread(it, "Hex personal words") }, ThreadPoolExecutor.DiscardPolicy())
    private val dictionaryChanged = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) {
            engine.personalWordsChanged()
            // Labs › Keyboard › Learn new words: once the dictionary is read back (the reloads above run first on the
            // same thread), what it holds decides; a word removed in Android's settings can be learned again.
            words.execute { added.clear() }
        }
    }
    internal val engine by lazy {
        KeyboardEngine(InputConnectionTarget(this), feedback, { layoutLanguage }, { typingLanguage },
            { SpatialDecoder(TypingModel.sharedAsset(assets, it)) },
            readPersonal = { PersonalWords.read(contentResolver, it, if (feedback.importedWords) ImportedWords.read(this) else emptyList()) },
            background = words,
            emoji = EmojiWords(assets, words),
            learned = { if (preferences.learnFixes) fixes.record(it) },
            adaptiveTouch = { if (feedback.adaptiveTouch) AdaptiveTouchStore.get(this) else null },
            fastTaps = { if (feedback.fastTaps) FastTaps(feedback.fastTapsGain) { feedback.fastTapsGain = it } else null },
            swipeUnavailable = ::swipeUnavailable,
            learnWord = ::learnWord,
            beforeEditorAction = ::beforeEditorCommit)
    }
    /** Labs › Keyboard › Emoji search's index, read the first time a search opens. */
    internal val emojiSearchIndex by lazy { EmojiSearchIndex(assets, words) }
    private val typingChanged = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key == TypingPreferences.SUGGEST_SWEAR_WORDS) engine.swearWordsChanged()
        if (key == TypingPreferences.KEY_COLORS || key == TypingPreferences.KEY_COLOR || key == TypingPreferences.KEY_STYLE) recolor()
        if (key == TypingPreferences.NUMBER_ROW) engine.numberRowChanged()
        if (key == TypingPreferences.SWIFTKEY_LAYOUT) engine.swiftKeyLayoutChanged()
        if (key == TypingPreferences.COMPACT_GERMAN) engine.compactGermanChanged()
        if (key == TypingPreferences.LOCAL_CURRENCY) engine.localCurrencyChanged()
        if (key == TypingPreferences.EMOJI_SUGGESTIONS) engine.emojiSuggestionsChanged()
        if (key == TypingPreferences.KEYBOARD_TOOLS || key?.startsWith(TypingPreferences.STRIP_TOOL_PREFIX) == true) {
            feedback.keyboardTools = feedback.anyStripTool()
            engine.keyboardToolsChanged(); watchClipboard()
        }
        if (key == TypingPreferences.TOOLS_BETWEEN_WORDS) engine.keyboardToolsChanged()
        if (key == TypingPreferences.VOICE_ONLY) modeChanged()
        if (key == TypingPreferences.VOICE_BAR_FROM_MENU) { collapsed = false; modeChanged(keepDictation = true) }
        if (key == TypingPreferences.PASSWORD_MANAGER_SUGGESTIONS) clearInline()
        if (key == TypingPreferences.HEIGHT) resize()
        if (key == TypingPreferences.ADAPTIVE_TOUCH) engine.adaptiveTouchChanged()
        if (key == TypingPreferences.FAST_TAPS) engine.fastTapsChanged()
        if (key == TypingPreferences.FAST_TAPS_GAIN) engine.fastTapsGainChanged(feedback.fastTapsGain)
        if (key == TypingPreferences.LETTER_SPACES) engine.letterSpacesChanged()
        if (key == TypingPreferences.SHIFTED_WORDS) engine.shiftedWordsChanged()
        if (key == TypingPreferences.HEX_KEY_LEFT) view?.hexKeySideChanged()
        if (key == TypingPreferences.USE_IMPORTED_WORDS || key == TypingPreferences.IMPORTED_WORDS) engine.personalWordsChanged()
        if (key == TypingPreferences.CLIPBOARD_HISTORY) clipKeeper.sync()
        if (key == TypingPreferences.OFFER_COPIED || key == TypingPreferences.CLIPBOARD_HISTORY) view?.toolsChanged()
        // Settings › Clipboard's lifetime and cap: what is kept changes at once, and the expiry timer follows.
        if (key == TypingPreferences.CLIPBOARD_EXPIRY || key == TypingPreferences.CLIPBOARD_MAX ||
            key == TypingPreferences.CLIPBOARD_IMAGES || key == TypingPreferences.CLIPBOARD_HISTORY)
            expireClips()
        if (key == TypingPreferences.CLIPBOARD_HISTORY || key == TypingPreferences.CLIPBOARD_IMAGES ||
            key == TypingPreferences.CLIPBOARD_SCREENSHOTS) ScreenshotWatcher.sync(this, feedback)
        if (key == TypingPreferences.CLIPBOARD_SCREENSHOTS) view?.toolsChanged()
        // Settings › Tools › Suggestions: rebuild the slot views at the new count first, then lay the
        // current strip out again in them.
        if (key == TypingPreferences.STRIP_SUGGESTIONS) { view?.suggestionsCountChanged(); engine.stripSuggestionsChanged() }
    }
    // The strip's Paste tool comes and goes with the clipboard (Labs › Keyboard › Keyboard tools): the
    // listener exists only while the lab is on and the input view is shown.
    private val clipboard by lazy { getSystemService(ClipboardManager::class.java) }
    @Volatile private var hasClip = false
    private val clipboardChanged = ClipboardManager.OnPrimaryClipChangedListener {
        hasClip = clipboard?.hasPrimaryClip() == true
        engine.clipboardChanged()
    }
    private var viewing = false
    private var watchingClipboard = false
    private fun watchClipboard() {
        val watch = viewing && feedback.keyboardTools && bar == null
        if (watch == watchingClipboard) return
        watchingClipboard = watch
        if (watch) {
            hasClip = clipboard?.hasPrimaryClip() == true
            clipboard?.addPrimaryClipChangedListener(clipboardChanged)
        } else clipboard?.removePrimaryClipChangedListener(clipboardChanged)
    }
    internal fun hasClipboard(): Boolean {
        if (!watchingClipboard) hasClip = clipboard?.hasPrimaryClip() == true
        return hasClip
    }
    internal val previewAllowed get() = !engine.secure

    // Labs › Keyboard › Clipboard history: while the lab is on, every copy is looked at as Android announces it,
    // with the keyboard shown or not (Android lets the default keyboard read the clipboard and shows it no notice).
    // Off, the listener is gone and nothing is read.
    private val clipCopied: ClipboardManager.OnPrimaryClipChangedListener =
        ClipboardManager.OnPrimaryClipChangedListener { clipKeeper.copied() }
    private val clipKeeper: ClipboardKeeper = ClipboardKeeper(enabled = { feedback.clipboardHistory },
        listen = { on -> if (on) clipboard.addPrimaryClipChangedListener(clipCopied) else clipboard.removePrimaryClipChangedListener(clipCopied) },
        read = ::keepClip, forget = { ClipboardHistory.deleteAll(this) })
    /** A field is open: copies made in a password field, or one that asks not to be learned from, are not kept. */
    private var inField = false
    private fun keepClip() = ClipboardHistory.copied(this, clipboard.primaryClipDescription, { clipboard.primaryClip },
        secureField = inField && engine.secure, noLearning = inField && !engine.learnsTyping,
        includeImages = feedback.includeClipboardImages)
    // Expired texts leave the file when they expire, not when someone next looks: a timer for the earliest expiry while
    // this process lives (none while nothing unpinned is kept), and a purge as the keyboard starts and each time it
    // shows. The timer counts only while the phone is awake and never sees a clock moved on, so the screen coming on and
    // a clock change purge too, listened for only while a text waits to expire. No alarm, no permission, nothing that
    // keeps Hex running; if Android has stopped Hex, the next start purges.
    private val expiry = Handler(Looper.getMainLooper())
    private val expire = Runnable { expireClips() }
    private val wakeOrClock = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = expireClips()
    }
    private var awaitingExpiry = false
    private fun expireClips() {
        expiry.removeCallbacks(expire)
        val next = if (feedback.clipboardHistory) ClipboardHistory.purge(this) else null
        if (next != null) expiry.postDelayed(expire, (next - System.currentTimeMillis()).coerceAtLeast(0))
        awaitExpiry(next != null)
        // Labs › Keyboard › Offer what I just copied: a new copy, or one gone, shows in an open strip at once.
        // The clipboard edge chip follows copies too, whatever the offer is set to.
        if (feedback.offerCopied || feedback.clipboardHistory) view?.toolsChanged()
    }
    private fun awaitExpiry(await: Boolean) {
        if (await == awaitingExpiry) return
        awaitingExpiry = await
        if (!await) return unregisterReceiver(wakeOrClock)
        val filter = IntentFilter(Intent.ACTION_SCREEN_ON).apply { addAction(Intent.ACTION_TIME_CHANGED) }
        // Registered directly, not through ContextCompat: before Android 13 that needs the
        // DYNAMIC_RECEIVER_NOT_EXPORTED permission the manifest removes, and throws without it. Both actions are
        // protected system broadcasts, so no other app can send them on Android 12 either.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) registerReceiver(wakeOrClock, filter, RECEIVER_NOT_EXPORTED)
        else registerReceiver(wakeOrClock, filter)
    }
    /** A text from the Hex menu's Clipboard page goes in as typed; never in a password field. */
    internal fun pasteCopied(text: String) {
        if (engine.secure) return
        if (currentInputConnection?.commitText(text, 1) == true) engine.pasted()
    }

    /** A GIF search query is prefilled from visible screen text when the person has enabled Ask screen reading;
     * otherwise it uses the text immediately before the keyboard cursor. Only the resulting search query is sent
     * to Tenor, never the screen snapshot itself. */
    internal fun gifContext(onResult: (String) -> Unit) {
        if (engine.secure) { onResult(""); return }
        if (com.prxshetty.plume.ask.ScreenReader.enabled(this)) {
            com.prxshetty.plume.ask.ScreenReader.readText(this) { snapshot ->
                val screen = snapshot?.text.orEmpty()
                val query = screen.lineSequence().map { it.trim() }.filter { it.length >= 3 }
                    .toList().takeLast(8).joinToString(" ").take(240)
                val before = currentInputConnection?.getTextBeforeCursor(240, 0)?.toString().orEmpty()
                onResult(query.ifBlank { before.trim() })
            }
        } else {
            val before = currentInputConnection?.getTextBeforeCursor(240, 0)?.toString().orEmpty()
            onResult(before.trim())
        }
    }

    /** Download a selected Tenor GIF into Plume's private image store and hand it to the focused editor. */
    internal fun insertGif(url: String) {
        if (engine.secure) return
        Thread {
            val file = runCatching {
                val connection = java.net.URL(url).openConnection() as java.net.HttpURLConnection
                connection.connectTimeout = 12_000; connection.readTimeout = 20_000
                try {
                    require(connection.contentType.orEmpty().substringBefore(';').equals("image/gif", true)) {
                        "Tenor did not return a GIF"
                    }
                    val dir = java.io.File(cacheDir, "gifs").apply { mkdirs() }
                    dir.listFiles()?.filter { System.currentTimeMillis() - it.lastModified() > 24L * 60 * 60 * 1000 }?.forEach { it.delete() }
                    val target = java.io.File(dir, "giphy-" + java.util.UUID.randomUUID().toString() + ".gif")
                    connection.inputStream.use { input -> target.outputStream().use { output ->
                        val buffer = ByteArray(16 * 1024); var total = 0L
                        while (true) {
                            val count = input.read(buffer); if (count < 0) break
                            total += count; require(total <= 15L * 1024 * 1024) { "GIF too large" }
                            output.write(buffer, 0, count)
                        }
                    } }
                    target
                } finally { connection.disconnect() }
            }.getOrNull()
            android.os.Handler(android.os.Looper.getMainLooper()).post {
                val ic = currentInputConnection
                if (file == null || ic == null || engine.secure) return@post
                val uri = android.net.Uri.Builder().scheme("content")
                    .authority(packageName + ".clipboard_content").appendPath("gifs").appendPath(file.name).build()
                if (ImageCommit.commit(this, ic, uri, "GIF", "image/gif", editorPackageName)) engine.pasted()
                else ImageCommit.copyToClipboard(this, uri, "GIF", editorPackageName)
            }
        }.start()
    }

    /** The focused editor's package, for granting it read access to a committed image Uri. */
    internal val editorPackageName: String? get() = currentInputEditorInfo?.packageName

    /** A kept image goes in where the editor accepts one (registered, so Ask can attach it); where it does not,
     * the image is left on the clipboard for the editor's own paste. Never in a password field. */
    internal fun pasteCopiedImage(image: CopiedImage): Boolean {
        if (engine.secure) return false
        val ic = currentInputConnection ?: return false
        val file = ClipboardHistory.imageFile(this, image)
        if (!file.isFile) return false
        val uri = ClipboardHistory.imageUri(this, image) ?: return false
        // Try the content route first even where the editor declares no image types: commitContent itself
        // answers false when unsupported, and several plain editors take an inline image span either way.
        if (ImageCommit.commit(this, ic, uri, "Image", image.mime, editorPackageName)) {
            fieldImages.register(file)
            engine.pasted()
            return true
        }
        return ImageCommit.copyToClipboard(this, uri, "Image", editorPackageName)
    }

    override fun onCreate() {
        setTheme(R.style.HexIme)
        super.onCreate()
        getSharedPreferences("typing", MODE_PRIVATE).registerOnSharedPreferenceChangeListener(typingChanged)
        contentResolver.registerContentObserver(UserDictionary.Words.CONTENT_URI, true, dictionaryChanged)
        capture = MicCapture(applicationContext, LocalSpeech(applicationContext, DictationPlace.Keyboard), DictationPlace.Keyboard, update = ::showStatus, meter = ::showLevel,
            insert = ::commitSpeech)
        liveScope.launch {
            combine(LiveTranscript.text, LiveTranscript.job) { text, job -> text to job }.collect { (text, job) ->
                showLive(text, job)
            }
        }
        // The lab off is the keyboard it always was: never touch the system's subtype list for it.
        if (feedback.voiceOnly) VoiceOnly.setEnabled(this, true)
        clipKeeper.sync()
        ScreenshotWatcher.sync(this, feedback)
        ClipboardHistory.changed = { expiry.post(expire) }
        expireClips()
    }
    override fun onEvaluateFullscreenMode() = false
    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        matchNavigationBar()
    }

    /** HexIme's navigation bar colour and icon tint reach the window once, in the light or dark mode it was made in;
     * the keys follow a later switch, so the bar under them (Android's back and switcher) is set again to match. */
    private fun matchNavigationBar() {
        val w = window?.window ?: return
        @Suppress("DEPRECATION") // Still the colour Android draws under the IME's back and switcher buttons.
        w.navigationBarColor = getColor(R.color.keyboard)
        val light = WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
        w.insetsController?.setSystemBarsAppearance(if (resources.getBoolean(R.bool.light_bars)) light else 0, light)
    }
    override fun onCreateInputView(): View = inputView()

    /** The bar for the voice subtype with the lab on, or the collapsed bar, else the full keyboard. */
    private fun inputView(): View {
        bar?.removeCallbacks(pendingLeave)
        val kind = barKind()
        if (kind != null) {
            view = null; engine.surface = null
            return VoiceBarView(this, KeyPaints(this, feedback.drawnKeyColor, feedback.keyStyle),
                ::tapVoice, ::cancelVoiceOnly, collapsed = kind).also { bar = it; left = false }
        }
        bar = null
        return KeyboardView(this, this).also {
            it.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
                override fun onViewAttachedToWindow(v: View) = Unit
                override fun onViewDetachedFromWindow(v: View) { viewing = false; watchClipboard() }
            })
            view = it; engine.surface = it
        }
    }

    /** The voice subtype, or its lab, changed under a shown or remembered view: swap it and start dictation.
     * [keepDictation]: collapsing or expanding the keys in the same field, so a dictation going on carries over. */
    private fun modeChanged(subtype: InputMethodSubtype? = null, keepDictation: Boolean = false) {
        // The voice subtype's bar takes over: coming back to Hex's keyboard subtype shows the keys, not the collapsed bar.
        if (voiceOnly(subtype)) collapsed = false
        if (barKind(subtype) == bar?.collapsed) return
        if (view == null && bar == null) return // Nothing shown yet: onCreateInputView picks the mode.
        // Neither mode inherits a dictation started in the other, except the keys and their collapsed bar.
        if (!keepDictation) { clearWatch.cancel(); capture.cancel() } else { view?.cancelGestures(); view?.reset() }
        setInputView(inputView())
        if (!isInputViewShown) return
        val voice = bar
        if (voice != null) {
            if (voice.collapsed) { voice.status(capture.phase, barText(capture.phase)); viewing = true; watchClipboard() }
            else beginVoice()
        } else {
            // The swapped-in keyboard is shown for the first time: give it what onStartInputView would. Back from the
            // collapsed bar in the same field, a word half-typed before Voice only keeps its suggestions.
            engine.configureTyping(keepWord = keepDictation)
            view?.status(capture.phase, idleHint())
            Updates.keyboardShown(this, engine.secure) { view?.notice(it) }
            viewing = true
            watchClipboard()
            // Only Show keyboard (or the lab going off) offers a dictation waiting from the collapsed bar; the voice
            // subtype coming back to the keys stays as it was.
            if (keepDictation) offerKept()
        }
    }
    override fun onCurrentInputMethodSubtypeChanged(newSubtype: InputMethodSubtype) {
        super.onCurrentInputMethodSubtypeChanged(newSubtype)
        currentSubtype = newSubtype
        modeChanged(newSubtype)
    }
    /** Labs › Keyboard › Key colors changed (tried in Hex's own settings, the keyboard may be showing): the keys are
     * built again in the new colours, at once unless a dictation is running; then the next showing has them. */
    private fun recolor() {
        val old = view ?: return
        // A colour *or* a style change rebuilds, so a floating keyboard shows either one immediately.
        if ((old.colored(feedback.drawnKeyColor) && old.styled(feedback.keyStyle)) || capture.phase != SpeechPhase.Idle) return
        old.cancelGestures(); old.reset()
        setInputView(inputView())
        if (!isInputViewShown) return
        engine.configureTyping(keepWord = true); view?.status(capture.phase, idleHint())
        viewing = true; watchClipboard()
    }

    /** The field's type as Hex last started in it: an app can change it in place (restarting the same box). */
    private var fieldType = 0 to 0
    private var fieldPackage: String? = null
    private var fieldId = 0
    private var typeChanged = false
    override fun onStartInput(attribute: EditorInfo, restarting: Boolean) {
        super.onStartInput(attribute, restarting)
        typeChanged = restarting && fieldType != attribute.inputType to attribute.imeOptions
        fieldType = attribute.inputType to attribute.imeOptions
        val sameEditor = restarting && inField && capture.phase != SpeechPhase.Idle &&
            !typeChanged && attribute.packageName == fieldPackage && attribute.fieldId == fieldId &&
            !FieldTyping.of(attribute.inputType, attribute.imeOptions).secure &&
            (attribute.fieldId > 0 || (attribute.initialSelStart == engine.selectionStart && attribute.initialSelEnd == engine.selectionEnd))
        fieldPackage = attribute.packageName
        fieldId = attribute.fieldId
        if (!sameEditor) nextEnglish = null
        // Pictures registered for Ask belong to the field they were put in, not the next one.
        if (!sameEditor) fieldImages.clear()
        // Another field never receives an old result: its dictation is kept to offer. An in-place restart on the
        // exact same editor while dictating (Compose recomposition, window resize) preserves the active dictation.
        field.started(attribute.packageName, sameField = sameEditor)
        // A different editor while a dictation runs is an app switch, not a reason to cut the recording: keep it going
        // as with a hide, and let its text go into a field of the same app when it finishes.
        if (!sameEditor) { capture.background(); capture.leave() }
        Log.d("HexSpeech", "onStartInput app=${attribute.packageName} same=$sameEditor phase=${capture.phase} liveJob=${capture.liveJob()}")
        engine.startInput(attribute, keepState = sameEditor)
        inField = true
    }
    override fun onStartInputView(info: EditorInfo, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        matchNavigationBar()
        // Photo access may have been granted in Settings while no input view was shown: start watching now.
        ScreenshotWatcher.sync(this, feedback)
        expireClips()
        // A subtype or lab change may have arrived while no view existed: it shows the right one.
        if (voiceOnly()) collapsed = false
        val kind = barKind()
        if (kind != bar?.collapsed || (kind == null && view == null)) setInputView(inputView())
        bar?.takeIf { it.collapsed }?.let {
            // The collapsed bar stays idle in a new field until its Hex key is tapped.
            it.status(capture.phase, barText(capture.phase))
            showLive(LiveTranscript.text.value, LiveTranscript.job.value)
            viewing = true; watchClipboard()
            return
        }
        if (bar != null) {
            // A restart after the bar asked to leave (text inserted, or Android's picker standing in for a
            // switch) keeps it idle instead of recording the same field again.
            if (VoiceOnly.startsOnShow(restarting, left)) beginVoice()
            else bar?.status(SpeechPhase.Idle, getString(R.string.voice_only_hint))
            showLive(LiveTranscript.text.value, LiveTranscript.job.value)
            viewing = true
            return
        }
        // Settings › Keyboard › Height or Labs › Keyboard › Key colors changed while a dictation ran: the new keys
        // now, before they show.
        if (view?.sized(feedback.height) == false || view?.colored(feedback.drawnKeyColor) == false ||
            view?.styled(feedback.keyStyle) == false) setInputView(inputView())
        view?.cancelGestures()
        // Another type in the same box: back to its keys, as a new field opens (configureTyping draws them).
        if (typeChanged) view?.closeMenu(configure = false)
        engine.configureTyping()
        // The keyboard came back over a dictation still recording or transcribing: show its real phase, not the idle hint.
        showStatus(capture.phase, null)
        Log.d("HexSpeech", "onStartInputView phase=${capture.phase} liveJob=${capture.liveJob()} snapshotJob=${LiveTranscript.job.value} chars=${LiveTranscript.text.value.length}")
        resumeFromHidden()
        // A dictation kept recording while the keyboard was hidden: the buffered snapshot goes into this field now,
        // and later snapshots replace it. Never append it to the transcript that follows.
        showLive(LiveTranscript.text.value, LiveTranscript.job.value)
        // Plume Preview's update line (Play builds have none); never in a password field.
        Updates.keyboardShown(this, engine.secure) { view?.notice(it) }
        if (BuildConfig.DIAGNOSTICS) Diagnostics.keyboardShown(this, info.packageName, engine.secure) { view?.notice(it) }
        viewing = true
        watchClipboard()
        offerKept()
    }
    override fun onUpdateSelection(oldSelStart: Int, oldSelEnd: Int, newSelStart: Int, newSelEnd: Int,
                                   candidatesStart: Int, candidatesEnd: Int) {
        super.onUpdateSelection(oldSelStart, oldSelEnd, newSelStart, newSelEnd, candidatesStart, candidatesEnd)
        engine.updateSelection(oldSelStart, oldSelEnd, newSelStart, newSelEnd)
        // Losing the composing region is cheap to notice; the watcher samples the field only after the debounce.
        if (candidatesStart == -1 && mayWatchExternalClear()) clearWatch.suspect()
    }

    // Android 11's inline autofill suggestions (Labs › Keyboard › Password manager suggestions): the
    // service builds the chips and fills the field when one is tapped; Hex asks for them and lays
    // them out, and never reads one. Off, no request is made, so the system's own autofill dropdown
    // is exactly as before.
    /** A response's inflation still running when the strip moves on is dropped, not shown late. */
    private var inlineGeneration = 0
    /** The strip's inline chips go: a new field, the keyboard hiding, or the lab turning off. */
    private fun clearInline() {
        inlineGeneration++
        view?.inlineSuggestions(emptyList(), emptyList())
    }
    override fun onCreateInlineSuggestionsRequest(uiExtras: Bundle): InlineSuggestionsRequest? {
        // The voice-only bar has no strip to show chips in: asking would put Android in inline mode
        // where nothing shows them, so the system's own autofill UI would never appear either.
        if (!feedback.passwordManagerSuggestions || barKind() != null) return null
        val density = resources.displayMetrics.density
        val strip = (if (resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE)
            KeyboardMetrics.STRIP_LANDSCAPE else KeyboardMetrics.STRIP) * density
        val height = InlineAutofill.chipHeight(strip.roundToInt(), density)
        val widths = InlineAutofill.chipWidths(density)
        // Password managers draw their own chip only when the style bundle carries the androidx
        // UiVersions they know; its text follows the strip's. The chip's background is set too,
        // tinted with the key colour: left out, the service draws its own white pill, and the
        // strip's light dark-mode text on it was unreadable (#2888).
        val chip = ViewStyle.Builder().setBackground(
            Icon.createWithResource(this, R.drawable.autofill_chip).setTint(getColor(R.color.key)))
            .build()
        val style = InlineSuggestionUi.newStyleBuilder()
            .setChipStyle(chip)
            .setTitleStyle(TextViewStyle.Builder().setTextColor(getColor(R.color.ink))
                .setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f).build())
            .setSubtitleStyle(TextViewStyle.Builder().setTextColor(getColor(R.color.quiet))
                .setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f).build())
            .build()
        val spec = InlinePresentationSpec.Builder(Size(widths.first, height), Size(widths.last, height))
            .setStyle(UiVersions.newStylesBuilder().addStyle(style).build())
            .build()
        return InlineSuggestionsRequest.Builder(listOf(spec))
            .setMaxSuggestionCount(InlineAutofill.MAX)
            .build()
    }
    /** The service's answer. A tap lets Android fill the field; Hex never reads a login, a code or
     * a card. The unpinned chips fill the scrolling row and the pinned ones sit at its edge. */
    override fun onInlineSuggestionsResponse(response: InlineSuggestionsResponse): Boolean {
        if (!feedback.passwordManagerSuggestions || barKind() != null) return false
        val strip = view ?: return false
        val suggestions = response.inlineSuggestions
        val split = InlineAutofill.split(suggestions.map { it.info.isPinned })
        // A new answer replaces the old row at once, then each chip appears as its inflation
        // lands: one that never does cannot keep stale chips up or hold back the rest.
        val generation = ++inlineGeneration
        strip.inlineSuggestions(emptyList(), emptyList())
        if (suggestions.isEmpty()) return true
        val views = arrayOfNulls<View>(suggestions.size)
        for (index in suggestions.indices) {
            val suggestion = suggestions[index]
            suggestion.inflate(this, Size(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT), mainExecutor) { content ->
                if (generation != inlineGeneration || view !== strip) return@inflate
                views[index] = content
                strip.inlineSuggestions(
                    split.unpinned.mapNotNull { views[it] }, split.pinned.mapNotNull { views[it] })
            }
        }
        return true
    }

    /** The strip's Paste tool: the editor's own paste, so Hex never reads the clipboard itself. */
    internal fun pasteClipboard() {
        if (!engine.secure && currentInputConnection?.performContextMenuAction(android.R.id.paste) == true) engine.pasted()
    }
    /** The strip's Settings tool: Hex opens on its Keyboard page, not Home. */
    internal fun openKeyboardSettings() = startActivity(Intent(this, MainActivity::class.java)
        .putExtra(MainActivity.EXTRA_PAGE, MainActivity.PAGE_KEYBOARD)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP))
    /** The Ask page's Settings link: Hex opens on its Ask page, where the endpoint and screen reading live. */
    internal fun openAskSettings() = startActivity(Intent(this, MainActivity::class.java)
        .putExtra(MainActivity.EXTRA_PAGE, MainActivity.PAGE_ASK)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP))
    /** The Ask key: the globe animates in place while the request runs; tapping again cancels it. */
    internal fun askButton() {
        if (askRunner.busy) { askRunner.cancel(); view?.askBusy(false); return }
        askNow()
    }
    internal fun askNow() {
        if (!ask.ready || engine.secure) return
        askEdit = null
        askRunner.start(this,
            onStatus = { status -> view?.askBusy(status != null, status.orEmpty()) },
            onDone = { outcome ->
                view?.askBusy(false)
                when (outcome) {
                    is AskOutcome.Reply -> view?.openAskResult(outcome)
                    is AskOutcome.Failed -> view?.notice(StripNotice(
                        askFailure(this, outcome.reason), getString(R.string.ask_try_again),
                        { askNow() }, { view?.notice(null) }))
                    AskOutcome.Cancelled -> Unit
                }
            })
    }
    /** An answer is inserted at the cursor; a reply option replaces the text Ask read instead. */
    internal fun insertAskText(text: String): Boolean {
        if (engine.secure || text.isEmpty()) return false
        if (currentInputConnection?.commitText(text, 1) != true) return false
        engine.pasted()
        return true
    }
    /** Replace the text Ask read with the reply they picked. The field is re-read first: if the text changed
     * while the request ran, nothing is touched. */
    internal fun replaceAskText(text: String, original: String, wasSelection: Boolean): Boolean {
        if (engine.secure || text.isEmpty()) return false
        val ic = currentInputConnection ?: return false
        if (original.isEmpty() && !wasSelection) {
            if (ic.commitText(text, 1)) { engine.pasted(); return true }
            return false
        }
        if (wasSelection) {
            if (ic.getSelectedText(0)?.toString() != original) return false
        } else {
            val before = ic.getTextBeforeCursor(original.length + 128, 0)?.toString()
            if (before == null || !before.endsWith(original)) return false
            if (ic.deleteSurroundingText(original.length, 0) != true) return false
        }
        if (ic.commitText(text, 1)) { engine.pasted(); return true }
        // A committed delete must not leave the person's words gone when the insert fails.
        if (!wasSelection) ic.commitText(original, 1)
        return false
    }

    /** What applying an Ask result did, so it can be taken back. */
    internal data class AskEdit(val applied: String, val previous: String, val inserted: Boolean)

    /** Applies a result: it replaces the text Ask read, or is inserted when there was none. For a selection,
     * the instruction beside it is removed in the same batch. Null if nothing was changed (a stale field or a
     * password field), so the caller keeps the reply on screen. */
    internal fun applyAskText(text: String): AskEdit? {
        val input = askRunner.input
        if (engine.secure || text.isEmpty()) return null
        if (!input.wasSelection) {
            val inserted = input.original.isEmpty()
            val done = if (inserted) insertAskText(text) else replaceAskText(text, input.original, false)
            if (!done) return null
            return AskEdit(text, input.original, inserted).also { askEdit = it }
        }
        val ic = currentInputConnection ?: return null
        val span = instructionRemoval(input)
        val previous = span?.undo ?: input.original
        ic.beginBatchEdit()
        try {
            if (ic.getSelectedText(0)?.toString() != input.original) return null
            if (span != null) {
                if (span.before > 0 && ic.getTextBeforeCursor(span.before, 0)?.toString() != input.before) return null
                if (span.after > 0 && ic.getTextAfterCursor(span.after, 0)?.toString() != input.after) return null
            }
            if (ic.commitText(text, 1) != true) return null
            if (span != null && ic.deleteSurroundingText(span.before, span.after) != true) return null
        } finally {
            ic.endBatchEdit()
        }
        engine.pasted()
        return AskEdit(text, previous, inserted = false).also { askEdit = it }
    }

    /** The Ask edit the strip's Undo key can take back, if any. */
    private var askEdit: AskEdit? = null
    internal val canUndoAsk get() = askEdit != null
    /** Whether the strip's Undo key has anything to take back: an Ask edit, an autocorrection or a dictation. */
    internal val canUndoLast get() = askEdit != null || engine.canUndoLast

    /** The strip's Undo key: the last Ask edit first, then the engine's own undo. */
    internal fun undoLast() {
        val edit = askEdit
        if (edit != null) { askEdit = null; undoAsk(edit); view?.toolsChanged(); return }
        engine.undoLast()
    }

    private fun undoAsk(edit: AskEdit): Boolean {
        if (engine.secure) return false
        val ic = currentInputConnection ?: return false
        if (!edit.inserted) return replaceAskText(edit.previous, edit.applied, wasSelection = false)
        val before = ic.getTextBeforeCursor(edit.applied.length + 32, 0)?.toString() ?: return false
        if (!before.endsWith(edit.applied)) return false
        if (ic.deleteSurroundingText(edit.applied.length, 0) != true) return false
        engine.pasted()
        return true
    }

    /** Settings › Keyboard › Height changed: the keys are built again at the new size, at once unless a
     * dictation is running (its bar stays until it ends; the next time the keyboard opens has them). */
    private fun resize() {
        val old = view ?: return
        if (old.sized(feedback.height) || old.styled(feedback.keyStyle) || capture.phase != SpeechPhase.Idle) return
        old.cancelGestures(); old.reset()
        setInputView(inputView())
        if (isInputViewShown) { engine.configureTyping(keepWord = true); view?.status(capture.phase, idleHint()) }
    }

    internal fun nextIme() {
        clearWatch.cancel()
        capture.cancel()
        if (!switchToNextInputMethod(false)) getSystemService(InputMethodManager::class.java).showInputMethodPicker()
    }
    private fun idleHint() = getString(when {
        engine.secure -> R.string.keyboard_hint_password
        checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED -> R.string.keyboard_hint_microphone
        else -> R.string.keyboard_hint_hold
    })
    // Labs › Keyboard › Learn new words: what this process added, touched only on the words thread.
    private val added = HashSet<String>()
    /** Labs › Keyboard › Learn new words: [word] joins Android's personal dictionary off the main thread (the content
     * observer then reads it back), and the strip says so until typing starts; a tap on the line takes it out again. */
    private fun learnWord(word: String, language: String) {
        words.execute {
            // The same word kept twice before the dictionary is read back (its chip tapped again) is added once.
            val key = "$language:${word.lowercase()}"
            if (!added.add(key)) return@execute
            if (!PersonalDictionary.add(this, word, language)) { added.remove(key); return@execute }
            main.post {
                // Another notice (Plume Preview's update line) keeps the line, and this one gives the strip back to its
                // suggestions after a few seconds if no key took it away first.
                val strip = view ?: return@post
                if (strip.shownNotice != null) return@post
                val note = StripNotice(getString(R.string.keyboard_note_learned, word), getString(R.string.keyboard_note_dismiss),
                    tap = { words.execute { PersonalDictionary.remove(contentResolver, word, language); added.remove(key) } },
                    dismiss = {})
                strip.notice(note)
                main.postDelayed({ if (view?.shownNotice === note) view?.notice(null) }, LEARNED_NOTICE_MS)
            }
        }
    }
    /** A swipe in a dictation language without a typing model types nothing: the strip names the language until typing
     * starts, a tap or its ✕ (in place of Plume Preview's update line, which comes back in the next field). */
    private fun swipeUnavailable() {
        val language = swipeUnreadableIn(feedback.layout, preferences.spoken) ?: return
        view?.notice(StripNotice(getString(R.string.keyboard_note_swipe, language), getString(R.string.keyboard_note_dismiss),
            tap = {}, dismiss = {}))
    }
    internal fun beginSpeech(): Boolean {
        if (engine.secure || currentInputConnection == null || !capture.canStart ||
            checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            view?.status(capture.phase, idleHint())
            return false
        }
        engine.clearForDictation()
        resetLiveState()
        capture.start(preferences.options(nextEnglish), field.current)
        nextEnglish = null
        return true
    }
    /** A new dictation starts with no span and no buffered hide state; a stale "hidden" flag would silently drop
     * every snapshot of the new dictation. */
    private fun resetLiveState() {
        clearWatch.cancel()
        liveSpan = null
        hidden = false
        hiddenSnapshot = ""
    }

    internal fun toggleSpeech() = when (capture.phase) {
        // A dictation may start while the one before still transcribes; texts go in in order. On a keyboard that came
        // back after a hide, though, a tap is only checking that dictation, not recording another one.
        SpeechPhase.Idle -> { beginSpeech(); Unit }
        SpeechPhase.Transcribing -> if (transcribingTapStartsDictation(capture.returnedFromHide())) beginSpeech() else Unit
        SpeechPhase.Opening, SpeechPhase.Listening -> finishSpeech()
    }
    internal fun finishSpeech() {
        if (capture.phase == SpeechPhase.Listening || capture.phase == SpeechPhase.Opening) capture.finish()
    }
    internal fun cancelSpeech() {
        clearWatch.cancel()
        capture.cancelLatest()
    }

    /** The bar records as it appears, with [beginSpeech]'s guards: a field or microphone that can't dictate
     * says why in the bar, which keeps its ✕ to go back. */
    private fun beginVoice() {
        val voice = bar ?: return
        voice.removeCallbacks(pendingLeave)
        left = false
        val blocked = when {
            engine.secure -> getString(R.string.keyboard_hint_password)
            currentInputConnection == null -> getString(R.string.voice_only_unavailable)
            !capture.canStart -> getString(R.string.keyboard_note_microphone)
            checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED ->
                getString(R.string.keyboard_hint_microphone)
            else -> null
        }
        if (blocked != null) { voice.status(SpeechPhase.Idle, blocked); return }
        engine.clearForDictation()
        resetLiveState()
        capture.start(preferences.options(nextEnglish), field.current)
        nextEnglish = null
    }
    /** The bar's ✓: finish the dictation, or start one again after a blocked or failed start. */
    private fun tapVoice() {
        if (bar == null) return
        when (capture.phase) {
            SpeechPhase.Idle -> beginVoice()
            SpeechPhase.Opening, SpeechPhase.Listening -> finishSpeech()
            SpeechPhase.Transcribing -> Unit
        }
    }
    /** Labs › Keyboard › Voice bar from the Hex menu: the menu's Voice only collapses the keys into the bar in this
     * field; the text, the cursor and the field stay, as does a dictation still transcribing. */
    internal fun collapseKeys() {
        if (!feedback.voiceBarFromMenu || engine.secure) return
        collapsed = true
        modeChanged(keepDictation = true)
    }
    /** The collapsed bar's Show keyboard: the keys again in the same field. A recording finishes as with ✓, so what
     * was said still goes in. */
    private fun expandKeys() {
        finishSpeech()
        collapsed = false
        modeChanged(keepDictation = true)
    }
    /** The bar's ✕: always leaves, even when an automatic leave only opened Android's picker. The collapsed bar's
     * first key is Show keyboard instead. */
    private fun cancelVoiceOnly() {
        if (bar?.collapsed == true) { expandKeys(); return }
        cancelSpeech()
        left = false
        leaveVoiceOnly()
    }
    /** The bar is done: back to the keyboard that opened it, or Android's picker when there is none. A picker
     * is not a leave (Hex is still up), so only ✕ asks again; its note never does. */
    private fun leaveVoiceOnly() {
        // The collapsed bar is the full keyboard's own: it stays, idle, for the next dictation.
        if (left || bar == null || bar?.collapsed == true || !isInputViewShown) return
        left = true
        bar?.removeCallbacks(pendingLeave)
        if (!switchToPreviousInputMethod()) getSystemService(InputMethodManager::class.java).showInputMethodPicker()
    }
    private fun showStatus(phase: SpeechPhase, note: String?) {
        // Hands-free dictation can outlast the display timeout; a hidden IME would cancel it.
        window?.window.keepAwake(phase)
        val spoken = speechNote(note)
        val voice = bar
        if (voice != null) {
            voice.status(phase, spoken ?: barText(phase))
            if (voice.collapsed) return
            // A failed dictation says so for a moment before the keyboard comes back, unless its text
            // already went back: the 1-minute stop inserts and then adds that note.
            if (spoken != null && phase == SpeechPhase.Idle && !left) {
                voice.removeCallbacks(pendingLeave)
                voice.postDelayed(pendingLeave, VOICE_NOTE_MS)
            }
            return
        }
        view?.status(phase, spoken ?: idleHint(), note != null)
    }
    /** The bar's line for [phase] when there is no note. */
    private fun barText(phase: SpeechPhase) = getString(when (phase) {
        SpeechPhase.Opening, SpeechPhase.Listening -> R.string.voice_only_listening
        SpeechPhase.Transcribing -> R.string.keyboard_transcribing
        SpeechPhase.Idle -> when {
            bar?.collapsed != true -> R.string.voice_only_hint
            kept?.let(::offerable) == true -> R.string.voice_bar_kept
            else -> R.string.voice_bar_hint
        }
    })
    private fun showLevel(level: Float) {
        bar?.setLevel(level); view?.setLevel(level)
    }
    /** The keyboard hid: finish the composing region in place, and buffer further snapshots for the dictation's own
     * app instead of typing them into whichever app comes to the front. */
    private fun cacheLiveOnHide() {
        val span = liveSpan ?: return
        if (currentInputConnection != null) ownComposition { LiveText.remove(liveTarget) }
        hidden = true
        hiddenSnapshot = ""
        Log.d("HexSpeech", "hidden with live span: ${span.text.length} chars in field")
    }

    /** Back in the dictation's own app: paste only what was said while away (the rolling snapshot's suffix after
     * what was already in the field), then keep composing live. Other apps get nothing. */
    private fun resumeFromHidden() {
        if (!hidden) return
        val span = liveSpan ?: return
        if (currentInputConnection == null || engine.secure) return
        if (currentInputEditorInfo?.packageName != span.app) return
        hidden = false
        if (hiddenSnapshot.isEmpty()) return
        val suffix = transcriptAfterPrefix(hiddenSnapshot, span.published)
        if (suffix.isNotEmpty()) formatIntoField(suffix, suffix, preferences.options(null))
        capture.cut(hiddenSnapshot)
        liveSpan = LiveSpan(span.job, span.app, "", hiddenSnapshot)
        Log.d("HexSpeech", "hidden speech pasted: ${suffix.length} chars")
        hiddenSnapshot = ""
    }

    /** Finishes the live composition as ordinary text and remembers the cut, so later snapshots only show the words
     * said after it and ✓ only inserts those. Used when the person edits inside the composition and before Enter
     * commits text (commitText would replace the composition with the line break). */
    private fun cutLive(span: LiveSpan?) {
        if (span == null) return
        // Everything the model has said so far is now ordinary text in the field (or cached for a hide).
        val published = LiveTranscript.text.value.ifEmpty { span.published + span.text }
        ownComposition { LiveText.remove(liveTarget) }
        capture.cut(published)
        liveSpan = LiveSpan(span.job, span.app, "", published)
        Log.d("HexSpeech", "live cut: published=${published.length} chars")
    }

    /** The editor is about to change text. Cut the live segment **in place**: its words stay in the field, the native
     * stream gets a boundary, and the words said afterwards become a new segment. The microphone keeps running and
     * post-processing happens at ✓ (or when the next segment is cut), so no speech is lost to a decode gap. */
    internal fun beforeEditorCommit() {
        val span = liveSpan ?: return
        if (span.text.isEmpty()) return
        ownComposition { LiveText.remove(liveTarget) } // finish composing; leave the text where it is
        val published = LiveTranscript.text.value.ifEmpty { span.published + span.text }
        capture.cut(published)
        liveSpan = LiveSpan(span.job, span.app, "", published)
        Log.d("HexSpeech", "editor cut: ${span.text.length} chars kept in field")
    }

    /** Shows the latest streaming snapshot. The flow is process-wide: only this dictation's tagged snapshots count,
     * and empty ones (cleared at ✓ or after a failed feed) must never replace the text in the field. */
    private fun showLive(text: String, job: Long) {
        if (job == 0L || text.isEmpty() || frozen) return
        if (job != capture.liveJob()) {
            Log.d("HexSpeech", "keyboard live ignored: job=$job live=${capture.liveJob()} phase=${capture.phase}")
            return
        }
        val voice = bar
        if (voice != null) { voice.live(text); return }
        val app = currentInputEditorInfo?.packageName
        val existing = liveSpan
        if (existing != null && existing.job != job) return
        if (hidden || !isInputViewShown || engine.secure || currentInputConnection == null ||
            (existing != null && existing.app != app)) {
            // The keyboard is hidden, or another app is in front: buffer for our own field instead of typing into
            // a field that does not belong to this dictation.
            hidden = true
            hiddenSnapshot = text
            return
        }
        // First snapshot of a dictation: create the span in this field.
        var span = existing ?: LiveSpan(job, app, "", "").also { liveSpan = it }
        if (span.text.isNotEmpty()) {
            val beforeText = liveTarget.before(span.text.length + 128)
            if (beforeText == null || !beforeText.endsWith(span.text)) {
                // The cursor left the composing region: Android's setComposingText would still replace the old
                // region at the end. Finish it here and start a fresh span at the cursor the person chose.
                ownComposition { LiveText.remove(liveTarget) }
                val published = span.published + span.text
                capture.cut(published)
                span = LiveSpan(job, app, "", published)
                liveSpan = span
                Log.d("HexSpeech", "cursor left live span: continuing at cursor")
            }
        }
        val display = LiveText.afterCut(text, span.published)
        if (display.isEmpty() || display == span.text) return
        if (!LiveText.replace(liveTarget, span.text, display)) {
            // An edit inside the composition: leave the person's text alone and show only words said after it.
            Log.d("HexSpeech", "keyboard live detached: published=${span.text.length} chars=${display.length}")
            cutLive(span)
            return
        }
        Log.d("HexSpeech", "keyboard live composed: chars=${display.length}")
        liveSpan = LiveSpan(job, app, display, span.published)
    }

    /** Marks a composing-region write of ours: the selection callback it makes is ours, not an app clearing the field. */
    private inline fun <T> ownComposition(action: () -> T): T {
        ownCompositionEndAt = SystemClock.uptimeMillis()
        clearWatch.own()
        return action()
    }

    /** Tiny probe: a field with no character on either side of the cursor (and no selection) is empty. Null means
     * the editor gave no answer, which is not enough to end a dictation. */
    private fun fieldEmpty(): Boolean? {
        val ic = currentInputConnection ?: return null
        val before = ic.getTextBeforeCursor(1, 0) ?: return null
        val after = ic.getTextAfterCursor(1, 0) ?: return null
        return before.isEmpty() && after.isEmpty() && ic.getSelectedText(0).isNullOrEmpty()
    }

    /** A lost composing region while a live span is in the field is the cheap hint; sample only then. */
    private fun mayWatchExternalClear(): Boolean {
        if (!preferences.stopOnExternalClear || frozen) return false
        if (SystemClock.uptimeMillis() - ownCompositionEndAt < OWN_COMPOSING_END_GRACE_MS) return false
        val span = liveSpan ?: return false
        if (span.text.isEmpty() || span.app != currentInputEditorInfo?.packageName) return false
        return capture.phase == SpeechPhase.Listening && !hidden && bar == null && !engine.secure && currentInputConnection != null
    }

    private fun resumeFrozen() {
        if (!frozen) return
        frozen = false
        if (capture.phase == SpeechPhase.Listening && liveSpan != null && !hidden && bar == null && !engine.secure &&
            currentInputConnection != null)
            showLive(LiveTranscript.text.value, LiveTranscript.job.value)
    }

    /** The app cleared the field: stop the recognizer and drop its tail. Nothing is typed into the field that took
     * the message, and a queued decode is discarded before its callback can insert. */
    private fun onExternalClear() {
        frozen = false
        if (capture.phase != SpeechPhase.Listening || liveSpan == null) return
        Log.d("HexSpeech", "external clear: cancelling dictation, dropping its tail")
        capture.cancelLatest()
        resetLiveState()
    }

    /** A dictation's text, for the field it was spoken in ([spokenIn]): typed there even with the keyboard hidden. A
     * dictation that survived a hide ([background]) may go into the connected field of that same app instead when its
     * own field is gone; another app's field is never used (its text is kept to offer there). */
    private fun commitSpeech(text: String, heard: String, options: SpeechOptions, spokenIn: Int, background: Boolean) {
        val app = field.appOf(spokenIn)
        val ownField = field.takes(spokenIn, currentInputConnection != null, engine.secure)
        val sameApp = app != null && app == currentInputEditorInfo?.packageName
        if (mayPasteTranscript(ownField, background, sameApp, currentInputConnection != null, engine.secure))
            insertSpoken(text, heard, options)
        else keep(text, heard, options, app)
        leaveVoiceOnly()
    }
    private fun insertSpoken(text: String, heard: String, options: SpeechOptions) {
        val span = liveSpan
        if (span != null && currentInputConnection != null) {
            // Verify at ✓, not at Enter: apps often clear or send asynchronously after the editor action.
            // If our last segment is still in the field, replace just it; otherwise the final words go at the
            // current cursor (a cleared field after Enter is the new document).
            if (LiveText.matches(liveTarget, span.text)) ownComposition { LiveText.clear(liveTarget) }
            else ownComposition { LiveText.remove(liveTarget) }
        }
        liveSpan = null
        formatIntoField(text, heard, options)
    }

    /** Puts post-processed dictation text into the field and leaves the cursor after it. Used for the final segment
     * at ✓ and for a segment finished at Enter; non-streaming dictations have no live span and use it as before. */
    private fun formatIntoField(text: String, heard: String, options: SpeechOptions) {
        if (currentInputConnection == null) return
        val before = liveTarget.before(CURSOR_WINDOW)?.length ?: 0
        // Read now, so a toggle or text changed while it transcribed applies to this dictation. Hex's own
        // fields, such as Settings' practice box, never get the signature.
        val own = currentInputEditorInfo?.packageName == packageName
        val signed = if (own) null else Signature.append(text, preferences.signatureText, preferences.signature)
        ownComposition {
            engine.insertDictation(signed ?: text, if (options.translate) "en" else options.spoken.code, signed != null,
                heard, options.learnFixes && preferences.learnFixes && !options.translate)
        }
        val after = liveTarget.before(CURSOR_WINDOW)?.length ?: before
        val cursor = cursorAfter(options.streamCursor, before, after)
        liveTarget.setSelection(cursor, cursor)
        engine.updateSelection(cursor, cursor, cursor, cursor)
    }

    /** A dictation whose field went away, held in memory only for [KEPT_MS], never written to disk, the clipboard or a
     * log. The strip offers it once, in a field of the same app that isn't a password one; it goes when inserted,
     * dismissed, when that showing ends, or after [KEPT_MS]. Several join in the order they were spoken. */
    private class Kept(val text: String, val heard: String, val options: SpeechOptions, val app: String) {
        var offered = false
    }
    private var kept: Kept? = null
    private val main = Handler(Looper.getMainLooper())
    private val forgetKept = Runnable { dropKept() }
    private fun keep(text: String, heard: String, options: SpeechOptions, app: String?) {
        if (app == null) return
        val earlier = kept?.takeIf { it.app == app && !it.offered }
        kept = Kept(earlier?.let { it.text + " " + text } ?: text, earlier?.let { it.heard + " " + heard } ?: heard, options, app)
        main.removeCallbacks(forgetKept)
        main.postDelayed(forgetKept, KEPT_MS)
        offerKept()
    }
    private fun offerable(waiting: Kept) = !waiting.offered && isInputViewShown && currentInputConnection != null &&
        DictationField.offersKept(waiting.app, currentInputEditorInfo?.packageName, engine.secure)
    private fun offerKept() {
        val waiting = kept ?: return
        if (!offerable(waiting)) return
        // The collapsed bar has no strip: its line says a dictation waits, and Show keyboard offers it there.
        val voice = bar
        if (voice?.collapsed == true) { if (capture.phase == SpeechPhase.Idle) voice.status(SpeechPhase.Idle, barText(SpeechPhase.Idle)); return }
        val strip = view ?: return
        waiting.offered = true
        strip.notice(StripNotice(getString(R.string.keyboard_kept), getString(R.string.keyboard_kept_discard),
            tap = { insertKept(waiting) }, dismiss = { dropKept() }))
    }
    private fun insertKept(waiting: Kept) {
        if (kept !== waiting) return
        dropKept()
        if (currentInputConnection != null && DictationField.offersKept(waiting.app, currentInputEditorInfo?.packageName, engine.secure))
            insertSpoken(waiting.text, waiting.heard, waiting.options)
    }
    private fun dropKept() {
        val had = kept != null
        kept = null; main.removeCallbacks(forgetKept)
        // The collapsed bar's "dictation waiting" line goes with it.
        val voice = bar
        if (had && voice?.collapsed == true && capture.phase == SpeechPhase.Idle) voice.status(SpeechPhase.Idle, barText(SpeechPhase.Idle))
    }
    /** The keyboard goes away: only view-side state is torn down. A dictation in flight keeps recording until ✓, so
     * scrolling a page or switching apps doesn't cut the audio off; it is marked [MicCapture.background] and its text
     * goes into its own field, or the current field of the same app when that field is gone. [fieldGone] still retires
     * the field number so no text can land in another app (that one gets the Kept offer). A kept dictation the strip
     * already offered goes with this showing. */
    private fun leaveEditor(fieldGone: Boolean) {
        Log.d("HexSpeech", "leaveEditor gone=$fieldGone phase=${capture.phase} liveJob=${capture.liveJob()} snapshotChars=${LiveTranscript.text.value.length}")
        clearWatch.cancel()
        cacheLiveOnHide()
        bar?.removeCallbacks(pendingLeave)
        viewing = false; watchClipboard()
        clearInline(); view?.reset(); view?.cancelGestures(); engine.leave(); nextEnglish = null
        askRunner.cancel(); view?.notice(null); view?.askBusy(false)
        capture.background()
        if (fieldGone) capture.leave()
        if (kept?.offered == true) { dropKept(); view?.notice(null) }
    }
    // Labs › Keyboard › Emoji search: Back while it is open leaves the search and the panel for the letters, typing into
    // the field again, instead of hiding the keyboard. Android 13 and later deliver Back to the keyboard's window as a
    // back callback, held only while the search is open; Android 12 sends the key.
    private fun leaveEmojiSearch() { view?.closeEmoji(); engine.letters() }
    private val searchBack: Any? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU)
        android.window.OnBackInvokedCallback { leaveEmojiSearch() } else null
    internal fun emojiSearchOpen(open: Boolean) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        val callback = searchBack as android.window.OnBackInvokedCallback
        val dispatcher = window?.onBackInvokedDispatcher ?: return
        if (open) dispatcher.registerOnBackInvokedCallback(android.window.OnBackInvokedDispatcher.PRIORITY_OVERLAY, callback)
        else dispatcher.unregisterOnBackInvokedCallback(callback)
    }
    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        if (keyCode == KeyEvent.KEYCODE_BACK && view?.searchingEmoji == true) { event.startTracking(); return true }
        return super.onKeyDown(keyCode, event)
    }
    override fun onKeyUp(keyCode: Int, event: KeyEvent): Boolean {
        if (keyCode == KeyEvent.KEYCODE_BACK && view?.searchingEmoji == true) {
            if (event.isTracking && !event.isCanceled) leaveEmojiSearch()
            return true
        }
        return super.onKeyUp(keyCode, event)
    }
    override fun onFinishInputView(finishingInput: Boolean) { leaveEditor(finishingInput); super.onFinishInputView(finishingInput) }
    override fun onFinishInput() {
        field.finished(); fieldPackage = null; fieldId = 0; fieldImages.clear()
        leaveEditor(fieldGone = true); inField = false; super.onFinishInput()
    }
    // The keyboard dismissed: the next showing has its keys again (Labs › Keyboard › Voice bar from the Hex menu).
    override fun onWindowHidden() { leaveEditor(fieldGone = false); collapsed = false; super.onWindowHidden() }
    // The speech model is a few hundred MB while loaded; give it back on memory pressure or background/hidden trim
    // (Android 14+ delivers TRIM_MEMORY_UI_HIDDEN and TRIM_MEMORY_BACKGROUND rather than RUNNING_*).
    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= TRIM_MEMORY_RUNNING_LOW) SpeechModel.releaseSoon()
    }
    override fun onDestroy() {
        dropKept()
        getSharedPreferences("typing", MODE_PRIVATE).unregisterOnSharedPreferenceChangeListener(typingChanged)
        contentResolver.unregisterContentObserver(dictionaryChanged); words.shutdownNow()
        viewing = false; watchClipboard()
        clipKeeper.stop()
        ScreenshotWatcher.stop(this)
        ClipboardHistory.changed = null; expiry.removeCallbacks(expire); awaitExpiry(false)
        bar?.removeCallbacks(pendingLeave)
        liveScope.cancel(); liveSpan = null
        view?.cancelGestures(); view = null; bar = null; engine.surface = null; capture.close(); super.onDestroy()
    }

    private companion object {
        /** How much text before the cursor is read when placing/verifying a post-processed dictation segment. */
        const val CURSOR_WINDOW = 100_000
        /** A failed voice-only dictation's note stays this long before the keyboard comes back. */
        const val VOICE_NOTE_MS = 1_200L
        /** A selection callback from one of our composing-region writes arrives within this long. */
        const val OWN_COMPOSING_END_GRACE_MS = 250L
        /** How long a dictation whose field went away waits, in memory only, to be offered. */
        const val KEPT_MS = 120_000L
        /** Labs › Keyboard › Learn new words' line gives the strip back after this long. */
        const val LEARNED_NOTICE_MS = 4_000L
    }
}
