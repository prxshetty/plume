package com.prxshetty.plume

import android.app.Activity
import android.content.pm.PackageManager
import android.app.ActivityManager
import android.graphics.BitmapFactory
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.os.Build
import android.os.Process
import android.provider.Settings
import android.view.inputmethod.InputMethodManager
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Icon
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.delay
import java.util.Locale
import kotlin.math.roundToInt
import com.prxshetty.plume.ask.AskPreferences
import com.prxshetty.plume.ask.AskScreenMode
import com.prxshetty.plume.ask.ScreenReader
import com.prxshetty.plume.diagnostics.DiagnosticsPage
import com.prxshetty.plume.feedback.Feedback
import com.prxshetty.plume.feedback.FeedbackForm
import com.prxshetty.plume.keyboard.KeyColor
import com.prxshetty.plume.keyboard.KeyShape
import com.prxshetty.plume.keyboard.label
import com.prxshetty.plume.keyboard.KeyPaints
import com.prxshetty.plume.keyboard.PanelPhoto
import com.prxshetty.plume.keyboard.KeyStyle
import com.prxshetty.plume.keyboard.ClipboardHistory
import com.prxshetty.plume.keyboard.ScreenshotWatcher
import com.prxshetty.plume.keyboard.hexClip
import com.prxshetty.plume.keyboard.VoiceOnly
import com.prxshetty.plume.keyboard.HoldDelay
import com.prxshetty.plume.keyboard.KeyboardHeight
import com.prxshetty.plume.speech.*
import com.prxshetty.plume.typing.AdaptiveTouchModel
import com.prxshetty.plume.typing.AdaptiveTouchStore
import com.prxshetty.plume.typing.Suggestion
import com.prxshetty.plume.typing.TypingPreferences
import com.prxshetty.plume.updates.Updates
import com.prxshetty.plume.words.ImportedWordsRows
import com.prxshetty.plume.words.WordReplacementsPage
import com.prxshetty.plume.words.WordsFilePage
import com.prxshetty.plume.words.WordsRows
import com.prxshetty.plume.words.WordsStore

private enum class Page(val title: Int) {
    Home(R.string.app_name), Dictation(R.string.settings_dictation), Keyboard(R.string.settings_keyboard),
    Appearance(R.string.settings_appearance), Tools(R.string.settings_tools), Clipboard(R.string.settings_clipboard),
    Emoji(R.string.settings_emoji),
    Privacy(R.string.settings_privacy),
    Ask(R.string.settings_ask),
    Labs(R.string.settings_labs),
    Language(R.string.settings_dictation_language), Layout(R.string.settings_keyboard_layout), Height(R.string.settings_keyboard_height),
    Styles(R.string.settings_style), SpeechModel(R.string.model_title),
    Policy(R.string.settings_privacy_policy), Licences(R.string.settings_licences), Licence(R.string.settings_licences),
    Feedback(R.string.feedback_send_feedback), Diagnostics(R.string.diagnostics),
    Replacements(R.string.words_replacements), WordsFile(R.string.words_file), KeyColors(R.string.key_color),
    KeyShapePage(R.string.appearance_key_shape),
    HoldDelays(R.string.hold_delay), Sounds(R.string.dictation_sound);
    val parent get() = when (this) {
        Diagnostics -> Privacy
        HoldDelays -> Tools
        Sounds -> Dictation
        Language, Styles, SpeechModel, Replacements, WordsFile -> Dictation
        Layout -> Keyboard
        Height, KeyColors, KeyShapePage -> Appearance
        Policy, Licences -> Privacy
        Licence -> Licences
        else -> Home
    }
}

/** A dictation style's name, in the app and the keyboard's menu. */
internal val Style.label get() = when (this) {
    Style.Polished -> R.string.style_polished
    Style.Casual -> R.string.style_casual
    Style.Notes -> R.string.style_notes
    Style.Verbatim -> R.string.style_verbatim
}

/** A short description of what the style does to the transcript. */
internal val Style.detail get() = when (this) {
    Style.Polished -> R.string.style_polished_detail
    Style.Casual -> R.string.style_casual_detail
    Style.Notes -> R.string.style_notes_detail
    Style.Verbatim -> R.string.style_verbatim_detail
}

/** A Settings › Keyboard › Height step's name, as Gboard names its keyboard heights. */
internal val KeyboardHeight.label get() = when (this) {
    KeyboardHeight.ExtraShort -> R.string.keyboard_height_extra_short
    KeyboardHeight.Short -> R.string.keyboard_height_short
    KeyboardHeight.MidShort -> R.string.keyboard_height_mid_short
    KeyboardHeight.Normal -> R.string.keyboard_height_normal
    KeyboardHeight.MidTall -> R.string.keyboard_height_mid_tall
    KeyboardHeight.Tall -> R.string.keyboard_height_tall
    KeyboardHeight.ExtraTall -> R.string.keyboard_height_extra_tall
}

/** A Labs › Keyboard › Hold delay step's name. */
internal val HoldDelay.label get() = when (this) {
    HoldDelay.Short -> R.string.hold_delay_short
    HoldDelay.Default -> R.string.hold_delay_default
    HoldDelay.Long -> R.string.hold_delay_long
}

/** Licence files the credits name, in the order they appear in assets/licenses. */
private fun licenceFiles(context: Context) =
    context.assets.list("licenses").orEmpty().filter { it != "credits.txt" }.sorted()

