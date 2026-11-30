package com.tingxia.app.ui.components

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathBuilder
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/** A consistent 24-unit stroke for the app's persistent navigation and tools. */
object AppIcons {
    val Shelf = lineIcon("Shelf") {
        moveTo(4f, 4f); lineTo(10f, 4f); lineTo(10f, 20f); lineTo(4f, 20f); close()
        moveTo(4f, 8f); lineTo(10f, 8f)
        moveTo(14f, 4f); lineTo(18f, 3f); lineTo(22f, 19f); lineTo(18f, 20f); close()
        moveTo(16.7f, 16f); lineTo(20.7f, 15f)
    }
    val Discover = lineIcon("Discover") {
        moveTo(21f, 12f)
        curveTo(21f, 17f, 17f, 21f, 12f, 21f)
        curveTo(7f, 21f, 3f, 17f, 3f, 12f)
        curveTo(3f, 7f, 7f, 3f, 12f, 3f)
        curveTo(17f, 3f, 21f, 7f, 21f, 12f)
        moveTo(15.8f, 8.2f); lineTo(13.6f, 13.6f); lineTo(8.2f, 15.8f)
        lineTo(10.4f, 10.4f); close()
    }
    val Music = lineIcon("Music") {
        moveTo(9f, 17f); lineTo(9f, 6f); lineTo(20f, 3f); lineTo(20f, 14f)
        moveTo(9f, 9f); lineTo(20f, 6f)
        moveTo(9f, 17f)
        curveTo(9f, 21f, 3f, 22f, 3f, 18.5f)
        curveTo(3f, 15.5f, 9f, 14.5f, 9f, 17f)
        moveTo(20f, 14f)
        curveTo(20f, 18f, 14f, 19f, 14f, 15.5f)
        curveTo(14f, 12.5f, 20f, 11.5f, 20f, 14f)
    }
    val Stats = lineIcon("Stats") {
        moveTo(4f, 20f); lineTo(4f, 12f)
        moveTo(12f, 20f); lineTo(12f, 4f)
        moveTo(20f, 20f); lineTo(20f, 8f)
    }
    val Settings = lineIcon("Settings") {
        moveTo(3f, 7f); lineTo(8f, 7f)
        moveTo(13f, 7f); lineTo(21f, 7f)
        moveTo(8f, 4f); lineTo(13f, 4f); lineTo(13f, 10f); lineTo(8f, 10f); close()
        moveTo(3f, 17f); lineTo(13f, 17f)
        moveTo(18f, 17f); lineTo(21f, 17f)
        moveTo(13f, 14f); lineTo(18f, 14f); lineTo(18f, 20f); lineTo(13f, 20f); close()
    }
    val Search = lineIcon("Search") {
        moveTo(17f, 10f)
        curveTo(17f, 13.9f, 13.9f, 17f, 10f, 17f)
        curveTo(6.1f, 17f, 3f, 13.9f, 3f, 10f)
        curveTo(3f, 6.1f, 6.1f, 3f, 10f, 3f)
        curveTo(13.9f, 3f, 17f, 6.1f, 17f, 10f)
        moveTo(15f, 15f); lineTo(21f, 21f)
    }
    val ShelfFilled = duotoneIcon(
        name = "ShelfFilled",
        fillDraw = {
            moveTo(4f, 4f); lineTo(10f, 4f); lineTo(10f, 20f); lineTo(4f, 20f); close()
            moveTo(14f, 4f); lineTo(18f, 3f); lineTo(22f, 19f); lineTo(18f, 20f); close()
        },
        strokeDraw = {
            moveTo(4f, 4f); lineTo(10f, 4f); lineTo(10f, 20f); lineTo(4f, 20f); close()
            moveTo(4f, 8f); lineTo(10f, 8f)
            moveTo(14f, 4f); lineTo(18f, 3f); lineTo(22f, 19f); lineTo(18f, 20f); close()
            moveTo(16.7f, 16f); lineTo(20.7f, 15f)
        },
    )
    val DiscoverFilled = duotoneIcon(
        name = "DiscoverFilled",
        fillDraw = {
            moveTo(21f, 12f)
            curveTo(21f, 17f, 17f, 21f, 12f, 21f)
            curveTo(7f, 21f, 3f, 17f, 3f, 12f)
            curveTo(3f, 7f, 7f, 3f, 12f, 3f)
            curveTo(17f, 3f, 21f, 7f, 21f, 12f)
            close()
        },
        strokeDraw = {
            moveTo(21f, 12f)
            curveTo(21f, 17f, 17f, 21f, 12f, 21f)
            curveTo(7f, 21f, 3f, 17f, 3f, 12f)
            curveTo(3f, 7f, 7f, 3f, 12f, 3f)
            curveTo(17f, 3f, 21f, 7f, 21f, 12f)
            moveTo(15.8f, 8.2f); lineTo(13.6f, 13.6f); lineTo(8.2f, 15.8f)
            lineTo(10.4f, 10.4f); close()
        },
        solidAccentDraw = {
            moveTo(15.8f, 8.2f); lineTo(13.6f, 13.6f); lineTo(8.2f, 15.8f)
            lineTo(10.4f, 10.4f); close()
        },
    )
    val MusicFilled = duotoneIcon(
        name = "MusicFilled",
        fillDraw = {
            moveTo(9f, 6f); lineTo(20f, 3f); lineTo(20f, 6f); lineTo(9f, 9f); close()
        },
        strokeDraw = {
            moveTo(9f, 17f); lineTo(9f, 6f); lineTo(20f, 3f); lineTo(20f, 14f)
            moveTo(9f, 9f); lineTo(20f, 6f)
        },
        solidAccentDraw = {
            moveTo(9f, 17f)
            curveTo(9f, 21f, 3f, 22f, 3f, 18.5f)
            curveTo(3f, 15.5f, 9f, 14.5f, 9f, 17f)
            close()
            moveTo(20f, 14f)
            curveTo(20f, 18f, 14f, 19f, 14f, 15.5f)
            curveTo(14f, 12.5f, 20f, 11.5f, 20f, 14f)
            close()
        },
    )
    val StatsFilled = ImageVector.Builder("StatsFilled", 24.dp, 24.dp, 24f, 24f).apply {
        path(
            fill = SolidColor(Color.Black),
            pathBuilder = {
                moveTo(2.5f, 11.5f); lineTo(6.5f, 11.5f); lineTo(6.5f, 20.5f); lineTo(2.5f, 20.5f); close()
                moveTo(10f, 3.5f); lineTo(14f, 3.5f); lineTo(14f, 20.5f); lineTo(10f, 20.5f); close()
                moveTo(17.5f, 7.5f); lineTo(21.5f, 7.5f); lineTo(21.5f, 20.5f); lineTo(17.5f, 20.5f); close()
            },
        )
    }.build()
    val Add = lineIcon("Add") {
        moveTo(12f, 4f); lineTo(12f, 20f)
        moveTo(4f, 12f); lineTo(20f, 12f)
    }
}

private fun lineIcon(name: String, draw: PathBuilder.() -> Unit): ImageVector =
    ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).apply {
        path(fill = null, stroke = SolidColor(Color.Black), strokeLineWidth = 1.6f,
            strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round, pathBuilder = draw)
    }.build()

private fun duotoneIcon(
    name: String,
    fillDraw: PathBuilder.() -> Unit,
    strokeDraw: PathBuilder.() -> Unit,
    solidAccentDraw: (PathBuilder.() -> Unit)? = null,
): ImageVector = ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).apply {
    path(
        fill = SolidColor(Color.Black),
        fillAlpha = 0.14f,
        pathBuilder = fillDraw,
    )
    if (solidAccentDraw != null) {
        path(
            fill = SolidColor(Color.Black),
            pathBuilder = solidAccentDraw,
        )
    }
    path(
        fill = null,
        stroke = SolidColor(Color.Black),
        strokeLineWidth = 1.85f,
        strokeLineCap = StrokeCap.Round,
        strokeLineJoin = StrokeJoin.Round,
        pathBuilder = strokeDraw,
    )
}.build()
