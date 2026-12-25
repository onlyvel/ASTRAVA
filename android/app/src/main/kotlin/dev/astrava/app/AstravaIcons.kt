package dev.astrava.app

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

/** Small line icons drawn in code, so no icon library is needed. */
internal object AstravaIcons {
    val Home = icon("Home", "M3,11 L12,3.5 L21,11 M5.5,9.5 V20 H18.5 V9.5 M10,20 V14 H14 V20")
    val Projects = icon("Projects", "M3,7 V19 H21 V8.5 H11.5 L9.5,5.5 H3 V7")
    val Resources = icon("Resources", "M12,3 L21,7.5 L12,12 L3,7.5 Z M3,12 L12,16.5 L21,12 M3,16.5 L12,21 L21,16.5")
    val Mods = icon("Mods", "M4,4 H10 V10 H4 Z M14,4 H20 V10 H14 Z M4,14 H10 V20 H4 Z M17,13.5 V20.5 M13.5,17 H20.5")
    val Performance = icon("Performance", "M4,18 A9,9 0 1 1 20,18 M12,14 L16,9.5 M11,14.5 H13")
    val Overlay = icon("Overlay", "M3,5 H21 V19 H3 Z M12,11 H18 V16 H12 Z")
    val Connectors = icon("Connectors", "M9,3 V8 M15,3 V8 M6,8 H18 V11 A6,6 0 0 1 6,11 Z M12,17 V21")
    val Social = icon("Social", "M9,11 A3.5,3.5 0 1 1 9,4 A3.5,3.5 0 0 1 9,11 M3,20 C3,13 15,13 15,20 M16,5 C20,6 20,10 16,11 M18,14.5 C20,15.5 21,17 21,20")
    val Settings = icon("Settings", "M4,7 H13 M17,7 H20 M4,17 H7 M11,17 H20 M15,5 V9 M9,15 V19")
    val About = icon("About", "M12,3 A9,9 0 1 1 12,21 A9,9 0 0 1 12,3 M12,11 V16.5 M12,7.5 V8")
    val Play = icon("Play", "M8,5 L19,12 L8,19 Z")
    val Add = icon("Add", "M12,5 V19 M5,12 H19")
    val Refresh = icon("Refresh", "M19,12 A7,7 0 1 1 16.5,6.6 M17,3 V7 H13")
    val Check = icon("Check", "M5,12.5 L10,17.5 L19,7")
    val Alert = icon("Alert", "M12,4 L21,20 H3 Z M12,10 V14.5 M12,17 V17.3")

    private fun icon(name: String, path: String): ImageVector =
        ImageVector.Builder(
            name = name,
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).addPath(
            pathData = addPathNodes(path),
            stroke = SolidColor(Color.Black),
            strokeLineWidth = 1.7f,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round
        ).build()
}
