package id.ac.pens.care.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

internal val Screwdriver = ImageVector.Builder("Obeng", 24.dp, 24.dp, 24f, 24f).apply {
    path(fill = SolidColor(Color.Black)) {
        moveTo(18f, 2f); lineTo(22f, 6f); lineTo(18f, 9f); lineTo(16.5f, 8.5f)
        lineTo(11f, 14f); lineTo(12f, 15f); lineTo(6f, 21f)
        quadTo(4f, 23f, 2f, 21f); quadTo(0f, 19f, 2f, 17f)
        lineTo(8f, 11f); lineTo(9f, 12f); lineTo(14.5f, 6.5f); lineTo(14f, 5f); close()
    }
}.build()
