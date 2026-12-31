package com.emreaydindev.itudiary.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

/** The app's own line icons on a 24-unit grid. */
object Icons {
    val Today = icon("today", "M4 7h16 M4 12h10 M4 17h6 M18.5 13.5v6 M15.5 16.5h6")
    val Program = icon("program", "M4 5h6v6h-6z M14 5h6v9h-6z M4 15h6v4h-6z M14 18h6")
    val Courses = icon("courses", "M5 4.5h11a3 3 0 0 1 3 3v12h-11a3 3 0 0 1 -3 -3z M5 16.5a3 3 0 0 1 3 -3h11 M9 8.5h6")
    val Deadlines = icon("deadlines", "M12 4a8 8 0 1 0 0 16a8 8 0 1 0 0 -16 M12 8v4.5l3 2")
    val Notes = icon("notes", "M3.5 7.5a2 2 0 0 1 2 -2h3.7l2.2 2.5h7.1a2 2 0 0 1 2 2v7a2 2 0 0 1 -2 2h-13a2 2 0 0 1 -2 -2z")
    val Settings = icon("settings", "M4 8h9 M17 8h3 M15 6v4 M4 16h3 M11 16h9 M9 14v4")
    val Back = icon("back", "M14.5 5.5l-6.5 6.5l6.5 6.5")
    val Plus = icon("plus", "M12 5v14 M5 12h14")
    val Check = icon("check", "M5 12.5l4.5 4.5l9.5 -10")
    val Cross = icon("cross", "M6 6l12 12 M18 6l-12 12")
    val Slash = icon("slash", "M12 4a8 8 0 1 0 0 16a8 8 0 1 0 0 -16 M6.5 17.5l11 -11")
    val Search = icon("search", "M10.5 4.5a6 6 0 1 0 0 12a6 6 0 1 0 0 -12 M15 15l5 5")
    val Sync = icon("sync", "M5 11a7 7 0 0 1 12.5 -3.5l1.5 1.5 M19 4.5v4.5h-4.5 M19 13a7 7 0 0 1 -12.5 3.5l-1.5 -1.5 M5 19.5v-4.5h4.5")
    val File = icon("file", "M6 4h8l4 4v12h-12z M14 4v4h4 M9 13h6 M9 16h4")
    val Download = icon("download", "M12 4v11 M7.5 11l4.5 4.5l4.5 -4.5 M5 20h14")
    val Trash = icon("trash", "M5 7h14 M10 4h4 M7 7l1 13h8l1 -13")
    val Pin = icon("pin", "M12 21c-4 -4.5 -6 -7.5 -6 -10.5a6 6 0 0 1 12 0c0 3 -2 6 -6 10.5z M12 8.5a2 2 0 1 0 0 4a2 2 0 1 0 0 -4")
    val FolderAdd = icon("folder-add", "M3.5 7.5a2 2 0 0 1 2 -2h3.7l2.2 2.5h7.1a2 2 0 0 1 2 2v7a2 2 0 0 1 -2 2h-13a2 2 0 0 1 -2 -2z M12 11v5 M9.5 13.5h5")

    private fun icon(name: String, path: String): ImageVector =
        ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).addPath(
            pathData = addPathNodes(path),
            stroke = SolidColor(Color.White),
            strokeLineWidth = 1.7f,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round,
        ).build()
}
