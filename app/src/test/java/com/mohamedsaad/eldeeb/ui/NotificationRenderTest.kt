package com.mohamedsaad.eldeeb.ui

import android.app.Notification
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.RectF
import android.view.View
import android.widget.FrameLayout
import android.widget.RemoteViews
import androidx.compose.ui.graphics.toArgb
import com.mohamedsaad.eldeeb.R
import com.mohamedsaad.eldeeb.engine.DownloadItem
import com.mohamedsaad.eldeeb.engine.EngineState
import com.mohamedsaad.eldeeb.service.DownloadNotifier
import com.mohamedsaad.eldeeb.service.DownloadService
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * Draws the real download notification - the same RemoteViews the service posts - on a light
 * shade and on a dark one, and checks the numbers and the text are the real ones.
 *
 * The card behind the content is the shade's, not ours: the layout paints no background, so the
 * only thing this harness adds is the card and the header row (app name and time), which the
 * phone draws itself.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "ar-rEG-ldrtl-w411dp-h891dp-xxhdpi")
class NotificationRenderTest {

    private val out = File("build/screenshots").apply { mkdirs() }

    /** The download Mo's screenshot showed: the real release size, a fifth of the way in. */
    private val running = EngineState(
        running = true,
        aria2Version = "1.36.0",
        items = listOf(
            DownloadItem(
                gid = "a1",
                name = "al-deeb-0.17.2.apk",
                totalBytes = 45_336_937,
                doneBytes = 9_332_326,
                speedBps = 253_000,
                status = DownloadItem.Status.ACTIVE,
                connections = 16,
                sources = 1,
                dir = "/storage/emulated/0/Android/data/com.mohamedsaad.eldeeb.app/files/downloads",
                error = null,
                isTorrent = false,
                isSingleServer = true,
                seeders = 0,
            ),
        ),
        totalSpeed = 253_000,
    )

    private fun service() = Robolectric.buildService(DownloadService::class.java).create().get()

    // ---------------------------------------------------------------- the two shapes

    private fun build(dark: Boolean): Pair<RemoteViews, RemoteViews> {
        val context = service()
        DownloadNotifier.build(context, running)
        val collapsed = DownloadNotifier.lastCollapsed
        val expanded = DownloadNotifier.lastExpanded
        assertNotNull("collapsed view", collapsed)
        assertNotNull("expanded view", expanded)
        return collapsed!! to expanded!!
    }

    @Test
    @Config(qualifiers = "ar-rEG-ldrtl-w411dp-h891dp-notnight-xxhdpi")
    fun lightShade() {
        val (collapsed, expanded) = build(dark = false)
        render("notif-light-collapsed", collapsed, dark = false)
        render("notif-light-expanded", expanded, dark = false)
    }

    @Test
    @Config(qualifiers = "ar-rEG-ldrtl-w411dp-h891dp-night-xxhdpi")
    fun darkShade() {
        val (collapsed, expanded) = build(dark = true)
        render("notif-dark-collapsed", collapsed, dark = true)
        render("notif-dark-expanded", expanded, dark = true)
    }

    /**
     * The card, the header and the content, drawn the way the shade stacks them: the card is
     * the phone's, the header row (wolf, app name, time) is the phone's, and the content in
     * between is the RemoteViews the service posts.
     */
    private fun render(name: String, views: RemoteViews, dark: Boolean) {
        val context = service()
        val density = context.resources.displayMetrics.density
        fun dp(value: Int) = value * density

        val widthPx = dp(380).toInt()
        val inset = dp(8)
        val cardWidth = widthPx - inset * 2
        val headerHeight = dp(44)
        val bottomPad = dp(10)

        val parent = FrameLayout(context)
        val content: View = views.apply(context, parent)
        val widthSpec = View.MeasureSpec.makeMeasureSpec(cardWidth.toInt(), View.MeasureSpec.EXACTLY)
        val heightSpec = View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        content.measure(widthSpec, heightSpec)
        content.layout(0, 0, content.measuredWidth, content.measuredHeight)

        val cardHeight = headerHeight + content.measuredHeight + bottomPad
        val bmp = Bitmap.createBitmap(widthPx, cardHeight.toInt(), Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        // The shade behind the card.
        canvas.drawColor(if (dark) 0xFF0E0E10.toInt() else 0xFFF1F3F6.toInt())

        val card = RectF(inset, inset / 2, (inset + cardWidth).toFloat(), (cardHeight - inset / 2).toFloat())
        val cardPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = DownloadNotifier.cardColor(dark)
        }
        canvas.drawRoundRect(card, dp(24), dp(24), cardPaint)

        // The header row the phone draws: the small icon, the app name, the time.
        val headerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = dp(13)
            color = if (dark) 0xFFB9C4D2.toInt() else 0xFF3F4A5A.toInt()
            textAlign = Paint.Align.RIGHT
        }
        val timePaint = Paint(headerPaint).apply { textAlign = Paint.Align.LEFT; textSize = dp(12) }
        val headerTop = inset / 2 + dp(16)

