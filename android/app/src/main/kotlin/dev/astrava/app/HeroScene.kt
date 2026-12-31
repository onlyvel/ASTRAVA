package dev.astrava.app

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.sin
import kotlinx.coroutines.launch

/*
 * ASTRA's own art: an isometric voxel island drawn in code, with the official
 * emblem hovering over a beacon. No game textures or images are used.
 */

private data class Cell(val x: Int, val y: Int, val z: Int)

private enum class Block(val top: Color, val left: Color, val right: Color) {
    TURF(Color(0xFF425A80), Color(0xFF243452), Color(0xFF1B2842)),
    SOIL(Color(0xFF283754), Color(0xFF1F2D48), Color(0xFF172238)),
    STONE(Color(0xFF222F48), Color(0xFF182339), Color(0xFF111A2C)),
    TRUNK(Color(0xFF3C4862), Color(0xFF2A344A), Color(0xFF1E273A)),
    LEAF(Color(0xFF68809F), Color(0xFF3E5273), Color(0xFF2E3F5C)),
    PALE(Color(0xFFC1D3DB), Color(0xFF788CA5), Color(0xFF5C708C)),
    WATER(Color(0xFF6E8CB6), Color(0xFF243452), Color(0xFF1B2842)),
    GLOW(Color(0xFFF8F9FF), Color(0xFFC1D3DB), Color(0xFFA0B6C8))
}

/** Stable pseudo-random value in 0..1, so the island is the same every time. */
private fun noise(x: Int, y: Int): Float {
    var n = (x * 374761393L + y * 668265263L) and 0x7fffffffL
    n = ((n xor (n shr 13)) * 1274126177L) and 0x7fffffffL
    return (n % 1000L) / 1000f
}

private fun buildIsland(): Map<Cell, Block> {
    val cells = HashMap<Cell, Block>()
    val radius = 4.6f
    for (x in -5..5) {
        for (y in -5..5) {
            val distance = kotlin.math.sqrt((x * x + y * y).toFloat()) + noise(x + 9, y + 9) * 0.7f
            if (distance > radius) continue
            var top = 0
            if (x <= -2 && y <= 0) top = 1
            if (x <= -2 && y <= -3) top = 2
            val depth = ((radius - distance) * 1.05f + noise(x + 31, y + 7) * 1.6f).toInt()
            for (z in -depth..top) {
                cells[Cell(x, y, z)] = when {
                    z == top -> Block.TURF
                    z >= -1 -> Block.SOIL
                    else -> Block.STONE
                }
            }
        }
    }
    // A broad tree on the left and a slim one at the back.
    cells[Cell(-4, 1, 1)] = Block.TRUNK
    cells[Cell(-4, 1, 2)] = Block.TRUNK
    for (dx in -1..1) for (dy in -1..1) cells[Cell(-4 + dx, 1 + dy, 3)] = Block.LEAF
    for ((dx, dy) in listOf(0 to 0, 1 to 0, -1 to 0, 0 to 1, 0 to -1)) cells[Cell(-4 + dx, 1 + dy, 4)] = Block.LEAF
    cells[Cell(2, -3, 1)] = Block.TRUNK
    for ((dx, dy) in listOf(0 to 0, 1 to 0, 0 to 1, 1 to 1)) cells[Cell(2 + dx, -4 + dy, 2)] = Block.LEAF
    cells[Cell(2, -3, 3)] = Block.LEAF
    for ((x, y) in listOf(1 to 3, 2 to 2, 2 to 3, 3 to 1, 3 to 2)) {
        val cell = Cell(x, y, 0)
        if (cell in cells) cells[cell] = Block.WATER
    }
    for (x in 0..1) for (y in 0..1) cells[Cell(x, y, 0)] = Block.PALE
    return cells
}

/** A quarter turn around the middle of the beacon pedestal. */
private fun turned(cells: Map<Cell, Block>, turns: Int): Map<Cell, Block> {
    var result = cells
    repeat(turns % 4) { result = result.entries.associate { (c, b) -> Cell(1 - c.y, c.x, c.z) to b } }
    return result
}

