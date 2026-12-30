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
        // the process is going. The reason it went is written too: a crash with no trace is a
        // crash nobody can fix, and the log it lands in is the one he can send with one tap.
        Crash.install(this) { engine.flushActive() }
        // Unpacking the Python runtime takes a moment; doing it off the main thread keeps the
        // first screen responsive and means the first video link finds it ready.
        thread(name = "ytdlp-init", isDaemon = true) {
            // Android remembers how the previous runs ended, and the crashes that happened
            // before this build are the ones worth reading. Off the main thread: it touches
            // the disk, and the first screen does not wait for it.
            Crash.recordPreviousExits(this)
            // Load the filter lists here so the first page does not pay for it on the UI thread.
            runCatching { adBlock.size }
            media.init()
        }
    }
}
