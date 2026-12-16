package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Draws traditional Uyghur 8-pointed Girih star lattice & diamond border motifs
 * subtly behind modern surfaces using DrawScope dimensions.
 */
fun Modifier.uyghurGirihBackdrop(
    primaryAccent: Color,
    goldAccent: Color,
    alphaFactor: Float = 0.09f
): Modifier = this.drawBehind {
    val cellSize = 76.dp.toPx()
    if (cellSize <= 0f) return@drawBehind
    val cols = (size.width / cellSize).toInt() + 2
    val rows = (size.height / cellSize).toInt() + 2

    val starColor = primaryAccent.copy(alpha = alphaFactor)
    val diamondColor = goldAccent.copy(alpha = alphaFactor * 0.85f)
    val strokePx = 1.dp.toPx()

    for (r in 0 until rows) {
        for (c in 0 until cols) {
            val cx = c * cellSize + if (r % 2 == 1) cellSize * 0.5f else 0f
            val cy = r * cellSize
            drawEightPointUyghurStar(
                center = Offset(cx, cy),
                outerRadius = cellSize * 0.28f,
                innerRadius = cellSize * 0.14f,
                color = starColor,
                strokeWidth = strokePx
            )
            drawDiamondMotif(
                center = Offset(cx + cellSize * 0.5f, cy),
                radius = cellSize * 0.16f,
                color = diamondColor,
                strokeWidth = strokePx
            )
        }
    }
}

/**
 * Ornamental Uyghur Atlas & Girih ribbon divider for headers and hero cards.
 */
@Composable
fun UyghurOrnamentDivider(
    modifier: Modifier = Modifier
) {
    val primary = MaterialTheme.colorScheme.primary
    val gold = MaterialTheme.colorScheme.secondary

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(22.dp)
    ) {
        val midY = size.height / 2f
        val starRadius = 7.dp.toPx()
        val innerRadius = 3.5.dp.toPx()
        val centerX = size.width / 2f

        // Flanking hairline gradient-like lines
        drawLine(
            color = primary.copy(alpha = 0.35f),
            start = Offset(0f, midY),
            end = Offset(centerX - 28.dp.toPx(), midY),
            strokeWidth = 1.2.dp.toPx()
        )
        drawLine(
            color = primary.copy(alpha = 0.35f),
            start = Offset(centerX + 28.dp.toPx(), midY),
            end = Offset(size.width, midY),
            strokeWidth = 1.2.dp.toPx()
        )

        // Central 8-pointed Uyghur star flanked by two diamonds
        drawDiamondMotif(
            center = Offset(centerX - 18.dp.toPx(), midY),
            radius = 4.dp.toPx(),
            color = gold.copy(alpha = 0.85f),
            strokeWidth = 1.3.dp.toPx()
        )
        drawEightPointUyghurStar(
            center = Offset(centerX, midY),
            outerRadius = starRadius,
            innerRadius = innerRadius,
            color = primary,
            strokeWidth = 1.5.dp.toPx()
        )
        drawDiamondMotif(
            center = Offset(centerX + 18.dp.toPx(), midY),
            radius = 4.dp.toPx(),
            color = gold.copy(alpha = 0.85f),
            strokeWidth = 1.3.dp.toPx()
        )
    }
}

/**
 * Draws an Atlas-inspired woven geometric top border stripe inside cards or headers.
 */
@Composable
fun UyghurAtlasBorderStrip(
    modifier: Modifier = Modifier
) {
    val primary = MaterialTheme.colorScheme.primary
    val gold = MaterialTheme.colorScheme.secondary
    val tertiary = MaterialTheme.colorScheme.tertiary

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(6.dp)
    ) {
        val segWidth = 18.dp.toPx()
        val count = (size.width / segWidth).toInt() + 1
        for (i in 0 until count) {
            val x = i * segWidth
            val color = when (i % 3) {
                0 -> primary
                1 -> gold
                else -> tertiary
            }
            val path = Path().apply {
                moveTo(x, size.height)
                lineTo(x + segWidth * 0.5f, 0f)
                lineTo(x + segWidth, size.height)
                close()
            }
            drawPath(path = path, color = color.copy(alpha = 0.72f))
        }
    }
}

private fun DrawScope.drawEightPointUyghurStar(
    center: Offset,
    outerRadius: Float,
    innerRadius: Float,
    color: Color,
    strokeWidth: Float
) {
    val path = Path()
    val points = 16
    for (i in 0 until points) {
        val angle = (i * PI / 8.0) - PI / 2.0
        val r = if (i % 2 == 0) outerRadius else innerRadius
        val x = center.x + (r * cos(angle)).toFloat()
        val y = center.y + (r * sin(angle)).toFloat()
        if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
    }
    path.close()
    drawPath(path = path, color = color, style = Stroke(width = strokeWidth))
}

private fun DrawScope.drawDiamondMotif(
    center: Offset,
    radius: Float,
    color: Color,
    strokeWidth: Float
) {
    val path = Path().apply {
        moveTo(center.x, center.y - radius)
        lineTo(center.x + radius, center.y)
        lineTo(center.x, center.y + radius)
        lineTo(center.x - radius, center.y)
        close()
    }
    drawPath(path = path, color = color, style = Stroke(width = strokeWidth))
}
