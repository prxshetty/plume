package com.prxshetty.plume.ask

import android.content.Context
import android.net.Uri
import java.io.File

/** Groundwork for reaction images: a private, offline index of the person's own pictures. Filenames provide tags
 * until AI tagging is added, so the index shape (file + tags) stays the same later. */
internal data class ReactionImage(val uri: Uri, val tags: Set<String>, val label: String)

internal object ReactionLibrary {
    private const val DIRECTORY = "reactions"
    private val TYPES = setOf("png", "jpg", "jpeg", "webp")

    fun directory(context: Context): File = File(context.noBackupFilesDir, DIRECTORY).apply { mkdirs() }

    fun index(context: Context): List<ReactionImage> = directory(context).listFiles().orEmpty()
        .filter { it.isFile && it.extension.lowercase() in TYPES }
        .map { ReactionImage(Uri.fromFile(it), tags(it.nameWithoutExtension), it.nameWithoutExtension) }

    /** Words from a model-supplied tag or query, matched against the filename tags. */
    fun search(context: Context, query: String): List<ReactionImage> {
        val words = words(query)
        if (words.isEmpty()) return emptyList()
        return index(context).filter { image -> words.any { word -> image.tags.any { it.contains(word) } } }.take(20)
    }

    private fun tags(name: String): Set<String> = words(name).toSet()
    private fun words(value: String): List<String> = value.lowercase()
        .replace(Regex("[^a-z0-9]+"), " ").split(' ').filter { it.length > 1 }
}
