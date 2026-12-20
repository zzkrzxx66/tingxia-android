package com.tingxia.app.ui.theme

/**
 * Picks the accent colour a book lends to its own progress indicators.
 *
 * Pure ARGB maths so it can be unit tested on the JVM: no Bitmap, no Palette library. The caller
 * hands over a downsampled pixel array; this decides which hue the artwork is actually about and
 * then forces it into a band that stays legible on the app's paper-white and ink-black surfaces.
 */
object CoverAccentPolicy {

    /** Hue buckets: coarse enough that a red cover with orange highlights stays one colour. */
    private const val BUCKETS = 12
    /** Minimum WCAG AA contrast ratio against the active light/dark surface. */
    private const val MIN_CONTRAST_RATIO = 4.5
    /** Small safety margin above 4.5:1 to survive 8-bit channel quantization. */
    private const val TARGET_CONTRAST_RATIO = 4.55
    private const val LIGHT_SURFACE_LUMINANCE = 1.0
    private val DARK_SURFACE_LUMINANCE = relativeLuminance(0x15 / 255.0, 0x17 / 255.0, 0x1C / 255.0)

    /**
     * @param pixels ARGB pixels of a small (e.g. 32×32) sample of the artwork.
     * @param dark whether the app is in its dark scheme, which needs a lighter accent.
     * @return packed ARGB colour, or null when the artwork has no usable hue (greyscale covers).
     */
    fun pick(pixels: IntArray, dark: Boolean): Int? {
        if (pixels.isEmpty()) return null
        val weights = DoubleArray(BUCKETS)
        val hueSin = DoubleArray(BUCKETS)
        val hueCos = DoubleArray(BUCKETS)
        val satSum = DoubleArray(BUCKETS)
        var counted = 0

        pixels.forEach { argb ->
            val alpha = (argb ushr 24) and 0xFF
            if (alpha < 128) return@forEach
            val r = ((argb shr 16) and 0xFF) / 255.0
            val g = ((argb shr 8) and 0xFF) / 255.0
            val b = (argb and 0xFF) / 255.0
            val (h, s, l) = rgbToHsl(r, g, b)
            val chroma = maxOf(r, g, b) - minOf(r, g, b)
            // Ignore paper, ink and mud: they carry no identity and would average to grey.
            if (s < 0.18 || chroma < 0.08 || l < 0.12 || l > 0.92) return@forEach
            val bucket = ((h / 360.0) * BUCKETS).toInt().coerceIn(0, BUCKETS - 1)
            // Quadratic chroma weighting favours vivid focal art over pale cream/pastel paper washes,
            // where HSL saturation alone is artificially inflated near white.
            val weight = (chroma * chroma) * (1.0 - kotlin.math.abs(l - 0.5) * 1.2)
            if (weight <= 0.0) return@forEach
            weights[bucket] += weight
            val radians = Math.toRadians(h)
            hueSin[bucket] += kotlin.math.sin(radians) * weight
            hueCos[bucket] += kotlin.math.cos(radians) * weight
            satSum[bucket] += s * weight
            counted++
        }
        if (counted == 0) return null

        var best = 0
        for (i in 1 until BUCKETS) if (weights[i] > weights[best]) best = i
        if (weights[best] <= 0.0) return null

        // Circular mean keeps hues that straddle the 0°/360° seam (reds) from averaging to cyan.
        var hue = Math.toDegrees(kotlin.math.atan2(hueSin[best], hueCos[best]))
        if (hue < 0) hue += 360.0
        val saturation = (satSum[best] / weights[best]).coerceIn(0.42, 0.78)
        val calibratedLightness = calibrateLightnessForContrast(
            hue = hue,
            saturation = saturation,
            initialLightness = if (dark) 0.62 else 0.42,
            dark = dark,
        )
        return packArgb(hslToRgb(hue, saturation, calibratedLightness))
    }