private class Face(val path: Path, val color: Color, val rim: Path? = null)

private fun quad(a: Offset, b: Offset, c: Offset, d: Offset) = Path().apply {
    moveTo(a.x, a.y)
    lineTo(b.x, b.y)
    lineTo(c.x, c.y)
    lineTo(d.x, d.y)
    close()
}

/** The visible faces of one cube whose top diamond is centred on [at]; [lift] lightens the top. */
private fun faces(
    at: Offset,
    w: Float,
    block: Block,
    top: Boolean,
    left: Boolean,
    right: Boolean,
    lift: Float = 0f
): List<Face> {
    val h = w / 2f
    val west = Offset(at.x - w, at.y)
    val north = Offset(at.x, at.y - h)
    val east = Offset(at.x + w, at.y)
    val south = Offset(at.x, at.y + h)
    val down = Offset(0f, w)
    return buildList {
        if (top) {
            val rim = Path().apply {
                moveTo(west.x, west.y)
                lineTo(north.x, north.y)
                lineTo(east.x, east.y)
            }
            add(Face(quad(west, north, east, south), lerp(block.top, Color.White, lift), rim))
        }
        if (left) add(Face(quad(west, south, south + down, west + down), block.left))
        if (right) add(Face(quad(south, east, east + down, south + down), block.right))
    }
}

/** Faces in painter's order, leaving out those a neighbour hides. */
private fun project(cells: Map<Cell, Block>, origin: Offset, w: Float): List<Face> =
    cells.keys.sortedWith(compareBy<Cell> { it.x + it.y }.thenBy { it.z }.thenBy { it.x }).flatMap { c ->
        faces(
            Offset(origin.x + (c.x - c.y) * w, origin.y + (c.x + c.y) * w / 2f - c.z * w),
            w,
            cells.getValue(c),
            top = Cell(c.x, c.y, c.z + 1) !in cells,
            left = Cell(c.x, c.y + 1, c.z) !in cells,
            right = Cell(c.x + 1, c.y, c.z) !in cells,
            lift = noise(c.x + 17, c.y + 23) * 0.07f
        )
    }

private fun DrawScope.drawFaces(faces: List<Face>) {
    val rim = Stroke(1.dp.toPx())
    faces.forEach { face ->
        drawPath(face.path, face.color)
        face.rim?.let { drawPath(it, Color(0x47E1EBF5), style = rim) }
    }
}

/** A value looping over one full circle, or held still when motion is off. */
@Composable
private fun loopingPhase(period: Int): State<Float> {
    if (!motionEnabled()) return remember { mutableStateOf(0f) }
    return rememberInfiniteTransition(label = "scene").animateFloat(
        initialValue = 0f,
        targetValue = (2 * PI).toFloat(),
        animationSpec = infiniteRepeatable(tween(period, easing = LinearEasing), RepeatMode.Restart),
        label = "phase"
    )
}

/**
 * Night sky, island and emblem. They stand beside the text where there is room
 * ([textWidth] from the start), or in the corner above the launch control and
 * after the title ([launchHeight], [titleWidth]); whichever draws them larger.
 * Tap the island to turn it, drag sideways to look around it.
 */
