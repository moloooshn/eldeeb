package com.mohamedsaad.eldeeb.ui

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The contrast floor, as a number rather than an opinion.
 *
 * Every palette's primary button draws its label in that palette's `onAccent` over a gradient.
 * A gradient has two ends, and the label has to read over both of them, so the ratio is taken
 * against the worse end. The old arrangement put white on the cyan and measured 1.81:1, which
 * is not a style choice - it is text that cannot be read.
 */
class ContrastTest {

    /** sRGB component to linear light, the transfer function WCAG 2.1 defines. */
    private fun linear(channel: Float): Double {
        val c = channel.toDouble()
        return if (c <= 0.04045) c / 12.92 else Math.pow((c + 0.055) / 1.055, 2.4)
    }

    private fun luminance(color: Color): Double =
        0.2126 * linear(color.red) + 0.7152 * linear(color.green) + 0.0722 * linear(color.blue)

    private fun ratio(a: Color, b: Color): Double {
        val la = luminance(a)
        val lb = luminance(b)
        return (maxOf(la, lb) + 0.05) / (minOf(la, lb) + 0.05)
    }

    private fun worstOnButton(palette: DeebColors): Double = minOf(
        ratio(palette.onAccent, palette.ctaStart),
        ratio(palette.onAccent, palette.ctaEnd),
    )

    @Test
    fun everyPalettesButtonLabelClearsTheBodyTextFloor() {
        val palettes = mapOf(
            "CYAN" to DeebPalette.CYAN,
            "TURQUOISE" to DeebPalette.TURQUOISE,
            "GOLD" to DeebPalette.GOLD,
            "LIGHT" to DeebPalette.LIGHT,
            "EMBER" to DeebPalette.EMBER,
            "EMBER_LIGHT" to DeebPalette.EMBER_LIGHT,
        )
        for ((name, palette) in palettes) {
            val worst = worstOnButton(palette)
            assertTrue(
                "$name button label measures " + String.format("%.2f", worst) + ":1, under 4.5:1",
                worst >= 4.5,
            )
        }
    }

    @Test
    fun whiteOnTheCyanWasTheDefectAndStillWouldBe() {
        // The old arrangement, kept as a test so nobody puts the white back: 1.81:1.
        val whiteOnCyan = ratio(Color.White, DeebPalette.CYAN.ctaStart)
        assertTrue(
            "white on the cyan measures " + String.format("%.2f", whiteOnCyan),
            whiteOnCyan < 2.0,
        )
    }

    @Test
    fun bodyTextOnEverySurfaceClearsTheFloor() {
        val palettes = mapOf(
            "CYAN" to DeebPalette.CYAN,
            "TURQUOISE" to DeebPalette.TURQUOISE,
            "GOLD" to DeebPalette.GOLD,
            "LIGHT" to DeebPalette.LIGHT,
            "EMBER" to DeebPalette.EMBER,
            "EMBER_LIGHT" to DeebPalette.EMBER_LIGHT,
        )
        for ((name, palette) in palettes) {
            assertTrue(
                "$name: text on surface is " + String.format("%.2f", ratio(palette.text, palette.surface)),
                ratio(palette.text, palette.surface) >= 4.5,
            )
            assertTrue(
                "$name: muted text on surface is " +
                    String.format("%.2f", ratio(palette.muted, palette.surface)),
                ratio(palette.muted, palette.surface) >= 4.5,
            )
        }
    }
}
