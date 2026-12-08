package com.prxshetty.plume.ask

import android.content.Context
import com.prxshetty.plume.R

/** The stable failure codes turned into words for the strip and the result page. */
internal fun askFailure(context: Context, reason: String): String = context.getString(when {
    reason == "unauthorized" -> R.string.ask_failed_unauthorized
    reason == "rate" -> R.string.ask_failed_rate
    reason == "not-found" -> R.string.ask_failed_not_found
    reason == "empty" -> R.string.ask_failed_empty
    reason == "bad-url" -> R.string.ask_failed_bad_url
    reason == "bad-answer" -> R.string.ask_failed_bad_answer
    reason == "no-field" -> R.string.ask_failed_no_field
    reason == "empty-field" -> R.string.ask_failed_empty_field
    reason == "needs-context" -> R.string.ask_failed_needs_context
    reason == "picture" -> R.string.ask_failed_picture
    reason == "changed" -> R.string.ask_changed
    reason == "secure" -> R.string.ask_failed_secure
    reason == "cleartext" -> R.string.ask_failed_cleartext
    reason.startsWith("http-") -> R.string.ask_failed_http
    else -> R.string.ask_failed_unreachable
})
