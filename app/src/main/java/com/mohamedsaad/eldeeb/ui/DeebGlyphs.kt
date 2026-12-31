package com.mohamedsaad.eldeeb.ui

/**
 * The icon set, lifted from the designer's SVG sprite rather than redrawn: 31 glyphs,
 * 24x24, stroke 1.75 with round caps and joins. Generated from deeb-icons.svg, so the
 * shapes here are the approved ones to the last control point.
 */
internal sealed interface GlyphPart {
    data class P(val d: String, val filled: Boolean = false) : GlyphPart
    data class C(val cx: Float, val cy: Float, val r: Float, val filled: Boolean = false) : GlyphPart
    data class R(val x: Float, val y: Float, val w: Float, val h: Float, val rx: Float) : GlyphPart
}

internal class GlyphSpec(val parts: List<GlyphPart>, val stroke: Float)

enum class Glyph(val key: String) {
    Download("download"),
    Globe("globe"),
    Sliders("sliders"),
    Gauge("gauge"),
    Folder("folder"),
    Wifi("wifi"),
    Shield("shield"),
    Crown("crown"),
    Bell("bell"),
    Moon("moon"),
    Cpu("cpu"),
    Info("info"),
    Chevron("chevron"),
    Pause("pause"),
    Play("play"),
    Retry("retry"),
    More("more"),
    Alert("alert"),
    Check("check"),
    Video("video"),
    Audio("audio"),
    Image("image"),
    Archive("archive"),
    Doc("doc"),
    Code("code"),
    Link("link"),
    Calendar("calendar"),
    Search("search"),
    Trash("trash"),
    Back("back"),
    Bolt("bolt");
}

