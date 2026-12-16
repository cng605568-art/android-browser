// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.cng605568art.browser.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

/**
 * The browser's icon set: 24 dp line icons with a 1.75 dp stroke and round joins, drawn from
 * SVG path data so no icon library is needed. Icons are tinted by Material's LocalContentColor.
 */
object BrowserIcons {
    val Back = line("Back", "M19 12H5 M12 19L5 12L12 5")
    val Forward = line("Forward", "M5 12H19 M12 5L19 12L12 19")
    val Reload = line("Reload", "M20.5 12A8.5 8.5 0 1 1 18 6L20.5 8.5 M20.5 3.5V8.5H15.5")
    val Close = line("Close", "M18 6L6 18 M6 6L18 18")
    val Add = line("Add", "M12 5V19 M5 12H19")
    val Lock = line("Lock", rect(5f, 11f, 14f, 10f, 2f) + " M8 11V7.5A4 4 0 0 1 16 7.5V11")
    val Warning = line(
        "Warning",
        "M10.29 3.86L1.82 18A2 2 0 0 0 3.53 21H20.47A2 2 0 0 0 22.18 18L13.71 3.86A2 2 0 0 0 10.29 3.86Z M12 9V13 M12 17H12.01",
    )
    val Globe = line(
        "Globe",
        circle(12f, 12f, 9.5f) + " M2.5 12H21.5 M12 2.5C14.6 5 15.8 8.4 15.8 12C15.8 15.6 14.6 19 12 21.5C9.4 19 8.2 15.6 8.2 12C8.2 8.4 9.4 5 12 2.5Z",
    )
    val Star = line("Star", STAR)
    val StarFilled = filled("Star filled", STAR)
    val Bookmarks = line("Bookmarks", "M19 21L12 16L5 21V5A2 2 0 0 1 7 3H17A2 2 0 0 1 19 5Z")
    val Tabs = line("Tabs", rect(3f, 7f, 14f, 14f, 2f) + " M7 7V5A2 2 0 0 1 9 3H19A2 2 0 0 1 21 5V15A2 2 0 0 1 19 17H17")
    val Extensions = line("Add-ons", "M4 9H8.5A2.25 2.25 0 1 1 13 9H17V12.5A2.25 2.25 0 1 1 17 17V21H4Z")
    val Settings = line("Settings", "M4 21V14 M4 10V3 M12 21V12 M12 8V3 M20 21V16 M20 12V3 M1.5 14H6.5 M9.5 8H14.5 M17.5 16H22.5")
    val Desktop = line("Desktop site", rect(2.5f, 3.5f, 19f, 13f, 2f) + " M8 20.5H16 M12 16.5V20.5")
    val Phone = line("Mobile site", rect(6.5f, 2.5f, 11f, 19f, 2f) + " M11 18H13")
    val Download = line("Download", "M12 3V15 M7 10L12 15L17 10 M5 20.5H19")
    val Upload = line("Upload", "M12 15V3 M7 8L12 3L17 8 M5 20.5H19")
    val Share = line("Share", "M4 12V19.5A1.5 1.5 0 0 0 5.5 21H18.5A1.5 1.5 0 0 0 20 19.5V12 M16 6.5L12 2.5L8 6.5 M12 2.5V15")
    val Search = line("Search", circle(11f, 11f, 7f) + " M20.5 20.5L16 16")
    val Delete = line("Delete", "M3 6H21 M19 6V20A2 2 0 0 1 17 22H7A2 2 0 0 1 5 20V6 M8.5 6V4A2 2 0 0 1 10.5 2H13.5A2 2 0 0 1 15.5 4V6")
    val Pin = line("Pin", "M9 3H15 M10 3V10L6 15H18L14 10V3 M12 15V21")
    val Code = line("Code", "M16 18L22 12L16 6 M8 6L2 12L8 18")
    val Check = line("Check", "M20 6L9 17L4 12")
    val Copy = line("Copy", rect(9f, 9f, 12.5f, 12.5f, 2f) + " M5 15H4.5A2 2 0 0 1 2.5 13V4.5A2 2 0 0 1 4.5 2.5H13A2 2 0 0 1 15 4.5V5")
    val OpenInNew = line("Open in new tab", "M15 3H21V9 M10 14L21 3 M18 13V19A2 2 0 0 1 16 21H5A2 2 0 0 1 3 19V8A2 2 0 0 1 5 6H11")
    val Folder = line("Folder", "M4 20H20A2 2 0 0 0 22 18V8A2 2 0 0 0 20 6H12L10 4H4A2 2 0 0 0 2 6V18A2 2 0 0 0 4 20Z")
    val Edit = line("Edit", "M16.5 3.5L20.5 7.5L8 20H4V16Z")
    val GridView = line("Grid view", rect(3f, 3f, 7.5f, 7.5f, 1.5f) + " " + rect(13.5f, 3f, 7.5f, 7.5f, 1.5f) + " " + rect(3f, 13.5f, 7.5f, 7.5f, 1.5f) + " " + rect(13.5f, 13.5f, 7.5f, 7.5f, 1.5f))
    val ListView = line("List view", "M9 6H21 M9 12H21 M9 18H21 M3.5 6H4.5 M3.5 12H4.5 M3.5 18H4.5")
    val ChevronRight = line("Open", "M9 18L15 12L9 6")
    val Restore = line("Reopen closed tab", "M3 12A9 9 0 1 0 6 5.3L3 8 M3 3V8H8")
    val Info = line("Information", circle(12f, 12f, 9.5f) + " M12 16V11.5 M12 8H12.01")
    val More = filled("More", circle(12f, 5f, 1.75f) + " " + circle(12f, 12f, 1.75f) + " " + circle(12f, 19f, 1.75f))
    val History = line("History", circle(12f, 12f, 9.5f) + " M12 7V12L15.5 14")
    val Private = line(
        "Private",
        "M2.5 8.5C2.5 7.4 3.4 6.5 4.5 6.5H19.5C20.6 6.5 21.5 7.4 21.5 8.5V10.5C21.5 14.4 18.9 17.5 15.5 17.5C13.9 17.5 12.8 16.4 12 15C11.2 16.4 10.1 17.5 8.5 17.5C5.1 17.5 2.5 14.4 2.5 10.5Z" +
            " M6.5 11.5H9.5 M14.5 11.5H17.5",
    )
    val Reader = line("Reader view", "M2.5 5.5C5 4.5 9 4.3 12 6.5C15 4.3 19 4.5 21.5 5.5V19C19 18 15 17.8 12 20C9 17.8 5 18 2.5 19Z M12 6.5V20")
    val Key = line("Password", circle(7.5f, 15.5f, 4.5f) + " M10.7 12.3L20.5 2.5 M16 7L19 10 M18.5 4.5L21 7")
    val Eye = line("Show", "M2 12C4.5 7.3 8 5 12 5C16 5 19.5 7.3 22 12C19.5 16.7 16 19 12 19C8 19 4.5 16.7 2 12Z " + circle(12f, 12f, 3f))
    val EyeOff = line(
        "Hide",
        "M2 12C4.5 7.3 8 5 12 5C16 5 19.5 7.3 22 12C19.5 16.7 16 19 12 19C8 19 4.5 16.7 2 12Z " + circle(12f, 12f, 3f) + " M3 3L21 21",
    )
    val ChevronUp = line("Previous", "M18 15L12 9L6 15")
    val ChevronDown = line("Next", "M6 9L12 15L18 9")
    val Notifications = line("Notifications", "M6 9A6 6 0 0 1 18 9V14L20 17H4L6 14Z M10 20.5H14")
    val Permissions = line("Site permissions", "M12 2.5L20 5.5V11.5C20 16.2 16.6 20.1 12 21.5C7.4 20.1 4 16.2 4 11.5V5.5Z M8.5 12L11 14.5L15.5 10")

