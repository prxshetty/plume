package com.prxshetty.plume.keyboard

import android.content.ClipData
import android.content.ClipDescription
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.PersistableBundle
import android.util.AtomicFile
import androidx.core.content.FileProvider
import com.prxshetty.plume.typing.TypingPreferences
import java.io.File
import java.io.InputStream
import java.security.MessageDigest
import java.util.concurrent.Executor
import java.util.concurrent.Executors
import org.json.JSONArray
import org.json.JSONObject

/** One copy Clipboard history keeps: its text, or an image copied into private storage. */
internal sealed interface CopiedItem {
    val copiedAt: Long
    val pinned: Boolean
    /** Identity for pin/delete and for a repeated copy moving to the top: its text, or its stored file's name. */
    val key: String
    fun withPinned(pinned: Boolean): CopiedItem
}

/** A text Settings › Clipboard keeps: what was copied, when Android says it was, and whether it is pinned. */
internal data class CopiedText(val text: String, override val copiedAt: Long, override val pinned: Boolean = false) : CopiedItem {
    override val key: String get() = "text:$text"
    override fun withPinned(pinned: Boolean): CopiedItem = copy(pinned = pinned)
}

/** An image Clipboard history keeps: the stored file's name (hash of its bytes, so a repeated copy is one entry),
 * its small thumbnail's name (empty when none could be made), and the clip's mime type. */
internal data class CopiedImage(val file: String, val thumb: String, val mime: String,
                                override val copiedAt: Long, override val pinned: Boolean = false) : CopiedItem {
    override val key: String get() = "image:$file"
    override fun withPinned(pinned: Boolean): CopiedItem = copy(pinned = pinned)
}

/** Clipboard history's rules, without Android: what is kept, in which order and for how long. */
internal object ClipboardRules {
    /** Unpinned copies kept, newest first; pinned ones have their own limit. */
    const val RECENT = 20
    const val PINNED = 20
    /** An unpinned copy goes an hour after it was copied, as Android 13's own clipboard and Gboard's history. */
    const val LIFETIME_MS = 60 * 60 * 1000L
    const val MAX_LENGTH = 100_000
    /** Largest image kept, in bytes; a bigger copy is skipped rather than stored whole. */
    const val MAX_IMAGE_BYTES = 15 * 1024 * 1024
    /** ClipDescription.EXTRA_IS_SENSITIVE from Android 13; password managers set the same key below it. */
    const val SENSITIVE = "android.content.extra.IS_SENSITIVE"
    /** On Hex's own copies (Home's Copy, the Quick Settings tile, Diagnostics), so a dictation never joins the history. */
    const val OWN = "com.prxshetty.plume.extra.OWN_COPY"

    /** Whether a text copy is kept: text only, never one marked sensitive or Hex's own, none copied while a password
     * field or a field that asks not to be learned from is open, and nothing blank or very long. */
    fun keeps(text: String?, isText: Boolean, sensitive: Boolean, own: Boolean, secureField: Boolean, noLearning: Boolean) =
        isText && !sensitive && !own && !secureField && !noLearning &&
            text != null && text.isNotBlank() && text.length <= MAX_LENGTH

    /** Whether an image copy is kept: the same exclusions as text, and an image mime type. */
    fun keepsImage(isImage: Boolean, sensitive: Boolean, own: Boolean, secureField: Boolean, noLearning: Boolean) =
        isImage && !sensitive && !own && !secureField && !noLearning

    /** A clip's description marks it sensitive: the Android 13 constant and the literal key password managers set below
     * it are the same key. [extra] reads one boolean of the description's extras. */
    fun sensitive(extra: (String) -> Boolean) = extra(SENSITIVE)
    /** A clip is one of Hex's own copies ([hexClip]). */
    fun own(extra: (String) -> Boolean) = extra(OWN)

