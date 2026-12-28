package com.mohamedsaad.eldeeb.ui

import androidx.compose.foundation.Canvas
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke

/** The live speed graph: one line, last ~90 samples. */
@Composable
fun SpeedGraph(series: List<Long>, modifier: Modifier = Modifier) {
    val accent = MaterialTheme.colorScheme.primary
    val baseline = MaterialTheme.colorScheme.surfaceVariant
    Canvas(modifier = modifier) {
        val width = size.width
        val height = size.height
        if (width <= 0f || height <= 0f) return@Canvas
        drawLine(
            color = baseline,
            start = Offset(0f, height - 1f),
            end = Offset(width, height - 1f),
            strokeWidth = 1f,
        )
        if (series.size < 2) return@Canvas
        val peak = (series.maxOrNull() ?: 0L).coerceAtLeast(1L).toFloat()
        val stepX = width / (series.size - 1).toFloat()
        val path = Path()
        series.forEachIndexed { index, value ->
            val x = index * stepX
            val y = height - (value / peak) * (height - 6f) - 2f
            if (index == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        drawPath(path, color = accent, style = Stroke(width = 2.5f, cap = StrokeCap.Round))
    }
}
