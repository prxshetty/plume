package com.prxshetty.plume.keyboard

import android.content.Context
import android.graphics.BitmapFactory
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.text.InputType
import android.util.TypedValue
import android.view.Gravity
import android.widget.Button
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.FileProvider
import com.prxshetty.plume.R
import com.prxshetty.plume.ask.ScreenReader
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.concurrent.Executors
import org.json.JSONObject

/** Tenor search inside the IME. Screen text is used only to prefill a local query; only the chosen
 * query is sent to Tenor. The original screen snapshot is never uploaded by this feature. */
internal class GifSearchPage(
    private val context: Context,
    private val ime: HexKeyboard,
    private val paints: KeyPaints,
) {
    private val worker = Executors.newSingleThreadExecutor { Thread(it, "Plume GIF search") }
    private val main = android.os.Handler(android.os.Looper.getMainLooper())
    private lateinit var body: LinearLayout
    private lateinit var query: EditText
    private lateinit var status: TextView
    private lateinit var results: LinearLayout

    private fun dp(n: Int) = (n * context.resources.displayMetrics.density).toInt()
    private fun text(value: String, size: Float = 14f) = TextView(context).apply {
        this.text = value
        setTextColor(paints.ink)
        setTextSize(TypedValue.COMPLEX_UNIT_DIP, size)
        setPadding(dp(16), dp(8), dp(16), dp(8))
    }

    fun show(target: LinearLayout) {
        body = target
        body.removeAllViews()
        val key = ime.ask.tenorKey
        if (key.isBlank()) {
            body.addView(text(context.getString(R.string.gif_needs_key)))
            body.addView(Button(context).apply {
                setText(R.string.gif_open_settings)
                setOnClickListener { ime.openAskSettings() }
            })
            return
        }
        query = EditText(context).apply {
            hint = context.getString(R.string.gif_search_hint)
            setSingleLine(true)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            setTextColor(paints.ink)
            setHintTextColor(paints.quiet)
            setPadding(dp(14), dp(10), dp(14), dp(10))
            background = GradientDrawable().apply {
                cornerRadius = dp(12).toFloat()
                setColor(paints.key)
            }
        }
        status = text(context.getString(R.string.gif_context_loading))
        results = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        body.addView(query, LinearLayout.LayoutParams(-1, dp(48)).apply {
            setMargins(dp(12), dp(12), dp(12), dp(6))
        })
        body.addView(Button(context).apply {
            setText(R.string.gif_search_action)
            setOnClickListener { search(query.text.toString().trim()) }
        }, LinearLayout.LayoutParams(-1, dp(46)).apply {
            setMargins(dp(12), dp(4), dp(12), dp(4))
        })
        body.addView(status)
        body.addView(results)
        ime.gifContext { suggestion ->
            if (query.text.isNullOrBlank() && suggestion.isNotBlank()) {
                query.setText(suggestion)
                query.setSelection(query.text.length)
                status.text = context.getString(R.string.gif_context_ready)
            } else status.text = context.getString(R.string.gif_enter_search)
        }
    }

    private fun search(term: String) {
        if (term.isBlank()) {
            status.text = context.getString(R.string.gif_enter_search)
            return
        }
        val key = ime.ask.tenorKey
        status.text = context.getString(R.string.gif_searching)
        results.removeAllViews()
        worker.execute {
            val found = runCatching {
                val q = URLEncoder.encode(term, "UTF-8")
                val k = URLEncoder.encode(key, "UTF-8")
                val endpoint = URL("https://tenor.googleapis.com/v2/search?q=$q&key=$k&client_key=plume_android&limit=12&media_filter=tinygif,gif")
                val connection = endpoint.openConnection() as HttpURLConnection
                connection.connectTimeout = 12_000
                connection.readTimeout = 15_000
                connection.setRequestProperty("Accept", "application/json")
                try {
                    val response = connection.inputStream.bufferedReader().use { it.readText() }
                    val data = JSONObject(response).optJSONArray("results") ?: org.json.JSONArray()
                    (0 until data.length()).mapNotNull { i ->
                        val item = data.optJSONObject(i) ?: return@mapNotNull null
                        val formats = item.optJSONObject("media_formats") ?: return@mapNotNull null
                        val full = formats.optJSONObject("gif")?.optString("url").orEmpty()
                        val preview = formats.optJSONObject("tinygif")?.optString("url").orEmpty()
                        if (full.isBlank()) null else GifResult(full, preview.ifBlank { full },
                            item.optString("content_description").ifBlank { term })
                    }
                } finally { connection.disconnect() }
            }
            main.post {
                if (!::status.isInitialized || !::results.isInitialized) return@post
                if (found.isFailure) {
                    status.text = context.getString(R.string.gif_search_failed)
                    return@post
                }
                val items = found.getOrThrow()
                status.text = if (items.isEmpty()) context.getString(R.string.gif_no_results)
                    else context.getString(R.string.gif_results, items.size)
                items.forEach { item -> addResult(item) }
            }
        }
    }

    private fun addResult(item: GifResult) {
        val row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(12), dp(6), dp(12), dp(6))
            background = GradientDrawable().apply {
                cornerRadius = dp(10).toFloat()
                setColor(paints.key)
            }
        }
        val preview = ImageView(context).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            contentDescription = item.description
            layoutParams = LinearLayout.LayoutParams(dp(104), dp(76))
        }
        row.addView(preview)
        row.addView(text(item.description, 13f), LinearLayout.LayoutParams(0, -2, 1f))
        row.setOnClickListener { ime.insertGif(item.url) }
        results.addView(row, LinearLayout.LayoutParams(-1, dp(88)).apply {
            setMargins(dp(10), dp(4), dp(10), dp(4))
        })
        worker.execute {
            val bitmap = runCatching {
                (URL(item.preview).openConnection() as HttpURLConnection).run {
                    connectTimeout = 10_000; readTimeout = 12_000
                    try { inputStream.use(BitmapFactory::decodeStream) } finally { disconnect() }
                }
            }.getOrNull()
            if (bitmap != null) main.post { preview.setImageBitmap(bitmap) }
        }
    }

    private data class GifResult(val url: String, val preview: String, val description: String)
}