    /** [item] copied at its own time: a copy kept already moves to the top and keeps its pin. */
    fun add(items: List<CopiedItem>, item: CopiedItem, maxItems: Int = RECENT): List<CopiedItem> {
        val pinned = items.any { it.key == item.key && it.pinned }
        return ordered(listOf(item.withPinned(pinned)) + items.filter { it.key != item.key }, maxItems)
    }
    fun add(items: List<CopiedItem>, text: String, at: Long, maxItems: Int = RECENT): List<CopiedItem> =
        add(items, CopiedText(text, at), maxItems)

    /** What is still kept at [now]: pinned first, then the newest, [maxItems] of each kind at most. An unpinned copy
     * older than [lifetimeMs] goes (never, when it is 0), and so does one dated after [now] by a clock set back,
     * rather than staying for longer than its time. */
    fun current(items: List<CopiedItem>, now: Long, lifetimeMs: Long = LIFETIME_MS, maxItems: Int = RECENT): List<CopiedItem> =
        ordered(items.filter {
            if (lifetimeMs <= 0) it.copiedAt <= now else it.pinned || now - it.copiedAt in 0 until lifetimeMs
        }, maxItems)

    /** When the next unpinned copy kept at [now] expires, or null when none will (nothing kept, every copy pinned,
     * or copies never expire): the keyboard sets its timer for that moment, and none at all when this is null. */
    fun nextExpiry(items: List<CopiedItem>, now: Long, lifetimeMs: Long = LIFETIME_MS, maxItems: Int = RECENT): Long? =
        if (lifetimeMs <= 0) null
        else current(items, now, lifetimeMs, maxItems).filter { !it.pinned }.minOfOrNull { it.copiedAt + lifetimeMs }

    private fun ordered(items: List<CopiedItem>, maxItems: Int = RECENT): List<CopiedItem> {
        val (pinned, recent) = items.partition { it.pinned }
        return pinned.sortedByDescending { it.copiedAt }.take(maxItems) + recent.sortedByDescending { it.copiedAt }.take(maxItems)
    }

    fun pin(items: List<CopiedItem>, item: CopiedItem, on: Boolean, maxItems: Int = RECENT) =
        ordered(items.map { if (it.key == item.key) it.withPinned(on) else it }, maxItems)
    fun delete(items: List<CopiedItem>, item: CopiedItem) = items.filter { it.key != item.key }
    /** Clear: every unpinned copy goes, pinned ones stay. */
    fun clear(items: List<CopiedItem>) = items.filter { it.pinned }

    /** How a kept text reads in the panel: its own lines, each trimmed, without the blank ones. */
    fun preview(text: String) = text.lines().map(String::trim).filter(String::isNotEmpty).joinToString("\n")
}

/** Whether Hex listens for copies at all: only while the lab is on. Off, the listener is never added and the
 * clipboard is never read, as before the lab existed; turning it off removes the listener and deletes every copy. */
internal class ClipboardKeeper(private val enabled: () -> Boolean, private val listen: (Boolean) -> Unit,
                               private val read: () -> Unit, private val forget: () -> Unit) {
    var listening = false
        private set
    /** The lab's setting, as Hex starts or as it changes. */
    fun sync() {
        val on = enabled()
        if (on == listening) return
        listening = on
        listen(on)
        if (!on) forget()
    }
    /** Android announced a copy, or the keyboard opened on one it may have missed. */
    fun copied() { if (listening && enabled()) read() }
    /** The keyboard is going away: the listener goes, what was kept stays. */
    fun stop() { if (listening) { listening = false; listen(false) } }
}

/** A copy Hex makes itself (a dictation, a diagnostics report), marked so Clipboard history never keeps it. */
internal fun hexClip(label: CharSequence, text: CharSequence): ClipData = ClipData.newPlainText(label, text).apply {
    description.extras = PersistableBundle().apply { putBoolean(ClipboardRules.OWN, true) }
}

/** Coalesces clipboard-history snapshots and full-wipe deletes onto one background thread so
 * `AtomicFile.finishWrite` (`fsync`) never blocks the IME main thread, and `deleteAll` always
 * orders after or supersedes any queued write. */
