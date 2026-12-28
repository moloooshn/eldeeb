package com.mohamedsaad.eldeeb.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.drawable.ColorDrawable
import android.os.Looper
import android.view.View
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.dp
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * Candidate app icons made from the in-app silver wolf (Wolf.kt), rendered by the real
 * composable so the icon is exactly the mark the app draws. Nothing here ships until Mo
 * approves it: the files land under build/screenshots/candidates, not in res/.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "ar-rEG-w411dp-h891dp-xhdpi")
class IconCandidateTest {

    private val out = File("build/screenshots/candidates").apply { mkdirs() }

    /** Renders the real WolfHead composable at an exact pixel size (density here is 2x). */
    private fun wolfAt(px: Int, navy: Boolean, alpha: Float = 1f): Bitmap {
        val activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().get()
        activity.window.setBackgroundDrawable(ColorDrawable(if (navy) 0xFF03143C.toInt() else Color.TRANSPARENT))
        val side = px / 2 // 1dp = 2px at xhdpi
        activity.setContent {
            Box(
                modifier = Modifier
                    .size(side.dp)
                    .then(if (navy) Modifier.background(androidx.compose.ui.graphics.Color(0xFF03143C)) else Modifier),
            ) {
                WolfHead(size = side.dp, alpha = alpha)
            }
        }
        repeat(8) { shadowOf(Looper.getMainLooper()).idle() }
        val view: View = activity.window.decorView
        view.measure(
            View.MeasureSpec.makeMeasureSpec(px, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(px, View.MeasureSpec.EXACTLY),
        )
        view.layout(0, 0, px, px)
        repeat(4) { shadowOf(Looper.getMainLooper()).idle() }
        val bmp = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(bmp))
        return bmp
    }

