package com.mohamedsaad.eldeeb.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import com.mohamedsaad.eldeeb.R

/**
 * The palette, as a value rather than a constant.
 *
 * The colours are read through these getters everywhere in the app, so a whole look can be
 * swapped in one place - which is what lets the same screen be rendered in three palettes
 * for him to choose between.
 */
data class DeebColors(
    val bg: Color,
    val surface: Color,
    val surfaceAlt: Color,
    val accent: Color,
    val accentDim: Color,
    val text: Color,
    val muted: Color,
    val danger: Color,
    val errText: Color,
    val inset: Color,
    val line: Color,
    val ok: Color,
    val wait: Color,
    val verify: Color,
    val pausedFill: Color,
    val track: Color,
    val onAccent: Color,
    val warn: Color,
    /** The one loud element on the screen: the primary button, start and end of its gradient. */
    val ctaStart: Color,
    val ctaEnd: Color,
    val ctaEdge: Color,
    /**
     * The card of a download that failed. It was a hard-coded near-black, so in daylight the
     * card stayed dark under near-black text - the 1.07:1 pairing the audit measured.
     */
    val dangerSurface: Color,
)

object DeebPalette {
    /** His current look: cyan into blue. */
    val CYAN = DeebColors(
        bg = Color(0xFF0B1220), surface = Color(0xFF0E1A2B), surfaceAlt = Color(0xFF132238),
        accent = Color(0xFF22D3EE), accentDim = Color(0xFF0D2C44), text = Color(0xFFEAF2FB),
        muted = Color(0xFF93A8C2), danger = Color(0xFFFF6B6B), errText = Color(0xFFFF8B95),
        inset = Color(0xFF0C1626), line = Color(0xFF1B2E46), ok = Color(0xFF22C55E),
        wait = Color(0xFF38BDF8), verify = Color(0xFFA98BFF), pausedFill = Color(0xFF5B7288),
        track = Color(0xFF16233A), onAccent = Color(0xFF04222B), warn = Color(0xFFFFC24B),
        // The button's label is dark (see onAccent below), because white on this cyan
        // measures 1.81:1 - unreadable. Dark text then has to clear 4.5:1 against the far end
        // of the gradient as well as the near one, and the old blue (2F6BFF) only reached
        // 3.68:1 there. This blue is the same hue, light enough for the label to read:
        // 5.04:1 at the far end, 9.16:1 at the near one.
        ctaStart = Color(0xFF22D3EE), ctaEnd = Color(0xFF4A8CF8), ctaEdge = Color(0xFF9BE7FF),
        dangerSurface = Color(0xFF16100F),
    )

    /** The turquoise from the brief. */
    val TURQUOISE = DeebColors(
        bg = Color(0xFF080D14), surface = Color(0xFF111C29), surfaceAlt = Color(0xFF18293A),
        accent = Color(0xFF19D6B4), accentDim = Color(0xFF0C3A33), text = Color(0xFFE8F0F7),
        muted = Color(0xFF8BA1B6), danger = Color(0xFFFF6B6B), errText = Color(0xFFFF8B95),
        inset = Color(0xFF0B121C), line = Color(0xFF1D2C3B), ok = Color(0xFF2ED47A),
        wait = Color(0xFF4FB3E8), verify = Color(0xFFA98BFF), pausedFill = Color(0xFF5C7186),
        track = Color(0xFF17222E), onAccent = Color(0xFF03231D), warn = Color(0xFFFFB45C),
        ctaStart = Color(0xFF19D6B4), ctaEnd = Color(0xFF0E9F86), ctaEdge = Color(0xFF8CF0DC),
        dangerSurface = Color(0xFF170F10),
    )

