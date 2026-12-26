package dev.astrava.app

import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Original voxel night landscape: square moon, stars, three layers of stepped
 * terrain, block trees and water. Geometry is computed once per size and the
 * scene is static, so it costs nothing while idle.
 */
internal fun Modifier.voxelScenery(): Modifier = drawWithCache {
    val width = size.width
    val height = size.height
    val block = (height / 20f).coerceAtLeast(4f)
    val columns = (width / block).toInt() + 2
    val waterTop = height - block * 2f

    fun level(index: Int, base: Float, amplitude: Float, phase: Float): Int =
        (base + sin(index * 0.23f + phase) * amplitude + sin(index * 0.071f + phase * 2f) * amplitude).roundToInt()

    fun terrain(base: Float, amplitude: Float, phase: Float): Path = Path().apply {
        moveTo(0f, waterTop)
        for (index in 0 until columns) {
            val top = waterTop - level(index / 2, base, amplitude, phase) * block
            lineTo(index * block, top)
            lineTo((index + 1) * block, top)
        }
        lineTo(columns * block, waterTop)
        close()
    }

    val far = terrain(9f, 2.4f, 0.6f)
    val middle = terrain(6f, 1.8f, 2.9f)
    val near = terrain(2.6f, 1.1f, 4.4f)

    val trees = Path().apply {
        var index = 5
        var step = 7
        while (index < columns - 3) {
            val ground = waterTop - level(index / 2, 2.6f, 1.1f, 4.4f) * block
            val x = index * block
            addRect(androidx.compose.ui.geometry.Rect(x, ground - block * 2f, x + block, ground))
            addRect(androidx.compose.ui.geometry.Rect(x - block, ground - block * 4f, x + block * 2f, ground - block * 2f))
            addRect(androidx.compose.ui.geometry.Rect(x, ground - block * 5f, x + block, ground - block * 4f))
            index += step
            step = if (step == 7) 12 else 7
        }
    }

    val sky = Brush.verticalGradient(
        listOf(Color(0xFF101A2F), Color(0xFF233450), Color(0xFF4B5D78)),
        startY = 0f,
        endY = height
    )
    val moonSize = block * 3f
    val moon = Offset(width * 0.79f, height * 0.13f)
    val halo = Brush.radialGradient(
        listOf(Astrava.Silver.copy(alpha = 0.3f), Color.Transparent),
        center = Offset(moon.x + moonSize / 2f, moon.y + moonSize / 2f),
        radius = height * 0.6f
    )
    val scrim = Brush.horizontalGradient(
        0f to Astrava.Midnight.copy(alpha = 0.92f),
        0.42f to Astrava.Midnight.copy(alpha = 0.6f),
        0.75f to Color.Transparent,
        startX = 0f,
        endX = width
    )
    val starSize = (block * 0.22f).coerceAtLeast(2f)

    onDrawBehind {
        drawRect(sky)
        for (star in 1..36) {
            val x = (star * 0.618034f % 1f) * width
            val y = (star * 0.414214f % 1f) * height * 0.48f
            drawRect(
                Astrava.White.copy(alpha = if (star % 3 == 0) 0.55f else 0.25f),
                topLeft = Offset(x, y),
                size = Size(starSize, starSize)
            )
        }
        drawRect(halo)
        drawRect(Color(0xFFE6EDF2), topLeft = moon, size = Size(moonSize, moonSize))
        drawRect(Color(0xFFC1D3DB), topLeft = Offset(moon.x + block, moon.y + block), size = Size(block, block))
        drawPath(far, Color(0xFF2E405E))
        drawPath(middle, Color(0xFF1D2C47))
        drawPath(near, Color(0xFF111C31))
        drawPath(trees, Color(0xFF111C31))
        drawRect(Color(0xFF182743), topLeft = Offset(0f, waterTop), size = Size(width, height - waterTop))
        for (ripple in 0..5) {
            drawRect(
                Astrava.Silver.copy(alpha = 0.22f - ripple * 0.025f),
                topLeft = Offset(moon.x - block * (ripple % 3), waterTop + ripple * block * 0.32f),
                size = Size(block * (4 - ripple % 3), block * 0.12f)
            )
        }
        drawRect(scrim)
    }
}