internal class ClipboardPersistence<T>(
    private val executor: Executor,
    private val write: (File, T) -> Unit,
    private val remove: (File) -> Unit = { AtomicFile(it).delete() },
) {
    private sealed interface Action<out T> {
        val file: File
        data class Write<T>(override val file: File, val snapshot: T) : Action<T>
        data class Delete(override val file: File) : Action<Nothing>
    }

    private val lock = Any()
    private var pending: Action<T>? = null
    private var running = false

    fun save(file: File, snapshot: T) = enqueue(Action.Write(file, snapshot))
    fun delete(file: File) = enqueue(Action.Delete(file))

    private fun enqueue(action: Action<T>) {
        val start: Boolean
        synchronized(lock) {
            pending = action
            start = !running
            if (start) running = true
        }
        if (start) executor.execute(::drain)
    }

    private fun drain() {
        try {
            while (true) {
                val next = synchronized(lock) {
                    val a = pending ?: run { running = false; return }
                    pending = null
                    a
                }
                runCatching {
                    when (next) {
                        is Action.Write -> write(next.file, next.snapshot)
                        is Action.Delete -> remove(next.file)
                    }
                }
            }
        } catch (t: Throwable) {
            synchronized(lock) { running = false }
            throw t
        }
    }
}

/** The kept copies on this phone: texts in one small file in noBackupFilesDir, which no backup and no transfer to a
 * new phone copies, and image bytes in a private folder beside it (read once per process, written asynchronously on
 * each change). Nothing leaves the phone except an image the person taps into a field or an Ask request. */
internal object ClipboardHistory {
    private const val FILE = "clipboard-history.json"
    /** Stored image bytes and their thumbnails, under filesDir (the app forbids backups, so neither backup nor
     * transfer copies them), where a FileProvider can hand one to an editor. */
    internal const val IMAGES_DIR_NAME = "clipboard-images"
    /** Longest edge of a kept image's thumbnail: the strip's chip shrinks it, the Clipboard page's grid cell
     * shows it near full size. */
    private const val THUMB_MAX_PX = 512
    private data class Snapshot(val seen: Long, val items: List<CopiedItem>)

    private var loaded: List<CopiedItem>? = null
    /** The newest copy already looked at: reopening the keyboard never brings back a deleted copy, and turning the lab
     * on keeps only what is copied after. */
    private var seen = 0L
    /** Bumped when everything is forgotten, so an image still being copied onto the one image thread is dropped. */
    private var generation = 0

    private val persistence = ClipboardPersistence<Snapshot>(
        executor = Executors.newSingleThreadExecutor { Thread(it, "Hex clipboard history").apply { isDaemon = true } },
        write = ::writeSnapshot,
    )
    /** Image captures and orphan sweeps, on one thread so a sweep never runs while a capture is writing. */
    private val images = Executors.newSingleThreadExecutor { Thread(it, "Hex clipboard images").apply { isDaemon = true } }

    /** Told after each change, so the keyboard sets its timer for the next expiry again. */
    @Volatile var changed: (() -> Unit)? = null

    private fun targetFile(context: Context) = File(context.applicationContext.noBackupFilesDir, FILE)
    private fun file(context: Context) = AtomicFile(targetFile(context))
    private fun imagesDir(context: Context) = File(context.applicationContext.filesDir, IMAGES_DIR_NAME).apply { mkdirs() }

    internal fun imageFile(context: Context, image: CopiedImage): File = File(imagesDir(context), image.file)
    internal fun imageThumbFile(context: Context, image: CopiedImage): File? =
        image.thumb.takeIf { it.isNotEmpty() }?.let { File(imagesDir(context), it) }
    /** A shareable address for a kept image, handed to editors with a read grant on commit. */
    internal fun imageUri(context: Context, image: CopiedImage): Uri? {
        val app = context.applicationContext
        return Uri.Builder().scheme("content")
            .authority(app.packageName + ".clipboard_content")
            .appendPath(image.file).build()
    }

    /** Settings › Clipboard's chosen cap and lifetime, read fresh so a change applies on the next look. */
    private fun limits(context: Context): Pair<Int, Long> {
        val prefs = TypingPreferences(context.applicationContext)
        return prefs.clipboardMaxItems.coerceAtLeast(1) to prefs.clipboardExpiryMs
    }

