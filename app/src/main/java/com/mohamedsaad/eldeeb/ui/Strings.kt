package com.mohamedsaad.eldeeb.ui

import android.content.Context
import androidx.annotation.StringRes

/**
 * The translation layer's front door for code that has no context of its own.
 *
 * Numbers, sizes and speeds are built deep in the engine and the sheets, where there is no
 * activity to ask. They come through here instead, so the unit is a resource - «ميجا» in
 * Arabic, «MB» in English - and not a word compiled into the app.
 */
object Strings {

    @Volatile
    private var app: Context? = null

    /** The application context re-read as the chosen language; dropped when the choice moves. */
    @Volatile
    private var localized: Context? = null

    fun init(context: Context) {
        app = context.applicationContext
        localized = null
    }

    /**
     * Called when the language changes. The application context keeps the configuration it was
     * created with - wrapping it once and caching it would have kept every number and message
     * in the language the app started in, long after the switch.
     */
    fun invalidate() {
        localized = null
    }

    fun get(@StringRes id: Int, vararg args: Any): String {
        val context = context()
        return if (args.isEmpty()) context.getString(id) else context.getString(id, *args)
    }

    private fun context(): Context {
        localized?.let { return it }
        val base = app ?: error("Strings.init was never called")
        val wrapped = com.mohamedsaad.eldeeb.settings.LocaleController.wrap(base)
        localized = wrapped
        return wrapped
    }
}