@Composable
internal fun HexSettings(setup: Setup, speech: SpeechPreferences, typing: TypingPreferences,
                         model: ModelStore.State, phase: SpeechPhase, transcript: String,
                         notice: String?, dictate: () -> Unit, cancel: () -> Unit, clear: () -> Unit, setupPage: (Int) -> Unit,
                         systemSettings: () -> Unit, startPage: String? = null) {
    var page by rememberSaveable {
        mutableStateOf(when (startPage) {
            MainActivity.PAGE_KEYBOARD -> Page.Keyboard
            MainActivity.PAGE_ASK -> Page.Ask
            MainActivity.PAGE_DIAGNOSTICS -> if (BuildConfig.DIAGNOSTICS) Page.Diagnostics else Page.Home
            else -> Page.Home
        })
    }
    var soundParent by rememberSaveable { mutableStateOf(Page.Dictation) }
    var licence by rememberSaveable { mutableStateOf("") }
    val context = LocalContext.current
    // The activity and the IME write the same preferences.
    // Observe them even while trying the keyboard inside this page.
    var revision by remember { mutableIntStateOf(0) }
    DisposableEffect(context) {
        val stores = listOf("speech", "typing", AdaptiveTouchStore.FILE).map { context.getSharedPreferences(it, Context.MODE_PRIVATE) }
        val changed = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> revision++ }
        stores.forEach { it.registerOnSharedPreferenceChangeListener(changed) }
        onDispose { stores.forEach { it.unregisterOnSharedPreferenceChangeListener(changed) } }
    }
    // Colours › Keyboard background › Photo: the system picker needs no storage permission; the copy is
    // downscaled into private storage by PanelPhoto and the keyboard rebuilds through the prefs listener.
    // Settings › Clipboard › Add screenshots needs photo access; Android 13 split it from external storage.
    var screenshotsGranted by remember(revision) {
        mutableStateOf(ContextCompat.checkSelfPermission(context, ScreenshotWatcher.permission()) == PackageManager.PERMISSION_GRANTED)
    }
    val screenshotPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        screenshotsGranted = ok
        if (ok) {
            typing.clipboardScreenshots = true
            ScreenshotWatcher.sync(context, typing)
        }
    }
    val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val scrim = PanelPhoto.save(context, uri)
        if (scrim != null) typing.keyStyle = typing.keyStyle.copy(panelImage = true, panelScrim = scrim)
        else Toast.makeText(context, R.string.appearance_photo_failed, Toast.LENGTH_SHORT).show()
    }
    // Settings › Ask: the endpoint is the person's, so it is written as they type, not on a Save they may miss.
    val askPrefs = remember(context) { AskPreferences(context) }
    var askEndpoint by remember { mutableStateOf(askPrefs.endpoint) }
    var askModel by remember { mutableStateOf(askPrefs.model) }
    var askKeyDraft by remember { mutableStateOf(askPrefs.apiKey) }
    var tenorKeyDraft by remember { mutableStateOf(askPrefs.tenorKey) }
    var askMode by remember { mutableStateOf(askPrefs.screenMode) }
    var askEmpty by remember { mutableStateOf(askPrefs.emptySuggests) }
    var askEmptyPrompt by remember { mutableStateOf(askPrefs.emptyPrompt) }
    var askStrip by remember { mutableStateOf(askPrefs.showInStrip) }
    var askPicture by remember { mutableStateOf(askPrefs.pictureSize) }
    var screenGranted by remember { mutableStateOf(ScreenReader.enabled(context)) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) screenGranted = ScreenReader.enabled(context)
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    val automatic = remember(revision, LocalConfiguration.current) { speech.spoken }
    // What Automatic dictates in: one language, or with Labs › Automatic listens for the language those it chooses among.
    val automaticChoices = remember(revision, LocalConfiguration.current) { speech.automaticCandidates }
    val listenForLanguage = remember(revision) { speech.listenForLanguage }
    val selectedLanguage = remember(revision) { speech.language }
    val listening = selectedLanguage == null && automaticChoices.size > 1
    val languageList = automaticChoices.joinToString(stringResource(R.string.language_list_separator)) { it.label }
    val selectedLayout = remember(revision) { typing.layout }
    val height = remember(revision) { typing.height }
    val keyStyle = remember(revision) { typing.keyStyle }
    val style = remember(revision) { speech.style }
    val translate = remember(revision) { speech.translation }
    val translatable = remember(revision, LocalConfiguration.current) { speech.translatable }
    val clean = remember(revision) { speech.clean }
    val lowercase = remember(revision) { speech.lowercase }
    val endWithPeriod = remember(revision) { speech.endWithPeriod }
    val formatLists = remember(revision) { speech.formatLists }
    val spokenPunctuation = remember(revision) { speech.spokenPunctuation }
    val customVocabulary = remember(revision) { speech.customVocabulary }
    // An import or its Undo changes the terms under the editor, so it reloads them.
    val words = remember(context) { WordsStore(context) }
    val imports = remember(revision) { words.imports }
    var vocabularyDraft by remember(imports) { mutableStateOf(speech.vocabularyTerms.joinToString("\n")) }
    val signature = remember(revision) { speech.signature }
    val currentModel = remember(revision) { speech.model }
    val streamKeepCursor = remember(revision) { speech.streamKeepCursor }
    val stopOnExternalClear = remember(revision) { speech.stopOnExternalClear }
    val pendingModel = remember(revision) { speech.pendingModel }
    // CPU and RAM during a dictation, plus one summary line after its transcript.
    fun pssMb(): Long = (context.getSystemService(ActivityManager::class.java)
        ?.getProcessMemoryInfo(intArrayOf(Process.myPid()))?.firstOrNull()?.totalPss ?: 0).toLong() / 1024L
    val cores = remember { Runtime.getRuntime().availableProcessors().coerceAtLeast(1) }
    val totalRamMb = remember {
        val info = ActivityManager.MemoryInfo().also { context.getSystemService(ActivityManager::class.java)?.getMemoryInfo(it) }
        (info.totalMem / 1_048_576L).coerceAtLeast(1L)
    }
    var liveStats by remember { mutableStateOf("") }
    val livePartial by LiveTranscript.text.collectAsState()
    val finalSummary by LiveTranscript.summary.collectAsState()
    LaunchedEffect(phase, currentModel) {
        if (phase == SpeechPhase.Idle) {
            liveStats = ""
            val peak = LiveTranscript.peakCores.value
            if (peak > 0) {
                val cpuPercent = (peak * 100 / cores).coerceAtMost(100.0)
                val ramPercent = (LiveTranscript.peakRamMb.value * 100.0 / totalRamMb).coerceAtMost(100.0)
                LiveTranscript.summary.value = String.format(Locale.ROOT,
                    "CPU %.2f%% · RAM %.2f%%", cpuPercent, ramPercent)
            }
            return@LaunchedEffect
        }
        LiveTranscript.peakCores.value = 0.0
        LiveTranscript.peakRamMb.value = 0L
        LiveTranscript.summary.value = ""
        var lastCpu = Process.getElapsedCpuTime()
        var lastWall = System.nanoTime()
        while (true) {
            delay(500)
            val wall = System.nanoTime()
            val cpu = Process.getElapsedCpuTime()
            val wallMs = (wall - lastWall) / 1_000_000.0
            val busyCores = if (wallMs > 0) (cpu - lastCpu) / wallMs else 0.0
            val ram = pssMb()
            LiveTranscript.peakCores.value = maxOf(LiveTranscript.peakCores.value, busyCores)
            LiveTranscript.peakRamMb.value = maxOf(LiveTranscript.peakRamMb.value, ram)
            liveStats = String.format(Locale.ROOT, "CPU %.2f%% · RAM %.2f%%",
                (busyCores * 100 / cores).coerceAtMost(100.0), (ram * 100.0 / totalRamMb).coerceAtMost(100.0))
            lastCpu = cpu
            lastWall = wall
        }
    }
    val base = ModelStore.base.state.collectAsState().value
    val small = ModelStore.small.state.collectAsState().value
    val english = ModelStore.english.state.collectAsState().value
    val nemotron = ModelStore.nemotronStream.state.collectAsState().value
    // A model picked before its download finished is selected as soon as that file is installed.
    LaunchedEffect(base, small, english, nemotron, pendingModel) {
        val waiting = pendingModel ?: return@LaunchedEffect
        val state = when (waiting) {
            DictationModel.WhisperBase -> base
            DictationModel.WhisperSmall -> small
            DictationModel.Parakeet -> english
            DictationModel.NemotronStream -> nemotron
            DictationModel.WhisperTiny -> null
        }
        if (state == null || state == ModelStore.State.Ready) {
            speech.model = waiting
            speech.pendingModel = null
        }
    }
    val learnFixes = remember(revision) { speech.learnFixes }
    val fixStore = remember(context) { DictationFixStore(context) }
    val learnedFixes = remember(revision, learnFixes) { if (learnFixes) fixStore.learned() else emptyList() }
    val disabledFixes = remember(revision, learnFixes) { if (learnFixes) fixStore.disabled() else emptySet() }
    // The lab off stops learning and applying, not the records already on the phone: Delete stays reachable.
    val storedFixes = remember(revision) { fixStore.hasRecords() }
    var forgetting by remember { mutableStateOf(false) }
    var signatureDraft by remember { mutableStateOf(speech.signatureText) }
    val stripSuggestions = remember(revision) { typing.stripSuggestions }
    val emojiSuggestions = remember(revision) { typing.emojiSuggestions }
    val emojiSearch = remember(revision) { typing.emojiSearch }
    val keyboardTools = remember(revision) { typing.keyboardTools }
    val toolsBetweenWords = remember(revision) { typing.toolsBetweenWords }
    val clipboardHistory = remember(revision) { typing.clipboardHistory }
    val offerCopied = remember(revision) { typing.offerCopied }
    val includeImages = remember(revision) { typing.includeClipboardImages }
    val clipboardStripButton = remember(revision) { typing.stripTool("clipboard") }
    val addScreenshots = remember(revision) { typing.clipboardScreenshots }
    val clipboardExpiryMs = remember(revision) { typing.clipboardExpiryMs }
    val clipboardMaxItems = remember(revision) { typing.clipboardMaxItems }
    val smartQuotes = remember(revision) { typing.smartQuotes }
    val swipeDeleteLetters = remember(revision) { typing.swipeDeleteLetters }
    val spaceHoldCursor = remember(revision) { typing.spaceHoldCursor }
    val marksTakeFixSpace = remember(revision) { typing.marksTakeFixSpace }
    val marksKeepSpace = remember(revision) { typing.marksKeepSpace }
    val holdClick = remember(revision) { typing.holdClick }
    val slideTicks = remember(revision) { typing.slideTicks }
    val closingQuoteTakesSpace = remember(revision) { typing.closingQuoteTakesSpace }
    val swiftKeyLayout = remember(revision) { typing.swiftKeyLayout }
    val compactGerman = remember(revision) { typing.compactGerman }
    val learnWords = remember(revision) { typing.learnWords }
    val adaptiveTouch = remember(revision) { typing.adaptiveTouch }
    val fastTaps = remember(revision) { typing.fastTaps }
    val letterSpaces = remember(revision) { typing.letterSpaces }
    val shiftedWords = remember(revision) { typing.shiftedWords }
    // Labs › Keyboard › Adaptive touch: how far it has learned (labelled taps on one key plane, and whether any reads your
    // own centres), and whether the phone keeps averages, which Reset touch learning removes even with the lab off.
    val touchStatus = remember(revision, adaptiveTouch) {
        if (adaptiveTouch) AdaptiveTouchStore.get(context).let { it.taps to it.anyActive } else null
    }
    val touchStored = remember(revision) { AdaptiveTouchStore.stored(context) }
    var resettingTouch by remember { mutableStateOf(false) }
    val passwordManager = remember(revision) { typing.passwordManagerSuggestions }
    val voiceOnly = remember(revision) { typing.voiceOnly }
    val voiceBarFromMenu = remember(revision) { typing.voiceBarFromMenu }
    val hexKeyLeft = remember(revision) { typing.hexKeyLeft }
    val showMenuKey = remember(revision) { typing.showMenuKey }
    val volumeInMenu = remember(revision) { typing.volumeInMenu }
    // Labs › Dictate from Quick Settings is the tile service's enabled state, not a preference.
    var quickDictation by remember { mutableStateOf(QuickDictation.enabled(context)) }
    // Labs › Keyboard › Answer apps' speech requests is the speech activity's enabled state, not a preference.
    var speechRequests by remember { mutableStateOf(SpeechRequests.enabled(context)) }
    val dictationSounds = remember(revision) { speech.dictationSounds }
    val soundSet = remember(revision) { speech.soundSet }
    val keyColor = remember(revision) { typing.keyColor }
    val holdDelay = remember(revision) { typing.holdDelay }
    // A hidden field or leaving Labs shows the saved line again, never an unsaved draft.
    LaunchedEffect(page, signature) { if (page != Page.Dictation || !signature) signatureDraft = speech.signatureText }
    LaunchedEffect(page, learnFixes) { if (page != Page.Dictation || !learnFixes) forgetting = false }
    LaunchedEffect(page) { if (page != Page.Tools) resettingTouch = false }
    val autoCapitalize = remember(revision) { typing.autoCapitalize }
    val autocorrect = remember(revision) { typing.autocorrect }
    val swearWords = remember(revision) { typing.suggestSwearWords }
    val spatial = remember(revision) { typing.spatial }
    val swipe = remember(revision) { typing.swipe }
    val popups = remember(revision) { typing.popups }
    val haptics = remember(revision) { typing.haptics }
    val letterSymbols = remember(revision) { typing.letterSymbols }
    val numberRow = remember(revision) { typing.numberRow }
    val localCurrency = remember(revision) { typing.localCurrency }
    var copied by remember(transcript) { mutableStateOf(false) }
    fun open(next: Page) {
        // A send in progress keeps the form; leaving it otherwise drops what was written.
        if (page == Page.Feedback && next != Page.Feedback) { if (Feedback.sending) return; Feedback.close() }
        if (phase != SpeechPhase.Idle) cancel(); page = next
    }
    BackHandler(page != Page.Home) { open(if (page == Page.Sounds) soundParent else page.parent) }
    // Home's dictation result, painted over in the form's picture of Hex: a transcript never leaves the phone.
    var transcriptCard by remember { mutableStateOf<androidx.compose.ui.geometry.Rect?>(null) }
    var transcriptCut by remember { mutableStateOf(false) }
    // With Labs › Keyboard › Test keyboard on Home, what was typed there is painted over too.
    var capturing by remember { mutableStateOf(false) }
    val cardRadius = with(LocalDensity.current) { 14.dp.toPx() }
    fun sendFeedback() {
        val activity = context as? Activity ?: return
        if (capturing) return
        capturing = true
        // Square when scrolled part out of view, so the cut edge's corners are covered too.
        val hide = listOfNotNull(
            transcriptCard?.takeIf { transcript.isNotEmpty() }?.let { it to transcriptCut },
        ).map { (r, cut) -> android.graphics.RectF(r.left, r.top, r.right, r.bottom) to if (cut) 0f else cardRadius }
        Feedback.captureWindow(activity, hide) { picture ->
            capturing = false
            Feedback.start("Home", picture)
            open(Page.Feedback)
        }
    }

    Box(Modifier.fillMaxSize().background(colorResource(R.color.page)).safeDrawingPadding(),
        contentAlignment = Alignment.TopCenter) {
        key(page) {
            Column(Modifier.widthIn(max = 520.dp).fillMaxWidth().verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp).padding(top = 12.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Column {
                    Row(Modifier.heightIn(min = 52.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (page == Page.Home) Image(painterResource(R.drawable.hex_mark), null, Modifier.size(27.dp),
                            colorFilter = ColorFilter.tint(colorResource(R.color.ink)))
                        else Box(Modifier.size(44.dp).clickable(role = Role.Button) { open(page.parent) },
                            contentAlignment = Alignment.CenterStart) {
                            Image(painterResource(R.drawable.ic_back), stringResource(R.string.back), Modifier.size(24.dp),
                                colorFilter = ColorFilter.tint(colorResource(R.color.ink)))
                        }
                        if (page == Page.Home) Spacer(Modifier.width(10.dp))
                        Label(when {
                            page == Page.Licence -> licence
                            page == Page.Feedback && Feedback.phase is Feedback.Phase.Sent -> stringResource(R.string.feedback_thanks_title)
                            else -> stringResource(page.title)
                        }, size = 26, weight = FontWeight.SemiBold,
                            lines = 2, mod = Modifier.semantics { heading() })
                    }
                    if (page == Page.Home) {
                        val steps = listOf(setup.mic, setup.chosen).count { !it }
                        val status = when {
                            steps > 0 -> pluralStringResource(R.plurals.home_finish_setup, steps, steps)
                            // Setup's download still running after it: the first dictations use the smaller built-in model.
                            model is ModelStore.State.Loading -> stringResource(R.string.home_ready_downloading, model.percent)
                            else -> stringResource(R.string.home_ready)
                        }
                        Row((if (steps > 0) Modifier.clickable(role = Role.Button) { setupPage(1) } else Modifier)
                            .heightIn(min = if (steps > 0) 44.dp else 26.dp), verticalAlignment = Alignment.CenterVertically) {
                            if (steps == 0) Image(painterResource(R.drawable.ic_check), null, Modifier.size(16.dp),
                                colorFilter = ColorFilter.tint(colorResource(R.color.quiet)))
                            Spacer(Modifier.width(4.dp)); Label(status, muted = true, size = 14)
                            if (steps > 0) Label("  ›", muted = true)
                        }
                    }
                }
                when (page) {
                    Page.Home -> {
                        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(colorResource(R.color.ink))
                            .height(52.dp), verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.weight(1f).fillMaxHeight().clickable(phase != SpeechPhase.Transcribing, role = Role.Button) { dictate() },
                                contentAlignment = Alignment.Center) {
                                Label(stringResource(when (phase) {
                                    SpeechPhase.Idle -> R.string.home_dictate
                                    SpeechPhase.Transcribing -> R.string.home_transcribing
                                    else -> R.string.home_finish
                                }), inverted = true, weight = FontWeight.SemiBold)
                            }
                            if (liveStats.isNotEmpty()) Box(Modifier.widthIn(max = 150.dp).fillMaxHeight().padding(horizontal = 8.dp),
                                contentAlignment = Alignment.Center) { Label(liveStats, inverted = true, size = 11, lines = 2) }
                            if (phase != SpeechPhase.Idle) Box(Modifier.fillMaxHeight().width(68.dp).clickable(role = Role.Button) { cancel() },
                                contentAlignment = Alignment.Center) { Label(stringResource(R.string.home_cancel), inverted = true, size = 14) }
                        }
                        if (livePartial.isNotEmpty() && phase != SpeechPhase.Idle) Card {
                            SelectionContainer {
                                Label(livePartial, muted = true, lines = Int.MAX_VALUE,
                                    mod = Modifier.padding(16.dp))
                            }
                        }
                        if (transcript.isNotEmpty()) Card(Modifier.onGloballyPositioned {
                            transcriptCard = it.boundsInWindow()
                            transcriptCut = transcriptCard!!.height < it.size.height - 1 || transcriptCard!!.width < it.size.width - 1
                        }) {
                            SelectionContainer { Label(transcript, mod = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 4.dp), lines = Int.MAX_VALUE) }
                            if (finalSummary.isNotEmpty()) Row(Modifier.fillMaxWidth()
                                .padding(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 2.dp),
                                horizontalArrangement = Arrangement.Start) {
                                Label(finalSummary, muted = true, size = 12, lines = 2)
                            }
                            // iPhone Hex's Copy and Clear. Android 13 and later show their own copied preview.
                            Row(Modifier.padding(horizontal = 4.dp)) {
                                Action(stringResource(if (copied) R.string.home_copied else R.string.home_copy)) {
                                    context.getSystemService(ClipboardManager::class.java)
                                        ?.setPrimaryClip(hexClip(context.getString(R.string.app_name), transcript))
                                    copied = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU
                                }
                                Action(stringResource(R.string.home_clear), clear)
                            }
                        }
                        if (notice != null) Label(notice, muted = true, size = 14, lines = 3)
                        Updates.HomeCard()
                        Card {
                            listOf(Page.Dictation, Page.Keyboard, Page.Appearance, Page.Tools, Page.Clipboard,
                                Page.Ask, Page.Privacy).forEachIndexed { i, dest ->
                                if (i != 0) Rule()
                                Entry(stringResource(dest.title), action = { open(dest) })
                            }
                        }
                        Card {
                            Entry(stringResource(R.string.home_keyboard_settings), value = "↗", action = systemSettings)
                            Rule(); Entry(stringResource(R.string.home_run_setup), action = { setupPage(1) })
                            if (Feedback.available) { Rule(); Entry(stringResource(R.string.feedback_send_feedback), action = ::sendFeedback) }
                        }
                        Updates.SettingsCard()
                    }
                    Page.Dictation -> {
                        Card {
                            Entry(stringResource(R.string.model_title),
                                "${currentModel.label} · ${currentModel.accuracy} · ${currentModel.language}",
                                action = { open(Page.SpeechModel) })
                        }
                        Card {
                            Entry(stringResource(R.string.settings_style), stringResource(R.string.settings_style_detail),
                                stringResource(style.label), action = { open(Page.Styles) })
                            Rule(); Toggle(stringResource(R.string.dictation_lowercase), stringResource(R.string.dictation_lowercase_detail),
                                lowercase) { speech.lowercase = it }
                            Rule(); Toggle(stringResource(R.string.dictation_format_lists), stringResource(R.string.dictation_format_lists_detail),
                                formatLists) { speech.formatLists = it }
                            Rule(); Toggle(stringResource(R.string.dictation_spoken_punctuation), stringResource(R.string.dictation_spoken_punctuation_detail),
                                spokenPunctuation) { speech.spokenPunctuation = it }
                            Rule(); Toggle(stringResource(R.string.dictation_end_with_period), stringResource(R.string.dictation_end_with_period_detail),
                                endWithPeriod) { speech.endWithPeriod = it }
                            Rule(); Entry(stringResource(R.string.settings_dictation_language),
                                if (selectedLanguage == null) languageList else null,
                                selectedLanguage?.label ?: stringResource(R.string.settings_automatic), { open(Page.Language) })
                        }
                        Card {
                            Toggle(stringResource(R.string.settings_translate), stringResource(when {
                                !translatable -> R.string.settings_translate_needs_spanish
                                listening -> R.string.settings_translate_heard
                                else -> R.string.settings_translate_detail
                            }), translate, noteLines = 3) { speech.translation = it }
                            Rule(); Toggle(stringResource(R.string.settings_clean), stringResource(R.string.settings_clean_detail), clean) { speech.clean = it }
                            Rule(); Toggle(stringResource(R.string.dictation_vocabulary), stringResource(R.string.dictation_vocabulary_detail),
                                customVocabulary) { speech.customVocabulary = it }
                            if (customVocabulary) {
                                val ink = colorResource(R.color.ink)
                                BasicTextField(value = vocabularyDraft, onValueChange = {
                                    vocabularyDraft = it; speech.vocabularyTerms = it.split('\n'); words.edited()
                                }, modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 14.dp),
                                    textStyle = TextStyle(color = ink, fontFamily = inter, fontSize = 16.sp),
                                    cursorBrush = SolidColor(ink), decorationBox = { field ->
                                        Box { if (vocabularyDraft.isEmpty()) Label(stringResource(R.string.dictation_vocabulary_hint), muted = true); field() }
                                    })
                            }
                            WordsRows(speech, words, revision, customVocabulary, { open(Page.Replacements) }, { open(Page.WordsFile) })
                        }
                        Card {
                            DictationSoundRows(dictationSounds, soundSet, { speech.dictationSounds = it }) {
                                soundParent = Page.Dictation; open(Page.Sounds)
                            }
                        }
                        Card {
                            Toggle(stringResource(R.string.signature), stringResource(R.string.signature_detail),
                                signature) { speech.signature = it }
                            if (signature) {
                                Rule()
                                val ink = colorResource(R.color.ink)
                                val problem = Signature.textProblem(signatureDraft)
                                Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    BasicTextField(value = signatureDraft, onValueChange = {
                                        signatureDraft = it
                                        if (Signature.textProblem(it) == null) speech.signatureText = it.trim()
                                    }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                                        textStyle = TextStyle(color = ink, fontFamily = inter, fontSize = 16.sp),
                                        cursorBrush = SolidColor(ink), decorationBox = { field ->
                                            Box { if (signatureDraft.isEmpty()) Label(Signature.DEFAULT_TEXT, muted = true); field() }
                                        })
                                    if (problem != null) Label(stringResource(when (problem) {
                                        Signature.Problem.Line -> R.string.signature_one_line
                                        Signature.Problem.Length -> R.string.signature_too_long
                                    }), size = 13, muted = true)
                                }
                            }
                            Rule()
                            Toggle(stringResource(R.string.stop_on_external_clear),
                                stringResource(R.string.stop_on_external_clear_detail),
                                stopOnExternalClear, noteLines = Int.MAX_VALUE) { speech.stopOnExternalClear = it }
                            Rule()
                            Toggle(stringResource(R.string.listen_for_language), stringResource(R.string.listen_for_language_detail),
                                listenForLanguage, noteLines = Int.MAX_VALUE) { speech.listenForLanguage = it }
                            Rule()
                            Toggle(stringResource(R.string.learn_fixes), stringResource(R.string.learn_fixes_detail),
                                learnFixes, noteLines = Int.MAX_VALUE) {
                                speech.learnFixes = it
                                if (!it) forgetting = false
                            }
                            if (learnFixes) {
                                if (learnedFixes.isEmpty()) {
                                    Rule()
                                    Label(stringResource(R.string.learn_fixes_empty), muted = true, size = 13,
                                        lines = Int.MAX_VALUE, mod = Modifier.padding(horizontal = 16.dp, vertical = 12.dp))
                                } else learnedFixes.forEach { fix ->
                                    Rule()
                                    Toggle(fix.heard + " → " + fix.meant, stringResource(R.string.learn_fixes_count, fix.count),
                                        fix.id !in disabledFixes) { on -> fixStore.disable(fix.id, !on) }
                                }
                            }
                            if (learnFixes || storedFixes) {
                                Rule()
                                if (forgetting) {
                                    Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(start = 16.dp, end = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically) {
                                        Label(stringResource(R.string.learn_fixes_delete_confirm), size = 14, lines = 2,
                                            mod = Modifier.weight(1f))
                                        Action(stringResource(R.string.learn_fixes_cancel)) { forgetting = false }
                                        Action(stringResource(R.string.learn_fixes_delete_action)) {
                                            fixStore.clear(); AdaptiveTouchStore.clear(context); typing.forgetFastTapsGain()
                                            forgetting = false
                                        }
                                    }
                                } else Entry(stringResource(R.string.learn_fixes_delete), action = { forgetting = true })
                            }
                            Rule()
                            Toggle(stringResource(R.string.quick_dictation), stringResource(R.string.quick_dictation_detail),
                                quickDictation, noteLines = Int.MAX_VALUE) {
                                QuickDictation.setEnabled(context, it); quickDictation = it
                            }
                            Rule()
                            Toggle(stringResource(R.string.voice_only_mode), stringResource(R.string.voice_only_detail),
                                voiceOnly) { typing.voiceOnly = it; VoiceOnly.setEnabledFromSettings(context, it) }
                            Rule()
                            Toggle(stringResource(R.string.speech_requests), stringResource(R.string.speech_requests_detail),
                                speechRequests, noteLines = Int.MAX_VALUE) {
                                SpeechRequests.setEnabled(context, it); speechRequests = it
                            }
                        }
                    }
                                        Page.Keyboard -> {
                        Card {
                            Entry(stringResource(R.string.settings_keyboard_layout),
                                if (selectedLayout == null) stringResource(R.string.settings_layout_follows, automatic.label) else null,
                                selectedLayout?.label ?: stringResource(R.string.settings_automatic), { open(Page.Layout) })
                            Rule(); Toggle(stringResource(R.string.settings_auto_capitalisation), stringResource(R.string.settings_auto_capitalisation_detail),
                                autoCapitalize) { typing.autoCapitalize = it }
                            Rule(); Toggle(stringResource(R.string.settings_autocorrect), stringResource(R.string.settings_autocorrect_detail), autocorrect) { typing.autocorrect = it }
                            // Shown under Autocorrect while it is on, as on iPhone (it was alone on an Experiments page, on by default).
                            if (autocorrect) { Rule(); Toggle(stringResource(R.string.settings_spatial), stringResource(R.string.settings_spatial_detail), spatial) { typing.spatial = it } }
                            Rule(); Toggle(stringResource(R.string.settings_swipe), stringResource(R.string.settings_swipe_detail), swipe) { typing.swipe = it }
                            Rule(); Toggle(stringResource(R.string.settings_swear_words), stringResource(R.string.settings_swear_words_detail), swearWords) { typing.suggestSwearWords = it }
                            // The words the keyboard keeps and suggests are Android's own personal dictionary.
                            Rule(); Entry(stringResource(R.string.settings_personal_dictionary), stringResource(R.string.settings_personal_dictionary_detail), "↗",
                                { try { context.startActivity(Intent(Settings.ACTION_USER_DICTIONARY_SETTINGS)) } catch (_: android.content.ActivityNotFoundException) {} })
                            // Key pop-ups and haptics live in Appearance with the rest of how the keyboard looks and feels.
                        }
                    }
                    Page.Appearance -> {
                        Card {
                            Entry(stringResource(R.string.key_color), stringResource(R.string.key_color_detail),
                                stringResource(keyColor.label), action = { open(Page.KeyColors) })
                            Rule()
                            Entry(stringResource(R.string.appearance_key_shape), stringResource(R.string.appearance_key_shape_detail),
                                stringResource(keyStyle.shape.label), action = { open(Page.KeyShapePage) })
                            Rule()
                            Entry(stringResource(R.string.settings_keyboard_height),
                                stringResource(R.string.settings_keyboard_height_detail), stringResource(height.label),
                                action = { open(Page.Height) })
                            Rule(); Toggle(stringResource(R.string.settings_popups), stringResource(R.string.settings_popups_detail),
                                popups) { typing.popups = it }
                            Rule(); Toggle(stringResource(R.string.settings_haptics), stringResource(R.string.settings_haptics_detail),
                                haptics) { typing.haptics = it }
                            Rule(); Toggle(stringResource(R.string.number_row), stringResource(R.string.number_row_detail),
                                numberRow) { typing.numberRow = it }
                            Rule(); Toggle(stringResource(R.string.letter_symbols), stringResource(R.string.letter_symbols_detail),
                                letterSymbols) { typing.letterSymbols = it }
                            Rule(); Toggle(stringResource(R.string.local_currency), stringResource(R.string.local_currency_detail),
                                localCurrency) { typing.localCurrency = it }
                            Rule(); Toggle(stringResource(R.string.compact_german), stringResource(R.string.compact_german_detail),
                                compactGerman) { typing.compactGerman = it }
                            Rule(); Toggle(stringResource(R.string.hex_key_left), stringResource(R.string.hex_key_left_detail),
                                hexKeyLeft) { typing.hexKeyLeft = it }
                            Rule(); Toggle(stringResource(R.string.show_menu_key), stringResource(R.string.show_menu_key_detail),
                                showMenuKey) { typing.showMenuKey = it }
                            Rule(); KeyClickRows(typing, revision)
                            Rule(); KeyVibrationRows(typing, revision)
                        }
                    }
                    Page.Tools -> {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Label(stringResource(R.string.tools_suggestion_strip), muted = true, size = 14,
                                mod = Modifier.padding(start = 16.dp))
                            Card {
                                // A number, not a page: tap it to cycle 1–5, wrapping back to 1.
                                Entry(stringResource(R.string.suggestions_count),
                                    stringResource(R.string.suggestions_count_detail),
                                    value = stripSuggestions.toString(),
                                    action = { typing.stripSuggestions = typing.stripSuggestions % Suggestion.MAX_SLOTS + 1 })
                                Rule()
                                @Composable fun tool(name: String, label: Int, note: Int, before: Int = 0) {
                                    if (before != 0) Rule()
                                    Toggle(stringResource(label), stringResource(note), typing.stripTool(name)) { on ->
                                        typing.setStripTool(name, on)
                                        typing.keyboardTools = typing.anyStripTool()
                                    }
                                }
                                tool("emoji", R.string.strip_tool_emoji, R.string.strip_tool_emoji_detail)
                                if (typing.stripTool("emoji")) {
                                    Rule()
                                    Toggle(stringResource(R.string.suggestion_emojis), stringResource(R.string.emoji_suggestions_detail),
                                        emojiSuggestions) { typing.emojiSuggestions = it }
                                    Rule()
                                    Toggle(stringResource(R.string.emoji_search), stringResource(R.string.emoji_search_detail),
                                        emojiSearch, enabled = emojiSuggestions) { typing.emojiSearch = it }
                                }
                                Rule()
                                tool("paste", R.string.strip_tool_paste, R.string.strip_tool_paste_detail)
                                Rule()
                                tool("undo", R.string.strip_tool_undo, R.string.strip_tool_undo_detail)
                                Rule()
                                Toggle(stringResource(R.string.tools_between_words), stringResource(R.string.tools_between_words_detail),
                                    toolsBetweenWords, enabled = keyboardTools, noteLines = Int.MAX_VALUE) { typing.toolsBetweenWords = it }
                                Rule()
                                Toggle(stringResource(R.string.password_manager_suggestions),
                                    stringResource(R.string.password_manager_suggestions_detail),
                                    passwordManager, enabled = keyboardTools) { typing.passwordManagerSuggestions = it }
                            }
                            Label(stringResource(R.string.tools_keyboard), muted = true, size = 14,
                                mod = Modifier.padding(start = 16.dp))
                            Card {
                                Entry(stringResource(R.string.hold_delay), stringResource(R.string.hold_delay_detail),
                                    value = stringResource(holdDelay.label), action = { open(Page.HoldDelays) })
                                Rule()
                                Toggle(stringResource(R.string.space_hold_cursor), stringResource(R.string.space_hold_cursor_detail),
                                    spaceHoldCursor) { typing.spaceHoldCursor = it }
                                Rule()
                                Toggle(stringResource(R.string.smart_quotes), stringResource(R.string.smart_quotes_detail),
                                    smartQuotes) { typing.smartQuotes = it }
                                Rule()
                                Toggle(stringResource(R.string.closing_quote_takes_space), stringResource(R.string.closing_quote_takes_space_detail),
                                    closingQuoteTakesSpace) { typing.closingQuoteTakesSpace = it }
                                Rule()
                                Toggle(stringResource(R.string.marks_take_fix_space), stringResource(R.string.marks_take_fix_space_detail),
                                    marksTakeFixSpace) { typing.marksTakeFixSpace = it }
                                Rule()
                                Toggle(stringResource(R.string.marks_keep_space), stringResource(R.string.marks_keep_space_detail),
                                    marksKeepSpace) { typing.marksKeepSpace = it }
                                Rule()
                                Toggle(stringResource(R.string.swipe_delete_letters), stringResource(R.string.swipe_delete_letters_detail),
                                    swipeDeleteLetters) { typing.swipeDeleteLetters = it }
                                Rule()
                                DeleteWordsRows(typing, revision)
                                Rule()
                                Toggle(stringResource(R.string.hold_click), stringResource(R.string.hold_click_detail),
                                    holdClick) { typing.holdClick = it }
                                Rule()
                                Toggle(stringResource(R.string.slide_ticks), stringResource(R.string.slide_ticks_detail),
                                    slideTicks) { typing.slideTicks = it }
                                Rule()
                                ImportedWordsRows(typing, revision)
                                Rule()
                                Toggle(stringResource(R.string.swiftkey_layout), stringResource(R.string.swiftkey_layout_detail),
                                    swiftKeyLayout) { typing.swiftKeyLayout = it }
                                Rule()
                                Toggle(stringResource(R.string.learn_words), stringResource(R.string.learn_words_detail),
                                    learnWords) { typing.learnWords = it }
                                Rule()
                                Toggle(stringResource(R.string.fast_taps), stringResource(R.string.fast_taps_detail),
                                    fastTaps, noteLines = Int.MAX_VALUE) { typing.fastTaps = it; if (!it) typing.forgetFastTapsGain() }
                                Rule()
                                Toggle(stringResource(R.string.letter_spaces), stringResource(R.string.letter_spaces_detail),
                                    letterSpaces) { typing.letterSpaces = it }
                                Rule()
                                Toggle(stringResource(R.string.shifted_words), stringResource(R.string.shifted_words_detail),
                                    shiftedWords) { typing.shiftedWords = it }
                                Rule()
                                Toggle(stringResource(R.string.adaptive_touch), stringResource(R.string.adaptive_touch_detail),
                                    adaptiveTouch, noteLines = Int.MAX_VALUE) { typing.adaptiveTouch = it }
                                touchStatus?.let { (taps, active) ->
                                    Label(if (active) stringResource(R.string.adaptive_touch_active) else stringResource(
                                        R.string.adaptive_touch_learning, minOf(taps, AdaptiveTouchModel.ACTIVE_TAPS), AdaptiveTouchModel.ACTIVE_TAPS),
                                        muted = true, size = 13, mod = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 12.dp))
                                }
                                if (adaptiveTouch || touchStored) {
                                    Rule()
                                    if (resettingTouch) {
                                        Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(start = 16.dp, end = 4.dp),
                                            verticalAlignment = Alignment.CenterVertically) {
                                            Label(stringResource(R.string.adaptive_touch_reset_confirm), size = 14, lines = 2,
                                                mod = Modifier.weight(1f))
                                            Action(stringResource(R.string.learn_fixes_cancel)) { resettingTouch = false }
                                            Action(stringResource(R.string.adaptive_touch_reset_action)) {
                                                AdaptiveTouchStore.clear(context); resettingTouch = false
                                            }
                                        }
                                    } else {
                                        Entry(stringResource(R.string.adaptive_touch_reset), action = { resettingTouch = true })
                                    }
                                }
                            }
                                                        Label(stringResource(R.string.tools_hex_menu), muted = true, size = 14,
                                mod = Modifier.padding(start = 16.dp))
                            Card {
                                Toggle(stringResource(R.string.voice_bar_from_menu), stringResource(R.string.voice_bar_from_menu_detail),
                                    voiceBarFromMenu) { typing.voiceBarFromMenu = it }
                                Rule()
                                Toggle(stringResource(R.string.volume_in_menu), stringResource(R.string.volume_in_menu_detail),
                                    volumeInMenu) { typing.volumeInMenu = it }
                            }
                            Spacer(Modifier.height(72.dp))
                        }
                    }
                    Page.Clipboard -> {
                        // Settings › Clipboard: what is kept, of what kind, how many, and for how long. The strip's
                        // Everything Clipboard is decided here, its strip button included; Tools keeps no clipboard row.
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Card {
                                Toggle(stringResource(R.string.clipboard_history), stringResource(R.string.clipboard_history_detail),
                                    clipboardHistory, noteLines = Int.MAX_VALUE) {
                                    typing.clipboardHistory = it
                                    if (it) ClipboardHistory.begin(context) else ClipboardHistory.deleteAll(context)
                                }
                                Rule()
                                Toggle(stringResource(R.string.clipboard_include_images), stringResource(R.string.clipboard_include_images_detail),
                                    includeImages, enabled = clipboardHistory, noteLines = Int.MAX_VALUE) {
                                    typing.includeClipboardImages = it
                                    if (!it) ClipboardHistory.removeImages(context)
                                }
                                Rule()
                                Toggle(stringResource(R.string.clipboard_add_screenshots),
                                    stringResource(if (screenshotsGranted) R.string.clipboard_add_screenshots_detail
                                    else R.string.clipboard_add_screenshots_permission),
                                    addScreenshots, enabled = clipboardHistory && includeImages, noteLines = Int.MAX_VALUE) { on ->
                                    if (on && !screenshotsGranted) screenshotPermission.launch(ScreenshotWatcher.permission())
                                    else {
                                        typing.clipboardScreenshots = on
                                        if (on) ScreenshotWatcher.sync(context, typing)
                                    }
                                }
                                Rule()
                                Toggle(stringResource(R.string.clipboard_strip_button), stringResource(R.string.clipboard_strip_button_detail),
                                    clipboardStripButton) {
                                    typing.setStripTool("clipboard", it)
                                    typing.keyboardTools = typing.anyStripTool()
                                }
                                Rule()
                                Toggle(stringResource(R.string.offer_copied), stringResource(R.string.offer_copied_detail),
                                    offerCopied, enabled = clipboardHistory, noteLines = Int.MAX_VALUE) {
                                    typing.offerCopied = it
                                }
                                Rule()
                                Entry(stringResource(R.string.clipboard_expiry), stringResource(R.string.clipboard_expiry_detail),
                                    value = "", noteLines = Int.MAX_VALUE)
                                listOf(15 * 60 * 1000L to R.string.clipboard_expiry_15m,
                                    60 * 60 * 1000L to R.string.clipboard_expiry_1h,
                                    6 * 60 * 60 * 1000L to R.string.clipboard_expiry_6h,
                                    24 * 60 * 60 * 1000L to R.string.clipboard_expiry_24h,
                                    0L to R.string.clipboard_expiry_never).forEach { (ms, label) ->
                                    Rule()
                                    Entry(stringResource(label), value = if (ms == clipboardExpiryMs) "✓" else "",
                                        action = { typing.clipboardExpiryMs = ms })
                                }
                                Rule()
                                Entry(stringResource(R.string.clipboard_max_items), stringResource(R.string.clipboard_max_items_detail),
                                    value = "", noteLines = Int.MAX_VALUE)
                                listOf(20, 50, 100).forEach { max ->
                                    Rule()
                                    Entry(max.toString(), value = if (max == clipboardMaxItems) "✓" else "",
                                        action = { typing.clipboardMaxItems = max })
                                }
                            }
                            Spacer(Modifier.height(72.dp))
                        }
                    }
                    Page.Emoji -> Unit
                                        Page.Privacy -> {
                        // A statement, not rows that look tappable.
                        // The promise is never cut short: it wraps, with the lock beside its first line.
                        Row(verticalAlignment = Alignment.Top) {
                            Image(painterResource(R.drawable.ic_lock), null, Modifier.padding(top = 3.dp).size(15.dp), colorFilter = ColorFilter.tint(colorResource(R.color.ink)))
                            Spacer(Modifier.width(8.dp)); Label(stringResource(R.string.settings_privacy_line), weight = FontWeight.Medium, lines = Int.MAX_VALUE)
                        }
                        Label(stringResource(R.string.settings_privacy_detail), muted = true, size = 14, lines = Int.MAX_VALUE)
                        // What each lab keeps, one row per lab under its own name: rows with no arrow, so they read as a
                        // list, not as links. The policy, one tap below, keeps the long form.
                        Label(stringResource(R.string.settings_privacy_labs), muted = true, size = 14, lines = Int.MAX_VALUE)
                        Card {
                            listOf(R.string.learn_fixes to R.string.settings_privacy_lab_fixes,
                                R.string.adaptive_touch to R.string.settings_privacy_lab_touch,
                                R.string.fast_taps to R.string.settings_privacy_lab_fast_taps,
                                R.string.clipboard_history to R.string.settings_privacy_lab_clipboard,
                                R.string.imported_words to R.string.settings_privacy_lab_words,
                                R.string.learn_words to R.string.settings_privacy_lab_learned).forEachIndexed { i, (name, keeps) ->
                                if (i != 0) Rule()
                                Entry(stringResource(name), stringResource(keeps), titleLines = Int.MAX_VALUE, noteLines = Int.MAX_VALUE)
                            }
                        }
                        Label(stringResource(R.string.ask_privacy), muted = true, size = 14, lines = Int.MAX_VALUE)
                        Card {
                            Label(stringResource(R.string.ask_privacy_detail), size = 14, lines = Int.MAX_VALUE,
                                mod = Modifier.padding(16.dp))
                        }
                        Label(stringResource(R.string.settings_privacy_feedback), muted = true, size = 14, lines = Int.MAX_VALUE)
                        // Plume Preview's update check; Play builds have none.
                        stringResource(R.string.settings_privacy_updates).takeIf { it.isNotEmpty() }?.let {
                            Label(it, muted = true, size = 14, lines = Int.MAX_VALUE)
                        }
                        Card {
                            Entry(stringResource(R.string.settings_privacy_policy), action = { open(Page.Policy) })
                            Rule(); Entry(stringResource(R.string.settings_licences), action = { open(Page.Licences) })
                            if (BuildConfig.DIAGNOSTICS) {
                                Rule(); Entry(stringResource(R.string.diagnostics), stringResource(R.string.diagnostics_detail),
                                    action = { open(Page.Diagnostics) })
                            }
                        }
                    }
                    Page.Ask -> {
                        val configured = askEndpoint.isNotBlank() && askModel.isNotBlank()
                        fun <T> next(options: List<T>, current: T): T = options[(options.indexOf(current) + 1) % options.size]
                        val sizes = listOf(640, 1_024, 1_600)
                        val sizeLabel = when (askPicture) {
                            640 -> stringResource(R.string.ask_size_low)
                            1_600 -> stringResource(R.string.ask_size_high)
                            else -> stringResource(R.string.ask_size_medium)
                        }
                        Label(stringResource(R.string.ask_intro), muted = true, size = 14, lines = Int.MAX_VALUE)
                        Card {
                            Toggle(stringResource(R.string.ask_strip), stringResource(R.string.ask_strip_detail), askStrip) { on ->
                                askStrip = on; askPrefs.showInStrip = on
                            }
                        }
                        if (!configured) Label(stringResource(R.string.ask_needs_setup), muted = true, size = 14, lines = Int.MAX_VALUE)
                        Card {
                            // Field draws its own rule; adding Rule() between them gives a double border.
                            Field(stringResource(R.string.ask_endpoint), askEndpoint, stringResource(R.string.ask_endpoint_hint)) {
                                askEndpoint = it; askPrefs.endpoint = it
                            }
                            Field(stringResource(R.string.ask_model), askModel, stringResource(R.string.ask_model_hint)) {
                                askModel = it; askPrefs.model = it
                            }
                            Field(stringResource(R.string.ask_key), askKeyDraft, stringResource(R.string.ask_key_hint), password = true) {
                                askKeyDraft = it; askPrefs.apiKey = it
                            }
                            Field(stringResource(R.string.gif_tenor_key), tenorKeyDraft,
                                stringResource(R.string.gif_tenor_key_hint), password = true) {
                                tenorKeyDraft = it; askPrefs.tenorKey = it
                            }
                        }
                        Label(stringResource(R.string.ask_screen), muted = true, size = 14, lines = Int.MAX_VALUE)
                        Card {
                            Entry(stringResource(R.string.ask_android_permission), stringResource(R.string.ask_android_permission_detail),
                                value = stringResource(if (screenGranted) R.string.ask_permission_on else R.string.ask_permission_off),
                                action = { context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) })
                            if (screenGranted) {
                                Rule()
                                Entry(stringResource(R.string.ask_mode_title), stringResource(R.string.ask_mode_detail),
                                    value = stringResource(askMode.label),
                                    action = { askMode = next(AskScreenMode.entries, askMode); askPrefs.screenMode = askMode })
                                Rule()
                                Entry(stringResource(R.string.ask_picture_size), stringResource(R.string.ask_picture_size_detail),
                                    value = sizeLabel,
                                    action = { askPicture = next(sizes, askPicture); askPrefs.pictureSize = askPicture })
                            }
                        }
                        Label(stringResource(R.string.ask_empty_title), muted = true, size = 14, lines = Int.MAX_VALUE)
                        Card {
                            Toggle(stringResource(R.string.ask_empty_suggest), stringResource(R.string.ask_empty_suggest_detail),
                                askEmpty, noteLines = Int.MAX_VALUE) { on -> askEmpty = on; askPrefs.emptySuggests = on }
                            Rule()
                            Field(stringResource(R.string.ask_empty_prompt), askEmptyPrompt,
                                stringResource(R.string.ask_empty_prompt_hint), enabled = askEmpty, multiline = true) {
                                askEmptyPrompt = it; askPrefs.emptyPrompt = it
                            }
                        }
                        Spacer(Modifier.height(72.dp))
                    }
                    Page.Feedback -> FeedbackForm(done = { open(Page.Home) })
                    Page.Diagnostics -> if (BuildConfig.DIAGNOSTICS) DiagnosticsPage()
                    Page.Replacements -> WordReplacementsPage(speech, words, revision)
                    Page.WordsFile -> WordsFilePage(speech, words, revision)
                    Page.Labs -> Unit
                    // Gboard's list of heights, Normal in the middle; the keyboard changes the next time it opens.
                    Page.Height -> Card {
                        KeyboardHeight.entries.forEachIndexed { i, it ->
                            if (i != 0) Rule()
                            Entry(stringResource(it.label), value = if (it == height) "✓" else "", action = { typing.height = it })
                        }
                    }
                    Page.KeyColors -> Card {
                        Label(stringResource(R.string.appearance_colour_hierarchy), muted = true, size = 13, lines = 3,
                            mod = Modifier.padding(start = 16.dp, top = 12.dp, end = 16.dp, bottom = 4.dp), textAlign = TextAlign.Start)
                        Rule()
                        // One unified grid: the photo theme first, then every palette. Picking a theme clears
                        // every override and stays on this page. The photo card always opens the picker so the
                        // picture can be replaced; an existing photo is applied at once, so cancelling keeps it.
                        fun pick(theme: KeyColor) { typing.keyStyle = keyStyle.clearColours(); typing.keyColor = theme }
                        fun pickPhoto() {
                            if (PanelPhoto.file(context).exists())
                                typing.keyStyle = typing.keyStyle.copy(panelImage = true)
                            photoPicker.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                        }
                        val cards = listOf<KeyColor?>(null) + KeyColor.entries
                        cards.chunked(2).forEach { row ->
                            Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 4.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                row.forEach { theme ->
                                    if (theme == null) PhotoCard(keyStyle.panelImage, Modifier.weight(1f)) { pickPhoto() }
                                    else ThemeCard(theme, theme == keyColor, Modifier.weight(1f)) { pick(theme) }
                                }
                                if (row.size == 1) Spacer(Modifier.weight(1f))
                            }
                        }
                        Rule()
                        if (keyStyle.shape == KeyShape.Flat) {
                            Label(stringResource(R.string.appearance_flat_no_fill), size = 13, muted = true, lines = 2,
                                mod = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 10.dp), textAlign = TextAlign.Start)
                        } else {
                            Label(stringResource(R.string.appearance_key_colour), muted = true, size = 13,
                                mod = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 4.dp), textAlign = TextAlign.Start)
                            ColourSwatches(keyStyle.key) { typing.keyStyle = keyStyle.copy(key = it) }
                        }
                        Rule()
                        Label(stringResource(R.string.appearance_text_colour), muted = true, size = 13,
                            mod = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 4.dp), textAlign = TextAlign.Start)
                        ColourSwatches(keyStyle.text) { typing.keyStyle = keyStyle.copy(text = it) }
                        Toggle(stringResource(R.string.appearance_auto_text), stringResource(R.string.appearance_auto_text_detail),
                            keyStyle.autoText) { typing.keyStyle = keyStyle.copy(autoText = it) }
                        Rule()
                        Label(stringResource(R.string.appearance_popup_colour), muted = true, size = 13,
                            mod = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 4.dp), textAlign = TextAlign.Start)
                        ColourSwatches(keyStyle.popup) { typing.keyStyle = keyStyle.copy(popup = it) }
                        Rule()
                        val paints = KeyPaints(LocalContext.current, keyColor, keyStyle)
                        Label(stringResource(R.string.appearance_background), muted = true, size = 13,
                            mod = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 4.dp), textAlign = TextAlign.Start)
                        if (keyStyle.panelImage) {
                            Entry(stringResource(R.string.appearance_photo_change),
                                stringResource(R.string.appearance_photo_detail), action = {
                                    photoPicker.launch(
                                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                                })
                            Entry(stringResource(R.string.appearance_photo_remove), action = {
                                PanelPhoto.delete(context)
                                typing.keyStyle = keyStyle.copy(panelImage = false)
                            })
                        } else {
                            ColourSwatches(keyStyle.panel) { typing.keyStyle = keyStyle.copy(panel = it) }
                            Toggle(stringResource(R.string.appearance_gradient), stringResource(R.string.appearance_gradient_detail),
                                paints.panelEnd != null) { on ->
                                    typing.keyStyle = if (on)
                                        keyStyle.copy(panelEnd = paints.panelEnd ?: KeyStyle.Swatches[3], noGradient = false)
                                    else keyStyle.copy(panelEnd = null, noGradient = true)
                                }
                            if (paints.panelEnd != null)
                                ColourSwatches(keyStyle.panelEnd ?: paints.panelEnd) { typing.keyStyle = keyStyle.copy(panelEnd = it, noGradient = false) }
                        }
                        val background = if (keyStyle.shape == KeyShape.Flat) paints.panel else paints.key
                        val lowContrast = KeyStyle.contrast(background, paints.ink) < 4.5 ||
                            KeyStyle.contrast(paints.popup, paints.popupInk) < 4.5
                        if (lowContrast)
                            Label(stringResource(R.string.appearance_contrast_warning), size = 13, muted = true, lines = 3,
                                mod = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 12.dp), textAlign = TextAlign.Start)
                    }
                    Page.KeyShapePage -> Card {
                        KeyShape.entries.forEachIndexed { i, it ->
                            if (i != 0) Rule()
                            Entry(stringResource(it.label), value = if (keyStyle.shape == it) "✓" else "",
                                action = {
                                    // No face to fill: drop the key colour so a later shape doesn't resurrect it.
                                    typing.keyStyle = keyStyle.copy(shape = it, key = if (it == KeyShape.Flat) null else keyStyle.key)
                                })
                        }
                        if (keyStyle.shape == KeyShape.Custom) {
                            Rule()
                            AppearanceSlider(stringResource(R.string.appearance_radius), keyStyle.radiusDp, 0f, 32f, 1f) {
                                typing.keyStyle = keyStyle.copy(radiusDp = it)
                            }
                        }
                    }
                    Page.HoldDelays -> Card {
                        HoldDelay.entries.forEachIndexed { i, it ->
                            if (i != 0) Rule()
                            Entry(stringResource(it.label), stringResource(R.string.hold_delay_millis, it.millis),
                                value = if (it == holdDelay) "✓" else "", action = { typing.holdDelay = it })
                        }
                    }
                    Page.Sounds -> SoundSetPage(soundSet) { speech.soundSet = it }
                    Page.Styles -> Card {
                        Style.entries.forEachIndexed { i, it ->
                            if (i != 0) Rule()
                            Entry(stringResource(it.label), stringResource(it.detail),
                                value = if (it == style) "✓" else "", action = { speech.style = it })
                        }
                    }
                    Page.SpeechModel -> {
                        Label(stringResource(R.string.model_accuracy_note), muted = true, size = 13,
                            mod = Modifier.padding(start = 16.dp, bottom = 6.dp), textAlign = TextAlign.Start)
                        Card {
                        @Composable fun row(item: DictationModel, state: ModelStore.State?) {
                            val loading = state as? ModelStore.State.Loading
                            val selected = item == currentModel && (item.store == null || state == ModelStore.State.Ready)
                            val note = "${item.language} · ${item.size} · ${item.accuracy}"
                            val activate: () -> Unit = {
                                fun select() { speech.model = item; speech.pendingModel = null }
                                when {
                                    item.store == null -> select()
                                    state == ModelStore.State.Ready -> select()
                                    state == ModelStore.State.WaitingForWifi -> {
                                        speech.pendingModel = item; item.store.useMobileData(context)
                                    }
                                    state is ModelStore.State.Retry || state == ModelStore.State.Available -> {
                                        speech.pendingModel = item; item.store.download(context)
                                    }
                                }
                            }
                            Column(Modifier.fillMaxWidth()) {
                                Row(Modifier.heightIn(min = 52.dp).padding(horizontal = 16.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Box(Modifier.weight(1f).clickable(role = Role.Button, onClick = activate)) {
                                        Column {
                                            Row(verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                                Label(item.label, weight = FontWeight.Medium)
                                                if (item.stream != StreamKind.None) {
                                                    Box(Modifier.clip(RoundedCornerShape(6.dp))
                                                        .background(colorResource(R.color.modifier)).padding(horizontal = 6.dp, vertical = 2.dp)) {
                                                        Label("STREAM", size = 11, weight = FontWeight.SemiBold)
                                                    }
                                                }
                                            }
                                            Label(note, size = 13, muted = true, lines = if (loading != null) 3 else 2)
                                        }
                                    }
                                    if (selected) Label("✓", muted = true, size = 15)
                                    else if (state != null && state != ModelStore.State.Ready && loading == null) Icon(
                                        painterResource(R.drawable.ic_download),
                                        contentDescription = stringResource(if (state == ModelStore.State.WaitingForWifi)
                                            R.string.model_use_mobile_data else R.string.model_download),
                                        modifier = Modifier.size(15.dp).clickable(role = Role.Button, onClick = activate),
                                        tint = colorResource(R.color.ink))
                                    if (loading != null) Box(Modifier.size(22.dp), contentAlignment = Alignment.Center) {
                                        CircularProgressIndicator(progress = { loading.percent / 100f },
                                            modifier = Modifier.size(22.dp), strokeWidth = 2.dp,
                                            color = colorResource(R.color.ink), trackColor = colorResource(R.color.rule))
                                        Label("${loading.percent}", size = 9, weight = FontWeight.SemiBold)
                                    }
                                    if ((loading != null || state == ModelStore.State.WaitingForWifi) && item.store != null) Icon(
                                        painterResource(R.drawable.ic_cancel),
                                        contentDescription = stringResource(R.string.model_cancel),
                                        modifier = Modifier.size(15.dp).clickable(role = Role.Button) {
                                            item.store.cancel(context)
                                            if (pendingModel == item) speech.pendingModel = null
                                        },
                                        tint = colorResource(R.color.ink))
                                    if (state == ModelStore.State.Ready && item.store != null) Icon(
                                        painterResource(R.drawable.ic_trash),
                                        contentDescription = stringResource(R.string.model_delete),
                                        modifier = Modifier.size(15.dp).clickable(role = Role.Button) {
                                            item.store.delete(context)
                                            if (currentModel == item) { speech.model = DictationModel.WhisperTiny; speech.pendingModel = null }
                                            SpeechModel.releaseSoon()
                                        },
                                        tint = colorResource(R.color.ink))
                                }
                            }
                        }
                        row(DictationModel.WhisperTiny, null)
                        Rule(); row(DictationModel.WhisperBase, base)
                        Rule(); row(DictationModel.WhisperSmall, small)
                        Rule(); row(DictationModel.Parakeet, english)
                        Rule(); row(DictationModel.NemotronStream, nemotron)
                    }
                    if (currentModel.stream != StreamKind.None) {
                        Label(stringResource(R.string.model_latency), muted = true, size = 13,
                            mod = Modifier.padding(start = 16.dp, top = 10.dp, bottom = 6.dp), textAlign = TextAlign.Start)
                        Card {
                            val chosen = remember(revision) { speech.latency(currentModel) }
                            listOf(R.string.latency_fast, R.string.latency_balanced, R.string.latency_accurate)
                                .forEachIndexed { i, label ->
                                    if (i != 0) Rule()
                                    val name = stringResource(label)
                                    val ms = currentModel.latencyMs.getOrNull(i)
                                    Entry(name, if (ms == null) null else "$ms ms", value = if (i == chosen) "✓" else "",
                                        action = { speech.setLatency(currentModel, i) })
                                }
                            Rule()
                            Toggle(stringResource(R.string.stream_keep_cursor), stringResource(R.string.stream_keep_cursor_detail),
                                streamKeepCursor) { speech.streamKeepCursor = it }
                        }
                    }
                    }
                    Page.Language, Page.Layout -> Card {
                        val layout = page == Page.Layout
                        // Layouts and dictation languages are separate lists that happen to match today.
                        val choices: List<Triple<String?, Boolean, () -> Unit>> =
                            if (layout) (listOf(null) + Spoken.entries).map { Triple(it?.label, it == selectedLayout, { typing.layout = it }) }
                            else (listOf(null) + DictationLanguage.entries).map { Triple(it?.label, it == selectedLanguage, { speech.language = it }) }
                        choices.forEachIndexed { i, (label, chosen, pick) ->
                            if (i != 0) Rule()
                            // Automatic dictates in one language it picks, never the one spoken: its entry says which, now.
                            // With Labs › Automatic listens for the language, it lists the ones it chooses among.
                            Entry(label ?: stringResource(R.string.settings_automatic),
                                if (label != null) null else if (layout) stringResource(R.string.settings_layout_automatic_detail)
                                else if (automaticChoices.size > 1) languageList
                                else languageList + " · " + stringResource(R.string.dictation_language_automatic_detail),
                                if (chosen) "✓" else "", pick)
                        }
                    }
                    Page.Policy, Page.Licences, Page.Licence -> {
                        val asset = when (page) { Page.Policy -> "privacy-policy.txt"; Page.Licences -> "licenses/credits.txt"; else -> "licenses/$licence" }
                        val text = remember(asset) { context.assets.open(asset).bufferedReader().use { it.readText() } }
                        SelectionContainer { Column(verticalArrangement = Arrangement.spacedBy(14.dp)) { Document(text) } }
                        // The credits name these files; each opens here.
                        if (page == Page.Licences) Card {
                            licenceFiles(context).forEachIndexed { i, file ->
                                if (i != 0) Rule()
                                Entry(file, action = { licence = file; open(Page.Licence) })
                            }
                        }
                    }
                }
            }
            Box(Modifier.align(Alignment.BottomEnd).padding(16.dp).size(52.dp)
                .clip(CircleShape).background(colorResource(R.color.ink))
                .clickable(role = Role.Button) {
                    context.getSystemService(InputMethodManager::class.java)
                        ?.toggleSoftInput(InputMethodManager.SHOW_FORCED, InputMethodManager.HIDE_IMPLICIT_ONLY)
                },
                contentAlignment = Alignment.Center) {
                Image(painterResource(R.drawable.ic_keyboard), null,
                    Modifier.size(24.dp), colorFilter = ColorFilter.tint(colorResource(R.color.page)))
            }
        }
    }
}

