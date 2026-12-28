/*
 * Material Design icon geometry: The Android Open Source Project, Apache License 2.0.
 * Adapted from androidx.compose.material:material-icons-extended-android:1.7.6
 * (Filled.Lightbulb, Filled.MoreHoriz, Filled.StarBorder). See assets/licenses/material-icons.txt.
 */
package lamp.app

import androidx.compose.material.icons.materialIcon
import androidx.compose.material.icons.materialPath
import androidx.compose.ui.graphics.vector.ImageVector

/** The three extended icons used by this app, without packaging the full extended collection. */
internal object LampIcons {
    val Lightbulb: ImageVector = materialIcon(name = "Filled.Lightbulb") {
        materialPath {
            moveTo(9f, 21f)
            curveToRelative(0f, 0.5f, 0.4f, 1f, 1f, 1f)
            horizontalLineToRelative(4f)
            curveToRelative(0.6f, 0f, 1f, -0.5f, 1f, -1f)
            verticalLineToRelative(-1f)
            lineTo(9f, 20f)
            verticalLineToRelative(1f)
            close()
            moveTo(12f, 2f)
            curveTo(8.1f, 2f, 5f, 5.1f, 5f, 9f)
            curveToRelative(0f, 2.4f, 1.2f, 4.5f, 3f, 5.7f)
            lineTo(8f, 17f)
            curveToRelative(0f, 0.5f, 0.4f, 1f, 1f, 1f)
            horizontalLineToRelative(6f)
            curveToRelative(0.6f, 0f, 1f, -0.5f, 1f, -1f)
            verticalLineToRelative(-2.3f)
            curveToRelative(1.8f, -1.3f, 3f, -3.4f, 3f, -5.7f)
            curveToRelative(0f, -3.9f, -3.1f, -7f, -7f, -7f)
            close()
        }
    }

    val MoreHoriz: ImageVector = materialIcon(name = "Filled.MoreHoriz") {
        materialPath {
            moveTo(6f, 10f)
            curveToRelative(-1.1f, 0f, -2f, 0.9f, -2f, 2f)
            reflectiveCurveToRelative(0.9f, 2f, 2f, 2f)
            reflectiveCurveToRelative(2f, -0.9f, 2f, -2f)
            reflectiveCurveToRelative(-0.9f, -2f, -2f, -2f)
            close()
            moveTo(18f, 10f)
            curveToRelative(-1.1f, 0f, -2f, 0.9f, -2f, 2f)
            reflectiveCurveToRelative(0.9f, 2f, 2f, 2f)
            reflectiveCurveToRelative(2f, -0.9f, 2f, -2f)
            reflectiveCurveToRelative(-0.9f, -2f, -2f, -2f)
            close()
            moveTo(12f, 10f)
            curveToRelative(-1.1f, 0f, -2f, 0.9f, -2f, 2f)
            reflectiveCurveToRelative(0.9f, 2f, 2f, 2f)
            reflectiveCurveToRelative(2f, -0.9f, 2f, -2f)
            reflectiveCurveToRelative(-0.9f, -2f, -2f, -2f)
            close()
        }
    }

    val StarBorder: ImageVector = materialIcon(name = "Filled.StarBorder") {
        materialPath {
            moveTo(22f, 9.24f)
            lineToRelative(-7.19f, -0.62f)
            lineTo(12f, 2f)
            lineTo(9.19f, 8.63f)
            lineTo(2f, 9.24f)
            lineToRelative(5.46f, 4.73f)
            lineTo(5.82f, 21f)
            lineTo(12f, 17.27f)
            lineTo(18.18f, 21f)
            lineToRelative(-1.63f, -7.03f)
            lineTo(22f, 9.24f)
            close()
            moveTo(12f, 15.4f)
            lineToRelative(-3.76f, 2.27f)
            lineToRelative(1f, -4.28f)
            lineToRelative(-3.32f, -2.88f)
            lineToRelative(4.38f, -0.38f)
            lineTo(12f, 6.1f)
            lineToRelative(1.71f, 4.04f)
            lineToRelative(4.38f, 0.38f)
            lineToRelative(-3.32f, 2.88f)
            lineToRelative(1f, 4.28f)
            lineTo(12f, 15.4f)
            close()
        }
    }
}