    /** Black and gold: the look of his other apps. */
    val GOLD = DeebColors(
        bg = Color(0xFF0A0A0B), surface = Color(0xFF141311), surfaceAlt = Color(0xFF1E1B16),
        accent = Color(0xFFD4AF37), accentDim = Color(0xFF33290F), text = Color(0xFFF3EFE6),
        muted = Color(0xFFA79C86), danger = Color(0xFFFF6B6B), errText = Color(0xFFFF9A9A),
        inset = Color(0xFF0F0E0C), line = Color(0xFF2A2620), ok = Color(0xFF7FBF6A),
        wait = Color(0xFFC9A86A), verify = Color(0xFFB79CFF), pausedFill = Color(0xFF6B6455),
        track = Color(0xFF1C1914), onAccent = Color(0xFF1A1405), warn = Color(0xFFE0A34E),
        ctaStart = Color(0xFFE7C766), ctaEnd = Color(0xFFA8801F), ctaEdge = Color(0xFFF6E6AE),
        dangerSurface = Color(0xFF171010),
    )


    /**
     * His identity, as he drew it and then chose in one word: «احمر».
     *
     * Rose-red `#E11D48` is the design's own accent. It is used as-is for fills and for the
     * button's gradient, but the accent that carries text is one step lighter (`#F43F5E`),
     * because `#E11D48` measures 3.98:1 on the card surface and the app's floor for text is
     * 4.5:1. The button keeps the deeper red with a white label: 4.70:1 at the near end of the
     * gradient, 6.29:1 at the far end. Amber `#F59E0B` is the second colour, near-black
     * `#09090B` is the base.
     */
    val EMBER = DeebColors(
        bg = Color(0xFF09090B), surface = Color(0xFF121216), surfaceAlt = Color(0xFF1A1A22),
        accent = Color(0xFFF43F5E), accentDim = Color(0xFF3A0E1B), text = Color(0xFFF4F4F5),
        muted = Color(0xFF8E8E9A), danger = Color(0xFFEF4444), errText = Color(0xFFF87171),
        inset = Color(0xFF0E0E12), line = Color(0xFF27272A), ok = Color(0xFF10B981),
        wait = Color(0xFFF59E0B), verify = Color(0xFFA78BFA), pausedFill = Color(0xFF6B6B76),
        track = Color(0xFF23232D), onAccent = Color(0xFFFFFFFF), warn = Color(0xFFF59E0B),
        ctaStart = Color(0xFFE11D48), ctaEnd = Color(0xFFBE123C), ctaEdge = Color(0xFFFB7185),
        dangerSurface = Color(0xFF1B0D10),
    )

    /** Daylight in the same identity: the deeper red, because a light accent cannot carry white. */
    val EMBER_LIGHT = DeebColors(
        bg = Color(0xFFFAFAFA), surface = Color(0xFFFFFFFF), surfaceAlt = Color(0xFFF4F4F5),
        accent = Color(0xFFBE123C), accentDim = Color(0xFFFEE2E6), text = Color(0xFF0B0B0F),
        muted = Color(0xFF52525B), danger = Color(0xFFB91C1C), errText = Color(0xFFB91C1C),
        inset = Color(0xFFF4F4F5), line = Color(0xFFE4E4E7), ok = Color(0xFF047857),
        wait = Color(0xFFB45309), verify = Color(0xFF6D28D9), pausedFill = Color(0xFF71717A),
        track = Color(0xFFE4E4E7), onAccent = Color(0xFFFFFFFF), warn = Color(0xFF92400E),
        ctaStart = Color(0xFFBE123C), ctaEnd = Color(0xFF9F1239), ctaEdge = Color(0xFFFDA4AF),
        dangerSurface = Color(0xFFFEF2F2),
    )

