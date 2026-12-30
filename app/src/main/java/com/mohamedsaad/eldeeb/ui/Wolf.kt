package com.mohamedsaad.eldeeb.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.ui.res.painterResource
import com.mohamedsaad.eldeeb.R
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * The wolf, from the designer's geometry: a 200 x 200 view box, polygonal, no curves.
 *
 * Below 44dp only the crown and the eyes are drawn - the brows and the muzzle turn to mud at
 * that size - which is the same rule the size strip in the hand-off uses.
 */
private const val CROWN =
    "M100 54 L120 60 L148 28 L139 80 L151 102 L137 114 L143 132 L125 138 L112 158 L100 172 " +
        "L88 158 L75 138 L57 132 L63 114 L49 102 L61 80 L52 28 L80 60 Z"
private const val EAR_L = "M65 44 L63 76 L78 65 Z"
private const val EAR_R = "M135 44 L137 76 L122 65 Z"
private const val BROW_L = "M57 86 L86 78 L87 84 L59 94 Z"
private const val BROW_R = "M143 86 L114 78 L113 84 L141 94 Z"
private const val EYE_L = "M66 96 L82 89 L94 98 L78 104 Z"
private const val EYE_R = "M134 96 L118 89 L106 98 L122 104 Z"
private const val MUZZLE = "M78 116 L122 116 L121 146 L100 170 L79 146 Z"
private const val MUZZLE_SHADE = "M78 116 L100 116 L100 170 L79 146 Z"
private const val NOSE = "M89 139 L111 139 L100 153 Z"
private const val CHIN = "M100 153 L100 168"

private fun path(d: String): Path = PathParser().parsePathString(d).toPath()

/**
 * The app's mark: Mo's fire fox curled round the download arrow, the same artwork as the launcher
 * icon (drawable-nodpi/logo_new.png). It is the artwork itself, cropped to its own circle so the
 * black corners do not sit as a square on the app's backgrounds; nothing is redrawn or recoloured.
 */
@Composable
fun WolfLogo(modifier: Modifier = Modifier, size: Dp = 30.dp, alpha: Float = 1f) {
    Image(
        painter = painterResource(R.drawable.logo_new),
        contentDescription = null,
        alpha = alpha,
        modifier = modifier.size(size),
    )
}

/** The silver geometric wolf from the first redesign. Unused now that Mo's logo is in. */
@Composable
fun WolfHead(
    modifier: Modifier = Modifier,
    size: Dp = 30.dp,
    fur: Color = Color(0xFFC2D2DF),
    furTop: Color = Color(0xFFEDF4FA),
    furLow: Color = Color(0xFF7C90A3),
    earShadow: Color = Color(0xFF445667),
    brow: Color = Color(0xFF1B2734),
    eyes: Color = DeebAccent,
    muzzleTop: Color = Color(0xFFCFDCE7),
    muzzleLow: Color = Color(0xFF8A9FB1),
    nose: Color = Color(0xFF16212C),
    chin: Color = Color(0xFF7C90A3),
    alpha: Float = 1f,
) {
    val simple = size < 44.dp
    Canvas(modifier = modifier.size(size)) {
        val u = this.size.minDimension / 200f
        scale(u, u, pivot = Offset.Zero) {
            drawPath(
                path(CROWN),
                Brush.linearGradient(
                    colors = listOf(furTop, fur, furLow),
                    start = Offset(40f, 0f),
                    end = Offset(140f, 200f),
                ),
                alpha = alpha,
            )
            if (!simple) {
                drawPath(path(EAR_L), earShadow, alpha = alpha * 0.8f)
                drawPath(path(EAR_R), earShadow, alpha = alpha * 0.8f)
                drawPath(path(BROW_L), brow, alpha = alpha)
                drawPath(path(BROW_R), brow, alpha = alpha)
                drawPath(
                    path(MUZZLE),
                    Brush.verticalGradient(listOf(muzzleTop, muzzleLow), startY = 116f, endY = 170f),
                    alpha = alpha,
                )
                drawPath(path(MUZZLE_SHADE), Color(0xFF93A6B7), alpha = alpha * 0.45f)
                drawPath(path(NOSE), nose, alpha = alpha)
                drawPath(
                    path(CHIN),
                    chin,
                    alpha = alpha * 0.45f,
                    style = Stroke(width = 1.2f, cap = StrokeCap.Round),
                )
            }
            drawPath(path(EYE_L), eyes, alpha = alpha)
            drawPath(path(EYE_R), eyes, alpha = alpha)
        }
    }
}

/** The empty-state mark: the wolf, quiet, inside the dashed ring. */
@Composable
fun WolfRing(modifier: Modifier = Modifier, ring: Dp = 148.dp) {
    Box(modifier = modifier.size(ring), contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.size(ring)) {
            drawCircle(
                color = Color(0xFF16232F),
                radius = this.size.minDimension / 2f - 1f,
                style = Stroke(
                    width = 1.2f,
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(3f, 8f), 0f),
                ),
            )
        }
        WolfLogo(size = ring * 0.52f, alpha = 0.32f)
    }
}
