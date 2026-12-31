package com.mohamedsaad.eldeeb.media

import com.mohamedsaad.eldeeb.R
import com.mohamedsaad.eldeeb.ui.Strings

import android.content.Context
import com.mohamedsaad.eldeeb.engine.DownloadEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * The one place a chosen row becomes downloads.
 *
 * It exists because of a real bug: the paste sheet knew a photo post is a gallery, and the
 * share sheet did not. Both called the engine, but only one of them looked at
 * [MediaChoice.gallery], so a post shared from TikTok saved its first picture and nothing else
 * (`ShareOverlay.kt` handed `choice.url` - which is the first image - straight to aria2).
 *
 * Keeping the decision here means a caller cannot forget the gallery: [plan] is the only way to
 * turn a choice into work, and it answers "gallery" for every row that carries one.
 */
object MediaStart {

    /** What a row turns into: one file, or a post's whole gallery. */
    sealed interface Plan {
        data class Direct(
            val url: String,
            val headers: Map<String, String>,
            val note: String,
            val name: String,
        ) : Plan

        data class Gallery(
            val urls: List<String>,
            val headers: Map<String, String>,
            val note: String,
            val base: String,
            val ext: String,
        ) : Plan
    }

    /** The line the queue shows under the row. It follows the row's own kind, not the site. */
    fun noteFor(kind: MediaChoice.Kind): String = when (kind) {
        MediaChoice.Kind.AUDIO -> Strings.get(R.string.media_audio_direct)
        MediaChoice.Kind.IMAGE -> Strings.get(R.string.media_photos_direct)
        MediaChoice.Kind.VIDEO -> Strings.get(R.string.media_video_direct)
    }

    /**
     * The decision, on its own, so a test can hold it still: a row with a gallery is a gallery,
     * every image of it, in the post's order.
     */
    fun plan(choice: MediaChoice, title: String?): Plan {
        val name = DownloadName.forChoice(title, choice.ext, choice.kind == MediaChoice.Kind.AUDIO)
        val note = noteFor(choice.kind)
        if (choice.gallery.isEmpty()) {
            return Plan.Direct(url = choice.url, headers = choice.headers, note = note, name = name)
        }
        val base = name.substringBeforeLast('.').ifBlank { "صور" }
        return Plan.Gallery(
            urls = choice.gallery,
            headers = choice.headers,
            note = note,
            base = base,
            ext = choice.ext,
        )
    }

    /**
     * Runs the plan. Success carries a warning only when part of a gallery could not be saved;
     * a plain success is `null`, and a failure is the reason nothing was queued.
     */
    suspend fun start(
        context: Context,
        engine: DownloadEngine,
        choice: MediaChoice,
        title: String?,
        onProgress: (done: Int, total: Int) -> Unit = { _, _ -> },
    ): Result<String?> = when (val plan = plan(choice, title)) {
        is Plan.Direct -> engine.addDirect(plan.url, plan.headers, plan.note, plan.name).map { null }

        is Plan.Gallery -> {
            val outcome = runCatching {
                withContext(Dispatchers.IO) {
                    GalleryDownloader.download(
                        context = context.applicationContext,
                        engine = engine,
                        urls = plan.urls,
                        headers = plan.headers,
                        base = plan.base,
                        ext = plan.ext,
                        onProgress = onProgress,
                    )
                }
            }
            outcome.fold(
                onSuccess = { saved ->
                    Result.success(
                        if (saved.saved == plan.urls.size) {
                            null
                        } else {
                            Strings.get(R.string.media_saved_of, saved.saved, plan.urls.size) +
                                (saved.failed.firstOrNull()?.let { " · " + it } ?: "")
                        },
                    )
                },
                onFailure = { Result.failure(it) },
            )
        }
    }
}