    /** Expired copies leave the file now, not when someone next looks; returns when the next one expires, if any. */
    @Synchronized fun purge(context: Context, now: Long = System.currentTimeMillis()): Long? {
        val (maxItems, lifetimeMs) = limits(context)
        return ClipboardRules.nextExpiry(items(context, now), now, lifetimeMs, maxItems)
    }

    @Synchronized fun items(context: Context, now: Long = System.currentTimeMillis()): List<CopiedItem> {
        val (maxItems, lifetimeMs) = limits(context)
        val all = loaded ?: read(context)
        val current = ClipboardRules.current(all, now, lifetimeMs, maxItems)
        val changed = loaded == null && current != all || loaded != null && current != loaded
        loaded = current
        if (changed) { write(context); sweepImages(context) }
        return current
    }

    /** The lab turned on: only copies made from now on are kept. */
    @Synchronized fun begin(context: Context) {
        items(context)
        seen = maxOf(seen, System.currentTimeMillis())
        write(context)
        changed?.invoke()
    }

    /** The primary clip changed, or the keyboard opened on one it may have missed. The clip itself is asked for only
     * once its description allows keeping it. An image's bytes are copied in the background (see [storeImage]);
     * a clip holding both keeps the image. */
    @Synchronized fun copied(context: Context, description: ClipDescription?, clip: () -> ClipData?,
                             secureField: Boolean, noLearning: Boolean, includeImages: Boolean = true) {
        description ?: return
        val at = description.timestamp.takeIf { it > 0 } ?: System.currentTimeMillis()
        val items = items(context)
        if (at <= seen) return
        seen = at
        val extras = description.extras
        val sensitive = ClipboardRules.sensitive { extras?.getBoolean(it) == true }
        val own = ClipboardRules.own { extras?.getBoolean(it) == true }
        val isText = description.hasMimeType("text/*")
        val isImage = description.hasMimeType("image/*")
        if (isImage && includeImages) {
            if (!ClipboardRules.keepsImage(true, sensitive, own, secureField, noLearning)) { write(context); return }
            val first = clip()?.takeIf { it.itemCount > 0 }?.getItemAt(0)
            if (first?.uri == null) { write(context); return }
            val types = (0 until description.mimeTypeCount).map { description.getMimeType(it) }
            val mime = types.firstOrNull { it.startsWith("image/") } ?: "image/png"
            enqueueImage(context, first.uri!!, mime, at)
            write(context)
            return
        }
        if (!ClipboardRules.keeps("-", isText, sensitive, own, secureField, noLearning)) { write(context); return }
        // The first item's own text only: coerceToText would open a content: address.
        val text = clip()?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.text?.toString()
        if (!ClipboardRules.keeps(text, isText, sensitive, own, secureField, noLearning)) { write(context); return }
        update(context, ClipboardRules.add(items, text!!, at, limits(context).first))
    }

    /** A newly saved screenshot enters by the same path as a copied image: its own bytes in private storage, capped
     * and hashed, with the save time as its copy time. Only Settings › Clipboard's screenshot switch calls this. */
    @Synchronized fun addScreenshot(context: Context, uri: Uri, mime: String, at: Long) =
        enqueueImage(context, uri, mime, at)

    /** Copies an image's bytes into private storage on the image thread: capped, named by their hash (so the same
     * picture copied twice is one entry), with a small thumbnail made beside it. A forgotten lab ([generation]
     * moved on) drops the capture instead of keeping it. */
    private fun enqueueImage(context: Context, uri: Uri, mime: String, at: Long) {
        val app = context.applicationContext
        val gen = generation
        images.execute { storeImage(app, uri, mime, at, gen) }
    }

