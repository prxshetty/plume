package com.prxshetty.plume.ask

import android.net.Uri

/** One thing the result view can show. Images are groundwork for local reaction images; Ask only produces Text today. */
internal sealed interface AskResultItem {
    data class Text(val text: String) : AskResultItem
    data class Image(val uri: Uri, val label: String) : AskResultItem
}

internal val AskResultItem.text: String?
    get() = (this as? AskResultItem.Text)?.text
