package ly.anoma.hex.ask

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.accessibilityservice.AccessibilityService.ScreenshotResult
import android.accessibilityservice.AccessibilityService.TakeScreenshotCallback
import android.content.Context
import android.graphics.Bitmap
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Base64
import android.view.Display
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityManager
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import java.io.ByteArrayOutputStream
import java.util.concurrent.Executor
import kotlin.math.roundToInt

/** Reads the visible text of the app in front, or takes one picture of its window. Nothing happens until the
 * keyboard asks, no event is acted on, and nothing is kept after the callback. */
class ScreenReaderService : AccessibilityService() {
    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
    }

    override fun onDestroy() {
        if (instance === this) instance = null
        super.onDestroy()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit
    override fun onInterrupt() = Unit

    /** The app's window, never the IME's or the system's. */
    private fun appWindow(): AccessibilityWindowInfo? {
        val ours = packageName
        val apps = windows.filter { window ->
            window.type == AccessibilityWindowInfo.TYPE_APPLICATION &&
                window.root?.packageName?.toString()?.let { it != ours } == true
        }
        return apps.firstOrNull { it.isFocused } ?: apps.firstOrNull { it.isActive } ?: apps.firstOrNull()
    }

    private fun snapshot(maxChars: Int): ScreenSnapshot? {
        val window = appWindow() ?: return null
        val root = window.root ?: return null
        val app = root.packageName?.toString() ?: return null
        if (app == packageName) return null
        val text = ScreenText.flatten(root.toNode(budget = intArrayOf(0)),
            maxChars.coerceIn(1, ScreenText.MAX_CHARS))
        if (text.isBlank()) return null
        return ScreenSnapshot(text, app, labelFor(app))
    }

    private fun labelFor(app: String) = runCatching {
        packageManager.getApplicationLabel(packageManager.getApplicationInfo(app, 0)).toString()
    }.getOrDefault(app)

    /** Children are read with [ScreenText]'s budget; passwords and hidden parts never enter it. */
    private fun AccessibilityNodeInfo.toNode(depth: Int = 0, budget: IntArray): ScreenNode {
        budget[0]++
        if (budget[0] > ScreenText.MAX_NODES) return ScreenNode(visible = false)
        if (isPassword) return ScreenNode(password = true)
        if (!isVisibleToUser) return ScreenNode(visible = false)
        val children = if (depth >= 40) emptyList() else (0 until childCount).mapNotNull { index ->
            getChild(index)?.toNode(depth + 1, budget)
        }
        return ScreenNode(text = text?.toString(), description = contentDescription?.toString(),
            visible = true, children = children)
    }

    private fun picture(maxDimension: Int, onResult: (String?) -> Unit) {
        val window = appWindow()
        if (window == null) { onResult(null); return }
        val executor = Executor { main.post(it) }
        val callback = object : TakeScreenshotCallback {
            override fun onSuccess(screenshot: ScreenshotResult) { onResult(encode(screenshot, maxDimension)) }
            override fun onFailure(errorCode: Int) { onResult(null) }
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            takeScreenshotOfWindow(window.id, executor, callback)
        } else {
            val display = getSystemService(android.view.WindowManager::class.java)?.defaultDisplay
            takeScreenshot(display?.displayId ?: Display.DEFAULT_DISPLAY, executor, callback)
        }
    }

    /** One small JPEG as a data URL. The hardware buffer is closed even if decoding fails. */
    private fun encode(result: ScreenshotResult, maxDimension: Int): String? {
        val buffer = result.hardwareBuffer ?: return null
        try {
            val hardware = Bitmap.wrapHardwareBuffer(buffer, null) ?: return null
            val base = hardware.copy(Bitmap.Config.ARGB_8888, false)
            val bitmap = if (maxOf(base.width, base.height) > maxDimension) {
                val scale = maxDimension.toFloat() / maxOf(base.width, base.height)
                Bitmap.createScaledBitmap(base, (base.width * scale).roundToInt(),
                    (base.height * scale).roundToInt(), true)
            } else base
            val out = ByteArrayOutputStream()
            if (!bitmap.compress(Bitmap.CompressFormat.JPEG, 82, out)) return null
            return "data:image/jpeg;base64," + Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
        } catch (e: Exception) {
            return null
        } finally {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) buffer.close()
        }
    }

    companion object {
        private val main = Handler(Looper.getMainLooper())
        @Volatile private var instance: ScreenReaderService? = null

        /** Whether Android has the service on, which the person grants in the system's own settings. */
        internal fun enabled(context: Context): Boolean {
            val manager = context.getSystemService(AccessibilityManager::class.java) ?: return false
            return manager.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK).any {
                val info = it.resolveInfo.serviceInfo
                info.packageName == context.packageName && info.name == ScreenReaderService::class.java.name
            }
        }

        /** Visible text, capped at [maxChars] and the hard ceiling in [ScreenText]. */
        internal fun readText(context: Context, maxChars: Int, onResult: (ScreenSnapshot?) -> Unit) {
            val service = instance
            if (service == null || !enabled(context)) { onResult(null); return }
            onMain { onResult(runCatching { service.snapshot(maxChars) }.getOrNull()) }
        }

        /** A downscaled JPEG of the app in front as a data URL, or null when the service or window is gone. */
        internal fun readPicture(context: Context, maxDimension: Int, onResult: (String?) -> Unit) {
            val service = instance
            if (service == null || !enabled(context)) { onResult(null); return }
            onMain { runCatching { service.picture(maxDimension, onResult) } }
        }

        private fun onMain(action: () -> Unit) {
            if (Looper.myLooper() == Looper.getMainLooper()) action() else main.post(action)
        }
    }
}

/** The person's side of screen reading: Android's grant plus what the keyboard reads. */
internal object ScreenReader {
    fun enabled(context: Context) = ScreenReaderService.enabled(context)
    fun readText(context: Context, maxChars: Int, onResult: (ScreenSnapshot?) -> Unit) =
        ScreenReaderService.readText(context, maxChars, onResult)
    fun readPicture(context: Context, maxDimension: Int, onResult: (String?) -> Unit) =
        ScreenReaderService.readPicture(context, maxDimension, onResult)
}
