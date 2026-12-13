package com.prxshetty.plume.ask

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Handler
import android.os.Looper
import android.util.Base64
import com.prxshetty.plume.R
import com.prxshetty.plume.keyboard.HexKeyboard
import java.io.ByteArrayOutputStream
import java.io.File
import kotlin.math.roundToInt

/** The Ask request itself: reads the field and the chosen context, sends once, and reports back. It holds no
 * views, so the strip and the Hex menu can both drive it. */
internal class AskRunner(private val context: Context) {
    private val client = AskClient()
    private val main = Handler(Looper.getMainLooper())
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
        val before = ic.getTextBeforeCursor(ASK_FIELD_CAP, 0)
        val selected = ic.getSelectedText(0)
        val after = ic.getTextAfterCursor(ASK_FIELD_CAP, 0)
        input = splitAskInput(
            before = before?.toString().orEmpty(),
            selected = selected?.toString(),
            after = after?.toString().orEmpty(),
        )
        // Pictures Plume inserted into this field sit in its text as replacement characters; the first that many
        // registered pictures go with the request (see FieldImageRegistry). One pasted by the editor itself is
        // not registered: it still reads as [Image] in the text, with no picture attached.
        val marks = listOf(before, selected, after).sumOf { text -> text?.count { it == ASK_IMAGE_MARK } ?: 0 }
        val fieldFiles = ime.fieldImages.first(marks)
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
        encodeFieldImages(fieldFiles, ime.ask.pictureSize, token) { urls ->
            val hasFieldImages = urls.isNotEmpty()
            when (mode) {
                AskScreenMode.Text -> {
                    onStatus(context.getString(R.string.ask_reading))
                    ScreenReader.readText(context) { snapshot ->
                        if (!epoch.isCurrent(token)) return@readText
                        send(ime.ask, AskContext(screen = snapshot?.text, app = snapshot?.appLabel,
                            imageDataUrls = urls), words, token, onStatus, onDone, hasFieldImages)
                    }
                }
                AskScreenMode.Picture -> {
                    onStatus(context.getString(R.string.ask_picture_busy))
                    ScreenReader.readPicture(context, ime.ask.pictureSize) { url ->
                        if (!epoch.isCurrent(token)) return@readPicture
                        if (url == null) {
                            live = false; onStatus(null); onDone(AskOutcome.Failed("picture")); return@readPicture
                        }
                        send(ime.ask, AskContext(imageDataUrls = listOf(url) + urls), words, token, onStatus, onDone, hasFieldImages)
                    }
                }
                AskScreenMode.Off -> send(ime.ask, AskContext(imageDataUrls = urls), words, token, onStatus, onDone, hasFieldImages)
            }
        }
    }

    /** Downscales and encodes the field's own pictures off the main thread, then reports on it; a picture that
     * will not decode is simply not attached (its [ASK_IMAGE_PLACEHOLDER] stays in the text). */
    private fun encodeFieldImages(files: List<File>, maxDimension: Int, token: Int, onDone: (List<String>) -> Unit) {
        if (files.isEmpty()) { onDone(emptyList()); return }
        Thread({
            val urls = runCatching { files.mapNotNull { encodeImageFile(it, maxDimension) } }.getOrDefault(emptyList())
            main.post { if (epoch.isCurrent(token)) onDone(urls) }
        }, "Hex ask field images").apply { isDaemon = true; start() }
    }

    private fun encodeImageFile(file: File, maxDimension: Int): String? = runCatching {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        val longest = maxOf(bounds.outWidth, bounds.outHeight)
        while (longest / sample > maxDimension) sample *= 2
        val decoded = BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inSampleSize = sample }) ?: return null
        val bitmap = if (maxOf(decoded.width, decoded.height) > maxDimension) {
            val scale = maxDimension.toFloat() / maxOf(decoded.width, decoded.height)
            Bitmap.createScaledBitmap(decoded, (decoded.width * scale).roundToInt().coerceAtLeast(1),
                (decoded.height * scale).roundToInt().coerceAtLeast(1), true)
        } else decoded
        val out = ByteArrayOutputStream()
        val encoded = if (bitmap.compress(Bitmap.CompressFormat.JPEG, 82, out)) {
            "data:image/jpeg;base64," + Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
        } else null
        if (bitmap !== decoded) bitmap.recycle()
        decoded.recycle()
        encoded
    }.getOrNull()

    private fun send(prefs: AskPreferences, contextData: AskContext, words: AskInput, token: Int,
                     onStatus: (String?) -> Unit, onDone: (AskOutcome) -> Unit,
                     hasFieldImages: Boolean = false, retried: Boolean = false) {
        if (!epoch.isCurrent(token)) return
        onStatus(context.getString(R.string.ask_sending))
        client.send(prefs, AskPrompt.messages(words, contextData)) result@{ outcome ->
            if (!epoch.isCurrent(token)) return@result
            // A text-only endpoint often refuses the picture parts outright. Such a refusal, when the request
            // carried field pictures, gets exactly one retry as plain text (the pictures read as [Image] in it);
            // any other failure is the person's to see, as before.
            if (!retried && hasFieldImages && outcome is AskOutcome.Failed && refusal(outcome.reason)) {
                send(prefs, contextData.copy(imageDataUrls = emptyList()), words, token, onStatus, onDone,
                    hasFieldImages = false, retried = true)
                return@result
            }
            live = false
            onStatus(null)
            onDone(outcome)
        }
    }

    /** Whether an endpoint's refusal reads as "no pictures" rather than nothing-wrong-with-the-pictures. */
    private fun refusal(reason: String): Boolean {
        val status = reason.removePrefix("http-").toIntOrNull() ?: return false
        return status in 400..499 && status != 401 && status != 403 && status != 429
    }
}
