package com.tingxia.app.ui.theme

import androidx.compose.foundation.shape.CornerSize
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.dp
import com.tingxia.app.ui.designsystem.txSplicedItemShape
import com.tingxia.app.ui.player.formatHundredthsSpeed
import com.tingxia.app.ui.player.snapSpeedHundredths
import com.tingxia.app.ui.player.speedToHundredths
import com.tingxia.app.ui.player.stepSpeedHundredths
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TxThemeAndDesignSystemTest {

    @Test
    fun accentPresetFromKeyResolvesDefaultsAndIgnoresCase() {
        assertEquals(TxAccentPreset.STUDIO, TxAccentPreset.fromKey(null))
        assertEquals(TxAccentPreset.STUDIO, TxAccentPreset.fromKey("unknown"))
        assertEquals(TxAccentPreset.STUDIO, TxAccentPreset.fromKey("studio"))
        assertEquals(TxAccentPreset.EMERALD, TxAccentPreset.fromKey("emerald"))
        assertEquals(TxAccentPreset.EMERALD, TxAccentPreset.fromKey("EMERALD"))
        assertEquals(TxAccentPreset.entries.size, TxAccentPreset.entries.map { it.key }.toSet().size)
    }

    @Test
    fun oledSurfacesDropCanvasToPureBlackWhilePreservingContainerSteps() {
        val oled = resolveBaseColorScheme(darkTheme = true, oledBlack = true)
        assertEquals(Color.Black, oled.background)
        assertEquals(Color.Black, oled.surface)
        assertEquals(Color.Black, oled.surfaceContainerLowest)
        assertTrue(oled.surfaceContainerLow.luminance() > oled.surfaceContainerLowest.luminance())
        assertTrue(oled.surfaceContainer.luminance() > oled.surfaceContainerLow.luminance())
        assertTrue(oled.surfaceContainerHigh.luminance() > oled.surfaceContainer.luminance())
        assertTrue(oled.surfaceContainerHighest.luminance() > oled.surfaceContainerHigh.luminance())
    }

    @Test
    fun withAccentsOfLocksNeutralCanvasWhileApplyingAccentPrimary() {
        val neutralLight = resolveBaseColorScheme(darkTheme = false, oledBlack = false, accentKey = null)
        val tintedWallpaper = lightColorScheme(
            primary = Color(0xFF0E9F6E),
            background = Color(0xFFE0F2EA),
            surface = Color(0xFFD5ECE2),
        )
        val combined = tintedWallpaper.withAccentsOf(neutralLight)
        assertEquals(Color(0xFF0E9F6E), combined.primary)
        assertEquals(neutralLight.background, combined.background)
        assertEquals(neutralLight.surface, combined.surface)
        assertEquals(Color.Transparent, combined.surfaceTint)
    }

    @Test
    fun accentPresetAppliesDistinctPrimaryOnNeutralBase() {
        val defaultLight = resolveBaseColorScheme(darkTheme = false, oledBlack = false, accentKey = null)
        val emeraldLight = resolveBaseColorScheme(darkTheme = false, oledBlack = false, accentKey = "emerald")
        assertNotEquals(defaultLight.primary, emeraldLight.primary)
        assertEquals(TxAccentPreset.EMERALD.lightPrimary, emeraldLight.primary)
        assertEquals(defaultLight.background, emeraldLight.background)
        assertEquals(defaultLight.surface, emeraldLight.surface)

        val emeraldOled = resolveBaseColorScheme(darkTheme = true, oledBlack = true, accentKey = "emerald")
        assertEquals(TxAccentPreset.EMERALD.darkPrimary, emeraldOled.primary)
        assertEquals(Color.Black, emeraldOled.background)
    }

    @Test
    fun splicedItemShapeAssignsOuterAndInnerCornerRadii() {
        val single = txSplicedItemShape(index = 0, count = 1)
        assertEquals(CornerSize(18.dp), single.topStart)
        assertEquals(CornerSize(18.dp), single.bottomEnd)

        val first = txSplicedItemShape(index = 0, count = 3)
        assertEquals(CornerSize(18.dp), first.topStart)
        assertEquals(CornerSize(5.dp), first.bottomStart)

        val middle = txSplicedItemShape(index = 1, count = 3)
        assertEquals(CornerSize(5.dp), middle.topStart)
        assertEquals(CornerSize(5.dp), middle.bottomEnd)

        val last = txSplicedItemShape(index = 2, count = 3)
        assertEquals(CornerSize(5.dp), last.topStart)
        assertEquals(CornerSize(18.dp), last.bottomEnd)
    }

    @Test
    fun speedTunerMathSnapsStepsAndFormatsCleanly() {
        assertEquals(50, speedToHundredths(0.25f))
        assertEquals(125, speedToHundredths(1.25f))
        assertEquals(300, speedToHundredths(4.0f))

        assertEquals("1.0x", formatHundredthsSpeed(100))
        assertEquals("1.2x", formatHundredthsSpeed(120))
        assertEquals("1.25x", formatHundredthsSpeed(125))

        assertEquals(125, snapSpeedHundredths(123f))
        assertEquals(50, snapSpeedHundredths(10f))
        assertEquals(300, snapSpeedHundredths(350f))

        assertEquals(95, stepSpeedHundredths(100, -1))
        assertEquals(105, stepSpeedHundredths(100, 1))
        assertEquals(100, stepSpeedHundredths(102, -1))
        assertEquals(105, stepSpeedHundredths(102, 1))
        assertEquals(50, stepSpeedHundredths(50, -1))
        assertEquals(300, stepSpeedHundredths(300, 1))
    }
}