/** The photo theme card: a thumbnail once a photo exists, a + until then. Tapping applies the saved photo
 * and opens the picker to replace it; other theme cards clear it like any override. */
@Composable private fun PhotoCard(selected: Boolean, modifier: Modifier = Modifier, onPick: () -> Unit) {
    val context = LocalContext.current
    // Statted on every recomposition (one syscall) so a replaced photo refreshes the thumbnail at once.
    val modified = PanelPhoto.file(context).let { if (it.exists()) it.lastModified() else -1L }
    val thumb = remember(modified) {
        if (modified > 0) BitmapFactory.decodeFile(PanelPhoto.file(context).path)
            ?.let { android.graphics.Bitmap.createScaledBitmap(it, 160, 120, true) } else null
    }
    Column(modifier.clickable(role = Role.Button, onClick = onPick)) {
        Label(stringResource(R.string.appearance_photo), size = 13, lines = 1,
            mod = Modifier.padding(bottom = 5.dp))
        Box(Modifier.fillMaxWidth().height(76.dp).clip(RoundedCornerShape(14.dp))
            .border(if (selected) 2.dp else 1.dp, colorResource(if (selected) R.color.ink else R.color.rule),
                RoundedCornerShape(14.dp))) {
            if (thumb != null) Image(thumb.asImageBitmap(), null, Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop)
            else Label("+", size = 28, mod = Modifier.align(Alignment.Center))
            if (selected) SelectedBadge(Modifier.align(Alignment.TopEnd))
        }
    }
}