    private fun storeImage(context: Context, uri: Uri, mime: String, at: Long, gen: Int) {
        val dir = imagesDir(context)
        val tmp = File(dir, ".incoming-$at-${System.nanoTime()}")
        val digest = MessageDigest.getInstance("SHA-256")
        var total = 0L
        val copied = runCatching {
            val input: InputStream? = context.contentResolver.openInputStream(uri)
            if (input == null) false else input.use { stream ->
                tmp.outputStream().use { out ->
                    val buffer = ByteArray(64 * 1024)
                    var reading = true
                    while (reading) {
                        val read = stream.read(buffer)
                        if (read < 0) reading = false
                        else {
                            total += read
                            if (total > ClipboardRules.MAX_IMAGE_BYTES) reading = false
                            else { digest.update(buffer, 0, read); out.write(buffer, 0, read) }
                        }
                    }
                }
                total in 1..ClipboardRules.MAX_IMAGE_BYTES.toLong()
            }
        }.getOrDefault(false)
        if (!copied) { tmp.delete(); sweepImages(context); return }
        val resolvedMimeEarly = mime.takeIf { it.startsWith("image/") }
            ?: uri.let { runCatching { context.contentResolver.getType(it) }.getOrNull() }?.takeIf { it.startsWith("image/") }
            ?: "image/png"
        val ext = android.webkit.MimeTypeMap.getSingleton().getExtensionFromMimeType(resolvedMimeEarly) ?: "bin"
        val name = digest.digest().joinToString("") { "%02x".format(it) } + "." + ext
        val stored = File(dir, name)
        if (stored.isFile) tmp.delete()
        else if (!tmp.renameTo(stored) && !stored.isFile) { tmp.delete(); sweepImages(context); return }
        val thumbTarget = File(dir, "$name.thumb.jpg")
        val thumb = if (thumbTarget.isFile || makeThumbnail(stored, thumbTarget)) thumbTarget.name else ""
        val resolvedMime = resolvedMimeEarly
        synchronized(this) {
            if (gen == generation) {
                update(context, ClipboardRules.add(items(context), CopiedImage(name, thumb, resolvedMime, at), limits(context).first))
                return
            }
        }
        sweepImages(context)
    }

