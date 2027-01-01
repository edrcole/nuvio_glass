package com.nuvio.tv.link

import android.app.Activity
import android.text.InputType
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import com.nuvio.one.link.Field

/**
 * The text field that is open on the TV, filled in from the phone the way a keyboard does it. Only a search's text is
 * ever told to the phone: anything else could be a password or a key. Main thread.
 */
internal object RemoteTyping {
    /** A search page with a keyboard of its own, which has no text box to write in. */
    interface Page {
        val text: String
        fun type(text: String)
        fun done()
    }
    var page: Page? = null

    private class Open(val into: InputConnection, val info: EditorInfo) {
        val search: Boolean get() = info.imeOptions and EditorInfo.IME_MASK_ACTION == EditorInfo.IME_ACTION_SEARCH && !hidden
        val hidden: Boolean get() {
            val kind = info.inputType and InputType.TYPE_MASK_CLASS
            val variation = info.inputType and InputType.TYPE_MASK_VARIATION
            return kind == InputType.TYPE_CLASS_TEXT && variation in setOf(
                InputType.TYPE_TEXT_VARIATION_PASSWORD, InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD, InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD
            ) || kind == InputType.TYPE_CLASS_NUMBER && variation == InputType.TYPE_NUMBER_VARIATION_PASSWORD
        }
    }

    private fun open(activity: Activity): Open? {
        val view: View = WatchKeys.front(activity).findFocus() ?: return null
        if (!view.onCheckIsTextEditor()) return null
        val info = EditorInfo().apply { packageName = activity.packageName }
        return view.onCreateInputConnection(info)?.let { Open(it, info) }
    }

    fun field(activity: Activity): Field = runCatching {
        val o = open(activity) ?: return page?.let { Field(true, it.text, live = true) } ?: Field(false)
        Field(true, if (o.search) o.text() else "", live = o.search, hide = o.hidden)
    }.getOrDefault(Field(false))

    /** Whether the field that is open takes what was sent this way: only a search may arrive unsealed. */
    fun type(activity: Activity, text: String?, sealed: Boolean, done: Boolean): Boolean {
        val o = open(activity) ?: return page?.let {
            if (text != null) it.type(text)
            if (done) it.done()
            true
        } ?: false
        if (!sealed && !o.search) return false
        if (text != null) {
            val length = o.text().length
            o.into.beginBatchEdit()
            o.into.setSelection(0, length)
            o.into.commitText(text.take(2_000), 1)
            o.into.endBatchEdit()
        }
        if (done) {
            val action = o.info.imeOptions and EditorInfo.IME_MASK_ACTION
            o.into.performEditorAction(if (action == EditorInfo.IME_ACTION_UNSPECIFIED || action == EditorInfo.IME_ACTION_NONE) EditorInfo.IME_ACTION_DONE else action)
        }
        return true
    }

    private fun Open.text(): String =
        into.getTextBeforeCursor(4_000, 0)?.toString().orEmpty() + into.getSelectedText(0)?.toString().orEmpty() + into.getTextAfterCursor(4_000, 0)?.toString().orEmpty()
}
