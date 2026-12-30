package com.mohamedsaad.eldeeb.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * Draws Mo's own artwork at every size the app ships it in, straight from the resource files,
 * so the sheet shows the real pixels of each asset instead of a description of them.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34])
class LogoSheetTest {

    private val bg = 0xFF080D14.toInt()
    private val ink = 0xFFE9F1F7.toInt()
    private val muted = 0xFF8BA1B6.toInt()
    private val accent = 0xFF19D6B4.toInt()

    private fun bmp(path: String): Bitmap =
        BitmapFactory.decodeFile(File(path).absolutePath) ?: error("missing $path")

    private val smooth = Paint(Paint.ANTI_ALIAS_FLAG).apply { isFilterBitmap = true }

    @Test
    fun logoSheet() {
        val w = 1240
        val h = 2520
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        c.drawColor(bg)

        val title = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = ink; textSize = 44f; isFakeBoldText = true }
        val sub = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = muted; textSize = 26f }
        val label = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = muted; textSize = 22f }
        val big = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = accent; textSize = 25f; isFakeBoldText = true }

        var y = 80f
        c.drawText("ElDeeb - logo assets", 60f, y, title)
        y += 44f
        c.drawText("every size as shipped in the APK, drawn from the resource files", 60f, y, sub)
        y += 60f

        // 1. Launcher icon, every density, at its real pixel size.
        c.drawText("1. launcher icon  (mipmap/ic_launcher.png)", 60f, y, big)
        y += 30f
        val densities = listOf("mdpi", "hdpi", "xhdpi", "xxhdpi", "xxxhdpi")
        var rowTop = y
        var tallest = 0
        var x = 60f
        densities.forEach { name ->
            val b = bmp("src/main/res/mipmap-$name/ic_launcher.png")
            c.drawBitmap(b, null, RectF(x, rowTop, x + b.width, rowTop + b.height), smooth)
            c.drawText("$name ${b.width}px", x, rowTop + b.height + 28f, label)
            tallest = maxOf(tallest, b.height)
            x += b.width + 46f
        }
        y = rowTop + tallest + 74f

        // 2. The same icon scaled down to what a home screen actually shows.
        c.drawText("2. launcher icon at home-screen size", 60f, y, big)
        y += 26f
        rowTop = y
        val xxx = bmp("src/main/res/mipmap-xxxhdpi/ic_launcher.png")
        x = 60f
        tallest = 0
        listOf(48, 64, 96).forEach { px ->
            c.drawBitmap(xxx, null, RectF(x, rowTop, x + px, rowTop + px), smooth)
            c.drawText("${px}dp", x, rowTop + px + 26f, label)
            tallest = maxOf(tallest, px)
            x += px + 60f
        }
        y = rowTop + tallest + 66f

        // 3. Round icon, every density.
        c.drawText("3. round icon  (mipmap/ic_launcher_round.png)", 60f, y, big)
        y += 30f
        rowTop = y
        x = 60f
        tallest = 0
        densities.forEach { name ->
            val b = bmp("src/main/res/mipmap-$name/ic_launcher_round.png")
            c.drawBitmap(b, null, RectF(x, rowTop, x + b.width, rowTop + b.height), smooth)
            c.drawText("$name ${b.width}px", x, rowTop + b.height + 28f, label)
            tallest = maxOf(tallest, b.height)
            x += b.width + 46f
        }
        y = rowTop + tallest + 74f

        // 4. Adaptive-icon foreground layer, on the launcher background colour the app ships
        //    (res/values/colors.xml). It was the old navy until the icon changed; drawing the
        //    shipped value keeps this sheet honest instead of showing a colour the app no longer has.
        c.drawText("4. adaptive foreground on the shipped background, #000000", 60f, y, big)
        y += 26f
        rowTop = y
        x = 60f
        val side = 190f
        listOf("mdpi", "xhdpi", "xxxhdpi").forEach { name ->
            val fg = bmp("src/main/res/mipmap-$name/ic_launcher_foreground.png")
            c.drawRoundRect(RectF(x, rowTop, x + side, rowTop + side), 38f, 38f,
                Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF000000.toInt() })
            c.save()
            c.clipRect(RectF(x, rowTop, x + side, rowTop + side))
            c.drawBitmap(fg, null, RectF(x, rowTop, x + side, rowTop + side), smooth)
            c.restore()
            c.drawText("$name ${fg.width}px", x, rowTop + side + 28f, label)
            x += side + 56f
        }
        y = rowTop + side + 74f

        // 5. Notification icon: the vector at 24dp, at 1x, 2x and 4x, on the bar's black.
        c.drawText("5. status bar icon  (drawable-*/ic_stat_fox_head.png, 24dp)", 60f, y, big)
        y += 26f
        rowTop = y
        x = 60f
        tallest = 0
        val stat = bmp("src/main/res/drawable-xxxhdpi/ic_stat_fox_head.png")
        listOf(24, 48, 96).forEach { px ->
            c.drawRect(RectF(x - 10f, rowTop - 10f, x + px + 10f, rowTop + px + 10f),
                Paint().apply { color = Color.BLACK })
            c.drawBitmap(stat, null, RectF(x, rowTop, x + px, rowTop + px), smooth)
            c.drawText("${px}px", x, rowTop + px + 32f, label)
            tallest = maxOf(tallest, px)
            x += px + 90f
        }
        y = rowTop + tallest + 80f

        // 6. The original artwork file, shown scaled with its own resolution stated.
        c.drawText("6. Mo's logo  (drawable-nodpi/logo_mo.png)", 60f, y, big)
        y += 24f
        val logo = bmp("src/main/res/drawable-nodpi/logo_mo.png")
        val shown = logo.width.toFloat()
        c.drawBitmap(logo, 60f, y, null)
        c.drawText("${logo.width} x ${logo.height} px, drawn at 1:1", 60f + shown + 40f, y + 40f, label)
        c.drawText("this file is the source of every icon above", 60f + shown + 40f, y + 76f, label)

        val dir = File("build/screenshots").apply { mkdirs() }
        File(dir, "logo-sheet.png").outputStream().use { out.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}
