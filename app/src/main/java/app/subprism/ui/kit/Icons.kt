package app.subprism.ui.kit

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

/** 线性图标，24×24，统一线宽。 */
object Icons {
    val Layers = icon("M3 8l9-4.5L21 8l-9 4.5z M3 12l9 4.5 9-4.5 M3 16l9 4.5 9-4.5")
    val Branch = icon("M4 12h16 M9 12c4 0 4-6 8-6h3 M9 12c4 0 4 6 8 6h3 M17.5 3.5L20 6l-2.5 2.5 M17.5 15.5L20 18l-2.5 2.5")
    val Sliders = icon("M4 8h8 M18 8h2 M4 16h2 M12 16h8 M15 5a3 3 0 1 0 0 6a3 3 0 1 0 0-6z M9 13a3 3 0 1 0 0 6a3 3 0 1 0 0-6z")
    val Plus = icon("M12 5v14 M5 12h14")
    val Back = icon("M15 4l-8 8 8 8", 2.4f)
    val Arrow = icon("M20 12H4.5 M11 5l-7 7 7 7", 2f)
    val Palette = icon("M5 4h9v7H5z M14 6h4v7h-7v3 M9.5 16h3v5h-3z")
    val Copy = icon("M9 9h11v11H9z M15 9V4H4v11h5")
    val Link = icon("M10 14a4.5 4.5 0 0 0 6.4 0l3-3a4.5 4.5 0 0 0-6.4-6.4l-1 1 M14 10a4.5 4.5 0 0 0-6.4 0l-3 3a4.5 4.5 0 0 0 6.4 6.4l1-1")
    val Chevron = icon("M9 6l6 6-6 6", 2.4f)
    val Check = icon("M5 12.5l5 5L19.5 7", 2.4f)
    val Search = icon("M10.5 4a6.5 6.5 0 1 0 0 13a6.5 6.5 0 1 0 0-13z M15.5 15.5L20 20", 2.2f)
    val Close = icon("M7 7l10 10 M17 7L7 17", 2.4f)
    val Apps = icon("M4 4h6v6H4z M14 4h6v6h-6z M4 14h6v6H4z M14 14h6v6h-6z")
    val Globe = icon("M12 3.5a8.5 8.5 0 1 0 0 17a8.5 8.5 0 1 0 0-17z M3.5 12h17 M12 3.5c-5 5-5 12 0 17 M12 3.5c5 5 5 12 0 17")
    val Clock = icon("M12 3.5a8.5 8.5 0 1 0 0 17a8.5 8.5 0 1 0 0-17z M12 7.5V12l3 2")
    val Doc = icon("M6 3.5h8l4 4v13H6z M9 11h6 M9 15h6")
    val Server = icon("M4 5h16v6H4z M4 13h16v6H4z M7.5 8h.01 M7.5 16h.01")
    val Send = icon("M20.5 3.5L3.5 10.5l6.5 3 3 6.5z M20.5 3.5L10 13.5")
    val Refresh = icon("M19.5 12a7.5 7.5 0 1 1-2.2-5.3L19.5 9 M19.5 4.5V9H15")
    val Flag = icon("M6 21V4 M6 4.5h12l-2.5 4 2.5 4H6")
    val Contrast = icon("M12 3.5a8.5 8.5 0 1 0 0 17a8.5 8.5 0 1 0 0-17z M12 3.5v17 M12 8l6.5-2 M12 12h8.5 M12 16l6.5 2")
    val Info = icon("M12 3.5a8.5 8.5 0 1 0 0 17a8.5 8.5 0 1 0 0-17z M12 11v5 M12 8h.01")

    private fun icon(path: String, width: Float = 1.9f) =
        ImageVector.Builder(defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f)
            .addPath(
                pathData = addPathNodes(path), stroke = SolidColor(Color.Black), strokeLineWidth = width,
                strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round,
            ).build()
}
