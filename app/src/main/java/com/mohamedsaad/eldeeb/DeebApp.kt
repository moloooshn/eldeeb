package com.mohamedsaad.eldeeb

import android.app.Application
import com.mohamedsaad.eldeeb.engine.DownloadEngine
import com.mohamedsaad.eldeeb.media.MediaResolver
import com.mohamedsaad.eldeeb.net.AdBlock
import com.mohamedsaad.eldeeb.settings.SettingsStore
import kotlin.concurrent.thread

class DeebApp : Application() {

    lateinit var settingsStore: SettingsStore
        private set

    lateinit var engine: DownloadEngine
        private set

    lateinit var media: MediaResolver
        private set

    val adBlock: AdBlock by lazy { AdBlock(this) }

    override fun onCreate() {
        super.onCreate()
        // The translation layer needs a context before any screen or notification asks it for
        // a word; this is the earliest one the app has.
        com.mohamedsaad.eldeeb.ui.Strings.init(this)
        settingsStore = SettingsStore(this)
        engine = DownloadEngine(this, settingsStore)
        media = MediaResolver(this)
        // A crash takes the process with it, and the download list lived in it. The rows are
        // written to disk on every poll already; this writes them once more, at the moment
        // the process is going, so even a crash nobody has reproduced leaves the list behind.
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            runCatching { engine.flushActive() }
            previous?.uncaughtException(thread, error)
        }
        // Unpacking the Python runtime takes a moment; doing it off the main thread keeps the
        // first screen responsive and means the first video link finds it ready.
        thread(name = "ytdlp-init", isDaemon = true) { media.init() }
    }
}