    /**
     * Daylight, as a whole set rather than a patch per screen.
     *
     * Every pairing here is above the 4.5:1 floor for body text: text on surface 16.9:1, muted
     * on surface 5.9:1, accent on surface 4.9:1, danger on surface 5.7:1. The old arrangement
     * kept the navy cards and switched the text to near-black, which measured 1.07:1 - the
     * worst pairing in the app.
     */
    val LIGHT = DeebColors(
        bg = Color(0xFFF3F6FA), surface = Color(0xFFFFFFFF), surfaceAlt = Color(0xFFE9EFF5),
        accent = Color(0xFF0A7F6C), accentDim = Color(0xFFCDF3E8), text = Color(0xFF0B1220),
        muted = Color(0xFF4E5F74), danger = Color(0xFFC62828), errText = Color(0xFFB3261E),
        inset = Color(0xFFEDF2F7), line = Color(0xFFD2DBE4), ok = Color(0xFF1B7F4B),
        wait = Color(0xFF1F6FA8), verify = Color(0xFF5B45B0), pausedFill = Color(0xFF6B7C8D),
        track = Color(0xFFDCE4EC), onAccent = Color(0xFFFFFFFF), warn = Color(0xFF8A5A00),
        ctaStart = Color(0xFF0A7F6C), ctaEnd = Color(0xFF0B6E9B), ctaEdge = Color(0xFF8CE3D2),
        dangerSurface = Color(0xFFFDECEC),
    )

    @Volatile
    var current: DeebColors = EMBER

    /** The dark look in use; kept apart so daylight does not overwrite his dark choice. */
    @Volatile
    var currentDark: DeebColors = EMBER
}

val DeebBg: Color get() = DeebPalette.current.bg
val DeebSurface: Color get() = DeebPalette.current.surface
val DeebSurfaceAlt: Color get() = DeebPalette.current.surfaceAlt
val DeebAccent: Color get() = DeebPalette.current.accent
val DeebAccentDim: Color get() = DeebPalette.current.accentDim
val DeebText: Color get() = DeebPalette.current.text
val DeebMuted: Color get() = DeebPalette.current.muted
val DeebDanger: Color get() = DeebPalette.current.danger
val DeebErrText: Color get() = DeebPalette.current.errText
val DeebInset: Color get() = DeebPalette.current.inset
val DeebLine: Color get() = DeebPalette.current.line
val DeebMute: Color get() = DeebPalette.current.muted
val DeebOk: Color get() = DeebPalette.current.ok
val DeebWait: Color get() = DeebPalette.current.wait
val DeebVerify: Color get() = DeebPalette.current.verify
val DeebPausedFill: Color get() = DeebPalette.current.pausedFill
val DeebTrack: Color get() = DeebPalette.current.track
val DeebOnAccent: Color get() = DeebPalette.current.onAccent
val DeebWarn: Color get() = DeebPalette.current.warn
val DeebDangerSurface: Color get() = DeebPalette.current.dangerSurface

private val DeebScheme: androidx.compose.material3.ColorScheme
    get() = darkColorScheme(
    primary = DeebAccent,
    onPrimary = DeebOnAccent,
    primaryContainer = DeebAccentDim,
    onPrimaryContainer = DeebText,
    secondary = DeebAccent,
    onSecondary = Color(0xFF04222B),
    background = DeebBg,
    onBackground = DeebText,
    surface = DeebSurface,
    onSurface = DeebText,
    surfaceVariant = DeebSurfaceAlt,
    onSurfaceVariant = DeebMuted,
    outline = DeebLine,
    error = DeebDanger,
    onError = Color(0xFF2A0000),
    tertiary = DeebWarn,
    onTertiary = Color(0xFF2A1B00),
)

/**
 * The same palette in daylight: his teal kept for fills, darkened where it has to carry
 * text on white, and the warning amber darkened for the same reason.
 */
private val DeebLightScheme: androidx.compose.material3.ColorScheme
    get() = lightColorScheme(
    primary = DeebPalette.EMBER_LIGHT.accent,
    onPrimary = DeebPalette.EMBER_LIGHT.onAccent,
    primaryContainer = DeebPalette.EMBER_LIGHT.accentDim,
    onPrimaryContainer = DeebPalette.EMBER_LIGHT.text,
    secondary = DeebPalette.EMBER_LIGHT.accent,
    onSecondary = DeebPalette.EMBER_LIGHT.onAccent,
    background = DeebPalette.EMBER_LIGHT.bg,
    onBackground = DeebPalette.EMBER_LIGHT.text,
    surface = DeebPalette.EMBER_LIGHT.surface,
    onSurface = DeebPalette.EMBER_LIGHT.text,
    surfaceVariant = DeebPalette.EMBER_LIGHT.surfaceAlt,
    onSurfaceVariant = DeebPalette.EMBER_LIGHT.muted,
    outline = DeebPalette.EMBER_LIGHT.line,
    error = DeebPalette.EMBER_LIGHT.danger,
    onError = Color(0xFFFFFFFF),
    tertiary = DeebPalette.EMBER_LIGHT.warn,
    onTertiary = Color(0xFFFFFFFF),
)


