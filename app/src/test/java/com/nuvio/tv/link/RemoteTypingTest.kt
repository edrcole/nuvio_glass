package com.nuvio.tv.link

import android.app.Application
import android.os.Looper
import android.text.InputType
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.LinearLayout
import androidx.activity.ComponentActivity
import com.nuvio.one.link.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** Typing on the TV from the phone, and what keeps passwords and PINs private on the way. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
class RemoteTypingTest {
    private val key = java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(ByteArray(32) { it.toByte() })
    private val activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible().windowFocusChanged(true).get()
    private var pressed = 0

    private fun box(kind: Int, action: Int, text: String = "") = EditText(activity).apply {
        inputType = kind
        imeOptions = action
        setText(text)
        setOnEditorActionListener { _, a, _ -> pressed = a; true }
        activity.setContentView(LinearLayout(activity).also { it.addView(this) })
        requestFocus()
        shadowOf(Looper.getMainLooper()).idle()
    }

    @Test fun `a search is shown on the phone and typed as it goes`() {
        val b = box(InputType.TYPE_CLASS_TEXT, EditorInfo.IME_ACTION_SEARCH, "har")
        assertEquals(Field(true, "har", live = true), RemoteTyping.field(activity))
        assertTrue(RemoteTyping.type(activity, "harbor", sealed = false, done = false))
        assertEquals("harbor", b.text.toString())
        assertEquals(0, pressed)
        RemoteTyping.type(activity, "", sealed = false, done = true)
        assertEquals("", b.text.toString())
        assertEquals(EditorInfo.IME_ACTION_SEARCH, pressed)
    }

    @Test fun `any other box keeps its text to itself and only takes sealed words`() {
        val b = box(InputType.TYPE_CLASS_TEXT, EditorInfo.IME_ACTION_DONE, "http://private")
        assertEquals(Field(true), RemoteTyping.field(activity))
        assertFalse(RemoteTyping.type(activity, "x", sealed = false, done = true))
        assertEquals("http://private", b.text.toString())
        assertTrue(RemoteTyping.type(activity, "new", sealed = true, done = true))
        assertEquals("new", b.text.toString())
        assertEquals(EditorInfo.IME_ACTION_DONE, pressed)
    }

    @Test fun `a password is one even with a search button`() {
        box(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD, EditorInfo.IME_ACTION_SEARCH, "secret")
        assertEquals(Field(true, hide = true), RemoteTyping.field(activity))
        activity.setContentView(LinearLayout(activity))
        assertEquals(Field(false), RemoteTyping.field(activity))
    }

    @Test fun `sealed words open once, with the right key only`() {
        val once = Keys.nonce()
        val sealed = Keys.seal(key, once, "1234 é")
        assertFalse(sealed.contains("1234"))
        assertEquals("1234 é", Keys.open(key, once, sealed))
        assertNull(Keys.open(key, Keys.nonce(), sealed))
        assertNull(Keys.open(key.reversed(), once, sealed))
        assertNull(Keys.open(key, once, "nonsense"))
        assertFalse(sealed == Keys.seal(key, once, "1234 é"))
    }

    @Test fun `the new messages arrive as they were sent`() {
        val item = Item("i1", "movie", "Night Ferry", done = .4f, left = 31, acts = listOf("play", "start"), sides = listOf(Side("Kings", "71")))
        listOf(
            Seek(5_000), GoLive, Browse("live", "all"), Do("", "save"), Type(sealed = "abc", done = true), About, WatchAs("2", "abc"),
            Can(listOf("movies"), listOf(Person("1", "Sam", pin = true)), "1", "n"),
            Page("movies", rows = listOf(Shelf("@resume", "lines", listOf(item))), loading = true),
            Field(true, "x", live = true), Details("p", "Story", listOf("Drama"), listOf(Fact("year", "2021")), listOf(item)), Pinned(false, 30)
        ).forEach { assertEquals(it, Wire.read(Wire.write(it))) }
        assertNull(Wire.read("{\"t\":\"something newer\"}"))
    }
}
