package dev.astrava.app

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

/** Line icons on a 24dp grid with angular joints, drawn in code. */
internal object AstravaIcons {
    val Home = icon("Home", "M3,11 L12,3.5 L21,11 M5.5,9.5 V20 H18.5 V9.5 M10,20 V14 H14 V20")
    val Projects = icon("Projects", "M3,6 H9.5 L11.5,8.5 H21 V19 H3 Z M3,11.5 H21")
    val Resources = icon("Resources", "M12,3 L21,7.5 L12,12 L3,7.5 Z M3,12 L12,16.5 L21,12 M3,16.5 L12,21 L21,16.5")
    val Mods = icon("Mods", "M4,4 H10 V10 H4 Z M14,4 H20 V10 H14 Z M4,14 H10 V20 H4 Z M17,13.5 V20.5 M13.5,17 H20.5")
    val Performance = icon("Performance", "M4,18 A9,9 0 1 1 20,18 M12,14 L16,9.5 M11,14.5 H13")
    val Overlay = icon("Overlay", "M3,5 H21 V19 H3 Z M12,11 H18 V16 H12 Z")
    val Connectors = icon("Connectors", "M9,3 V8 M15,3 V8 M6,8 H18 V12 L15,17 H9 L6,12 Z M12,17 V21")
    val Social = icon("Social", "M9,11 L6,9 V6 L9,4 L12,6 V9 Z M3,20 V17 L7,14.5 H11 L15,17 V20 M16,5 L18,6.5 V9 L16,10.5 M18,14.5 L21,17 V20")
    val Settings = icon("Settings", "M4,7 H13 M17,7 H20 M4,17 H7 M11,17 H20 M13,5 H17 V9 H13 Z M7,15 H11 V19 H7 Z")
    val About = icon("About", "M8,3 H16 L21,8 V16 L16,21 H8 L3,16 V8 Z M12,11 V16.5 M12,7.5 V8")
    val Play = icon("Play", "M8,5 L19,12 L8,19 Z")
    val Add = icon("Add", "M12,5 V19 M5,12 H19")
    val Import = icon("Import", "M12,4 V15 M7,10.5 L12,15.5 L17,10.5 M4,17 V20 H20 V17")
    val Refresh = icon("Refresh", "M19,12 A7,7 0 1 1 16.5,6.6 M17,3 V7 H13")
    val Check = icon("Check", "M5,12.5 L10,17.5 L19,7")
    val Close = icon("Close", "M6,6 L18,18 M18,6 L6,18")
    val Alert = icon("Alert", "M12,4 L21,20 H3 Z M12,10 V14.5 M12,17 V17.3")
    val Edit = icon("Edit", "M4,20 V16 L15,5 L19,9 L8,20 Z M13,7 L17,11")
    val Trash = icon("Trash", "M4,7 H20 M9,7 V4 H15 V7 M6,7 L7,20 H17 L18,7 M10,11 V16 M14,11 V16")
    val Chevron = icon("Chevron", "M9,5 L16,12 L9,19")
    val ChevronDown = icon("ChevronDown", "M5,9 L12,16 L19,9")
    val Cube = icon("Cube", "M12,3 L20,7.5 V16.5 L12,21 L4,16.5 V7.5 Z M4,7.5 L12,12 L20,7.5 M12,12 V21")
    val Code = icon("Code", "M8,7 L3,12 L8,17 M16,7 L21,12 L16,17 M13.5,5 L10.5,19")
    val Person = icon("Person", "M9,4 H15 V10 H9 Z M4,20 V16 L8,13.5 H16 L20,16 V20 Z")
    val Memory = icon("Memory", "M6,6 H18 V18 H6 Z M9.5,9.5 H14.5 V14.5 H9.5 Z M9,3 V6 M15,3 V6 M9,18 V21 M15,18 V21 M3,9 H6 M3,15 H6 M18,9 H21 M18,15 H21")
    val Storage = icon("Storage", "M4,5 H20 V10 H4 Z M4,14 H20 V19 H4 Z M7,7.5 H8 M7,16.5 H8")
    val Power = icon("Power", "M13,3 L5,13.5 H11 L10,21 L19,10 H13 Z")
    val Shield = icon("Shield", "M12,3 L20,6 V12 L12,21 L4,12 V6 Z M8.5,11.5 L11,14 L15.5,9")
    val External = icon("External", "M13,4 H20 V11 M20,4 L11,13 M9,5 H4 V20 H19 V15")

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
            strokeLineJoin = StrokeJoin.Miter
        ).build()
}