    private const val STAR =
        "M12 2.5L14.94 8.46L21.5 9.41L16.75 14.04L17.87 20.58L12 17.5L6.13 20.58L7.25 14.04L2.5 9.41L9.06 8.46Z"

    private fun line(name: String, path: String): ImageVector =
        ImageVector.Builder(name = name, defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f)
            .addPath(
                pathData = addPathNodes(path),
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.75f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
            .build()

    private fun filled(name: String, path: String): ImageVector =
        ImageVector.Builder(name = name, defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f)
            .addPath(pathData = addPathNodes(path), fill = SolidColor(Color.Black))
            .build()

    private fun circle(cx: Float, cy: Float, r: Float): String =
        "M${cx - r} ${cy}A$r $r 0 1 0 ${cx + r} ${cy}A$r $r 0 1 0 ${cx - r} ${cy}Z"

    private fun rect(x: Float, y: Float, w: Float, h: Float, r: Float): String =
        "M${x + r} ${y}H${x + w - r}A$r $r 0 0 1 ${x + w} ${y + r}V${y + h - r}A$r $r 0 0 1 ${x + w - r} ${y + h}" +
            "H${x + r}A$r $r 0 0 1 $x ${y + h - r}V${y + r}A$r $r 0 0 1 ${x + r} ${y}Z"
}