@Composable private fun SelectedBadge(modifier: Modifier = Modifier) {
    Box(modifier.size(20.dp).clip(CircleShape).background(colorResource(R.color.ink)),
        contentAlignment = Alignment.Center) {
        Label("✓", size = 12, inverted = true, textAlign = TextAlign.Center)
    }
}

/** A theme is the base palette: picking one drops every override, keeping the shape. */
private fun KeyStyle.clearColours() = copy(key = null, text = null, panel = null, panelEnd = null,
    noGradient = false, popup = null, autoText = true, panelImage = false)

/** A panel brush: a vertical gradient needs at least two colours, so a solid panel repeats its colour. */
internal fun panelBrush(start: Int, end: Int?): androidx.compose.ui.graphics.Brush =
    androidx.compose.ui.graphics.Brush.verticalGradient(
        if (end == null) listOf(Color(start), Color(start)) else listOf(Color(start), Color(end)))

/** A gallery card drawn from the theme's own palette: the name above a miniature keyboard — small keys in
 * three rows, a modifier, the spacebar and the accent enter at bottom right — so the preview cannot drift
 * from the keyboard it applies. */
@Composable private fun ThemeCard(theme: KeyColor, selected: Boolean, modifier: Modifier = Modifier, onPick: () -> Unit) {
    val context = LocalContext.current
    val night = LocalConfiguration.current.uiMode
    val paints = remember(theme, night) { KeyPaints(context, theme, KeyStyle.Default) }
    val edge = paints.keyEdge
    Column(modifier.clickable(role = Role.Button, onClick = onPick)) {
        Label(stringResource(theme.label), size = 13, lines = 1,
            mod = Modifier.padding(bottom = 5.dp))
        Box(Modifier.fillMaxWidth().height(76.dp).clip(RoundedCornerShape(14.dp))
            .background(panelBrush(paints.panel, paints.panelEnd))
            .border(if (selected) 2.dp else 1.dp, colorResource(if (selected) R.color.ink else R.color.rule),
                RoundedCornerShape(14.dp))
            .padding(horizontal = 8.dp, vertical = 10.dp)) {
            Column(verticalArrangement = Arrangement.spacedBy(3.dp, Alignment.CenterVertically),
                modifier = Modifier.fillMaxSize()) {
                repeat(3) {
                    Row(horizontalArrangement = Arrangement.spacedBy(3.dp), modifier = Modifier.weight(1f)) {
                        repeat(6) { Box(Modifier.weight(1f).fillMaxSize().clip(RoundedCornerShape(2.5.dp))
                            .background(Color(paints.key))
                            .then(if (edge != null) Modifier.border(0.75.dp, Color(edge), RoundedCornerShape(2.5.dp))
                                else Modifier)) }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(3.dp), modifier = Modifier.weight(1f)) {
                    Box(Modifier.weight(0.8f).fillMaxSize().clip(RoundedCornerShape(2.5.dp))
                        .background(Color(paints.modifier)))
                    Box(Modifier.weight(2.4f).fillMaxSize().clip(RoundedCornerShape(2.5.dp))
                        .background(Color(paints.modifier)))
                    Box(Modifier.weight(1f).fillMaxSize().clip(RoundedCornerShape(2.5.dp))
                        .background(Color(paints.actionColor ?: paints.actionPressed)))
                }
            }
            if (selected) SelectedBadge(Modifier.align(Alignment.TopEnd))
        }
    }
}

/** One row of colour circles: null is "from theme". Saved when picked; the keyboard rebuilds through the
 * SharedPreferences listener. */
@Composable private fun ColourSwatches(selected: Int?, onPick: (Int?) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        (listOf(null) + KeyStyle.Swatches).forEach { colour ->
            val chosen = colour == selected
            val name = if (colour == null) stringResource(R.string.appearance_from_theme)
            else String.format(Locale.ROOT, "#%06X", colour and 0xFFFFFF)
            Box(Modifier.size(26.dp).clip(CircleShape)
                .background(if (colour == null) colorResource(R.color.modifier) else Color(colour))
                .border(if (chosen) 2.dp else 1.dp, colorResource(if (chosen) R.color.ink else R.color.rule), CircleShape)
                .clickable(role = Role.Button) { onPick(colour) }
                .semantics { contentDescription = name })
        }
    }
}