    /**
     * Adjusts HSL lightness via WCAG 2.1 relative luminance so bright yellows/greens in light mode
     * and deep blues/violets in dark mode always satisfy >= 4.5:1 contrast against app surfaces.
     */
    private fun calibrateLightnessForContrast(
        hue: Double,
        saturation: Double,
        initialLightness: Double,
        dark: Boolean,
    ): Double {
        val bgLuminance = if (dark) DARK_SURFACE_LUMINANCE else LIGHT_SURFACE_LUMINANCE
        fun contrastAt(lightness: Double): Double {
            val argb = packArgb(hslToRgb(hue, saturation, lightness))
            return contrastRatio(relativeLuminance(argb), bgLuminance)
        }
        if (contrastAt(initialLightness) >= TARGET_CONTRAST_RATIO) return initialLightness

        if (!dark) {
            var lo = 0.05
            var hi = initialLightness
            repeat(22) {
                val mid = (lo + hi) / 2.0
                if (contrastAt(mid) >= TARGET_CONTRAST_RATIO) lo = mid else hi = mid
            }
            return lo
        } else {
            var lo = initialLightness
            var hi = 0.95
            repeat(22) {
                val mid = (lo + hi) / 2.0
                if (contrastAt(mid) >= TARGET_CONTRAST_RATIO) hi = mid else lo = mid
            }
            return hi
        }
    }

    private fun packArgb(rgb: Triple<Double, Double, Double>): Int {
        val (r, g, b) = rgb
        return (0xFF shl 24) or
            ((kotlin.math.round(r * 255.0).toInt().coerceIn(0, 255)) shl 16) or
            ((kotlin.math.round(g * 255.0).toInt().coerceIn(0, 255)) shl 8) or
            (kotlin.math.round(b * 255.0).toInt().coerceIn(0, 255))
    }

    fun relativeLuminance(argb: Int): Double {
        val r = ((argb shr 16) and 0xFF) / 255.0
        val g = ((argb shr 8) and 0xFF) / 255.0
        val b = (argb and 0xFF) / 255.0
        return relativeLuminance(r, g, b)
    }

    fun relativeLuminance(r: Double, g: Double, b: Double): Double {
        fun linearize(channel: Double): Double =
            if (channel <= 0.04045) channel / 12.92 else Math.pow((channel + 0.055) / 1.055, 2.4)
        return 0.2126 * linearize(r) + 0.7152 * linearize(g) + 0.0722 * linearize(b)
    }

    fun contrastRatio(l1: Double, l2: Double): Double {
        val lighter = maxOf(l1, l2)
        val darker = minOf(l1, l2)
        return (lighter + 0.05) / (darker + 0.05)
    }

    fun rgbToHsl(r: Double, g: Double, b: Double): Triple<Double, Double, Double> {
        val max = maxOf(r, g, b)
        val min = minOf(r, g, b)
        val l = (max + min) / 2.0
        if (max == min) return Triple(0.0, 0.0, l)
        val d = max - min
        val s = if (l > 0.5) d / (2.0 - max - min) else d / (max + min)
        val h = when (max) {
            r -> ((g - b) / d + if (g < b) 6.0 else 0.0)
            g -> (b - r) / d + 2.0
            else -> (r - g) / d + 4.0
        } * 60.0
        return Triple(h, s, l)
    }

    fun hslToRgb(h: Double, s: Double, l: Double): Triple<Double, Double, Double> {
        if (s == 0.0) return Triple(l, l, l)
        val q = if (l < 0.5) l * (1 + s) else l + s - l * s
        val p = 2 * l - q
        val hk = h / 360.0
        return Triple(
            hueToChannel(p, q, hk + 1.0 / 3.0),
            hueToChannel(p, q, hk),
            hueToChannel(p, q, hk - 1.0 / 3.0),
        )
    }

    private fun hueToChannel(p: Double, q: Double, tRaw: Double): Double {
        var t = tRaw
        if (t < 0) t += 1.0
        if (t > 1) t -= 1.0
        return when {
            t < 1.0 / 6.0 -> p + (q - p) * 6.0 * t
            t < 1.0 / 2.0 -> q
            t < 2.0 / 3.0 -> p + (q - p) * (2.0 / 3.0 - t) * 6.0
            else -> p
        }
    }
}
