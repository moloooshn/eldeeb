package com.mohamedsaad.eldeeb.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * The app's own icon set, drawn as strokes.
 *
 * A drawn icon costs a few lines and no dependency; the material set would have added a couple
 * of megabytes to an APK he downloads on mobile data. Every icon is one 24 unit box, so they
 * line up in a row without anyone nudging them.
 */
@Composable
fun DeebIcon(
    glyph: Glyph,
    tint: Color,
    size: Dp = 22.dp,
    strokeOverride: Float? = null,
) {
    val spec = GLYPH_SPECS[glyph.key] ?: return
    Canvas(modifier = Modifier.size(size)) {
        val u = this.size.minDimension / 24f
        val w = (strokeOverride ?: spec.stroke)
        scale(u, u, pivot = Offset.Zero) {
            spec.parts.forEach { part ->
                when (part) {
                    is GlyphPart.P -> {
                        val path = PathParser().parsePathString(part.d).toPath()
                        if (part.filled) {
                            drawPath(path, tint)
                        } else {
                            drawPath(path, tint, style = Stroke(w, cap = StrokeCap.Round, join = StrokeJoin.Round))
                        }
                    }

                    is GlyphPart.C -> {
                        if (part.filled) {
                            drawCircle(tint, part.r, Offset(part.cx, part.cy))
                        } else {
                            drawCircle(tint, part.r, Offset(part.cx, part.cy), style = Stroke(w))
                        }
                    }

                    is GlyphPart.R -> {
                        drawRoundRect(
                            tint,
                            Offset(part.x, part.y),
                            Size(part.w, part.h),
                            androidx.compose.ui.geometry.CornerRadius(part.rx),
                            style = Stroke(w),
                        )
                    }
                }
            }
        }
    }
}

/** An icon in its own soft tile: the shape that makes a settings row readable at a glance. */
@Composable
fun IconTile(
    glyph: Glyph,
    tint: Color,
    modifier: Modifier = Modifier,
    size: Dp = 40.dp,
    background: Color = tint.copy(alpha = 0.14f),
) {
    Box(
        modifier = modifier
            .size(size)
            .clip(RoundedCornerShape(size / 3.4f))
            .background(background),
        contentAlignment = Alignment.Center,
    ) {
        DeebIcon(glyph, tint, size = size * 0.52f)
    }
}

/** The filter pills and the quick actions: one shape, two states. */
@Composable
fun PillChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    accent: Color = DeebAccent,
    modifier: Modifier = Modifier,
    count: Int? = null,
    glyph: Glyph? = null,
    /**
     * Colour the label and the count even when the chip is not the chosen one.
     *
     * The download filters are the case it exists for: he asked for a colour per state, and a
     * chip that only colours itself once it is selected tells him nothing while he reads the
     * list. Everything else keeps the quiet unselected look.
     */
    tintAlways: Boolean = false,
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(if (selected) accent.copy(alpha = 0.10f) else Color.Transparent)
            .border(
                width = 1.dp,
                color = when {
                    selected -> accent.copy(alpha = 0.65f)
                    tintAlways -> accent.copy(alpha = 0.40f)
                    else -> DeebLine
                },
                shape = RoundedCornerShape(12.dp),
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (glyph != null) {
                DeebIcon(glyph, if (selected) accent else accent.copy(alpha = 0.75f), size = 13.dp)
                Spacer(Modifier.width(4.dp))
            }
            Text(
                text = label,
                fontSize = 12.sp,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                color = if (selected) accent else if (tintAlways) accent.copy(alpha = 0.88f) else DeebMuted,
                // A chip is one line tall, or the row it sits in looks broken.
                maxLines = 1,
                softWrap = false,
            )
            if (count != null) {
                Spacer(Modifier.width(4.dp))
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(
                            when {
                                selected -> accent.copy(alpha = 0.18f)
                                tintAlways -> accent.copy(alpha = 0.12f)
                                else -> DeebTrack
                            },
                        )
                        .padding(horizontal = 4.dp, vertical = 1.dp),
                ) {
                    Text(
                        text = count.toString(),
                        style = TabularNumbers,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (selected) accent else if (tintAlways) accent.copy(alpha = 0.88f) else DeebMuted,
                    )
                }
            }
        }
    }
}

/** One of the three numbers at the top: the value reads first, the label explains it. */
@Composable
fun StatColumn(value: String, label: String, modifier: Modifier = Modifier, tint: Color = DeebText) {
    Column(modifier = modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = value,
            style = TabularNumbers,
            fontSize = 19.sp,
            fontWeight = FontWeight.Bold,
            color = tint,
        )
        Spacer(Modifier.height(3.dp))
        Text(text = label, fontSize = 11.sp, color = DeebMuted)
    }
}

/** The one big action on the screen. */
@Composable
fun CtaButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(16.dp)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(56.dp)
            .clip(shape)
            // The identity's one loud element: cyan into blue, with a light edge so it reads
            // as lit rather than flat.
            .background(
                Brush.horizontalGradient(
                    listOf(DeebPalette.current.ctaStart, DeebPalette.current.ctaEnd),
                ),
            )
            .border(1.dp, DeebPalette.current.ctaEdge.copy(alpha = 0.55f), shape)
            .clickable(onClick = onClick),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = text,
            fontSize = 17.sp,
            fontWeight = FontWeight.Bold,
            // Dark, not white: white on this gradient measured 1.81:1. Every palette's
            // onAccent clears 4.5:1 against both ends of its own gradient, and the daylight
            // palette's onAccent is white on a dark teal button, which is the same rule.
            color = DeebOnAccent,
        )
        Spacer(Modifier.width(10.dp))
        DeebIcon(Glyph.Download, DeebOnAccent, size = 21.dp)
    }
}

/** A rounded surface that holds a group of rows. */
@Composable
fun GroupCard(
    modifier: Modifier = Modifier,
    color: Color = DeebSurface,
    borderColor: Color? = null,
    content: @Composable () -> Unit,
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(color)
            .then(
                if (borderColor != null) {
                    Modifier.border(1.dp, borderColor, RoundedCornerShape(20.dp))
                } else {
                    Modifier
                },
            ),
    ) {
        Column { content() }
    }
}

/** The small grey heading that names a group on the settings screens. */
@Composable
fun GroupLabel(text: String) {
    Text(
        text = text,
        fontSize = 12.sp,
        color = DeebMuted,
        modifier = Modifier.padding(start = 6.dp, end = 6.dp, top = 16.dp, bottom = 8.dp),
    )
}

/** DrawScope helper kept out of the icons: a rounded rectangle by hand. */
internal fun DrawScope.roundedRect(color: Color, x: Float, y: Float, w: Float, h: Float, r: Float) {
    drawRoundRect(
        color,
        Offset(x, y),
        Size(w, h),
        androidx.compose.ui.geometry.CornerRadius(r),
    )
}