/** A dp slider that saves on drag end; the value shown while dragging is local so a settings recompose can't
 * move the thumb under the finger. */
@Composable private fun AppearanceSlider(label: String, initial: Float, min: Float, max: Float, step: Float,
                                         save: (Float) -> Unit) {
    var value by remember(initial) { mutableFloatStateOf(initial) }
    val ink = colorResource(R.color.ink)
    val track = colorResource(R.color.modifier)
    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Slider(value = value,
            onValueChange = { value = (it / step).roundToInt() * step },
            onValueChangeFinished = { save(value) },
            valueRange = min..max, steps = ((max - min) / step).roundToInt() - 1,
            colors = SliderDefaults.colors(thumbColor = ink, activeTrackColor = ink, inactiveTrackColor = track,
                activeTickColor = track, inactiveTickColor = ink),
            modifier = Modifier.weight(1f).semantics { contentDescription = label })
        Label(String.format(Locale.ROOT, "%.1f dp", value), size = 14, mod = Modifier.widthIn(min = 52.dp))
    }
}

@Composable internal fun Label(text: String, size: Int = 16, weight: FontWeight = FontWeight.Normal,
                              muted: Boolean = false, inverted: Boolean = false, lines: Int = 1, mod: Modifier = Modifier,
                              textAlign: TextAlign = TextAlign.Start) {
    BasicText(text, mod, style = TextStyle(fontFamily = inter, fontWeight = weight, fontSize = size.sp,
        lineHeight = (size + 5).sp, textAlign = textAlign,
        color = colorResource(if (inverted) R.color.page else if (muted) R.color.quiet else R.color.ink)),
        maxLines = lines, overflow = TextOverflow.Ellipsis)
}
/** Plain text as paragraphs: hard-wrapped lines joined so they wrap to the screen, and a short first line
 * with no closing punctuation (the policy's section names) set as a heading. */
