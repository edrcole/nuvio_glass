package com.nuvio.tv.ui.util

import android.app.Application
import android.content.Context
import android.content.res.Configuration
import android.content.res.Resources
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.util.Locale

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
class AppTextTest {
    private val context: Context get() = RuntimeEnvironment.getApplication()

    private fun setLocale(tag: String) {
        context.getSharedPreferences("app_locale", Context.MODE_PRIVATE)
            .edit().putString("locale_tag", tag).commit()
    }

    private fun localizedResources(tag: String): Resources {
        val config = Configuration(context.resources.configuration)
        config.setLocale(Locale.forLanguageTag(tag))
        return context.createConfigurationContext(config).resources
    }

    private fun isNewEntry(resId: Int): Boolean =
        runCatching { context.resources.getResourceEntryName(resId).startsWith("app_text_") }.getOrDefault(false)

    @Before
    fun setUp() {
        setLocale("")
    }

    @After
    fun tearDown() {
        setLocale("")
    }

    @Test
    fun englishReturnsTheSameText() {
        assertTrue(APP_TEXT_TRANSLATIONS_ENABLED)
        val entry = APP_TEXT_IDS.entries.first { it.key.any(Char::isLetter) }
        assertEquals(entry.key, appText(context, entry.key))
        setLocale("en")
        assertEquals(entry.key, appText(context, entry.key))
    }

    @Test
    fun missingTranslationReturnsEnglish() {
        val entry = APP_TEXT_IDS.entries.first { isNewEntry(it.value) && it.key.any(Char::isLetter) }
        setLocale("ja")
        assertEquals(entry.key, appText(context, entry.key))
        setLocale("es")
        assertEquals("Unknown English text 7", appText(context, "Unknown English text %1\$d", args = arrayOf(7)))
    }

    @Test
    fun placeholdersAreApplied() {
        setLocale("es")
        val es = localizedResources("es")
        val entry = APP_TEXT_IDS.entries.firstOrNull { (key, id) ->
            isNewEntry(id) &&
                Regex("%1\\\$[sd]").find(key) != null &&
                Regex("%%|%(?:\\d+\\\$)?[A-Za-z]").findAll(key).count() == 1
        } ?: APP_TEXT_IDS.entries.first { (key, _) -> key.contains("%1\$") }
        val isInt = entry.key.contains("%1\$d")
        val arg: Any = if (isInt) 7 else "7"
        val expected = String.format(Locale.forLanguageTag("es"), es.getString(entry.value), arg)
        assertEquals(expected, appText(context, entry.key, args = arrayOf(arg)))
        assertTrue(appText(context, entry.key, args = arrayOf(arg)).contains("7"))
    }

    @Test
    fun offSwitchReturnsEnglish() {
        setLocale("es")
        val es = localizedResources("es")
        val entry = APP_TEXT_IDS.entries.first { (key, id) ->
            isNewEntry(id) && !key.contains("%") && es.getString(id) != key
        }
        assertNotEquals(entry.key, appText(context, entry.key))
        assertEquals(entry.key, appText(context, entry.key, enabled = false))
    }

    @Test
    fun everyTableEntryMatchesEnglishResource() {
        val en = localizedResources("en")
        val bad = APP_TEXT_IDS.mapNotNull { (key, id) ->
            val actual = runCatching { en.getString(id) }.getOrNull()
            if (actual == key) null else "$key -> $actual"
        }
        assertTrue("English resource mismatches (${bad.size}): ${bad.take(30)}", bad.isEmpty())
    }

    @Test
    fun localePreferenceChangesTranslation() {
        val es = localizedResources("es")
        val fr = localizedResources("fr")
        val entry = APP_TEXT_IDS.entries.firstOrNull { (key, id) ->
            !key.contains("%") && es.getString(id) != key && fr.getString(id) != key && es.getString(id) != fr.getString(id)
        }
        assertTrue("expected a translated table entry", entry != null)
        setLocale("es")
        val spanish = appText(context, entry!!.key)
        setLocale("fr")
        val french = appText(context, entry.key)
        assertEquals(es.getString(entry.value), spanish)
        assertEquals(fr.getString(entry.value), french)
        assertNotEquals(spanish, french)
    }
}