    /** A launcher icon: navy squircle with the wolf inset the way a launcher draws it. */
    private fun launcherIcon(px: Int): Bitmap {
        val bmp = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val r = px * 0.22f
        c.drawRoundRect(RectF(0f, 0f, px.toFloat(), px.toFloat()), r, r,
            Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF03143C.toInt() })
        val wolf = wolfAt(px, navy = false)
        val inset = px * 0.13f
        c.drawBitmap(wolf, null, RectF(inset, inset, px - inset, px - inset),
            Paint(Paint.ANTI_ALIAS_FLAG).apply { isFilterBitmap = true })
        return bmp
    }

    /** Adaptive foreground: transparent, wolf inside the 66dp safe zone of the 108dp layer. */
    private fun adaptiveForeground(px: Int): Bitmap {
        val bmp = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val wolf = wolfAt(px, navy = false)
        val inset = px * 0.21f
        c.drawBitmap(wolf, null, RectF(inset, inset, px - inset, px - inset),
            Paint(Paint.ANTI_ALIAS_FLAG).apply { isFilterBitmap = true })
        return bmp
    }

    private fun save(name: String, b: Bitmap) {
        File(out, "$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    /** The wolf silhouette as one flat shape, for the 24dp status bar where a gradient dies. */
    private fun silhouette(px: Int, white: Boolean): Bitmap {
        val crown = PathParser().parsePathString(CROWN_D).toPath().asAndroidPath()
        val ears = PathParser().parsePathString(EARS_D).toPath().asAndroidPath()
        val bmp = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val u = px / 200f
        c.scale(u, u)
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (white) Color.WHITE else 0xFFC2D2DF.toInt()
        }
        c.drawPath(crown, p)
        c.drawPath(ears, p)
        return bmp
    }

    @Test
    fun candidates() {
        // 1. Launcher icons, every density, wolf on his navy.
        mapOf("mdpi" to 48, "hdpi" to 72, "xhdpi" to 96, "xxhdpi" to 144, "xxxhdpi" to 192)
            .forEach { (name, px) -> save("launcher-$name-${px}px", launcherIcon(px)) }

        // 2. The same at home-screen size, to judge it as he will see it.
        listOf(48, 64, 96).forEach { px -> save("homescreen-${px}dp", launcherIcon(px)) }

        // 3. Adaptive foreground layer: transparent, wolf inside the safe zone.
        listOf(108, 216, 432).forEach { px -> save("foreground-${px}px", adaptiveForeground(px)) }

        // 4. Status-bar icon: flat white silhouette at 24, 48 and 96.
        listOf(24, 48, 96).forEach { px -> save("status-${px}px", silhouette(px, white = true)) }

        // 5. One sheet with everything at its real size.
        sheet()
    }

    private fun sheet() {
        val w = 1100
        val h = 1500
        val sheet = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(sheet)
        c.drawColor(0xFF080D14.toInt())
        val title = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFE9F1F7.toInt(); textSize = 40f; isFakeBoldText = true }
        val label = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF8BA1B6.toInt(); textSize = 22f }
        val head = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF19D6B4.toInt(); textSize = 25f; isFakeBoldText = true }

        c.drawText("ElDeeb - app icon from the silver wolf", 50f, 70f, title)
        c.drawText("candidate only, not in the build", 50f, 106f, label)

        var y = 160f
        c.drawText("1. launcher, every density", 50f, y, head)
        y += 26f
        var x = 50f
        var tallest = 0
        mapOf("mdpi" to 48, "hdpi" to 72, "xhdpi" to 96, "xxhdpi" to 144, "xxxhdpi" to 192).forEach { (name, px) ->
            val b = launcherIcon(px)
            c.drawBitmap(b, x, y, null)
            c.drawText("$name ${px}px", x, y + px + 26f, label)
            tallest = maxOf(tallest, px)
            x += px + 42f
        }
        y += tallest + 70f

        c.drawText("2. home-screen size", 50f, y, head)
        y += 24f
        x = 50f
        tallest = 0
        listOf(48, 64, 96).forEach { px ->
            val b = launcherIcon(px)
            c.drawBitmap(b, x, y, null)
            c.drawText("${px}dp", x, y + px + 24f, label)
            tallest = maxOf(tallest, px)
            x += px + 60f
        }
        y += tallest + 70f

        c.drawText("3. status bar, flat white, 24dp", 50f, y, head)
        y += 22f
        x = 50f
        tallest = 0
        listOf(24, 48, 96).forEach { px ->
            c.drawRect(RectF(x - 8f, y - 8f, x + px + 8f, y + px + 8f), Paint().apply { color = Color.BLACK })
            c.drawBitmap(silhouette(px, true), x, y, null)
            c.drawText("${px}px", x, y + px + 26f, label)
            tallest = maxOf(tallest, px)
            x += px + 80f
        }
        y += tallest + 70f

        c.drawText("4. adaptive foreground (transparent, safe zone)", 50f, y, head)
        y += 22f
        x = 50f
        tallest = 0
        listOf(108, 216).forEach { px ->
            c.drawRoundRect(RectF(x, y, x + 150f, y + 150f), 30f, 30f, Paint().apply { color = 0xFF03143C.toInt() })
            val b = adaptiveForeground(px)
            c.drawBitmap(b, null, RectF(x, y, x + 150f, y + 150f), Paint(Paint.ANTI_ALIAS_FLAG).apply { isFilterBitmap = true })
            c.drawText("${px}px layer", x, y + 150f + 24f, label)
            tallest = maxOf(tallest, 150)
            x += 200f
        }

        File(out, "icon-sheet.png").outputStream().use { sheet.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private companion object {
        const val CROWN_D =
            "M100 54 L120 60 L148 28 L139 80 L151 102 L137 114 L143 132 L125 138 L112 158 L100 172 " +
                "L88 158 L75 138 L57 132 L63 114 L49 102 L61 80 L52 28 L80 60 Z"
        const val EARS_D = "M65 44 L63 76 L78 65 Z M135 44 L137 76 L122 65 Z"
    }
}