@Composable private fun Document(text: String) {
    for (block in text.trim().split(Regex("\\n\\s*\\n"))) {
        val lines = block.lines().map { it.trim() }.filter { it.isNotEmpty() }
        if (lines.isEmpty()) continue
        val titled = lines.size > 1 && lines[0].length <= 40 && lines[0].last() !in ".,:;!?)"
        if (titled) Column { Label(lines[0], size = 15, weight = FontWeight.SemiBold); Label(reflow(lines.drop(1)), size = 14, lines = Int.MAX_VALUE) }
        else Label(reflow(lines), size = 14, lines = Int.MAX_VALUE)
    }
}
/** Joins a line to the next unless it ends a sentence or a list entry, or ends with an address. */
private fun reflow(lines: List<String>) = buildString {
    for ((i, line) in lines.withIndex()) {
        append(line)
        if (i == lines.lastIndex) break
        val ends = line.last() in ".:;!?)" || line.substringAfterLast(' ').startsWith("http")
        append(if (ends) "\n" else " ")
    }
}
@Composable internal fun Action(text: String, onClick: () -> Unit) {
    Box(Modifier.heightIn(min = 48.dp).clickable(role = Role.Button, onClick = onClick).padding(horizontal = 12.dp),
        contentAlignment = Alignment.Center) { Label(text, weight = FontWeight.Medium, size = 15) }
}
@Composable internal fun Card(mod: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(mod.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(colorResource(R.color.sheet)), content = content)
}
@Composable internal fun Rule() {
    Spacer(Modifier.fillMaxWidth().padding(horizontal = 16.dp).height(1.dp).background(colorResource(R.color.rule)))
}
@Composable private fun RowScope.RowTitle(title: String, note: String?, noteLines: Int = 2, titleLines: Int = 1,
                                          muted: Boolean = false) {
    Column(Modifier.weight(1f)) {
        Label(title, weight = FontWeight.Medium, lines = titleLines, muted = muted)
        if (note != null) Label(note, size = 13, muted = true, lines = noteLines)
    }
}
@Composable internal fun Entry(title: String, note: String? = null, value: String = "›", action: (() -> Unit)? = null,
                               titleLines: Int = 1, noteLines: Int = 2, enabled: Boolean = true,
                               leading: (@Composable () -> Unit)? = null) {
    val click = if (action != null && enabled) Modifier.clickable(role = Role.Button, onClick = action) else Modifier
    Row(Modifier.fillMaxWidth().then(click).heightIn(min = 52.dp).padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        leading?.invoke()
        RowTitle(title, note, noteLines, titleLines, muted = !enabled)
        if (value.isNotEmpty()) Label(value, muted = !enabled, size = if (value == "›") 22 else 15)
    }
}
@Composable internal fun Toggle(title: String, note: String?, on: Boolean, enabled: Boolean = true, noteLines: Int = 2,
                                change: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().toggleable(on, enabled = enabled, role = Role.Switch, onValueChange = change)
        .heightIn(min = 56.dp).padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        RowTitle(title, note, noteLines)
        Box(Modifier.size(38.dp, 23.dp).background(colorResource(if (on) R.color.ink else R.color.modifier), RoundedCornerShape(50))
            .padding(3.dp), contentAlignment = if (on) Alignment.CenterEnd else Alignment.CenterStart) {
            Spacer(Modifier.size(17.dp).background(colorResource(if (on) R.color.page else R.color.key), RoundedCornerShape(50)))
        }
    }
}