@Composable
internal fun HeroScene(
    textWidth: Dp,
    titleWidth: Dp,
    launchHeight: Dp,
    modifier: Modifier = Modifier
) {
    val phase = loopingPhase(7000)
    val scope = rememberCoroutineScope()
    val drag = remember { Animatable(0f) }
    val spin = remember { Animatable(1f) }
    var turns by rememberSaveable { mutableStateOf(0) }
    val tick = rememberTapFeedback()
    val island = remember { buildIsland() }

    BoxWithConstraints(modifier) {
        // The scene is about 16 blocks wide and 16.5 tall, emblem included.
        val beside = minOf(maxHeight / 17f, (maxWidth - textWidth) / 16f)
        val above = minOf((maxHeight - launchHeight) / 17.5f, (maxWidth - titleWidth) / 16f)
        val raised = above > beside
        val block = minOf(if (raised) above else beside, 34.dp).coerceAtLeast(1.dp)
        val visible = block >= 8.dp
        val areaWidth = maxWidth - if (raised) titleWidth else textWidth
        val areaHeight = if (raised) maxHeight - launchHeight else maxHeight
        val centreX = if (visible) maxWidth - areaWidth / 2f else maxWidth * 0.75f
        val centreY = areaHeight / 2f + block * 0.75f

        Canvas(Modifier.fillMaxSize()) {
            drawRect(Brush.verticalGradient(listOf(Color(0xFF0C1426), Color(0xFF111C32), Color(0xFF162239))))
            // One key light behind the emblem.
            val halo = Offset(centreX.toPx(), centreY.toPx() - block.toPx() * 5.6f)
            val reach = size.height * 0.8f
            drawCircle(
                Brush.radialGradient(
                    listOf(Color(0x4D7F9BC2), Color.Transparent), center = halo, radius = reach
                ),
                radius = reach, center = halo
            )
            repeat(30) { index ->
                val x = noise(index, 3) * size.width
                val y = noise(index, 11) * size.height * 0.7f
                val dot = (if (noise(index, 5) > 0.85f) 2f else 1.2f).dp.toPx()
                drawRect(
                    Color(0xFFDCE8F5).copy(alpha = 0.12f + noise(index, 7) * 0.3f),
                    Offset(x, y), Size(dot, dot)
                )
            }
        }

        if (!visible) return@BoxWithConstraints

        // The island is recorded once; floating and dragging only move the layer.
        Canvas(
            Modifier.fillMaxSize().graphicsLayer {
                translationX = drag.value * 0.55f
                translationY = sin(phase.value) * block.toPx() * 0.16f
                val squash = sin(spin.value * PI.toFloat())
                scaleX = 1f - 0.12f * squash
                alpha = 1f - 0.35f * squash
            }.drawWithCache {
                val w = block.toPx()
                val origin = Offset(centreX.toPx(), centreY.toPx())
                val body = project(turned(island, turns), origin, w)
                val beacon = faces(
                    Offset(origin.x, origin.y - w / 2f), w, Block.GLOW, top = true, left = true, right = true
                )
                onDrawBehind {
                    drawFaces(body)
                    drawFaces(beacon)
                }
            }
        ) {}

        val mark = block * 6.4f
        AstravaEmblem(
            mark,
            modifier = Modifier.offset(x = centreX - mark / 2f, y = centreY - block * 5.8f - mark / 2f)
                .graphicsLayer {
                    translationX = drag.value
                    translationY = sin(phase.value + 1.3f) * block.toPx() * 0.3f
                    val squash = sin(spin.value * PI.toFloat())
                    scaleX = 1f + 0.08f * squash
                    scaleY = 1f + 0.08f * squash
                },
            description = null
        )

        Box(
            Modifier.align(Alignment.TopEnd).width(areaWidth).height(areaHeight)
                .pointerInput(Unit) {
                    val limit = 36.dp.toPx()
                    detectHorizontalDragGestures(
                        onDragEnd = { scope.launch { drag.animateTo(0f, spring(dampingRatio = 0.45f)) } },
                        onDragCancel = { scope.launch { drag.animateTo(0f) } }
                    ) { change, amount ->
                        change.consume()
                        scope.launch { drag.snapTo((drag.value + amount * 0.6f).coerceIn(-limit, limit)) }
                    }
                }
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClickLabel = "Turn the island",
                    role = Role.Button
                ) {
                    tick()
                    turns = (turns + 1) % 4
                    scope.launch {
                        spin.snapTo(0f)
                        spin.animateTo(1f, tween(380))
                    }
                }
                .semantics { contentDescription = "Turn the island" }
        )
    }
}
