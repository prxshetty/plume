package ly.anoma.hex.ask

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityManager
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo

/** Reads the visible text of the app in front, and nothing else. The service is enabled in Android's
 * accessibility settings, which is where it is named and explained. It never reacts to an event: it is
 * inert until the keyboard asks it for one snapshot, and it keeps no text after returning it. */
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

    private fun snapshot(): ScreenSnapshot? {
        val ours = packageName
        val candidates = windows.filter { window ->
            window.type == AccessibilityWindowInfo.TYPE_APPLICATION &&
                window.root?.packageName?.toString()?.let { it != ours } == true
        }
        val window = candidates.firstOrNull { it.isFocused } ?: candidates.firstOrNull { it.isActive }
            ?: candidates.firstOrNull() ?: return null
        val root = window.root ?: return null
        val app = root.packageName?.toString() ?: return null
        if (app == ours) return null
        val text = ScreenText.flatten(root.toNode(budget = intArrayOf(0)))
        if (text.isBlank()) return null
        val label = runCatching {
            packageManager.getApplicationLabel(packageManager.getApplicationInfo(app, 0)).toString()
        }.getOrDefault(app)
        return ScreenSnapshot(text, app, label)
    }

    /** Children are read with [ScreenText]'s budget, so a huge page stops before it is copied: passwords and
     * hidden parts never enter it. */
    private fun AccessibilityNodeInfo.toNode(depth: Int = 0, budget: IntArray): ScreenNode {
        budget[0]++
        if (budget[0] > ScreenText.MAX_NODES) return ScreenNode(visible = false)
        // A password field and anything hidden lose their children too: nothing under them is read.
        if (isPassword) return ScreenNode(password = true)
        if (!isVisibleToUser) return ScreenNode(visible = false)
        val children = if (depth >= 40) emptyList() else (0 until childCount).mapNotNull { index ->
            getChild(index)?.toNode(depth + 1, budget)
        }
        return ScreenNode(text = text?.toString(), description = contentDescription?.toString(),
            visible = true, children = children)
    }

    companion object {
        @Volatile private var instance: ScreenReaderService? = null

        /** Whether Android has the service on, which the person grants in the system's own settings. */
        internal fun enabled(context: Context): Boolean {
            val manager = context.getSystemService(AccessibilityManager::class.java) ?: return false
            return manager.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK).any {
                val info = it.resolveInfo.serviceInfo
                info.packageName == context.packageName && info.name == ScreenReaderService::class.java.name
            }
        }

        /** One snapshot, on the main thread, or null when the service is off or the screen has nothing to read.
         * [onResult] runs on the main thread. */
        internal fun read(context: Context, onResult: (ScreenSnapshot?) -> Unit) {
            val service = instance
            if (service == null || !enabled(context)) { onResult(null); return }
            if (Looper.myLooper() == Looper.getMainLooper()) onResult(runCatching { service.snapshot() }.getOrNull())
            else Handler(Looper.getMainLooper()).post { onResult(runCatching { service.snapshot() }.getOrNull()) }
        }
    }
}

/** The person's side of screen reading: the keyboard's own switch and Android's grant, asked together. */
internal object ScreenReader {
    fun enabled(context: Context) = ScreenReaderService.enabled(context)
    fun read(context: Context, onResult: (ScreenSnapshot?) -> Unit) = ScreenReaderService.read(context, onResult)
}