internal val GLYPH_SPECS: Map<String, GlyphSpec> = mapOf(
    "download" to GlyphSpec(
        parts = listOf(
            GlyphPart.P("M12 3v12"),
            GlyphPart.P("M7 11l5 5 5-5"),
            GlyphPart.P("M4 17v2a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2v-2"),
        ),
        stroke = 1.75f,
    ),
    "globe" to GlyphSpec(
        parts = listOf(
            GlyphPart.P("M3 12h18"),
            GlyphPart.P("M12 3c2.5 2.4 3.8 5.6 3.8 9S14.5 18.6 12 21c-2.5-2.4-3.8-5.6-3.8-9S9.5 5.4 12 3z"),
            GlyphPart.C(12.0f, 12.0f, 9.0f),
        ),
        stroke = 1.75f,
    ),
    "sliders" to GlyphSpec(
        parts = listOf(
            GlyphPart.P("M4 6h9"),
            GlyphPart.P("M17 6h3"),
            GlyphPart.P("M4 12h3"),
            GlyphPart.P("M11 12h9"),
            GlyphPart.P("M4 18h9"),
            GlyphPart.P("M17 18h3"),
            GlyphPart.C(15.0f, 6.0f, 2.0f),
            GlyphPart.C(9.0f, 12.0f, 2.0f),
            GlyphPart.C(15.0f, 18.0f, 2.0f),
        ),
        stroke = 1.75f,
    ),
    "gauge" to GlyphSpec(
        parts = listOf(
            GlyphPart.P("M4.5 17a9 9 0 1 1 15 0"),
            GlyphPart.P("M12 13l4-4"),
            GlyphPart.C(12.0f, 14.0f, 1.6f),
        ),
        stroke = 1.75f,
    ),
    "folder" to GlyphSpec(
        parts = listOf(
            GlyphPart.P("M3 8a2 2 0 0 1 2-2h4l2 2.5h6a2 2 0 0 1 2 2V18a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2z"),
        ),
        stroke = 1.75f,
    ),
    "wifi" to GlyphSpec(
        parts = listOf(
            GlyphPart.P("M4 9a14 14 0 0 1 16 0"),
            GlyphPart.P("M7 12.5a9.5 9.5 0 0 1 10 0"),
            GlyphPart.P("M10 16a5 5 0 0 1 4 0"),
            GlyphPart.C(12.0f, 19.0f, 0.9f, filled = true),
        ),
        stroke = 1.75f,
    ),
    "shield" to GlyphSpec(
        parts = listOf(
            GlyphPart.P("M12 3l7 3v6c0 4.5-3 7.4-7 9-4-1.6-7-4.5-7-9V6z"),
            GlyphPart.P("M9.5 12l2 2 3.2-3.6"),
        ),
        stroke = 1.75f,
    ),
    "crown" to GlyphSpec(
        parts = listOf(
            GlyphPart.P("M4 8l3.5 3L12 5l4.5 6L20 8l-1.6 9H5.6z"),
            GlyphPart.P("M5.6 20h12.8"),
        ),
        stroke = 1.75f,
    ),
    "bell" to GlyphSpec(
        parts = listOf(
            GlyphPart.P("M6 9a6 6 0 1 1 12 0c0 4 1.5 5.5 2 6H4c.5-.5 2-2 2-6z"),
            GlyphPart.P("M10 19a2 2 0 0 0 4 0"),
        ),
        stroke = 1.75f,
    ),
    "moon" to GlyphSpec(
        parts = listOf(
            GlyphPart.P("M20 14.5A8.5 8.5 0 0 1 9.5 4a8.5 8.5 0 1 0 10.5 10.5z"),
        ),
        stroke = 1.75f,
    ),
    "cpu" to GlyphSpec(
        parts = listOf(
            GlyphPart.P("M9.5 2.5v3M14.5 2.5v3M9.5 18.5v3M14.5 18.5v3M2.5 9.5h3M2.5 14.5h3M18.5 9.5h3M18.5 14.5h3"),
            GlyphPart.R(6.0f, 6.0f, 12.0f, 12.0f, 2.0f),
        ),
        stroke = 1.75f,
    ),
    "info" to GlyphSpec(
        parts = listOf(
            GlyphPart.P("M12 11v6"),
            GlyphPart.C(12.0f, 12.0f, 9.0f),
            GlyphPart.C(12.0f, 7.8f, 0.9f, filled = true),
        ),
        stroke = 1.75f,
    ),
    "chevron" to GlyphSpec(
        parts = listOf(
            GlyphPart.P("M14.5 6L8.5 12l6 6"),
        ),
        stroke = 1.9f,
    ),
    "pause" to GlyphSpec(
        parts = listOf(
            GlyphPart.P("M9.5 5.5v13M14.5 5.5v13"),
        ),
        stroke = 1.9f,
    ),
    "play" to GlyphSpec(
        parts = listOf(
            GlyphPart.P("M8 5.5l10 6.5-10 6.5z"),
        ),
        stroke = 1.9f,
    ),
    "retry" to GlyphSpec(
        parts = listOf(
            GlyphPart.P("M4 12a8 8 0 1 1 2.5 5.8"),
            GlyphPart.P("M4 19v-5h5"),
        ),
        stroke = 1.75f,
    ),
    "more" to GlyphSpec(
        parts = listOf(
            GlyphPart.C(12.0f, 5.5f, 1.6f),
            GlyphPart.C(12.0f, 12.0f, 1.6f),
            GlyphPart.C(12.0f, 18.5f, 1.6f),
        ),
        stroke = 1.75f,
    ),
    "alert" to GlyphSpec(
        parts = listOf(
            GlyphPart.P("M12 4l8.5 15h-17z"),
            GlyphPart.P("M12 10v4.5"),
            GlyphPart.C(12.0f, 17.0f, 0.9f, filled = true),
        ),
        stroke = 1.75f,
    ),
    "check" to GlyphSpec(
        parts = listOf(
            GlyphPart.P("M5 12.5l4.5 4.5L19 7.5"),
        ),
        stroke = 1.9f,
    ),
    "video" to GlyphSpec(
        parts = listOf(
            GlyphPart.P("M16 10.5l5-3v9l-5-3z"),
            GlyphPart.R(3.0f, 5.0f, 13.0f, 14.0f, 2.5f),
        ),
        stroke = 1.75f,
    ),
    "audio" to GlyphSpec(
        parts = listOf(
            GlyphPart.P("M9 18V6.5l10-2V16"),
            GlyphPart.C(6.5f, 18.0f, 2.5f),
            GlyphPart.C(16.5f, 16.0f, 2.5f),
        ),
        stroke = 1.75f,
    ),
    "image" to GlyphSpec(
        parts = listOf(
            GlyphPart.P("M4 17l5-4.5 4 3.5 3-2.5 4 3.5"),
            GlyphPart.C(8.5f, 10.0f, 1.6f),
            GlyphPart.R(3.0f, 4.5f, 18.0f, 15.0f, 2.5f),
        ),
        stroke = 1.75f,
    ),
    "archive" to GlyphSpec(
        parts = listOf(
            GlyphPart.P("M5 8.5V19a1.5 1.5 0 0 0 1.5 1.5h11A1.5 1.5 0 0 0 19 19V8.5"),
            GlyphPart.P("M10.5 12h3"),
            GlyphPart.R(3.0f, 4.0f, 18.0f, 4.5f, 1.5f),
        ),
        stroke = 1.75f,
    ),
    "doc" to GlyphSpec(
        parts = listOf(
            GlyphPart.P("M14 3H7a2 2 0 0 0-2 2v14a2 2 0 0 0 2 2h10a2 2 0 0 0 2-2V8z"),
            GlyphPart.P("M14 3v5h5"),
            GlyphPart.P("M9 13h6M9 17h4"),
        ),
        stroke = 1.75f,
    ),
    "code" to GlyphSpec(
        parts = listOf(
            GlyphPart.P("M9 8l-4 4 4 4"),
            GlyphPart.P("M15 8l4 4-4 4"),
        ),
        stroke = 1.75f,
    ),
    "link" to GlyphSpec(
        parts = listOf(
            GlyphPart.P("M10 13.5a4 4 0 0 0 5.7 0l2.3-2.3a4 4 0 0 0-5.7-5.7L11 6.8"),
            GlyphPart.P("M14 10.5a4 4 0 0 0-5.7 0L6 12.8a4 4 0 0 0 5.7 5.7l1.3-1.3"),
        ),
        stroke = 1.75f,
    ),
    "calendar" to GlyphSpec(
        parts = listOf(
            GlyphPart.P("M3.5 10h17M8.5 3v4M15.5 3v4"),
            GlyphPart.R(3.5f, 5.0f, 17.0f, 15.5f, 2.5f),
        ),
        stroke = 1.75f,
    ),
    "search" to GlyphSpec(
        parts = listOf(
            GlyphPart.P("M16 16l4 4"),
            GlyphPart.C(11.0f, 11.0f, 6.5f),
        ),
        stroke = 1.75f,
    ),
    "trash" to GlyphSpec(
        parts = listOf(
            GlyphPart.P("M4 7h16"),
            GlyphPart.P("M9 7V5h6v2"),
            GlyphPart.P("M6 7l1 12.5A1.5 1.5 0 0 0 8.5 21h7a1.5 1.5 0 0 0 1.5-1.5L18 7"),
        ),
        stroke = 1.75f,
    ),
    "back" to GlyphSpec(
        parts = listOf(
            GlyphPart.P("M4 12h15"),
            GlyphPart.P("M13 6l6 6-6 6"),
        ),
        stroke = 1.9f,
    ),
    "bolt" to GlyphSpec(
        parts = listOf(
            GlyphPart.P("M13 3L5 13.5h5.5L11 21l8-10.5h-5.5z"),
        ),
        stroke = 1.75f,
    ),
)
