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
    val Home = lineIcon("Home") {
        moveTo(3.5f, 10.5f); lineTo(12f, 3.8f); lineTo(20.5f, 10.5f)
        moveTo(5.5f, 9.2f); lineTo(5.5f, 19.5f); lineTo(18.5f, 19.5f); lineTo(18.5f, 9.2f)
    }
    val HomeFilled = ImageVector.Builder("HomeFilled", 24.dp, 24.dp, 24f, 24f).apply {
        path(
            fill = SolidColor(Color.Black),
            pathBuilder = {
                moveTo(12f, 3.2f)
                lineTo(20.8f, 10.2f)
                curveTo(21.2f, 10.5f, 21.4f, 11.0f, 21.2f, 11.5f)
                curveTo(21.0f, 11.9f, 20.6f, 12.1f, 20.1f, 12.1f)
                lineTo(19f, 12.1f)
                lineTo(19f, 19.2f)
                curveTo(19f, 19.9f, 18.4f, 20.5f, 17.7f, 20.5f)
                lineTo(14.5f, 20.5f)
                lineTo(14.5f, 15.2f)
                curveTo(14.5f, 14.5f, 13.9f, 14f, 13.2f, 14f)
                lineTo(10.8f, 14f)
                curveTo(10.1f, 14f, 9.5f, 14.5f, 9.5f, 15.2f)
                lineTo(9.5f, 20.5f)
                lineTo(6.3f, 20.5f)
                curveTo(5.6f, 20.5f, 5f, 19.9f, 5f, 19.2f)
                lineTo(5f, 12.1f)
                lineTo(3.9f, 12.1f)
                curveTo(3.4f, 12.1f, 3.0f, 11.9f, 2.8f, 11.5f)
                curveTo(2.6f, 11.0f, 2.8f, 10.5f, 3.2f, 10.2f)
                close()
            },
        )
    }.build()
    val Library = lineIcon("Library") {
        moveTo(4f, 5f); lineTo(4f, 19f)
        moveTo(9f, 5f); lineTo(9f, 19f)
        moveTo(14f, 5.5f); lineTo(19.5f, 19f)
    }
    val LibraryFilled = ImageVector.Builder("LibraryFilled", 24.dp, 24.dp, 24f, 24f).apply {
        path(
            fill = SolidColor(Color.Black),
            pathBuilder = {
                moveTo(3f, 4.5f); lineTo(6.2f, 4.5f); lineTo(6.2f, 19.5f); lineTo(3f, 19.5f); close()
                moveTo(8.5f, 4.5f); lineTo(11.7f, 4.5f); lineTo(11.7f, 19.5f); lineTo(8.5f, 19.5f); close()
                moveTo(13.6f, 5.4f); lineTo(16.6f, 4.4f); lineTo(21.1f, 18.6f); lineTo(18.1f, 19.6f); close()
            },
        )
    }.build()
    val Profile = lineIcon("Profile") {
        moveTo(16f, 8f)
        curveTo(16f, 10.2f, 14.2f, 12f, 12f, 12f)
        curveTo(9.8f, 12f, 8f, 10.2f, 8f, 8f)
        curveTo(8f, 5.8f, 9.8f, 4f, 12f, 4f)
        curveTo(14.2f, 4f, 16f, 5.8f, 16f, 8f)
        moveTo(4.5f, 20f)
        curveTo(5.3f, 16.4f, 8.3f, 14.5f, 12f, 14.5f)
        curveTo(15.7f, 14.5f, 18.7f, 16.4f, 19.5f, 20f)
    }
    val ProfileFilled = ImageVector.Builder("ProfileFilled", 24.dp, 24.dp, 24f, 24f).apply {
        path(
            fill = SolidColor(Color.Black),
            pathBuilder = {
                moveTo(16.2f, 8f)
                curveTo(16.2f, 10.3f, 14.3f, 12.2f, 12f, 12.2f)
                curveTo(9.7f, 12.2f, 7.8f, 10.3f, 7.8f, 8f)
                curveTo(7.8f, 5.7f, 9.7f, 3.8f, 12f, 3.8f)
                curveTo(14.3f, 3.8f, 16.2f, 5.7f, 16.2f, 8f)
                close()
                moveTo(4.2f, 19.8f)
                curveTo(4.9f, 16.0f, 8.0f, 14.0f, 12f, 14.0f)
                curveTo(16.0f, 14.0f, 19.1f, 16.0f, 19.8f, 19.8f)
                curveTo(19.9f, 20.3f, 19.5f, 20.8f, 19.0f, 20.8f)
                lineTo(5.0f, 20.8f)
                curveTo(4.5f, 20.8f, 4.1f, 20.3f, 4.2f, 19.8f)
                close()
            },
        )
    }.build()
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
    val SearchFilled = duotoneIcon(
        name = "SearchFilled",
        fillDraw = {
            moveTo(17f, 10f)
            curveTo(17f, 13.9f, 13.9f, 17f, 10f, 17f)
            curveTo(6.1f, 17f, 3f, 13.9f, 3f, 10f)
            curveTo(3f, 6.1f, 6.1f, 3f, 10f, 3f)
            curveTo(13.9f, 3f, 17f, 6.1f, 17f, 10f)
            close()
        },
        strokeDraw = {
            moveTo(17f, 10f)
            curveTo(17f, 13.9f, 13.9f, 17f, 10f, 17f)
            curveTo(6.1f, 17f, 3f, 13.9f, 3f, 10f)
            curveTo(3f, 6.1f, 6.1f, 3f, 10f, 3f)
            curveTo(13.9f, 3f, 17f, 6.1f, 17f, 10f)
            moveTo(15.2f, 15.2f); lineTo(21f, 21f)
        },
    )
    val Download = lineIcon("Download") {
        moveTo(12f, 4f); lineTo(12f, 15f)
        moveTo(8f, 11.5f); lineTo(12f, 15.5f); lineTo(16f, 11.5f)
        moveTo(4f, 19.5f); lineTo(20f, 19.5f)
    }
    val DownloadFilled = duotoneIcon(
        name = "DownloadFilled",
        fillDraw = {
            moveTo(4f, 16.5f); lineTo(20f, 16.5f); lineTo(20f, 20f); lineTo(4f, 20f); close()
        },
        strokeDraw = {
            moveTo(12f, 3.8f); lineTo(12f, 15f)
            moveTo(7.8f, 11.2f); lineTo(12f, 15.4f); lineTo(16.2f, 11.2f)
            moveTo(4f, 19.5f); lineTo(20f, 19.5f)
        },
    )
    val SwitchSpace = lineIcon("SwitchSpace") {
        moveTo(7f, 7.5f); lineTo(19f, 7.5f)
        moveTo(15.5f, 4.5f); lineTo(19f, 7.5f); lineTo(15.5f, 10.5f)
        moveTo(17f, 16.5f); lineTo(5f, 16.5f)
        moveTo(8.5f, 13.5f); lineTo(5f, 16.5f); lineTo(8.5f, 19.5f)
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
                moveTo(3.2f, 12.2f); lineTo(6.2f, 12.2f); lineTo(6.2f, 20.2f); lineTo(3.2f, 20.2f); close()
                moveTo(10.5f, 4.2f); lineTo(13.5f, 4.2f); lineTo(13.5f, 20.2f); lineTo(10.5f, 20.2f); close()
                moveTo(17.8f, 8.2f); lineTo(20.8f, 8.2f); lineTo(20.8f, 20.2f); lineTo(17.8f, 20.2f); close()
            },
        )
    }.build()
    val Add = lineIcon("Add") {
        moveTo(12f, 4f); lineTo(12f, 20f)
        moveTo(4f, 12f); lineTo(20f, 12f)
    }
    val Headphones = lineIcon("Headphones") {
        moveTo(4f, 14f)
        curveTo(4f, 8.6f, 7.6f, 4.5f, 12f, 4.5f)
        curveTo(16.4f, 4.5f, 20f, 8.6f, 20f, 14f)
        moveTo(4f, 13.5f); lineTo(6.8f, 13.5f); lineTo(6.8f, 19.2f); lineTo(4.6f, 19.2f)
        curveTo(4.2f, 19.2f, 4f, 18.8f, 4f, 18.2f); close()
        moveTo(20f, 13.5f); lineTo(17.2f, 13.5f); lineTo(17.2f, 19.2f); lineTo(19.4f, 19.2f)
        curveTo(19.8f, 19.2f, 20f, 18.8f, 20f, 18.2f); close()
    }
    val HeadphonesFilled = duotoneIcon(
        name = "HeadphonesFilled",
        fillDraw = {
            moveTo(4f, 13.5f); lineTo(7.4f, 13.5f); lineTo(7.4f, 19.4f); lineTo(4.6f, 19.4f); close()
            moveTo(16.6f, 13.5f); lineTo(20f, 13.5f); lineTo(20f, 19.4f); lineTo(16.6f, 19.4f); close()
        },
        strokeDraw = {
            moveTo(4f, 14f)
            curveTo(4f, 8.6f, 7.6f, 4.5f, 12f, 4.5f)
            curveTo(16.4f, 4.5f, 20f, 8.6f, 20f, 14f)
        },
        solidAccentDraw = {
            moveTo(3.8f, 13.2f); lineTo(7.2f, 13.2f)
            curveTo(7.7f, 13.2f, 8f, 13.6f, 8f, 14.1f)
            lineTo(8f, 18.6f)
            curveTo(8f, 19.2f, 7.6f, 19.6f, 7f, 19.6f)
            lineTo(4.8f, 19.6f)
            curveTo(4.2f, 19.6f, 3.8f, 19.1f, 3.8f, 18.5f); close()
            moveTo(16.8f, 13.2f); lineTo(20.2f, 13.2f)
            lineTo(20.2f, 18.5f)
            curveTo(20.2f, 19.1f, 19.8f, 19.6f, 19.2f, 19.6f)
            lineTo(17f, 19.6f)
            curveTo(16.4f, 19.6f, 16f, 19.2f, 16f, 18.6f)
            lineTo(16f, 14.1f)
            curveTo(16f, 13.6f, 16.3f, 13.2f, 16.8f, 13.2f); close()
        },
    )
    val BookOpen = lineIcon("BookOpen") {
        moveTo(12f, 6.2f)
        curveTo(10.2f, 4.8f, 7.2f, 4.4f, 3.8f, 4.8f)
        lineTo(3.8f, 18.2f)
        curveTo(7.2f, 17.8f, 10.2f, 18.2f, 12f, 19.6f)
        curveTo(13.8f, 18.2f, 16.8f, 17.8f, 20.2f, 18.2f)
        lineTo(20.2f, 4.8f)
        curveTo(16.8f, 4.4f, 13.8f, 4.8f, 12f, 6.2f)
        moveTo(12f, 6.2f); lineTo(12f, 19.6f)
    }
    val BookOpenFilled = duotoneIcon(
        name = "BookOpenFilled",
        fillDraw = {
            moveTo(12f, 6.2f)
            curveTo(10.2f, 4.8f, 7.2f, 4.4f, 3.8f, 4.8f)
            lineTo(3.8f, 18.2f)
            curveTo(7.2f, 17.8f, 10.2f, 18.2f, 12f, 19.6f)
            curveTo(13.8f, 18.2f, 16.8f, 17.8f, 20.2f, 18.2f)
            lineTo(20.2f, 4.8f)
            curveTo(16.8f, 4.4f, 13.8f, 4.8f, 12f, 6.2f)
            close()
        },
        strokeDraw = {
            moveTo(12f, 6.2f)
            curveTo(10.2f, 4.8f, 7.2f, 4.4f, 3.8f, 4.8f)
            lineTo(3.8f, 18.2f)
            curveTo(7.2f, 17.8f, 10.2f, 18.2f, 12f, 19.6f)
            curveTo(13.8f, 18.2f, 16.8f, 17.8f, 20.2f, 18.2f)
            lineTo(20.2f, 4.8f)
            curveTo(16.8f, 4.4f, 13.8f, 4.8f, 12f, 6.2f)
            moveTo(12f, 6.2f); lineTo(12f, 19.6f)
        },
        solidAccentDraw = {
            moveTo(12f, 6.4f)
            curveTo(13.8f, 5.0f, 16.6f, 4.6f, 19.8f, 5.0f)
            lineTo(19.8f, 17.8f)
            curveTo(16.6f, 17.4f, 13.8f, 17.8f, 12f, 19.2f)
            close()
        },
    )

    /** Clean 3-row chapter list with subtle round bullets (replaces jagged FormatListNumbered). */
    val Chapters = lineIcon("Chapters") {
        moveTo(8.5f, 6.5f); lineTo(20f, 6.5f)
        moveTo(8.5f, 12f); lineTo(20f, 12f)
        moveTo(8.5f, 17.5f); lineTo(16.5f, 17.5f)
        moveTo(4.5f, 6.5f); lineTo(4.6f, 6.5f)
        moveTo(4.5f, 12f); lineTo(4.6f, 12f)
        moveTo(4.5f, 17.5f); lineTo(4.6f, 17.5f)
    }

    /** Minimalist bookmark ribbon with centered plus (replaces heavy BookmarkAdd). */
    val BookmarkPlus = lineIcon("BookmarkPlus") {
        moveTo(6.5f, 4.5f)
        curveTo(6.5f, 3.8f, 7.0f, 3.3f, 7.7f, 3.3f)
        lineTo(16.3f, 3.3f)
        curveTo(17.0f, 3.3f, 17.5f, 3.8f, 17.5f, 4.5f)
        lineTo(17.5f, 20.2f)
        lineTo(12f, 16.8f)
        lineTo(6.5f, 20.2f)
        close()
        moveTo(12f, 7.8f); lineTo(12f, 12.6f)
        moveTo(9.6f, 10.2f); lineTo(14.4f, 10.2f)
    }

    /** Refined semicircular speed dial with slender needle (replaces car-dash Speed). */
    val SpeedGauge = lineIcon("SpeedGauge") {
        moveTo(4.5f, 16.8f)
        curveTo(3.6f, 15.1f, 3.3f, 13.1f, 3.8f, 11.1f)
        curveTo(4.8f, 7.3f, 8.2f, 4.8f, 12f, 4.8f)
        curveTo(15.8f, 4.8f, 19.2f, 7.3f, 20.2f, 11.1f)
        curveTo(20.7f, 13.1f, 20.4f, 15.1f, 19.5f, 16.8f)
        moveTo(12f, 14.5f); lineTo(16.2f, 9.6f)
        moveTo(11.9f, 14.5f); lineTo(12.1f, 14.5f)
    }

    /** Calm crescent moon for sleep timer (replaces heavy Timer / Bedtime). */
    val SleepMoon = lineIcon("SleepMoon") {
        moveTo(19.2f, 14.6f)
        curveTo(18.0f, 17.5f, 15.1f, 19.6f, 11.8f, 19.6f)
        curveTo(7.4f, 19.6f, 3.8f, 16.0f, 3.8f, 11.6f)
        curveTo(3.8f, 8.1f, 6.1f, 5.1f, 9.3f, 4.0f)
        curveTo(8.5f, 5.4f, 8.2f, 7.1f, 8.6f, 8.8f)
        curveTo(9.4f, 12.2f, 12.6f, 14.6f, 16.1f, 14.6f)
        curveTo(17.2f, 14.6f, 18.2f, 14.4f, 19.2f, 14.6f)
        close()
    }

    /** Audio intro/outro trim & skip mark (replaces literal scissors ContentCut). */
    val SkipTrim = lineIcon("SkipTrim") {
        moveTo(4.5f, 6.2f); lineTo(4.5f, 17.8f)
        moveTo(8.2f, 7.6f); lineTo(14.0f, 12f); lineTo(8.2f, 16.4f)
        moveTo(13.6f, 7.6f); lineTo(19.4f, 12f); lineTo(13.6f, 16.4f)
    }

    /** Minimalist focus frame + center dot for "scroll to current" (replaces GPS MyLocation). */
    val LocateCurrent = lineIcon("LocateCurrent") {
        moveTo(4.5f, 8.5f); lineTo(4.5f, 6.2f)
        curveTo(4.5f, 5.2f, 5.2f, 4.5f, 6.2f, 4.5f); lineTo(8.5f, 4.5f)
        moveTo(15.5f, 4.5f); lineTo(17.8f, 4.5f)
        curveTo(18.8f, 4.5f, 19.5f, 5.2f, 19.5f, 6.2f); lineTo(19.5f, 8.5f)
        moveTo(19.5f, 15.5f); lineTo(19.5f, 17.8f)
        curveTo(19.5f, 18.8f, 18.8f, 19.5f, 17.8f, 19.5f); lineTo(15.5f, 19.5f)
        moveTo(8.5f, 19.5f); lineTo(6.2f, 19.5f)
        curveTo(5.2f, 19.5f, 4.5f, 18.8f, 4.5f, 17.8f); lineTo(4.5f, 15.5f)
        moveTo(12f, 10.2f)
        curveTo(13.0f, 10.2f, 13.8f, 11.0f, 13.8f, 12f)
        curveTo(13.8f, 13.0f, 13.0f, 13.8f, 12f, 13.8f)
        curveTo(11.0f, 13.8f, 10.2f, 13.0f, 10.2f, 12f)
        curveTo(10.2f, 11.0f, 11.0f, 10.2f, 12f, 10.2f)
        close()
    }

    /** Minimal cached/downloaded check over tray (replaces solid CloudDone). */
    val DownloadDone = lineIcon("DownloadDone") {
        moveTo(7.2f, 11.2f); lineTo(10.6f, 14.6f); lineTo(17.2f, 7.6f)
        moveTo(4.5f, 19.2f); lineTo(19.5f, 19.2f)
    }

    /** Delicate thin-stroke completion circle (replaces heavy filled CheckCircle). */
    val CheckCircleThin = lineIcon("CheckCircleThin") {
        moveTo(20.2f, 12f)
        curveTo(20.2f, 16.5f, 16.5f, 20.2f, 12f, 20.2f)
        curveTo(7.5f, 20.2f, 3.8f, 16.5f, 3.8f, 12f)
        curveTo(3.8f, 7.5f, 7.5f, 3.8f, 12f, 3.8f)
        curveTo(16.5f, 3.8f, 20.2f, 7.5f, 20.2f, 12f)
        close()
        moveTo(8.5f, 12.2f); lineTo(10.9f, 14.6f); lineTo(15.6f, 9.6f)
    }

    /** Delicate partial progress ring (replaces clunky DonutLarge). */
    val ProgressArc = lineIcon("ProgressArc") {
        moveTo(12f, 4.2f)
        curveTo(16.3f, 4.2f, 19.8f, 7.7f, 19.8f, 12f)
        curveTo(19.8f, 16.3f, 16.3f, 19.8f, 12f, 19.8f)
        curveTo(7.7f, 19.8f, 4.2f, 16.3f, 4.2f, 12f)
    }

    /** Tapered 3-bar filter icon (replaces jagged FilterList). */
    val FilterBars = lineIcon("FilterBars") {
        moveTo(4.2f, 7f); lineTo(19.8f, 7f)
        moveTo(7.2f, 12f); lineTo(16.8f, 12f)
        moveTo(10.2f, 17f); lineTo(13.8f, 17f)
    }

    /** Clean vertical up/down sort arrows (replaces chunky Sort). */
    val SortArrows = lineIcon("SortArrows") {
        moveTo(8.2f, 5.2f); lineTo(8.2f, 18.8f)
        moveTo(5.2f, 8.2f); lineTo(8.2f, 5.2f); lineTo(11.2f, 8.2f)
        moveTo(15.8f, 18.8f); lineTo(15.8f, 5.2f)
        moveTo(12.8f, 15.8f); lineTo(15.8f, 18.8f); lineTo(18.8f, 15.8f)
    }

    /** Crisp 2x2 rounded grid toggle (replaces heavy filled GridView). */
    val GridViewThin = lineIcon("GridViewThin") {
        moveTo(4.5f, 4.5f); lineTo(10f, 4.5f); lineTo(10f, 10f); lineTo(4.5f, 10f); close()
        moveTo(14f, 4.5f); lineTo(19.5f, 4.5f); lineTo(19.5f, 10f); lineTo(14f, 10f); close()
        moveTo(4.5f, 14f); lineTo(10f, 14f); lineTo(10f, 19.5f); lineTo(4.5f, 19.5f); close()
        moveTo(14f, 14f); lineTo(19.5f, 14f); lineTo(19.5f, 19.5f); lineTo(14f, 19.5f); close()
    }

    /** Crisp 3-row list toggle (replaces heavy filled ViewList). */
    val ListViewThin = lineIcon("ListViewThin") {
        moveTo(8f, 6.5f); lineTo(20f, 6.5f)
        moveTo(8f, 12f); lineTo(20f, 12f)
        moveTo(8f, 17.5f); lineTo(20f, 17.5f)
        moveTo(4.5f, 6.5f); lineTo(4.6f, 6.5f)
        moveTo(4.5f, 12f); lineTo(4.6f, 12f)
        moveTo(4.5f, 17.5f); lineTo(4.6f, 17.5f)
    }

    /** Clean music queue icon: 3 slender bars + subtle play triangle (replaces chunky QueueMusic). */
    val QueueList = lineIcon("QueueList") {
        moveTo(4.2f, 6.5f); lineTo(19.8f, 6.5f)
        moveTo(4.2f, 11.5f); lineTo(19.8f, 11.5f)
        moveTo(4.2f, 16.5f); lineTo(12.2f, 16.5f)
        moveTo(15.6f, 14.3f); lineTo(19.8f, 16.7f); lineTo(15.6f, 19.1f); close()
    }

    /** Minimalist lyric lines inside open editorial framing (replaces chunky Lyrics). */
    val LyricsLines = lineIcon("LyricsLines") {
        moveTo(5f, 6.5f); lineTo(16.5f, 6.5f)
        moveTo(5f, 12f); lineTo(19f, 12f)
        moveTo(5f, 17.5f); lineTo(13.5f, 17.5f)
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