        val smallIcon = BitmapFactory.decodeResource(context.resources, R.drawable.ic_stat_fox_head)
        if (smallIcon != null) {
            val iconPaint = Paint(Paint.ANTI_ALIAS_FLAG)
            // The status-bar icon is white; on a light card the phone tints it dark.
            if (!dark) iconPaint.colorFilter = PorterDuffColorFilter(0xFF3F4A5A.toInt(), PorterDuff.Mode.SRC_IN)
            val size = dp(18).toInt()
            val right = card.right - dp(16)
            canvas.drawBitmap(
                smallIcon,
                null,
                RectF(right - size, headerTop - dp(6), right, headerTop - dp(6) + size),
                iconPaint,
            )
            headerPaint.textAlign = Paint.Align.RIGHT
            canvas.drawText(context.getString(R.string.app_name), right - size - dp(8), headerTop, headerPaint)
        }
        val now = if (context.resources.configuration.locales[0].language == "ar") "الآن" else "now"
        canvas.drawText(now, card.left + dp(16), headerTop, timePaint)

        canvas.save()
        canvas.translate(inset, inset / 2 + headerHeight)
        content.draw(canvas)
        canvas.restore()

        File(out, "$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    // ---------------------------------------------------------------- what it says

    @Test
    @Config(qualifiers = "en-rUS-w411dp-h891dp-notnight-xxhdpi")
    fun englishShade() {
        // The second language: the same card, read left to right, with English words.
        val (collapsed, expanded) = build(dark = false)
        render("notif-en-collapsed", collapsed, dark = false)
        render("notif-en-expanded", expanded, dark = false)
    }

    @Test
    @Config(qualifiers = "ar-rEG-ldrtl-w411dp-h891dp-notnight-xxhdpi")
    fun theNumbersAreAria2sOwn() {
        val context = service()
        val notification = DownloadNotifier.build(context, running)

        val title = notification.extras.getCharSequence(Notification.EXTRA_TITLE).toString()
        assertTrue("the name is the title", title.contains("al-deeb-0.17.2.apk"))

        val text = plain(notification.extras.getCharSequence(Notification.EXTRA_TEXT).toString())
        // 9_332_326 / 45_336_937 in the app's own formatting: the unit once, at the end.
        assertTrue("size done and total: $text", text.contains("8.9 من 43.2 ميجا"))
        assertTrue("percentage: $text", text.contains("20%"))

        // The bar is the same number the text says, on the 0..1000 scale.
        assertEquals(1000, notification.extras.getInt(Notification.EXTRA_PROGRESS_MAX))
        assertEquals(205, notification.extras.getInt(Notification.EXTRA_PROGRESS))

        // Pause and cancel are real actions on the notification, not just drawn text.
        assertEquals(2, notification.actions.size)

        // Ongoing while a download runs: it cannot be swiped away mid-download.
        assertTrue(
            "ongoing while running",
            notification.flags and Notification.FLAG_ONGOING_EVENT != 0,
        )
        assertNotNull("collapsed layout", DownloadNotifier.lastCollapsed)
        assertNotNull("expanded layout", DownloadNotifier.lastExpanded)
    }

    @Test
    fun finishedNotificationCanBeSwipedAway() {
        val context = service()
        val notification = DownloadNotifier.build(context, EngineState())
        assertTrue(
            "not ongoing once the work is done",
            notification.flags and Notification.FLAG_ONGOING_EVENT == 0,
        )
        assertTrue(
            "dismissible once the work is done",
            notification.flags and Notification.FLAG_AUTO_CANCEL != 0,
        )
        assertNull("no download, no custom card", DownloadNotifier.lastExpanded)
    }

    @Test
    fun sizeLinePutsTheUnitOnce() {
        // The digits carry bidi isolates so Arabic cannot reorder them; compare the words.
        assertEquals("8.9 من 43.2 ميجا", plain(DownloadNotifier.sizeLine(9_332_326, 45_336_937)))
        // A download that has not passed a whole megabyte keeps its own unit.
        assertEquals("940 كيلو من 43.2 ميجا", plain(DownloadNotifier.sizeLine(962_560, 45_336_937)))
        // No total yet: just what is on disk.
        assertEquals("1.0 ميجا", plain(DownloadNotifier.sizeLine(1_048_576, 0)))
    }

    @Test
    @Config(qualifiers = "ar-rEG-ldrtl-w411dp-h891dp-notnight-xxhdpi")
    fun textBeatsTheCardItSitsOn() {
        // The layout paints no background, so every colour has to read on the shade's own card.
        for (dark in listOf(false, true)) {
            val card = DownloadNotifier.cardColor(dark)
            assertTrue("card is opaque", DownloadNotifier.isOpaque(card))
            assertTrue(
                "title on the card (dark=$dark)",
                contrast(card, DownloadNotifier.titleColor(dark)) > 4.5,
            )
            assertTrue(
                "status on the card (dark=$dark)",
                contrast(card, DownloadNotifier.subColor(dark)) > 4.5,
            )
            assertTrue(
                "accent on the card (dark=$dark)",
                contrast(card, DownloadNotifier.accentColor(dark)) > 3.0,
            )
        }
        // The pause button carries the palette's own button colour, so the test asks the
        // palette rather than keeping a copy of a colour that has since changed: the two
        // literals that used to sit here were the old teal, and they went stale the moment the
        // accent did.
        assertTrue(
            "button text on the light button",
            contrast(
                com.mohamedsaad.eldeeb.ui.DeebPalette.EMBER_LIGHT.ctaStart.toArgb(),
                DownloadNotifier.buttonTextColor(false),
            ) > 4.5,
        )
        assertTrue(
            "button text on the dark button",
            contrast(
                com.mohamedsaad.eldeeb.ui.DeebPalette.EMBER.ctaStart.toArgb(),
                DownloadNotifier.buttonTextColor(true),
            ) > 4.5,
        )
    }

    @Test
    fun noDownloadStillBuildsANotification() {
        // With nothing running the service still has to hand startForeground a valid
        // notification, or the whole foreground start is refused.
        val context = service()
        val notification = DownloadNotifier.build(context, EngineState(starting = true))
        assertNotNull(notification)
        assertNotNull("small icon", notification.smallIcon)
    }

    /** The text as it reads on screen, with the bidi isolates taken out. */
    private fun plain(value: String): String =
        value.replace(Regex("[\u2066\u2067\u2068\u2069\u200e\u200f]"), "")

    private fun contrast(a: Int, b: Int): Double {
        fun lum(c: Int): Double {
            fun channel(v: Int): Double {
                val s = v / 255.0
                return if (s <= 0.03928) s / 12.92 else Math.pow((s + 0.055) / 1.055, 2.4)
            }
            return 0.2126 * channel(Color.red(c)) + 0.7152 * channel(Color.green(c)) + 0.0722 * channel(Color.blue(c))
        }
        val l1 = lum(a)
        val l2 = lum(b)
        val hi = maxOf(l1, l2)
        val lo = minOf(l1, l2)
        return (hi + 0.05) / (lo + 0.05)
    }
}
