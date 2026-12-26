package dev.astrava.app

import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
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
        (base + sin(index * 0.47f + phase) * amplitude + sin(index * 0.13f + phase * 2f) * amplitude).roundToInt()

    fun topOf(index: Int, base: Float, amplitude: Float, phase: Float): Float =
        waterTop - level(index / 2, base, amplitude, phase) * block

    fun terrain(base: Float, amplitude: Float, phase: Float): Path = Path().apply {
        moveTo(0f, waterTop)
        for (index in 0 until columns) {
            val top = topOf(index, base, amplitude, phase)
            lineTo(index * block, top)
            lineTo((index + 1) * block, top)
        }
        lineTo(columns * block, waterTop)
        close()
    }

    /** A lit edge along the top of each column gives the terrain its block shape. */
    fun caps(base: Float, amplitude: Float, phase: Float): Path = Path().apply {
        for (index in 0 until columns) {
            val top = topOf(index, base, amplitude, phase)
            addRect(Rect(index * block, top, (index + 1) * block, top + block * 0.28f))
        }
    }

    val far = terrain(9f, 2.8f, 0.6f)
    val middle = terrain(5.5f, 2f, 2.9f)
    val near = terrain(2.4f, 1.1f, 4.4f)
    val middleCaps = caps(5.5f, 2f, 2.9f)
    val nearCaps = caps(2.4f, 1.1f, 4.4f)

    val trunks = Path()
    val leaves = Path()
    val leafLight = Path()
    // Trees stay on the open right-hand side, away from the headline.
    var column = (columns * 0.5f).toInt()
    var spacing = 9
    while (column < columns - 4) {
        val ground = topOf(column, 2.4f, 1.1f, 4.4f)
        val x = column * block
        fun at(left: Float, up: Float, right: Float, down: Float) =
            Rect(x + left * block, ground - up * block, x + right * block, ground - down * block)
        trunks.addRect(at(0f, 2f, 1f, 0f))
        leaves.addRect(at(-2f, 4f, 3f, 2f))
        leaves.addRect(at(-1f, 5f, 2f, 4f))
        leafLight.addRect(at(-1f, 5f, 2f, 4.7f))
        leafLight.addRect(at(-2f, 4f, -1f, 3.7f))
        leafLight.addRect(at(2f, 4f, 3f, 3.7f))
        column += spacing
        spacing = if (spacing == 9) 14 else 9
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
        // A shaded edge and an irregular patch of craters keep it from reading as a die.
        val crater = Color(0xFFC1D3DB)
        drawRect(crater, Offset(moon.x + moonSize - block * 0.45f, moon.y), Size(block * 0.45f, moonSize))
        drawRect(crater, Offset(moon.x + block * 0.45f, moon.y + block * 0.55f), Size(block * 1.15f, block * 0.6f))
        drawRect(crater, Offset(moon.x + block * 0.45f, moon.y + block * 1.15f), Size(block * 0.55f, block * 0.45f))
        drawRect(crater, Offset(moon.x + block * 1.35f, moon.y + block * 2.05f), Size(block * 0.45f, block * 0.45f))
        drawPath(far, Color(0xFF364C70))
        drawPath(middle, Color(0xFF223454))
        drawPath(middleCaps, Astrava.Silver.copy(alpha = 0.14f))
        drawPath(near, Color(0xFF101A2E))
        drawPath(nearCaps, Astrava.Silver.copy(alpha = 0.12f))
        drawPath(trunks, Color(0xFF0C1322))
        drawPath(leaves, Color(0xFF1B2D47))
        drawPath(leafLight, Color(0xFF34496A))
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