/** Settings › Ask's text rows: a title, then the value over a rule, with its hint while empty. */
@Composable private fun Field(title: String, value: String, hint: String, password: Boolean = false,
                              enabled: Boolean = true, multiline: Boolean = false, change: (String) -> Unit) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp)) {
        Label(title, weight = FontWeight.Medium, muted = !enabled)
        BasicTextField(value = value, onValueChange = change, singleLine = !multiline,
            maxLines = if (multiline) 4 else 1, enabled = enabled,
            modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
            textStyle = TextStyle(fontFamily = inter, fontSize = 15.sp,
                color = colorResource(if (enabled) R.color.ink else R.color.quiet)),
            cursorBrush = SolidColor(if (enabled) colorResource(R.color.ink) else Color.Transparent),
            keyboardOptions = KeyboardOptions(keyboardType = if (password) KeyboardType.Password else KeyboardType.Text,
                imeAction = if (multiline) ImeAction.Default else ImeAction.Next),
            visualTransformation = if (password) PasswordVisualTransformation() else VisualTransformation.None,
            decorationBox = { inner ->
                Column {
                    Box(Modifier.fillMaxWidth().heightIn(min = 22.dp)) {
                        if (value.isEmpty()) Label(hint, muted = true, size = 14)
                        inner()
                    }
                    Spacer(Modifier.fillMaxWidth().padding(top = 6.dp).height(1.dp).background(colorResource(R.color.rule)))
                }
            })
    }
}