/**
 * IBM Plex Sans Arabic, the whole app, four weights. Its Arabic is drawn for interfaces rather
 * than for reading a book, and its Latin digits line up with the Arabic beside them.
 */
val DeebFont = FontFamily(
    Font(R.font.ibm_plex_regular, FontWeight.Normal),
    Font(R.font.ibm_plex_medium, FontWeight.Medium),
    Font(R.font.ibm_plex_semibold, FontWeight.SemiBold),
    Font(R.font.ibm_plex_bold, FontWeight.Bold),
)

private val DeebTypography = Typography().let { base ->
    base.copy(
        displayLarge = base.displayLarge.copy(fontFamily = DeebFont),
        displayMedium = base.displayMedium.copy(fontFamily = DeebFont),
        displaySmall = base.displaySmall.copy(fontFamily = DeebFont),
        headlineLarge = base.headlineLarge.copy(fontFamily = DeebFont),
        headlineMedium = base.headlineMedium.copy(fontFamily = DeebFont),
        headlineSmall = base.headlineSmall.copy(fontFamily = DeebFont),
        titleLarge = base.titleLarge.copy(fontFamily = DeebFont),
        titleMedium = base.titleMedium.copy(fontFamily = DeebFont),
        titleSmall = base.titleSmall.copy(fontFamily = DeebFont),
        bodyLarge = base.bodyLarge.copy(fontFamily = DeebFont),
        bodyMedium = base.bodyMedium.copy(fontFamily = DeebFont),
        bodySmall = base.bodySmall.copy(fontFamily = DeebFont),
        labelLarge = base.labelLarge.copy(fontFamily = DeebFont),
        labelMedium = base.labelMedium.copy(fontFamily = DeebFont),
        labelSmall = base.labelSmall.copy(fontFamily = DeebFont),
    )
}

/** Arabic-first, right-to-left. Dark by default, light when asked, or whatever the phone is. */
@Composable
fun DeebTheme(mode: String = "dark", content: @Composable () -> Unit) {
    // The palette and the Material scheme move together. A stored "light" used to fall back to
    // the dark palette while the scheme went light, which is what produced dark cards with
    // near-black text.
    val systemDark = isSystemInDarkTheme()
    val dark = when (mode) {
        "light" -> false
        "system" -> systemDark
        else -> true
    }
    // The chosen dark look is kept when the mode is dark; daylight uses its own set.
    DeebPalette.current = if (dark) DeebPalette.currentDark else DeebPalette.EMBER_LIGHT
    // The direction belongs to the language, not to the app: Arabic reads right to left and
    // English left to right, and a screen laid out the wrong way is a broken screen.
    val language = androidx.compose.ui.platform.LocalConfiguration.current.locales[0]?.language.orEmpty()
    val direction = if (language.startsWith("ar")) LayoutDirection.Rtl else LayoutDirection.Ltr
    // Mo: «كبر الخطوط في التطبيق». Every size in this app is written in sp, so the one number
    // that moves all of them is the font scale - raised here once, and the dp layout stays
    // exactly as it is, so no row is pushed out of place by a bigger word. A quarter bigger is
    // enough to read comfortably and small enough that the longest Arabic sentence on a card
    // still fits on its two lines.
    val base = androidx.compose.ui.platform.LocalDensity.current
    val bigger = androidx.compose.ui.unit.Density(base.density, base.fontScale * 1.25f)
    CompositionLocalProvider(LocalLayoutDirection provides direction, LocalDensity provides bigger) {
        MaterialTheme(
            colorScheme = if (dark) DeebScheme else DeebLightScheme,
            typography = DeebTypography,
            content = content,
        )
    }
}
