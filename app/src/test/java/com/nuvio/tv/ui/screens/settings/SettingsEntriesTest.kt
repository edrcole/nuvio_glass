package com.nuvio.tv.ui.screens.settings

import android.content.Context
import com.nuvio.tv.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File

/** The search in Settings goes by a list, so a setting that is added to a page has to be added there too. */
@RunWith(RobolectricTestRunner::class)
@Config(application = android.app.Application::class, sdk = [34])
class SettingsEntriesTest {
    private val context: Context = RuntimeEnvironment.getApplication()

    private fun text(of: Any?): String? = when (of) {
        is Int -> context.getString(of)
        is String -> of
        else -> null
    }

    /** Not settings of the Settings page: parts of a form, of an editor, or of screens the page doesn't open. */
    private val leftOut = setOf(
        "BackupOrderSettings.kt", "EssentialPlaybackSettingsContent.kt", "DebugSettingsScreen.kt", "SettingsScreen.kt",
        "SettingsHostRows.kt", "SettingsPickerDialogs.kt", "SettingsSectionComponents.kt", "SettingsDesignSystem.kt", "SettingsValueRows.kt"
    )
    private val notSettings = setOf("Live TV Is Turned Off", "Advanced provider settings", "Find on network", "Set up from phone", "Use TLS", "Sheen")

    @Test fun everySettingCanBeFound() {
        val listed = settingsEntries.mapNotNull { text(it.title) }.toSet()
        val row = Regex("\\b(?:SettingsToggleRow|SettingsActionRow|SettingsChoiceRow|LiveToggleRow|LiveActionRow|OptionRow|SliderSettingsItem|SubtitleColorSwatchRow)\\(\\s*(?:title\\s*=\\s*|label\\s*=\\s*)?(?:(?:stringResource|context\\.getString)\\(R\\.string\\.(\\w+)\\)|\"([^\"$]+)\")")
        val files = File("src/main/java/com/nuvio/tv/ui/screens/settings").listFiles { f -> f.extension == "kt" && f.name !in leftOut && !f.name.endsWith("Dialog.kt") }!!
        var seen = 0
        val missing = files.sortedBy { it.name }.flatMap { f ->
            row.findAll(f.readText()).mapNotNull { m ->
                val (res, plain) = m.destructured
                val title = if (res.isEmpty()) plain else context.getString(R.string::class.java.getField(res).getInt(null))
                seen++
                if (title in listed || title in notSettings) null else "${f.name}: $title"
            }.toList()
        }.distinct()
        assertTrue("only $seen settings read", seen > 300)
        assertEquals("Add these to SettingsEntries.kt", emptyList<String>(), missing)
    }

    @Test fun aSettingInsideAnotherOneLeadsToOneThatIsListed() {
        val titles = settingsEntries.groupBy { it.page }.mapValues { (_, l) -> l.mapNotNull { text(it.title) }.toSet() + l.mapNotNull { text(it.section) } }
        val lost = settingsEntries.filter { it.within != null && text(it.within) !in titles.getValue(it.page) }.map { text(it.title) }
        assertEquals(emptyList<String?>(), lost)
    }

    @Test fun nothingIsListedTwice() {
        val twice = settingsEntries.groupBy { Triple(it.page, text(it.section), text(it.title)) }.filter { it.value.size > 1 }.keys
        assertEquals(emptySet<Any>(), twice)
    }
}
