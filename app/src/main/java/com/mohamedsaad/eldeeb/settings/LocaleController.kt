package com.mohamedsaad.eldeeb.settings

import android.content.Context
import android.content.res.Configuration
import android.os.LocaleList
import java.util.Locale

/**
 * Which language the interface speaks.
 *
 * Arabic is the app's own language and stays the default; English is the second one, for
 * everyone outside the Arabic audience. The choice is either the phone's own language
 * ("system") or one of the two, picked in settings.
 *
 * This is deliberately not the per-app-locale API: that one only exists from Android 13, and
 * the app runs on Android 10 and up. Wrapping the base context works on every version the app
 * supports, and the switch recreates the screen so nothing is left in the old language.
 */
object LocaleController {

    const val SYSTEM = "system"
    const val ARABIC = "ar"
    const val ENGLISH = "en"

    private const val PREFS = "eldeeb_locale"
    private const val KEY = "language"

    fun current(context: Context): String =
        prefs(context).getString(KEY, SYSTEM) ?: SYSTEM

    fun set(context: Context, value: String) {
        com.mohamedsaad.eldeeb.ui.Strings.invalidate()
        prefs(context).edit().putString(KEY, value).apply()
    }

    /** The language actually in effect right now, after "system" is resolved. */
    fun resolved(context: Context): String = when (val chosen = current(context)) {
        ARABIC, ENGLISH -> chosen
        else -> systemLanguage(context)
    }

    fun isRightToLeft(context: Context): Boolean = resolved(context) == ARABIC

    /** A context that reads as the chosen language, for an activity to attach to. */
    fun wrap(base: Context): Context {
        val chosen = current(base)
        if (chosen != ARABIC && chosen != ENGLISH) return base
        val locale = Locale(chosen)
        Locale.setDefault(locale)
        val config = Configuration(base.resources.configuration).apply {
            setLocale(locale)
            setLayoutDirection(locale)
            setLocales(LocaleList(locale))
        }
        return base.createConfigurationContext(config)
    }

    /**
     * Applies a new choice to the screen that is already open. Recreating the activity is the
     * whole trick: it attaches to a context that reads the new language, so nothing has to be
     * restarted by hand and no screen is left half in the old one.
     */
    fun restart(context: Context) {
        activityOf(context)?.recreate()
    }

    private fun activityOf(context: Context): android.app.Activity? = when (context) {
        is android.app.Activity -> context
        is android.content.ContextWrapper -> activityOf(context.baseContext)
        else -> null
    }

    private fun systemLanguage(context: Context): String {
        val tag = context.resources.configuration.locales[0]?.language.orEmpty()
        return if (tag.startsWith("ar")) ARABIC else ENGLISH
    }

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}
