package com.nuvio.tv.ui.util

import android.content.Context
import android.content.res.Configuration
import android.content.res.Resources
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import java.util.Locale

/** Turn the whole feature off to show the original English text everywhere. */
internal const val APP_TEXT_TRANSLATIONS_ENABLED = true

/**
 * Translates a display-only English string at the moment it is shown.
 *
 * The text itself stays English in the code. English, an unknown text, or any failure returns
 * the original English (with [args] applied when values are passed).
 */
@Composable
fun uiText(text: String, vararg args: Any?): String {
    val context = LocalContext.current
    return appText(context, text, null, args, APP_TEXT_TRANSLATIONS_ENABLED)
}

/** [contextKey] picks a different translation when the same English needs a second meaning. */
@Composable
fun uiTextIn(contextKey: String, text: String, vararg args: Any?): String {
    val context = LocalContext.current
    return appText(context, text, contextKey, args, APP_TEXT_TRANSLATIONS_ENABLED)
}

/** Non-composable display text, for toasts and callbacks. */
fun uiText(context: Context, text: String, vararg args: Any?): String =
    appText(context, text, null, args, APP_TEXT_TRANSLATIONS_ENABLED)

/** Non-composable display text with a context key. */
fun uiTextIn(context: Context, contextKey: String?, text: String, vararg args: Any?): String =
    appText(context, text, contextKey, args, APP_TEXT_TRANSLATIONS_ENABLED)

/** The active app locale tag, for remember keys that must follow a language change. */
@Composable
fun appTextLocaleTag(): String = appLocaleTag(LocalContext.current)

private const val APP_LOCALE_PREFS = "app_locale"
private const val APP_LOCALE_TAG_KEY = "locale_tag"
private const val CONTEXT_KEY_SEPARATOR = "\u0000"

@Volatile
private var cachedResourcesTag: String? = null
@Volatile
private var cachedResources: Resources? = null

private fun appLocaleTag(context: Context): String =
    runCatching {
        context.getSharedPreferences(APP_LOCALE_PREFS, Context.MODE_PRIVATE)
            .getString(APP_LOCALE_TAG_KEY, null)
            .orEmpty()
    }.getOrDefault("")

private fun effectiveLocale(context: Context, tag: String): Locale =
    if (tag.isNotBlank()) {
        Locale.forLanguageTag(tag)
    } else {
        runCatching { context.resources.configuration.locales[0] }.getOrNull() ?: Locale.getDefault()
    }

private fun resourcesFor(context: Context, tag: String): Resources {
    if (tag.isBlank()) return context.resources
    cachedResourcesTag?.let { cachedTag ->
        if (cachedTag == tag) cachedResources?.let { return it }
    }
    val base = context.applicationContext ?: context
    val configuration = Configuration(base.resources.configuration)
    configuration.setLocale(Locale.forLanguageTag(tag))
    val localized = base.createConfigurationContext(configuration).resources
    cachedResourcesTag = tag
    cachedResources = localized
    return localized
}

private fun formatText(text: String, args: Array<out Any?>, locale: Locale): String {
    if (args.isEmpty()) return text
    return try {
        String.format(locale, text, *args)
    } catch (_: Throwable) {
        text
    }
}

internal fun appText(
    context: Context,
    text: String,
    contextKey: String? = null,
    args: Array<out Any?> = emptyArray(),
    enabled: Boolean = APP_TEXT_TRANSLATIONS_ENABLED,
): String {
    if (!enabled || text.isEmpty()) return formatText(text, args, Locale.getDefault())
    return try {
        val tag = appLocaleTag(context)
        val locale = effectiveLocale(context, tag)
        if (locale.language.equals("en", ignoreCase = true)) {
            return formatText(text, args, locale)
        }
        val resId = if (contextKey != null) {
            APP_TEXT_CONTEXT_IDS[contextKey]?.get(text) ?: APP_TEXT_IDS[text]
        } else {
            APP_TEXT_IDS[text]
        } ?: return formatText(text, args, locale)
        val template = resourcesFor(context, tag).getString(resId)
        formatText(template, args, locale)
    } catch (_: Throwable) {
        formatText(text, args, Locale.getDefault())
    }
}


