package com.mohamedsaad.eldeeb.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.View
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * Draws the page media sheet with the answers a real playlist would give it, so the row order,
 * the quality labels and the sizes can be looked at before they reach his phone.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "ar-rEG-w411dp-h891dp-xxhdpi")
class PageMediaSheetShotTest {

    private val out = File("build/screenshots").apply { mkdirs() }

    private val media = listOf(
        CaughtMedia(
            url = "https://cf.example.com/film/1xbet_city_1920x1080_mp4.mp4",
            kind = "mp4", host = "cf.example.com", isStream = false,
            name = "1xbet_city_1920x1080_mo.mp4", sizeBytes = 1_900_000, poster = null,
        ),
        CaughtMedia(
            url = "https://cf.example.com/film/master.m3u8?t=1",
            kind = "m3u8", host = "cf.example.com", isStream = true,
            name = "master.m3u8", sizeBytes = 0, poster = null,
        ),
        CaughtMedia(
            url = "https://cf.example.com/film/index-v1-a1.m3u8?t=2",
            kind = "m3u8", host = "cf.example.com", isStream = true,
            name = "index-v1-a1.m3u8", sizeBytes = 0, poster = null,
        ),
        CaughtMedia(
            url = "https://cf.example.com/film/index-v1-a1.m3u8?t=3",
            kind = "m3u8", host = "cf.example.com", isStream = true,
            name = "index-v1-a1.m3u8", sizeBytes = 0, poster = null,
        ),
        CaughtMedia(
            url = "https://cf.example.com/film/index-v1-a1.m3u8?t=4",
            kind = "m3u8", host = "cf.example.com", isStream = true,
            name = "index-v1-a1.m3u8", sizeBytes = 0, poster = null,
        ),
    )

    /** What the network would have said: a master with three renditions, and one plain stream. */
    private val fakeResolver = object : MediaSheetResolver {
        override fun stream(row: MediaRow): List<SheetRow>? = when {
            row.url.contains("master.m3u8") -> listOf(
                variant(row, "https://cf.example.com/film/1080/index.m3u8", "1080p", 5_200_000, 1_420_000_000, false),
                variant(row, "https://cf.example.com/film/720/index.m3u8", "720p", 2_400_000, 655_000_000, true),
                variant(row, "https://cf.example.com/film/480/index.m3u8", "480p", 1_100_000, 300_000_000, true),
            )
            row.url.contains("index-v1-a1") -> listOf(
                SheetRow(
                    url = row.url, title = row.title, kind = row.kind, isStream = true,
                    poster = row.poster, sizeBytes = 1_180_000_000, estimated = true,
                    quality = null, bitrateBps = 0, live = false,
                    duplicates = row.duplicates, pending = false, durationSeconds = 1120,
                ),
            )
            else -> null
        }

        override fun fileSize(row: MediaRow): Long = 1_900_000

        private fun variant(
            row: MediaRow,
            url: String,
            quality: String,
            bits: Long,
            bytes: Long,
            estimated: Boolean,
        ) = SheetRow(
            url = url, title = quality, kind = row.kind, isStream = true,
            poster = row.poster, sizeBytes = bytes, estimated = estimated,
            quality = quality, bitrateBps = bits, live = false,
            duplicates = row.duplicates, pending = false, durationSeconds = 5940,
        )
    }

    @Test
    fun pageMediaSheet() {
        val activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().get()
        activity.setContent {
            DeebTheme(mode = "dark") {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(MaterialTheme.colorScheme.surface),
                ) {
                    PageMediaContent(
                        media = media,
                        headersFor = { emptyMap() },
                        onPick = { _ -> },
                        resolver = fakeResolver,
                    )
                }
            }
        }
        repeat(10) { shadowOf(Looper.getMainLooper()).idle() }
        shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofSeconds(2))
        val view: View = activity.window.decorView
        view.measure(
            View.MeasureSpec.makeMeasureSpec(1233, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(2673, View.MeasureSpec.EXACTLY),
        )
        view.layout(0, 0, 1233, 2673)
        repeat(8) { shadowOf(Looper.getMainLooper()).idle() }
        val bitmap = Bitmap.createBitmap(1233, 2673, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(bitmap))
        File(out, "page-media-sheet.png").outputStream().use {
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
    }
}