    /** One small JPEG beside a stored image, for the strip's chip; false when the bytes won't decode as a picture. */
    private fun makeThumbnail(source: File, target: File): Boolean = runCatching {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(source.path, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return false
        var sample = 1
        val longest = maxOf(bounds.outWidth, bounds.outHeight)
        while (longest / sample > THUMB_MAX_PX) sample *= 2
        val decoded = BitmapFactory.decodeFile(source.path, BitmapFactory.Options().apply { inSampleSize = sample }) ?: return false
        val scaled = if (maxOf(decoded.width, decoded.height) > THUMB_MAX_PX) {
            val scale = THUMB_MAX_PX.toFloat() / maxOf(decoded.width, decoded.height)
            Bitmap.createScaledBitmap(decoded, (decoded.width * scale).toInt().coerceAtLeast(1),
                (decoded.height * scale).toInt().coerceAtLeast(1), true)
        } else decoded
        val tmp = File(target.parentFile, target.name + ".tmp-" + System.nanoTime())
        val made = runCatching { tmp.outputStream().use { scaled.compress(Bitmap.CompressFormat.JPEG, 82, it) } }.getOrDefault(false)
        if (scaled !== decoded) scaled.recycle()
        decoded.recycle()
        if (made && tmp.renameTo(target)) true else { tmp.delete(); false }
    }.getOrDefault(false)

    /** Queues removal of stored image files nothing kept refers to any more (expired, deleted, cleared or
     * forgotten), computed when the sweep runs so a capture queued ahead of it is already kept. */
    private fun sweepImages(context: Context) {
        val app = context.applicationContext
        images.execute {
            val keep = synchronized(this) {
                loaded.orEmpty().filterIsInstance<CopiedImage>()
                    .flatMap { listOf(it.file, it.thumb) }.filter { it.isNotEmpty() }.toSet()
            }
            File(app.filesDir, IMAGES_DIR_NAME).listFiles()?.forEach { if (it.name !in keep) it.delete() }
        }
    }

    /** Labs › Keyboard › Offer what I just copied: the newest copy already tapped, dismissed or typed past, in memory
     * only (a copy is offered for 2 minutes, so a restarted process at most offers it once more). */
    private var offered = 0L
    /** The copy the strip may offer now ([JustCopied.fresh]). */
    @Synchronized fun fresh(context: Context, now: Long = System.currentTimeMillis()): CopiedItem? =
        JustCopied.fresh(items(context, now), now, offered)
    /** The copy made at [copiedAt] was tapped, dismissed or typed past: it is never offered again. */
    @Synchronized fun offered(copiedAt: Long) { offered = maxOf(offered, copiedAt) }

    @Synchronized fun pin(context: Context, item: CopiedItem, on: Boolean) =
        update(context, ClipboardRules.pin(items(context), item, on, limits(context).first))
    /** Settings › Clipboard › Include images off: kept texts stay, kept images and their files go. */
    @Synchronized fun removeImages(context: Context) =
        update(context, items(context).filterIsInstance<CopiedText>())
    @Synchronized fun delete(context: Context, item: CopiedItem) = update(context, ClipboardRules.delete(items(context), item))
    @Synchronized fun clearUnpinned(context: Context) = update(context, ClipboardRules.clear(items(context)))
    /** The lab turned off: every copy goes, from memory and from the phone, image files included. */
    @Synchronized fun deleteAll(context: Context) {
        loaded = emptyList(); seen = 0L; offered = 0L; generation++
        persistence.delete(targetFile(context))
        sweepImages(context)
        changed?.invoke()
    }

    private fun update(context: Context, items: List<CopiedItem>) {
        val (maxItems, lifetimeMs) = limits(context)
        loaded = ClipboardRules.current(items, System.currentTimeMillis(), lifetimeMs, maxItems)
        write(context)
        sweepImages(context)
        changed?.invoke()
    }

    private fun read(context: Context): List<CopiedItem> = runCatching {
        val json = JSONObject(String(file(context).readFully()))
        seen = json.optLong("seen")
        val list = json.getJSONArray("items")
        List(list.length()) { i ->
            val entry = list.getJSONObject(i)
            val at = entry.getLong("at")
            val pinned = entry.optBoolean("pinned")
            if (entry.optString("kind", "text") == "image") {
                var stored = entry.optString("file")
                val thumb = entry.optString("thumb")
                val mime = entry.optString("mime", "image/png")
                // Images kept before stored files carried an extension: rename on load so resolver type
                // lookups (which key off the extension) work for them too. The items() write that follows
                // a changed load persists the new name.
                if (stored.isNotBlank() && '.' !in stored) {
                    val ext = android.webkit.MimeTypeMap.getSingleton().getExtensionFromMimeType(mime) ?: "bin"
                    val renamed = "$stored.$ext"
                    runCatching {
                        File(imagesDir(context), stored).renameTo(File(imagesDir(context), renamed))
                    }
                    if (File(imagesDir(context), renamed).isFile) stored = renamed
                }
                if (stored.isBlank() || !File(imagesDir(context), stored).isFile) null
                else CopiedImage(stored, thumb, mime, at, pinned)
            } else CopiedText(entry.getString("text"), at, pinned)
        }.filterNotNull()
    }.getOrDefault(emptyList())

    private fun write(context: Context) {
        persistence.save(targetFile(context), Snapshot(seen, loaded.orEmpty().toList()))
    }

    private fun writeSnapshot(target: File, snapshot: Snapshot) {
        val json = JSONObject().put("seen", snapshot.seen).put("items", JSONArray().apply {
            snapshot.items.forEach { item ->
                put(JSONObject().apply {
                    put("at", item.copiedAt).put("pinned", item.pinned)
                    when (item) {
                        is CopiedText -> put("kind", "text").put("text", item.text)
                        is CopiedImage -> put("kind", "image").put("file", item.file)
                            .put("thumb", item.thumb).put("mime", item.mime)
                    }
                })
            }
        })
        val bytes = json.toString().toByteArray()
        val f = AtomicFile(target)
        runCatching {
            val out = f.startWrite()
            try {
                out.write(bytes)
                f.finishWrite(out)
            } catch (t: Throwable) {
                f.failWrite(out)
                throw t
            }
        }
    }
}
