package com.telefam.forrum.ui.icons

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/**
 * Consistent Lucide stroke iconography (24dp viewport, 2dp rounded strokes)
 * bundled locally with zero external runtime dependencies.
 */
object LucideIcons {

    val ChevronRight: ImageVector by lazy {
        lucideIcon("ChevronRight") {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 2.4f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(9f, 18f)
                lineTo(15f, 12f)
                lineTo(9f, 6f)
            }
        }
    }

    val ChevronLeft: ImageVector by lazy {
        lucideIcon("ChevronLeft") {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 2.4f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(15f, 18f)
                lineTo(9f, 12f)
                lineTo(15f, 6f)
            }
        }
    }

    val Camera: ImageVector by lazy {
        lucideIcon("Camera") {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 2.0f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(23f, 19f)
                arcTo(2f, 2f, 0f, false, true, 21f, 21f)
                lineTo(3f, 21f)
                arcTo(2f, 2f, 0f, false, true, 1f, 19f)
                lineTo(1f, 8f)
                arcTo(2f, 2f, 0f, false, true, 3f, 6f)
                lineTo(7f, 6f)
                lineTo(9f, 3f)
                lineTo(15f, 3f)
                lineTo(17f, 6f)
                lineTo(21f, 6f)
                arcTo(2f, 2f, 0f, false, true, 23f, 8f)
                close()
                moveTo(16f, 13f)
                arcTo(4f, 4f, 0f, true, true, 8f, 13f)
                arcTo(4f, 4f, 0f, true, true, 16f, 13f)
            }
        }
    }

    val ChevronDown: ImageVector by lazy {
        lucideIcon("ChevronDown") {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 2.2f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(6f, 9f)
                lineTo(12f, 15f)
                lineTo(18f, 9f)
            }
        }
    }

    val ArrowLeft: ImageVector by lazy {
        lucideIcon("ArrowLeft") {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 2.0f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(19f, 12f)
                lineTo(5f, 12f)
                moveTo(12f, 19f)
                lineTo(5f, 12f)
                lineTo(12f, 5f)
            }
        }
    }

    val Check: ImageVector by lazy {
        lucideIcon("Check") {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 2.8f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(20f, 6f)
                lineTo(9f, 17f)
                lineTo(4f, 12f)
            }
        }
    }

    val Send: ImageVector by lazy {
        lucideIcon("Send") {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 2.0f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(22f, 2f)
                lineTo(11f, 13f)
                moveTo(22f, 2f)
                lineTo(15f, 22f)
                lineTo(11f, 13f)
                lineTo(2f, 9f)
                close()
            }
        }
    }

    val PaperPlaneFilled: ImageVector by lazy {
        lucideIcon("PaperPlaneFilled") {
            path(fill = SolidColor(Color.Black)) {
                moveTo(21.8f, 2.2f)
                curveTo(21.5f, 1.9f, 21.1f, 1.8f, 20.7f, 2.0f)
                lineTo(2.4f, 9.8f)
                curveTo(1.7f, 10.1f, 1.7f, 11.1f, 2.5f, 11.4f)
                lineTo(9.4f, 14.0f)
                lineTo(18.0f, 6.2f)
                lineTo(10.8f, 15.1f)
                lineTo(13.6f, 21.5f)
                curveTo(13.9f, 22.2f, 14.9f, 22.2f, 15.2f, 21.4f)
                lineTo(22.0f, 3.3f)
                curveTo(22.2f, 2.9f, 22.1f, 2.5f, 21.8f, 2.2f)
                close()
            }
        }
    }

    val Phone: ImageVector by lazy {
        lucideIcon("Phone") {
            path(
                fill = SolidColor(Color.Black)
            ) {
                moveTo(21.0f, 16.42f)
                lineTo(17.75f, 16.05f)
                curveTo(17.14f, 15.98f, 16.54f, 16.2f, 16.11f, 16.63f)
                lineTo(14.27f, 18.47f)
                curveTo(11.44f, 17.03f, 9.12f, 14.71f, 7.68f, 11.88f)
                lineTo(9.53f, 10.03f)
                curveTo(9.96f, 9.6f, 10.18f, 9.0f, 10.11f, 8.39f)
                lineTo(9.74f, 5.16f)
                curveTo(9.62f, 4.15f, 8.77f, 3.39f, 7.75f, 3.39f)
                lineTo(6.02f, 3.39f)
                curveTo(4.89f, 3.39f, 3.95f, 4.33f, 4.02f, 5.46f)
                curveTo(4.55f, 14.0f, 11.39f, 20.84f, 19.93f, 21.37f)
                curveTo(21.06f, 21.44f, 22.0f, 20.5f, 22.0f, 19.37f)
                lineTo(22.0f, 17.64f)
                curveTo(22.0f, 16.63f, 21.24f, 15.78f, 20.23f, 15.66f)
                close()
            }
        }
    }

    val UserFilled: ImageVector by lazy {
        lucideIcon("UserFilled") {
            path(fill = SolidColor(Color.Black)) {
                moveTo(12f, 12f)
                curveTo(14.76f, 12f, 17f, 9.76f, 17f, 7f)
                curveTo(17f, 4.24f, 14.76f, 2f, 12f, 2f)
                curveTo(9.24f, 2f, 7f, 4.24f, 7f, 7f)
                curveTo(7f, 9.76f, 9.24f, 12f, 12f, 12f)
                close()
                moveTo(12f, 14f)
                curveTo(7.58f, 14f, 4f, 16.69f, 4f, 20f)
                curveTo(4f, 21.1f, 4.9f, 22f, 6f, 22f)
                lineTo(18f, 22f)
                curveTo(19.1f, 22f, 20f, 21.1f, 20f, 20f)
                curveTo(20f, 16.69f, 16.42f, 14f, 12f, 14f)
                close()
            }
        }
    }

    val RefreshCw: ImageVector by lazy {
        lucideIcon("RefreshCw") {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 2.2f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(3f, 12f)
                arcTo(9f, 9f, 0f, false, true, 18.36f, 5.64f)
                lineTo(21f, 8f)
                moveTo(21f, 3f)
                lineTo(21f, 8f)
                lineTo(16f, 8f)
                moveTo(21f, 12f)
                arcTo(9f, 9f, 0f, false, true, 5.64f, 18.36f)
                lineTo(3f, 16f)
                moveTo(8f, 16f)
                lineTo(3f, 16f)
                lineTo(3f, 21f)
            }
        }
    }

    val ShieldCheckFilled: ImageVector by lazy {
        lucideIcon("ShieldCheckFilled") {
            path(fill = SolidColor(Color.Black)) {
                moveTo(12f, 2f)
                lineTo(4f, 5.5f)
                lineTo(4f, 11.2f)
                curveTo(4f, 16.55f, 7.41f, 21.44f, 12f, 22.8f)
                curveTo(16.59f, 21.44f, 20f, 16.55f, 20f, 11.2f)
                lineTo(20f, 5.5f)
                close()
            }
        }
    }

    val ShieldCheckOutline: ImageVector by lazy {
        lucideIcon("ShieldCheckOutline") {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 2.0f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(12f, 22f)
                reflectiveCurveTo(20f, 18f, 20f, 12f)
                lineTo(20f, 5f)
                lineTo(12f, 2f)
                lineTo(4f, 5f)
                lineTo(4f, 12f)
                curveTo(4f, 18f, 12f, 22f, 12f, 22f)
                close()
                moveTo(9f, 12f)
                lineTo(11f, 14f)
                lineTo(15f, 10f)
            }
        }
    }

    val Search: ImageVector by lazy {
        lucideIcon("Search") {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 2.0f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(19f, 11f)
                arcTo(8f, 8f, 0f, true, true, 3f, 11f)
                arcTo(8f, 8f, 0f, true, true, 19f, 11f)
                moveTo(21f, 21f)
                lineTo(16.65f, 16.65f)
            }
        }
    }

    val X: ImageVector by lazy {
        lucideIcon("X") {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 2.2f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(18f, 6f)
                lineTo(6f, 18f)
                moveTo(6f, 6f)
                lineTo(18f, 18f)
            }
        }
    }

    val WifiOff: ImageVector by lazy {
        lucideIcon("WifiOff") {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 2.0f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(2f, 2f)
                lineTo(22f, 22f)
                moveTo(8.5f, 16.5f)
                arcTo(5f, 5f, 0f, false, true, 15.5f, 16.5f)
                moveTo(5f, 12.86f)
                arcTo(10f, 10f, 0f, false, true, 10.17f, 10.17f)
                moveTo(19f, 12.86f)
                arcTo(10f, 10f, 0f, false, false, 16.7f, 11.2f)
                moveTo(2f, 8.82f)
                arcTo(15f, 15f, 0f, false, true, 6.17f, 6.17f)
                moveTo(22f, 8.82f)
                arcTo(15f, 15f, 0f, false, false, 10.56f, 5.05f)
                moveTo(12f, 20f)
                lineTo(12.01f, 20f)
            }
        }
    }

    val AlertCircle: ImageVector by lazy {
        lucideIcon("AlertCircle") {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 2.0f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(22f, 12f)
                arcTo(10f, 10f, 0f, true, true, 2f, 12f)
                arcTo(10f, 10f, 0f, true, true, 22f, 12f)
                moveTo(12f, 8f)
                lineTo(12f, 12f)
                moveTo(12f, 16f)
                lineTo(12.01f, 16f)
            }
        }
    }

    val LogOut: ImageVector by lazy {
        lucideIcon("LogOut") {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 2.0f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(9f, 21f)
                lineTo(5f, 21f)
                arcTo(2f, 2f, 0f, false, true, 3f, 19f)
                lineTo(3f, 5f)
                arcTo(2f, 2f, 0f, false, true, 5f, 3f)
                lineTo(9f, 3f)
                moveTo(16f, 17f)
                lineTo(21f, 12f)
                lineTo(16f, 7f)
                moveTo(21f, 12f)
                lineTo(9f, 12f)
            }
        }
    }

    val Sun: ImageVector by lazy {
        lucideIcon("Sun") {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 2.0f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(16f, 12f)
                arcTo(4f, 4f, 0f, true, true, 8f, 12f)
                arcTo(4f, 4f, 0f, true, true, 16f, 12f)
                moveTo(12f, 2f); lineTo(12f, 4f)
                moveTo(12f, 20f); lineTo(12f, 22f)
                moveTo(4.93f, 4.93f); lineTo(6.34f, 6.34f)
                moveTo(17.66f, 17.66f); lineTo(19.07f, 19.07f)
                moveTo(2f, 12f); lineTo(4f, 12f)
                moveTo(20f, 12f); lineTo(22f, 12f)
                moveTo(6.34f, 17.66f); lineTo(4.93f, 19.07f)
                moveTo(19.07f, 4.93f); lineTo(17.66f, 6.34f)
            }
        }
    }

    val Moon: ImageVector by lazy {
        lucideIcon("Moon") {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 2.0f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(21f, 12.79f)
                arcTo(9f, 9f, 0f, true, true, 11.21f, 3f)
                arcTo(7f, 7f, 0f, false, false, 21f, 12.79f)
                close()
            }
        }
    }

    val Monitor: ImageVector by lazy {
        lucideIcon("Monitor") {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 2.0f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(4f, 3f)
                lineTo(20f, 3f)
                arcTo(2f, 2f, 0f, false, true, 22f, 5f)
                lineTo(22f, 15f)
                arcTo(2f, 2f, 0f, false, true, 20f, 17f)
                lineTo(4f, 17f)
                arcTo(2f, 2f, 0f, false, true, 2f, 15f)
                lineTo(2f, 5f)
                arcTo(2f, 2f, 0f, false, true, 4f, 3f)
                close()
                moveTo(8f, 21f); lineTo(16f, 21f)
                moveTo(12f, 17f); lineTo(12f, 21f)
            }
        }
    }

    val Lock: ImageVector by lazy {
        lucideIcon("Lock") {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 2.0f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(5f, 11f)
                lineTo(19f, 11f)
                arcTo(2f, 2f, 0f, false, true, 21f, 13f)
                lineTo(21f, 20f)
                arcTo(2f, 2f, 0f, false, true, 19f, 22f)
                lineTo(5f, 22f)
                arcTo(2f, 2f, 0f, false, true, 3f, 20f)
                lineTo(3f, 13f)
                arcTo(2f, 2f, 0f, false, true, 5f, 11f)
                close()
                moveTo(7f, 11f)
                lineTo(7f, 7f)
                arcTo(5f, 5f, 0f, false, true, 17f, 7f)
                lineTo(17f, 11f)
            }
        }
    }

    val HomeFilled: ImageVector by lazy {
        lucideIcon("HomeFilled") {
            path(fill = SolidColor(Color.Black)) {
                moveTo(11.3f, 2.3f)
                curveTo(11.7f, 1.95f, 12.3f, 1.95f, 12.7f, 2.3f)
                lineTo(20.7f, 9.2f)
                curveTo(20.9f, 9.38f, 21f, 9.65f, 21f, 9.95f)
                lineTo(21f, 20f)
                curveTo(21f, 21.1f, 20.1f, 22f, 19f, 22f)
                lineTo(15f, 22f)
                curveTo(14.45f, 22f, 14f, 21.55f, 14f, 21f)
                lineTo(14f, 15.5f)
                curveTo(14f, 14.95f, 13.55f, 14.5f, 13f, 14.5f)
                lineTo(11f, 14.5f)
                curveTo(10.45f, 14.5f, 10f, 14.95f, 10f, 15.5f)
                lineTo(10f, 21f)
                curveTo(10f, 21.55f, 9.55f, 22f, 9f, 22f)
                lineTo(5f, 22f)
                curveTo(3.9f, 22f, 3f, 21.1f, 3f, 20f)
                lineTo(3f, 9.95f)
                curveTo(3f, 9.65f, 3.1f, 9.38f, 3.3f, 9.2f)
                close()
            }
        }
    }

    val HomeOutline: ImageVector by lazy {
        lucideIcon("HomeOutline") {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 2.0f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(3f, 10f)
                lineTo(12f, 2.5f)
                lineTo(21f, 10f)
                lineTo(21f, 20f)
                arcTo(2f, 2f, 0f, false, true, 19f, 22f)
                lineTo(5f, 22f)
                arcTo(2f, 2f, 0f, false, true, 3f, 20f)
                close()
                moveTo(9f, 22f)
                lineTo(9f, 14f)
                lineTo(15f, 14f)
                lineTo(15f, 22f)
            }
        }
    }

    val Clapperboard: ImageVector by lazy {
        lucideIcon("Clapperboard") {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 2.0f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(20.2f, 6f)
                lineTo(3f, 11f)
                lineTo(2.1f, 7.9f)
                curveTo(1.8f, 6.85f, 2.4f, 5.75f, 3.45f, 5.45f)
                lineTo(16.9f, 1.55f)
                curveTo(17.95f, 1.25f, 19.05f, 1.85f, 19.35f, 2.9f)
                close()
                moveTo(6.2f, 5.3f); lineTo(9.3f, 9.2f)
                moveTo(12.4f, 3.5f); lineTo(15.5f, 7.4f)
                moveTo(3f, 11f)
                lineTo(21f, 11f)
                lineTo(21f, 19f)
                arcTo(2f, 2f, 0f, false, true, 19f, 21f)
                lineTo(5f, 21f)
                arcTo(2f, 2f, 0f, false, true, 3f, 19f)
                close()
            }
        }
    }

    val Plus: ImageVector by lazy {
        lucideIcon("Plus") {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 2.6f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(12f, 5f); lineTo(12f, 19f)
                moveTo(5f, 12f); lineTo(19f, 12f)
            }
        }
    }

    val MessageCircleMore: ImageVector by lazy {
        lucideIcon("MessageCircleMore") {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 2.0f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(7.9f, 20f)
                arcTo(9f, 9f, 0f, true, false, 4f, 16.1f)
                lineTo(2f, 22f)
                close()
                moveTo(8f, 12f); lineTo(8.01f, 12f)
                moveTo(12f, 12f); lineTo(12.01f, 12f)
                moveTo(16f, 12f); lineTo(16.01f, 12f)
            }
        }
    }

    val Bell: ImageVector by lazy {
        lucideIcon("Bell") {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 2.0f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(18f, 8f)
                arcTo(6f, 6f, 0f, false, false, 6f, 8f)
                curveTo(6f, 15f, 3f, 17f, 3f, 17f)
                lineTo(21f, 17f)
                reflectiveCurveTo(18f, 15f, 18f, 8f)
                moveTo(13.73f, 21f)
                arcTo(2f, 2f, 0f, false, true, 10.27f, 21f)
            }
        }
    }

    val Users: ImageVector by lazy {
        lucideIcon("Users") {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 2.0f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(16f, 21f)
                lineTo(16f, 19f)
                arcTo(4f, 4f, 0f, false, false, 12f, 15f)
                lineTo(6f, 15f)
                arcTo(4f, 4f, 0f, false, false, 2f, 19f)
                lineTo(2f, 21f)
                moveTo(13f, 7f)
                arcTo(4f, 4f, 0f, true, true, 5f, 7f)
                arcTo(4f, 4f, 0f, true, true, 13f, 7f)
                moveTo(22f, 21f)
                lineTo(22f, 19f)
                arcTo(4f, 4f, 0f, false, false, 19f, 15.13f)
                moveTo(16f, 3.13f)
                arcTo(4f, 4f, 0f, false, true, 16f, 10.87f)
            }
        }
    }

    val UserOutline: ImageVector by lazy {
        lucideIcon("UserOutline") {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 2.0f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(19f, 21f)
                lineTo(19f, 19f)
                arcTo(4f, 4f, 0f, false, false, 15f, 15f)
                lineTo(9f, 15f)
                arcTo(4f, 4f, 0f, false, false, 5f, 19f)
                lineTo(5f, 21f)
                moveTo(16f, 7f)
                arcTo(4f, 4f, 0f, true, true, 8f, 7f)
                arcTo(4f, 4f, 0f, true, true, 16f, 7f)
            }
        }
    }

    val Star: ImageVector by lazy {
        lucideIcon("Star") {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 2.0f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(12f, 2f)
                lineTo(15.09f, 8.26f)
                lineTo(22f, 9.27f)
                lineTo(17f, 14.14f)
                lineTo(18.18f, 21.02f)
                lineTo(12f, 17.77f)
                lineTo(5.82f, 21.02f)
                lineTo(7f, 14.14f)
                lineTo(2f, 9.27f)
                lineTo(8.91f, 8.26f)
                close()
            }
        }
    }

    val UserPlus: ImageVector by lazy {
        lucideIcon("UserPlus") {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 2.0f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(16f, 21f)
                lineTo(16f, 19f)
                arcTo(4f, 4f, 0f, false, false, 12f, 15f)
                lineTo(6f, 15f)
                arcTo(4f, 4f, 0f, false, false, 2f, 19f)
                lineTo(2f, 21f)
                moveTo(13f, 7f)
                arcTo(4f, 4f, 0f, true, true, 5f, 7f)
                arcTo(4f, 4f, 0f, true, true, 13f, 7f)
                moveTo(19f, 8f)
                lineTo(19f, 14f)
                moveTo(22f, 11f)
                lineTo(16f, 11f)
            }
        }
    }

    val UserCheck: ImageVector by lazy {
        lucideIcon("UserCheck") {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 2.0f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(16f, 21f)
                lineTo(16f, 19f)
                arcTo(4f, 4f, 0f, false, false, 12f, 15f)
                lineTo(6f, 15f)
                arcTo(4f, 4f, 0f, false, false, 2f, 19f)
                lineTo(2f, 21f)
                moveTo(13f, 7f)
                arcTo(4f, 4f, 0f, true, true, 5f, 7f)
                arcTo(4f, 4f, 0f, true, true, 13f, 7f)
                moveTo(16f, 11f)
                lineTo(18f, 13f)
                lineTo(22f, 9f)
            }
        }
    }

    val SlidersHorizontal: ImageVector by lazy {
        lucideIcon("SlidersHorizontal") {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 2.0f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(21f, 4f); lineTo(14f, 4f)
                moveTo(10f, 4f); lineTo(3f, 4f)
                moveTo(21f, 12f); lineTo(12f, 12f)
                moveTo(8f, 12f); lineTo(3f, 12f)
                moveTo(21f, 20f); lineTo(16f, 20f)
                moveTo(12f, 20f); lineTo(3f, 20f)
                moveTo(14f, 2f); lineTo(14f, 6f)
                moveTo(8f, 10f); lineTo(8f, 14f)
                moveTo(16f, 18f); lineTo(16f, 22f)
            }
        }
    }

    val MapPin: ImageVector by lazy {
        lucideIcon("MapPin") {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 2.0f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(20f, 10f)
                curveTo(20f, 16f, 12f, 22f, 12f, 22f)
                curveTo(12f, 22f, 4f, 16f, 4f, 10f)
                arcTo(8f, 8f, 0f, true, true, 20f, 10f)
                moveTo(15f, 10f)
                arcTo(3f, 3f, 0f, true, true, 9f, 10f)
                arcTo(3f, 3f, 0f, true, true, 15f, 10f)
            }
        }
    }

    /**
     * Official multi-color Google "G" mark rendered natively as vector paths.
     */
    val GoogleLogo: ImageVector by lazy {
        ImageVector.Builder(
            name = "GoogleLogo",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 48f,
            viewportHeight = 48f
        ).apply {
            path(fill = SolidColor(Color(0xFFEA4335))) {
                moveTo(24f, 9.5f)
                curveTo(27.54f, 9.5f, 30.71f, 10.72f, 33.21f, 13.1f)
                lineTo(40.06f, 6.25f)
                curveTo(35.9f, 2.38f, 30.47f, 0f, 24f, 0f)
                curveTo(14.62f, 0f, 6.51f, 5.38f, 2.56f, 13.22f)
                lineTo(10.54f, 19.41f)
                curveTo(12.43f, 13.72f, 17.74f, 9.5f, 24f, 9.5f)
                close()
            }
            path(fill = SolidColor(Color(0xFF4285F4))) {
                moveTo(46.98f, 24.55f)
                curveTo(46.98f, 22.98f, 46.83f, 21.46f, 46.6f, 20f)
                lineTo(24f, 20f)
                lineTo(24f, 29.02f)
                lineTo(36.94f, 29.02f)
                curveTo(36.36f, 31.98f, 34.68f, 34.5f, 32.16f, 36.2f)
                lineTo(39.89f, 42.2f)
                curveTo(44.4f, 38.02f, 46.98f, 31.84f, 46.98f, 24.55f)
                close()
            }
            path(fill = SolidColor(Color(0xFFFBBC05))) {
                moveTo(10.53f, 28.59f)
                curveTo(10.05f, 27.14f, 9.77f, 25.6f, 9.77f, 24f)
                curveTo(9.77f, 22.4f, 10.04f, 20.86f, 10.53f, 19.41f)
                lineTo(2.55f, 13.22f)
                curveTo(0.92f, 16.46f, 0f, 20.12f, 0f, 24f)
                curveTo(0f, 27.88f, 0.92f, 31.54f, 2.56f, 34.78f)
                lineTo(10.53f, 28.59f)
                close()
            }
            path(fill = SolidColor(Color(0xFF34A853))) {
                moveTo(24f, 48f)
                curveTo(30.48f, 48f, 35.93f, 45.87f, 39.89f, 42.19f)
                lineTo(32.16f, 36.19f)
                curveTo(30.01f, 37.64f, 27.24f, 38.5f, 24f, 38.5f)
                curveTo(17.74f, 38.5f, 12.43f, 34.28f, 10.53f, 28.58f)
                lineTo(2.55f, 34.77f)
                curveTo(6.51f, 42.62f, 14.62f, 48f, 24f, 48f)
                close()
            }
        }.build()
    }

    val Pencil: ImageVector by lazy {
        lucideIcon("Pencil") {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 2.0f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(17f, 3f)
                arcTo(2.83f, 2.83f, 0f, true, true, 21f, 7f)
                lineTo(7.5f, 20.5f)
                lineTo(2f, 22f)
                lineTo(3.5f, 16.5f)
                close()
                moveTo(15f, 5f)
                lineTo(19f, 9f)
            }
        }
    }

    val Settings: ImageVector by lazy {
        lucideIcon("Settings") {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 2.0f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(12f, 15f)
                arcTo(3f, 3f, 0f, true, true, 12f, 9f)
                arcTo(3f, 3f, 0f, true, true, 12f, 15f)
                moveTo(19.4f, 15f)
                arcTo(1.65f, 1.65f, 0f, false, false, 19.73f, 16.82f)
                lineTo(19.79f, 16.88f)
                arcTo(2f, 2f, 0f, false, true, 16.96f, 19.71f)
                lineTo(16.9f, 19.65f)
                arcTo(1.65f, 1.65f, 0f, false, false, 15.08f, 19.32f)
                arcTo(1.65f, 1.65f, 0f, false, false, 14f, 20.83f)
                lineTo(14f, 21f)
                arcTo(2f, 2f, 0f, false, true, 10f, 21f)
                lineTo(10f, 20.91f)
                arcTo(1.65f, 1.65f, 0f, false, false, 8.92f, 19.4f)
                arcTo(1.65f, 1.65f, 0f, false, false, 7.1f, 19.73f)
                lineTo(7.04f, 19.79f)
                arcTo(2f, 2f, 0f, false, true, 4.21f, 16.96f)
                lineTo(4.27f, 16.9f)
                arcTo(1.65f, 1.65f, 0f, false, false, 4.6f, 15.08f)
                arcTo(1.65f, 1.65f, 0f, false, false, 3.09f, 14f)
                lineTo(3f, 14f)
                arcTo(2f, 2f, 0f, false, true, 3f, 10f)
                lineTo(3.09f, 10f)
                arcTo(1.65f, 1.65f, 0f, false, false, 4.6f, 8.92f)
                arcTo(1.65f, 1.65f, 0f, false, false, 4.27f, 7.1f)
                lineTo(4.21f, 7.04f)
                arcTo(2f, 2f, 0f, false, true, 7.04f, 4.21f)
                lineTo(7.1f, 4.27f)
                arcTo(1.65f, 1.65f, 0f, false, false, 8.92f, 4.6f)
                lineTo(9f, 4.6f)
                arcTo(1.65f, 1.65f, 0f, false, false, 10f, 3.09f)
                lineTo(10f, 3f)
                arcTo(2f, 2f, 0f, false, true, 14f, 3f)
                lineTo(14f, 3.09f)
                arcTo(1.65f, 1.65f, 0f, false, false, 15f, 4.6f)
                arcTo(1.65f, 1.65f, 0f, false, false, 16.82f, 4.27f)
                lineTo(16.88f, 4.21f)
                arcTo(2f, 2f, 0f, false, true, 19.71f, 7.04f)
                lineTo(19.65f, 7.1f)
                arcTo(1.65f, 1.65f, 0f, false, false, 19.32f, 8.92f)
                lineTo(19.32f, 9f)
                arcTo(1.65f, 1.65f, 0f, false, false, 20.83f, 10f)
                lineTo(21f, 10f)
                arcTo(2f, 2f, 0f, false, true, 21f, 14f)
                lineTo(20.91f, 14f)
                arcTo(1.65f, 1.65f, 0f, false, false, 19.4f, 15f)
                close()
            }
        }
    }

    val Share2: ImageVector by lazy {
        lucideIcon("Share2") {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 2.0f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(21f, 5f)
                arcTo(3f, 3f, 0f, true, true, 15f, 5f)
                arcTo(3f, 3f, 0f, true, true, 21f, 5f)
                moveTo(9f, 12f)
                arcTo(3f, 3f, 0f, true, true, 3f, 12f)
                arcTo(3f, 3f, 0f, true, true, 9f, 12f)
                moveTo(21f, 19f)
                arcTo(3f, 3f, 0f, true, true, 15f, 19f)
                arcTo(3f, 3f, 0f, true, true, 21f, 19f)
                moveTo(8.59f, 13.51f)
                lineTo(15.42f, 17.49f)
                moveTo(15.41f, 6.51f)
                lineTo(8.59f, 10.49f)
            }
        }
    }

    val LayoutGrid: ImageVector by lazy {
        lucideIcon("LayoutGrid") {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 2.0f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(3f, 3f); lineTo(10f, 3f); lineTo(10f, 10f); lineTo(3f, 10f); close()
                moveTo(14f, 3f); lineTo(21f, 3f); lineTo(21f, 10f); lineTo(14f, 10f); close()
                moveTo(14f, 14f); lineTo(21f, 14f); lineTo(21f, 21f); lineTo(14f, 21f); close()
                moveTo(3f, 14f); lineTo(10f, 14f); lineTo(10f, 21f); lineTo(3f, 21f); close()
            }
        }
    }

    val Repeat2: ImageVector by lazy {
        lucideIcon("Repeat2") {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 2.0f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(2f, 9f)
                lineTo(5f, 6f)
                lineTo(8f, 9f)
                moveTo(13f, 18f)
                lineTo(7f, 18f)
                arcTo(2f, 2f, 0f, false, true, 5f, 16f)
                lineTo(5f, 6f)
                moveTo(22f, 15f)
                lineTo(19f, 18f)
                lineTo(16f, 15f)
                moveTo(11f, 6f)
                lineTo(17f, 6f)
                arcTo(2f, 2f, 0f, false, true, 19f, 8f)
                lineTo(19f, 18f)
            }
        }
    }

    val Bookmark: ImageVector by lazy {
        lucideIcon("Bookmark") {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 2.0f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(19f, 21f)
                lineTo(12f, 16f)
                lineTo(5f, 21f)
                lineTo(5f, 5f)
                arcTo(2f, 2f, 0f, false, true, 7f, 3f)
                lineTo(17f, 3f)
                arcTo(2f, 2f, 0f, false, true, 19f, 5f)
                close()
            }
        }
    }

    val Trash2: ImageVector by lazy {
        lucideIcon("Trash2") {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 2.0f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(3f, 6f); lineTo(21f, 6f)
                moveTo(19f, 6f); lineTo(18f, 20f)
                arcTo(2f, 2f, 0f, false, true, 16f, 22f)
                lineTo(8f, 22f)
                arcTo(2f, 2f, 0f, false, true, 6f, 20f)
                lineTo(5f, 6f)
                moveTo(8f, 6f); lineTo(8f, 4f)
                arcTo(2f, 2f, 0f, false, true, 10f, 2f)
                lineTo(14f, 2f)
                arcTo(2f, 2f, 0f, false, true, 16f, 4f)
                lineTo(16f, 6f)
                moveTo(10f, 11f); lineTo(10f, 17f)
                moveTo(14f, 11f); lineTo(14f, 17f)
            }
        }
    }

    val ArrowUp: ImageVector by lazy {
        lucideIcon("ArrowUp") {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 2.2f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(12f, 19f); lineTo(12f, 5f)
                moveTo(5f, 12f); lineTo(12f, 5f); lineTo(19f, 12f)
            }
        }
    }

    val ArrowDown: ImageVector by lazy {
        lucideIcon("ArrowDown") {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 2.2f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(12f, 5f); lineTo(12f, 19f)
                moveTo(19f, 12f); lineTo(12f, 19f); lineTo(5f, 12f)
            }
        }
    }

    val BadgeCheck: ImageVector by lazy {
        lucideIcon("BadgeCheck") {
            path(fill = SolidColor(Color(0xFF1D9BF0))) {
                moveTo(12f, 1.5f)
                lineTo(14.9f, 3.6f)
                lineTo(18.5f, 3.6f)
                lineTo(19.6f, 7.0f)
                lineTo(22.5f, 9.1f)
                lineTo(21.4f, 12.5f)
                lineTo(22.5f, 15.9f)
                lineTo(19.6f, 18.0f)
                lineTo(18.5f, 21.4f)
                lineTo(14.9f, 21.4f)
                lineTo(12f, 23.5f)
                lineTo(9.1f, 21.4f)
                lineTo(5.5f, 21.4f)
                lineTo(4.4f, 18.0f)
                lineTo(1.5f, 15.9f)
                lineTo(2.6f, 12.5f)
                lineTo(1.5f, 9.1f)
                lineTo(4.4f, 7.0f)
                lineTo(5.5f, 3.6f)
                lineTo(9.1f, 3.6f)
                close()
            }
            path(
                stroke = SolidColor(Color.White),
                strokeLineWidth = 2.4f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(8.3f, 12.7f)
                lineTo(10.8f, 15.2f)
                lineTo(15.9f, 9.7f)
            }
        }
    }

    val ImagePlus: ImageVector by lazy {
        lucideIcon("ImagePlus") {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 2.0f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(21f, 12f); lineTo(21f, 19f)
                arcTo(2f, 2f, 0f, false, true, 19f, 21f)
                lineTo(5f, 21f)
                arcTo(2f, 2f, 0f, false, true, 3f, 19f)
                lineTo(3f, 5f)
                arcTo(2f, 2f, 0f, false, true, 5f, 3f)
                lineTo(12f, 3f)
                moveTo(16f, 5f); lineTo(22f, 5f)
                moveTo(19f, 2f); lineTo(19f, 8f)
                moveTo(9f, 9f)
                arcTo(2f, 2f, 0f, true, true, 9f, 13f)
                arcTo(2f, 2f, 0f, true, true, 9f, 9f)
                moveTo(21f, 15f)
                lineTo(17.91f, 11.91f)
                arcTo(2f, 2f, 0f, false, false, 15.09f, 11.91f)
                lineTo(6f, 21f)
            }
        }
    }

    val MoreVertical: ImageVector by lazy {
        lucideIcon("MoreVertical") {
            path(fill = SolidColor(Color.Black)) {
                moveTo(12f, 4f)
                arcTo(1.5f, 1.5f, 0f, true, true, 12f, 7f)
                arcTo(1.5f, 1.5f, 0f, true, true, 12f, 4f)
                moveTo(12f, 10.5f)
                arcTo(1.5f, 1.5f, 0f, true, true, 12f, 13.5f)
                arcTo(1.5f, 1.5f, 0f, true, true, 12f, 10.5f)
                moveTo(12f, 17f)
                arcTo(1.5f, 1.5f, 0f, true, true, 12f, 20f)
                arcTo(1.5f, 1.5f, 0f, true, true, 12f, 17f)
            }
        }
    }

    val CrownFilled: ImageVector by lazy {
        lucideIcon("CrownFilled") {
            path(
                fill = SolidColor(Color.Black),
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.6f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(2.5f, 18.5f)
                lineTo(4.2f, 7.2f)
                lineTo(9.2f, 11.4f)
                lineTo(12f, 5.2f)
                lineTo(14.8f, 11.4f)
                lineTo(19.8f, 7.2f)
                lineTo(21.5f, 18.5f)
                close()
            }
        }
    }

    val Copy: ImageVector by lazy {
        lucideIcon("Copy") {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 2.0f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(10f, 8f); lineTo(19f, 8f)
                arcTo(2f, 2f, 0f, false, true, 21f, 10f)
                lineTo(21f, 19f)
                arcTo(2f, 2f, 0f, false, true, 19f, 21f)
                lineTo(10f, 21f)
                arcTo(2f, 2f, 0f, false, true, 8f, 19f)
                lineTo(8f, 10f)
                arcTo(2f, 2f, 0f, false, true, 10f, 8f)
                moveTo(4f, 16f)
                lineTo(3.5f, 16f)
                arcTo(1.5f, 1.5f, 0f, false, true, 2f, 14.5f)
                lineTo(2f, 4f)
                arcTo(2f, 2f, 0f, false, true, 4f, 2f)
                lineTo(14.5f, 2f)
                arcTo(1.5f, 1.5f, 0f, false, true, 16f, 3.5f)
                lineTo(16f, 4f)
            }
        }
    }

    val Link2: ImageVector by lazy {
        lucideIcon("Link2") {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 2.0f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(9f, 17f); lineTo(7f, 17f)
                arcTo(5f, 5f, 0f, false, true, 7f, 7f)
                lineTo(9f, 7f)
                moveTo(15f, 7f); lineTo(17f, 7f)
                arcTo(5f, 5f, 0f, false, true, 17f, 17f)
                lineTo(15f, 17f)
                moveTo(8f, 12f); lineTo(16f, 12f)
            }
        }
    }

    val Flag: ImageVector by lazy {
        lucideIcon("Flag") {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 2.0f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(4f, 22f); lineTo(4f, 4f)
                moveTo(4f, 15f)
                curveTo(6f, 14f, 9f, 14f, 11f, 15f)
                curveTo(13f, 16f, 16f, 16f, 20f, 14f)
                lineTo(20f, 4f)
                curveTo(16f, 6f, 13f, 6f, 11f, 5f)
                curveTo(9f, 4f, 6f, 4f, 4f, 5f)
            }
        }
    }

    val Ban: ImageVector by lazy {
        lucideIcon("Ban") {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 2.0f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(12f, 2f)
                arcTo(10f, 10f, 0f, true, true, 12f, 22f)
                arcTo(10f, 10f, 0f, true, true, 12f, 2f)
                moveTo(4.93f, 4.93f)
                lineTo(19.07f, 19.07f)
            }
        }
    }

    val Tag: ImageVector by lazy {
        lucideIcon("Tag") {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 2.0f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(12.586f, 2.586f)
                arcTo(2f, 2f, 0f, false, false, 11.172f, 2f)
                lineTo(4f, 2f)
                arcTo(2f, 2f, 0f, false, false, 2f, 4f)
                lineTo(2f, 11.172f)
                arcTo(2f, 2f, 0f, false, false, 2.586f, 12.586f)
                lineTo(11.29f, 21.29f)
                arcTo(2.41f, 2.41f, 0f, false, false, 14.71f, 21.29f)
                lineTo(21.29f, 14.71f)
                arcTo(2.41f, 2.41f, 0f, false, false, 21.29f, 11.29f)
                close()
                moveTo(7.5f, 7.5f); lineTo(7.51f, 7.5f)
            }
        }
    }

    val PlaySquare: ImageVector by lazy {
        lucideIcon("PlaySquare") {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 2.0f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(5f, 3f); lineTo(19f, 3f)
                arcTo(2f, 2f, 0f, false, true, 21f, 5f)
                lineTo(21f, 19f)
                arcTo(2f, 2f, 0f, false, true, 19f, 21f)
                lineTo(5f, 21f)
                arcTo(2f, 2f, 0f, false, true, 3f, 19f)
                lineTo(3f, 5f)
                arcTo(2f, 2f, 0f, false, true, 5f, 3f)
                moveTo(10f, 8.5f); lineTo(16f, 12f); lineTo(10f, 15.5f); close()
            }
        }
    }

    val CheckCircle2: ImageVector by lazy {
        lucideIcon("CheckCircle2") {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 2.0f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(12f, 2f)
                arcTo(10f, 10f, 0f, true, true, 12f, 22f)
                arcTo(10f, 10f, 0f, true, true, 12f, 2f)
                moveTo(8.5f, 12.2f); lineTo(11f, 14.7f); lineTo(15.7f, 9.6f)
            }
        }
    }

    val HeartFilled: ImageVector by lazy {
        lucideIcon("HeartFilled") {
            path(fill = SolidColor(Color.Black)) {
                moveTo(12f, 20.5f)
                curveTo(12f, 20.5f, 3.5f, 15.2f, 3.5f, 8.8f)
                curveTo(3.5f, 5.8f, 5.8f, 3.5f, 8.6f, 3.5f)
                curveTo(10.3f, 3.5f, 11.4f, 4.4f, 12f, 5.5f)
                curveTo(12.6f, 4.4f, 13.7f, 3.5f, 15.4f, 3.5f)
                curveTo(18.2f, 3.5f, 20.5f, 5.8f, 20.5f, 8.8f)
                curveTo(20.5f, 15.2f, 12f, 20.5f, 12f, 20.5f)
                close()
            }
        }
    }

    val Mic: ImageVector by lazy {
        lucideIcon("Mic") {
            path(stroke = SolidColor(Color.Black), strokeLineWidth = 2.0f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(12f, 2f); arcTo(3f, 3f, 0f, false, false, 9f, 5f); lineTo(9f, 12f)
                arcTo(3f, 3f, 0f, false, false, 15f, 12f); lineTo(15f, 5f)
                arcTo(3f, 3f, 0f, false, false, 12f, 2f); close()
                moveTo(19f, 10f); lineTo(19f, 12f); arcTo(7f, 7f, 0f, false, true, 5f, 12f); lineTo(5f, 10f)
                moveTo(12f, 19f); lineTo(12f, 22f)
            }
        }
    }

    val Play: ImageVector by lazy {
        lucideIcon("Play") {
            path(fill = SolidColor(Color.Black)) {
                moveTo(6f, 4f); lineTo(20f, 12f); lineTo(6f, 20f); close()
            }
        }
    }

    val Pause: ImageVector by lazy {
        lucideIcon("Pause") {
            path(fill = SolidColor(Color.Black)) {
                moveTo(6f, 4f); lineTo(10f, 4f); lineTo(10f, 20f); lineTo(6f, 20f); close()
                moveTo(14f, 4f); lineTo(18f, 4f); lineTo(18f, 20f); lineTo(14f, 20f); close()
            }
        }
    }

    val Square: ImageVector by lazy {
        lucideIcon("Square") {
            path(fill = SolidColor(Color.Black)) {
                moveTo(5f, 5f); lineTo(19f, 5f); lineTo(19f, 19f); lineTo(5f, 19f); close()
            }
        }
    }

    val Gift: ImageVector by lazy {
        lucideIcon("Gift") {
            path(stroke = SolidColor(Color.Black), strokeLineWidth = 2.0f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(3f, 8f); lineTo(21f, 8f); lineTo(21f, 12f); lineTo(3f, 12f); close()
                moveTo(12f, 8f); lineTo(12f, 21f)
                moveTo(19f, 12f); lineTo(19f, 19f); arcTo(2f, 2f, 0f, false, true, 17f, 21f); lineTo(7f, 21f); arcTo(2f, 2f, 0f, false, true, 5f, 19f); lineTo(5f, 12f)
                moveTo(7.5f, 8f); curveTo(4f, 8f, 4f, 3f, 7.5f, 3f); curveTo(10f, 3f, 12f, 8f, 12f, 8f)
                moveTo(16.5f, 8f); curveTo(20f, 8f, 20f, 3f, 16.5f, 3f); curveTo(14f, 3f, 12f, 8f, 12f, 8f)
            }
        }
    }

    val Paperclip: ImageVector by lazy {
        lucideIcon("Paperclip") {
            path(stroke = SolidColor(Color.Black), strokeLineWidth = 2.0f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(21.44f, 11.05f); lineTo(12.25f, 20.24f)
                arcTo(6f, 6f, 0f, false, true, 3.76f, 11.75f); lineTo(12.95f, 2.56f)
                arcTo(4f, 4f, 0f, false, true, 18.61f, 8.22f); lineTo(9.41f, 17.41f)
                arcTo(2f, 2f, 0f, false, true, 6.59f, 14.59f); lineTo(15.07f, 6.1f)
            }
        }
    }

    val Clock: ImageVector by lazy {
        lucideIcon("Clock") {
            path(stroke = SolidColor(Color.Black), strokeLineWidth = 2.0f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(12f, 2f); arcTo(10f, 10f, 0f, true, true, 12f, 22f); arcTo(10f, 10f, 0f, true, true, 12f, 2f)
                moveTo(12f, 6f); lineTo(12f, 12f); lineTo(16f, 14f)
            }
        }
    }

    val CheckCheck: ImageVector by lazy {
        lucideIcon("CheckCheck") {
            path(stroke = SolidColor(Color.Black), strokeLineWidth = 2.2f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(18f, 6f); lineTo(7f, 17f); lineTo(2f, 12f)
                moveTo(22f, 10f); lineTo(14.5f, 17.5f); lineTo(13f, 16f)
            }
        }
    }

    val QrCode: ImageVector by lazy {
        lucideIcon("QrCode") {
            path(stroke = SolidColor(Color.Black), strokeLineWidth = 2.0f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(3f, 3f); lineTo(8f, 3f); lineTo(8f, 8f); lineTo(3f, 8f); close()
                moveTo(16f, 3f); lineTo(21f, 3f); lineTo(21f, 8f); lineTo(16f, 8f); close()
                moveTo(3f, 16f); lineTo(8f, 16f); lineTo(8f, 21f); lineTo(3f, 21f); close()
                moveTo(12f, 12f); lineTo(15f, 12f); lineTo(15f, 15f); lineTo(12f, 15f); close()
                moveTo(18f, 12f); lineTo(21f, 12f); moveTo(12f, 18f); lineTo(15f, 18f); moveTo(18f, 18f); lineTo(21f, 18f); lineTo(21f, 21f)
            }
        }
    }

    val KeyRound: ImageVector by lazy {
        lucideIcon("KeyRound") {
            path(stroke = SolidColor(Color.Black), strokeLineWidth = 2.0f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(15f, 7.5f); arcTo(5f, 5f, 0f, true, true, 10f, 12.5f)
                lineTo(3f, 19.5f); lineTo(3f, 22f); lineTo(6f, 22f); lineTo(6f, 19f); lineTo(9f, 19f); lineTo(9f, 16f); lineTo(12f, 13f)
                moveTo(16.5f, 7.5f); lineTo(16.51f, 7.5f)
            }
        }
    }

    val BellOff: ImageVector by lazy {
        lucideIcon("BellOff") {
            path(stroke = SolidColor(Color.Black), strokeLineWidth = 2.0f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(2f, 2f); lineTo(22f, 22f)
                moveTo(8.7f, 3f); arcTo(6f, 6f, 0f, false, true, 18f, 8f); curveTo(18f, 11.4f, 18.8f, 13.7f, 19.8f, 15.2f)
                moveTo(17f, 17f); lineTo(3f, 17f); curveTo(3f, 17f, 6f, 15f, 6f, 8f); curveTo(6f, 7.3f, 6.1f, 6.6f, 6.3f, 6f)
                moveTo(13.73f, 21f); arcTo(2f, 2f, 0f, false, true, 10.27f, 21f)
            }
        }
    }

    val Timer: ImageVector by lazy {
        lucideIcon("Timer") {
            path(stroke = SolidColor(Color.Black), strokeLineWidth = 2.0f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(10f, 2f); lineTo(14f, 2f)
                moveTo(12f, 14f); lineTo(15f, 11f)
                moveTo(12f, 6f); arcTo(8f, 8f, 0f, true, true, 12f, 22f); arcTo(8f, 8f, 0f, true, true, 12f, 6f)
            }
        }
    }

    val Palette: ImageVector by lazy {
        lucideIcon("Palette") {
            path(stroke = SolidColor(Color.Black), strokeLineWidth = 2.0f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(12f, 22f)
                arcTo(10f, 10f, 0f, true, true, 22f, 12f)
                curveTo(22f, 14.5f, 20f, 16f, 17.5f, 16f)
                lineTo(15.5f, 16f)
                arcTo(2f, 2f, 0f, false, false, 13.5f, 18f)
                curveTo(13.5f, 19.2f, 14.2f, 20f, 14.2f, 20.6f)
                curveTo(14.2f, 21.4f, 13.3f, 22f, 12f, 22f)
                close()
                moveTo(7.5f, 12f); lineTo(7.51f, 12f)
                moveTo(9.5f, 7.5f); lineTo(9.51f, 7.5f)
                moveTo(14.5f, 7.5f); lineTo(14.51f, 7.5f)
                moveTo(17f, 11.5f); lineTo(17.01f, 11.5f)
            }
        }
    }

    val FolderOpen: ImageVector by lazy {
        lucideIcon("FolderOpen") {
            path(stroke = SolidColor(Color.Black), strokeLineWidth = 2.0f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(4f, 20f); lineTo(20f, 20f); arcTo(2f, 2f, 0f, false, false, 22f, 18f); lineTo(22f, 10f); arcTo(2f, 2f, 0f, false, false, 20f, 8f)
                lineTo(12f, 8f); lineTo(10f, 5f); lineTo(4f, 5f); arcTo(2f, 2f, 0f, false, false, 2f, 7f); lineTo(2f, 18f); arcTo(2f, 2f, 0f, false, false, 4f, 20f)
            }
        }
    }

    val Megaphone: ImageVector by lazy {
        lucideIcon("Megaphone") {
            path(stroke = SolidColor(Color.Black), strokeLineWidth = 2.0f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(3f, 11f); lineTo(18f, 5f); lineTo(18f, 17f); lineTo(3f, 13f); close()
                moveTo(18f, 8f); lineTo(21f, 9f); lineTo(21f, 13f); lineTo(18f, 14f)
                moveTo(6f, 14f); lineTo(7f, 20f); lineTo(10f, 20f); lineTo(9f, 14.5f)
            }
        }
    }

    val Reply: ImageVector by lazy {
        lucideIcon("Reply") {
            path(stroke = SolidColor(Color.Black), strokeLineWidth = 2.0f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(9f, 17f); lineTo(4f, 12f); lineTo(9f, 7f)
                moveTo(20f, 18f); curveTo(20f, 14f, 17f, 12f, 12f, 12f); lineTo(4f, 12f)
            }
        }
    }

    val Volume2: ImageVector by lazy {
        lucideIcon("Volume2") {
            path(stroke = SolidColor(Color.Black), strokeLineWidth = 2.0f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(11f, 5f); lineTo(6f, 9f); lineTo(2f, 9f); lineTo(2f, 15f); lineTo(6f, 15f); lineTo(11f, 19f); close()
                moveTo(15.54f, 8.46f); curveTo(17.49f, 10.41f, 17.49f, 13.59f, 15.54f, 15.54f)
                moveTo(19.07f, 4.93f); curveTo(22.98f, 8.84f, 22.98f, 15.16f, 19.07f, 19.07f)
            }
        }
    }

    val VolumeX: ImageVector by lazy {
        lucideIcon("VolumeX") {
            path(stroke = SolidColor(Color.Black), strokeLineWidth = 2.0f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(11f, 5f); lineTo(6f, 9f); lineTo(2f, 9f); lineTo(2f, 15f); lineTo(6f, 15f); lineTo(11f, 19f); close()
                moveTo(22f, 9f); lineTo(16f, 15f)
                moveTo(16f, 9f); lineTo(22f, 15f)
            }
        }
    }

    val SmartphoneVibrate: ImageVector by lazy {
        lucideIcon("SmartphoneVibrate") {
            path(stroke = SolidColor(Color.Black), strokeLineWidth = 2.0f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(8f, 5f); lineTo(16f, 5f); arcTo(2f, 2f, 0f, false, true, 18f, 7f); lineTo(18f, 17f)
                arcTo(2f, 2f, 0f, false, true, 16f, 19f); lineTo(8f, 19f); arcTo(2f, 2f, 0f, false, true, 6f, 17f); lineTo(6f, 7f); arcTo(2f, 2f, 0f, false, true, 8f, 5f); close()
                moveTo(2f, 8f); lineTo(3f, 10f); lineTo(2f, 12f); lineTo(3f, 14f); lineTo(2f, 16f)
                moveTo(22f, 8f); lineTo(21f, 10f); lineTo(22f, 12f); lineTo(21f, 14f); lineTo(22f, 16f)
            }
        }
    }

    val Eye: ImageVector by lazy {
        lucideIcon("Eye") {
            path(stroke = SolidColor(Color.Black), strokeLineWidth = 2.0f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(2f, 12f); curveTo(4.5f, 7f, 8f, 5f, 12f, 5f); curveTo(16f, 5f, 19.5f, 7f, 22f, 12f)
                curveTo(19.5f, 17f, 16f, 19f, 12f, 19f); curveTo(8f, 19f, 4.5f, 17f, 2f, 12f); close()
                moveTo(15f, 12f); arcTo(3f, 3f, 0f, true, true, 9f, 12f); arcTo(3f, 3f, 0f, true, true, 15f, 12f)
            }
        }
    }

    val EyeOff: ImageVector by lazy {
        lucideIcon("EyeOff") {
            path(stroke = SolidColor(Color.Black), strokeLineWidth = 2.0f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(2f, 2f); lineTo(22f, 22f)
                moveTo(9.88f, 9.88f); arcTo(3f, 3f, 0f, true, false, 14.12f, 14.12f)
                moveTo(10.73f, 5.08f); curveTo(11.15f, 5.03f, 11.57f, 5f, 12f, 5f); curveTo(16f, 5f, 19.5f, 7f, 22f, 12f)
                moveTo(6.61f, 6.61f); curveTo(4.62f, 7.95f, 3.09f, 9.8f, 2f, 12f); curveTo(4.5f, 17f, 8f, 19f, 12f, 19f); curveTo(13.85f, 19f, 15.6f, 18.57f, 17.16f, 17.77f)
            }
        }
    }

    val Download: ImageVector by lazy {
        lucideIcon("Download") {
            path(stroke = SolidColor(Color.Black), strokeLineWidth = 2.0f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(21f, 15f); lineTo(21f, 19f); arcTo(2f, 2f, 0f, false, true, 19f, 21f); lineTo(5f, 21f); arcTo(2f, 2f, 0f, false, true, 3f, 19f); lineTo(3f, 15f)
                moveTo(7f, 10f); lineTo(12f, 15f); lineTo(17f, 10f)
                moveTo(12f, 15f); lineTo(12f, 3f)
            }
        }
    }

    val Inbox: ImageVector by lazy {
        lucideIcon("Inbox") {
            path(stroke = SolidColor(Color.Black), strokeLineWidth = 2.0f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(22f, 12f); lineTo(16f, 12f); lineTo(14f, 15f); lineTo(10f, 15f); lineTo(8f, 12f); lineTo(2f, 12f)
                moveTo(5.45f, 5.11f); lineTo(2f, 12f); lineTo(2f, 18f); arcTo(2f, 2f, 0f, false, false, 4f, 20f); lineTo(20f, 20f); arcTo(2f, 2f, 0f, false, false, 22f, 18f); lineTo(22f, 12f); lineTo(18.55f, 5.11f); arcTo(2f, 2f, 0f, false, false, 16.76f, 4f); lineTo(7.24f, 4f); arcTo(2f, 2f, 0f, false, false, 5.45f, 5.11f); close()
            }
        }
    }

    val ImageIcon: ImageVector by lazy {
        lucideIcon("ImageIcon") {
            path(stroke = SolidColor(Color.Black), strokeLineWidth = 2.0f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(5f, 3f); lineTo(19f, 3f); arcTo(2f, 2f, 0f, false, true, 21f, 5f)
                lineTo(21f, 19f); arcTo(2f, 2f, 0f, false, true, 19f, 21f)
                lineTo(5f, 21f); arcTo(2f, 2f, 0f, false, true, 3f, 19f)
                lineTo(3f, 5f); arcTo(2f, 2f, 0f, false, true, 5f, 3f); close()
                moveTo(9f, 8f); arcTo(1.5f, 1.5f, 0f, true, true, 9f, 11f); arcTo(1.5f, 1.5f, 0f, true, true, 9f, 8f)
                moveTo(21f, 15f); lineTo(16f, 10f); lineTo(5f, 21f)
            }
        }
    }

    val Video: ImageVector by lazy {
        lucideIcon("Video") {
            path(stroke = SolidColor(Color.Black), strokeLineWidth = 2.0f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(23f, 7f); lineTo(16f, 12f); lineTo(23f, 17f); close()
                moveTo(3f, 5f); lineTo(14f, 5f); arcTo(2f, 2f, 0f, false, true, 16f, 7f)
                lineTo(16f, 17f); arcTo(2f, 2f, 0f, false, true, 14f, 19f)
                lineTo(3f, 19f); arcTo(2f, 2f, 0f, false, true, 1f, 17f)
                lineTo(1f, 7f); arcTo(2f, 2f, 0f, false, true, 3f, 5f); close()
            }
        }
    }

    val Music: ImageVector by lazy {
        lucideIcon("Music") {
            path(stroke = SolidColor(Color.Black), strokeLineWidth = 2.0f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(9f, 18f); lineTo(9f, 5f); lineTo(21f, 3f); lineTo(21f, 16f)
                moveTo(9f, 18f); arcTo(3f, 3f, 0f, true, true, 3f, 18f); arcTo(3f, 3f, 0f, true, true, 9f, 18f)
                moveTo(21f, 16f); arcTo(3f, 3f, 0f, true, true, 15f, 16f); arcTo(3f, 3f, 0f, true, true, 21f, 16f)
            }
        }
    }

    val Sparkles: ImageVector by lazy {
        lucideIcon("Sparkles") {
            path(stroke = SolidColor(Color.Black), strokeLineWidth = 2.0f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(12f, 3f); lineTo(13.8f, 8.2f); lineTo(19f, 10f); lineTo(13.8f, 11.8f)
                lineTo(12f, 17f); lineTo(10.2f, 11.8f); lineTo(5f, 10f); lineTo(10.2f, 8.2f); close()
                moveTo(19f, 16f); lineTo(19.7f, 18.3f); lineTo(22f, 19f); lineTo(19.7f, 19.7f)
                lineTo(19f, 22f); lineTo(18.3f, 19.7f); lineTo(16f, 19f); lineTo(18.3f, 18.3f); close()
                moveTo(5f, 2f); lineTo(5.5f, 3.5f); lineTo(7f, 4f); lineTo(5.5f, 4.5f)
                lineTo(5f, 6f); lineTo(4.5f, 4.5f); lineTo(3f, 4f); lineTo(4.5f, 3.5f); close()
            }
        }
    }

    val Globe: ImageVector by lazy {
        lucideIcon("Globe") {
            path(stroke = SolidColor(Color.Black), strokeLineWidth = 2.0f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(22f, 12f); arcTo(10f, 10f, 0f, true, true, 2f, 12f); arcTo(10f, 10f, 0f, true, true, 22f, 12f)
                moveTo(2f, 12f); lineTo(22f, 12f)
                moveTo(12f, 2f); curveTo(14.5f, 5.2f, 16f, 8.5f, 16f, 12f); curveTo(16f, 15.5f, 14.5f, 18.8f, 12f, 22f)
                curveTo(9.5f, 18.8f, 8f, 15.5f, 8f, 12f); curveTo(8f, 8.5f, 9.5f, 5.2f, 12f, 2f)
            }
        }
    }

    val HeartOutline: ImageVector by lazy {
        lucideIcon("HeartOutline") {
            path(stroke = SolidColor(Color.Black), strokeLineWidth = 2.0f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(12f, 20.5f)
                curveTo(12f, 20.5f, 3.5f, 15.2f, 3.5f, 8.8f)
                curveTo(3.5f, 5.8f, 5.8f, 3.5f, 8.6f, 3.5f)
                curveTo(10.3f, 3.5f, 11.4f, 4.4f, 12f, 5.5f)
                curveTo(12.6f, 4.4f, 13.7f, 3.5f, 15.4f, 3.5f)
                curveTo(18.2f, 3.5f, 20.5f, 5.8f, 20.5f, 8.8f)
                curveTo(20.5f, 15.2f, 12f, 20.5f, 12f, 20.5f); close()
            }
        }
    }

    val ExternalLink: ImageVector by lazy {
        lucideIcon("ExternalLink") {
            path(stroke = SolidColor(Color.Black), strokeLineWidth = 2.0f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(15f, 3f); lineTo(21f, 3f); lineTo(21f, 9f)
                moveTo(10f, 14f); lineTo(21f, 3f)
                moveTo(18f, 13f); lineTo(18f, 19f); arcTo(2f, 2f, 0f, false, true, 16f, 21f)
                lineTo(5f, 21f); arcTo(2f, 2f, 0f, false, true, 3f, 19f)
                lineTo(3f, 8f); arcTo(2f, 2f, 0f, false, true, 5f, 6f); lineTo(11f, 6f)
            }
        }
    }

    val SkipForward: ImageVector by lazy {
        lucideIcon("SkipForward") {
            path(stroke = SolidColor(Color.Black), strokeLineWidth = 2.0f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(5f, 4f); lineTo(15f, 12f); lineTo(5f, 20f); close()
                moveTo(19f, 5f); lineTo(19f, 19f)
            }
        }
    }

    val Gauge: ImageVector by lazy {
        lucideIcon("Gauge") {
            path(stroke = SolidColor(Color.Black), strokeLineWidth = 2.0f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(12f, 14f); lineTo(16f, 10f)
                moveTo(3.34f, 19f); arcTo(10f, 10f, 0f, true, true, 20.66f, 19f)
            }
        }
    }

    val SwitchCamera: ImageVector by lazy {
        lucideIcon("SwitchCamera") {
            path(stroke = SolidColor(Color.Black), strokeLineWidth = 2.0f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(11f, 19f); lineTo(4f, 19f); arcTo(2f, 2f, 0f, false, true, 2f, 17f)
                lineTo(2f, 9f); arcTo(2f, 2f, 0f, false, true, 4f, 7f); lineTo(7f, 7f); lineTo(9f, 4f)
                lineTo(15f, 4f); lineTo(17f, 7f); lineTo(20f, 7f); arcTo(2f, 2f, 0f, false, true, 22f, 9f); lineTo(22f, 13f)
                moveTo(12f, 10f); arcTo(3f, 3f, 0f, true, true, 12f, 16f); arcTo(3f, 3f, 0f, true, true, 12f, 10f)
                moveTo(16f, 21f); lineTo(19f, 18f); lineTo(22f, 21f)
                moveTo(19f, 18f); lineTo(19f, 22f)
            }
        }
    }

    val Smile: ImageVector by lazy {
        lucideIcon("Smile") {
            path(stroke = SolidColor(Color.Black), strokeLineWidth = 2.0f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(22f, 12f); arcTo(10f, 10f, 0f, true, true, 2f, 12f); arcTo(10f, 10f, 0f, true, true, 22f, 12f)
                moveTo(8f, 14f); curveTo(9.5f, 16f, 14.5f, 16f, 16f, 14f)
                moveTo(9f, 9f); lineTo(9.01f, 9f)
                moveTo(15f, 9f); lineTo(15.01f, 9f)
            }
        }
    }

    val UploadCloud: ImageVector by lazy {
        lucideIcon("UploadCloud") {
            path(stroke = SolidColor(Color.Black), strokeLineWidth = 2.0f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(16f, 16f); lineTo(12f, 12f); lineTo(8f, 16f)
                moveTo(12f, 12f); lineTo(12f, 21f)
                moveTo(20.39f, 18.39f); arcTo(5f, 5f, 0f, false, false, 18f, 9f); lineTo(16.74f, 9f)
                arcTo(8f, 8f, 0f, true, false, 3f, 16.3f)
            }
        }
    }

    val Zap: ImageVector by lazy {
        lucideIcon("Zap") {
            path(stroke = SolidColor(Color.Black), strokeLineWidth = 2.0f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(13f, 2f); lineTo(3f, 14f); lineTo(12f, 14f); lineTo(11f, 22f); lineTo(21f, 10f); lineTo(12f, 10f); close()
            }
        }
    }

    val Scissors: ImageVector by lazy {
        lucideIcon("Scissors") {
            path(stroke = SolidColor(Color.Black), strokeLineWidth = 2.0f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(9f, 6f); arcTo(3f, 3f, 0f, true, true, 3f, 6f); arcTo(3f, 3f, 0f, true, true, 9f, 6f)
                moveTo(9f, 18f); arcTo(3f, 3f, 0f, true, true, 3f, 18f); arcTo(3f, 3f, 0f, true, true, 9f, 18f)
                moveTo(20f, 4f); lineTo(8.12f, 15.88f)
                moveTo(14.47f, 14.48f); lineTo(20f, 20f)
                moveTo(8.12f, 8.12f); lineTo(12f, 12f)
            }
        }
    }

    val Pin: ImageVector by lazy {
        lucideIcon("Pin") {
            path(stroke = SolidColor(Color.Black), strokeLineWidth = 2.0f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(12f, 17f); lineTo(12f, 22f)
                moveTo(5f, 17f); lineTo(19f, 17f)
                lineTo(17.13f, 15.47f)
                arcTo(2f, 2f, 0f, false, true, 16f, 13.7f)
                lineTo(16f, 7f)
                lineTo(17.5f, 5f)
                lineTo(6.5f, 5f)
                lineTo(8f, 7f)
                lineTo(8f, 13.7f)
                arcTo(2f, 2f, 0f, false, true, 6.87f, 15.47f)
                close()
            }
        }
    }

    val PinOff: ImageVector by lazy {
        lucideIcon("PinOff") {
            path(stroke = SolidColor(Color.Black), strokeLineWidth = 2.0f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(12f, 17f); lineTo(12f, 22f)
                moveTo(9f, 9f); lineTo(8f, 13.7f); lineTo(5f, 17f); lineTo(17f, 17f)
                moveTo(15f, 9.34f); lineTo(15f, 7f); lineTo(17f, 5f); lineTo(10.66f, 5f)
                moveTo(2f, 2f); lineTo(22f, 22f)
            }
        }
    }

    val Forward: ImageVector by lazy {
        lucideIcon("Forward") {
            path(stroke = SolidColor(Color.Black), strokeLineWidth = 2.0f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(15f, 17f); lineTo(20f, 12f); lineTo(15f, 7f)
                moveTo(4f, 18f); lineTo(4f, 16f)
                arcTo(4f, 4f, 0f, false, true, 8f, 12f)
                lineTo(20f, 12f)
            }
        }
    }

    val MoreHorizontal: ImageVector by lazy {
        lucideIcon("MoreHorizontal") {
            path(fill = SolidColor(Color.Black)) {
                moveTo(5f, 12f)
                moveTo(3.2f, 12f); arcTo(1.8f, 1.8f, 0f, true, true, 6.8f, 12f); arcTo(1.8f, 1.8f, 0f, true, true, 3.2f, 12f)
                moveTo(10.2f, 12f); arcTo(1.8f, 1.8f, 0f, true, true, 13.8f, 12f); arcTo(1.8f, 1.8f, 0f, true, true, 10.2f, 12f)
                moveTo(17.2f, 12f); arcTo(1.8f, 1.8f, 0f, true, true, 20.8f, 12f); arcTo(1.8f, 1.8f, 0f, true, true, 17.2f, 12f)
            }
        }
    }

    val BookmarkFilled: ImageVector by lazy {
        lucideIcon("BookmarkFilled") {
            path(fill = SolidColor(Color.Black)) {
                moveTo(19f, 21f)
                lineTo(12f, 16f)
                lineTo(5f, 21f)
                lineTo(5f, 5f)
                arcTo(2f, 2f, 0f, false, true, 7f, 3f)
                lineTo(17f, 3f)
                arcTo(2f, 2f, 0f, false, true, 19f, 5f)
                close()
            }
        }
    }

    val RotateCw: ImageVector by lazy {
        lucideIcon("RotateCw") {
            path(stroke = SolidColor(Color.Black), strokeLineWidth = 2.0f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(21f, 12f)
                arcTo(9f, 9f, 0f, true, true, 18.36f, 5.64f)
                lineTo(21f, 8f)
                moveTo(21f, 3f); lineTo(21f, 8f); lineTo(16f, 8f)
            }
        }
    }

    val ThumbsDown: ImageVector by lazy {
        lucideIcon("ThumbsDown") {
            path(stroke = SolidColor(Color.Black), strokeLineWidth = 2.0f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(17f, 14f); lineTo(17f, 2f)
                moveTo(9f, 18.12f); lineTo(10f, 14f); lineTo(4.17f, 14f)
                arcTo(2f, 2f, 0f, false, true, 2.25f, 11.44f)
                lineTo(4.58f, 3.44f)
                arcTo(2f, 2f, 0f, false, true, 6.5f, 2f)
                lineTo(20f, 2f)
                arcTo(2f, 2f, 0f, false, true, 22f, 4f)
                lineTo(22f, 12f)
                arcTo(2f, 2f, 0f, false, true, 20f, 14f)
                lineTo(17f, 14f)
                lineTo(13f, 22f)
                arcTo(3f, 3f, 0f, false, true, 9f, 18.12f)
            }
        }
    }

    private fun lucideIcon(
        name: String,
        buildBlock: ImageVector.Builder.() -> Unit
    ): ImageVector = ImageVector.Builder(
        name = name,
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f
    ).apply(buildBlock).build()
}
