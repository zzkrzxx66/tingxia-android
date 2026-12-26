package com.tingxia.app.music.audio

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.os.PowerManager
import android.os.SystemClock
import android.provider.Settings
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.TextUtils
import android.text.style.ForegroundColorSpan
import android.text.style.RelativeSizeSpan
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import com.tingxia.app.R
import com.tingxia.app.music.lyrics.LrcParser
import com.tingxia.app.music.lyrics.Lyrics
import com.tingxia.app.music.lyrics.MusicMetadataRepository
import com.tingxia.app.music.playback.MusicPlaybackState
import com.tingxia.app.music.playback.MusicPlaybackStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

object MusicAppVisibility { val visible = MutableStateFlow(false) }

internal const val DESKTOP_LYRICS_PAUSE_AUTO_HIDE_MS = 15_000L
private const val UNLOCKED_BG_COLOR = 0xE6101418.toInt()
private const val LOCKED_BG_COLOR = 0xB3101418.toInt()
private const val ACTION_ICON_COLOR = 0xFFB8C4C2.toInt()
private const val HEADER_TEXT_COLOR = 0xB3FFFFFF.toInt()
private const val TRANSLATION_TEXT_COLOR = 0xB8FFFFFF.toInt()

internal data class DesktopLyricLineParts(
    val primary: String,
    val secondary: String? = null,
)

internal fun splitDesktopLyricLine(
    rawLine: String?,
    bilingual: Boolean,
    maxChars: Int = 600,
): DesktopLyricLineParts {
    val normalized = rawLine.orEmpty().trim()
    if (normalized.isEmpty()) return DesktopLyricLineParts(primary = "")
    val segments = normalized.lineSequence()
        .map { it.trim() }
        .filter { it.isNotEmpty() }
        .toList()
    if (segments.isEmpty()) return DesktopLyricLineParts(primary = "")
    val primary = segments.first().take(maxChars)
    if (!bilingual || segments.size < 2) {
        return DesktopLyricLineParts(primary = primary, secondary = null)
    }
    val remainingBudget = (maxChars - primary.length - 1).coerceAtLeast(0)
    val secondary = segments.drop(1)
        .joinToString(" ")
        .take(remainingBudget)
        .takeIf { it.isNotEmpty() }
    return DesktopLyricLineParts(primary = primary, secondary = secondary)
}

internal fun clampOverlayY(
    y: Int,
    screenHeightPx: Int,
    minY: Int,
    bottomMarginPx: Int,
): Int {
    val maxY = (screenHeightPx - bottomMarginPx).coerceAtLeast(minY)
    return y.coerceIn(minY, maxY)
}

internal fun overlayFlagsForLock(locked: Boolean): Int =
    if (locked) {
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
    } else {
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
    }

internal fun overlayBackgroundColor(locked: Boolean): Int =
    if (locked) LOCKED_BG_COLOR else UNLOCKED_BG_COLOR

internal data class DesktopLyricsVisibilityMachine(
    val sessionDismissed: Boolean = false,
    val pausedSinceMs: Long? = null,
    val lastTrackId: String? = null,
    val lastPlaying: Boolean = false,
    val lastEnabled: Boolean = false,
) {
    fun onState(
        enabled: Boolean,
        hasMedia: Boolean,
        trackId: String?,
        isPlaying: Boolean,
        nowMs: Long,
    ): DesktopLyricsVisibilityMachine {
        if (!enabled || !hasMedia) {
            return copy(
                sessionDismissed = false,
                pausedSinceMs = null,
                lastTrackId = trackId,
                lastPlaying = isPlaying,
                lastEnabled = enabled,
            )
        }
        val reEnabled = !lastEnabled && enabled
        val trackChanged = trackId != null && lastTrackId != null && trackId != lastTrackId
        val resumed = !lastPlaying && isPlaying
        val nextDismissed = if (reEnabled || trackChanged || resumed) false else sessionDismissed
        val nextPausedSince = when {
            isPlaying -> null
            reEnabled || trackChanged -> nowMs
            pausedSinceMs == null -> nowMs
            else -> pausedSinceMs
        }
        return DesktopLyricsVisibilityMachine(
            sessionDismissed = nextDismissed,
            pausedSinceMs = nextPausedSince,
            lastTrackId = trackId,
            lastPlaying = isPlaying,
            lastEnabled = enabled,
        )
    }

    fun onTemporaryDismiss(): DesktopLyricsVisibilityMachine = copy(sessionDismissed = true)

    fun isPauseHidden(nowMs: Long, timeoutMs: Long = DESKTOP_LYRICS_PAUSE_AUTO_HIDE_MS): Boolean {
        val started = pausedSinceMs ?: return false
        return (nowMs - started) >= timeoutMs
    }

    fun remainingPauseMs(nowMs: Long, timeoutMs: Long = DESKTOP_LYRICS_PAUSE_AUTO_HIDE_MS): Long? {
        val started = pausedSinceMs ?: return null
        val remaining = timeoutMs - (nowMs - started)
        return remaining.takeIf { it > 0L }
    }

    fun shouldShow(
        enabled: Boolean,
        hasMedia: Boolean,
        appVisible: Boolean,
        screenInteractive: Boolean,
        canDrawOverlays: Boolean,
        nowMs: Long,
        timeoutMs: Long = DESKTOP_LYRICS_PAUSE_AUTO_HIDE_MS,
    ): Boolean = enabled &&
        hasMedia &&
        !appVisible &&
        screenInteractive &&
        canDrawOverlays &&
        !sessionDismissed &&
        !isPauseHidden(nowMs, timeoutMs)
}

internal sealed interface DesktopLyricsRenderState {
    data object Hidden : DesktopLyricsRenderState
    data class Visible(
        val title: String,
        val paused: Boolean,
        val primaryLine: String,
        val secondaryLine: String?,
        val textSizeSp: Int,
        val locked: Boolean,
    ) : DesktopLyricsRenderState
}

/** The existing playback service owns the overlay; no second service keeps the app alive. */
@OptIn(ExperimentalCoroutinesApi::class)
class DesktopLyricsController(
    private val context: Context,
    private val settings: MusicAudioSettings,
    store: MusicPlaybackStore,
    metadata: MusicMetadataRepository,
    private val scope: CoroutineScope,
) {
    private data class GateInput(
        val desktopLyrics: Boolean,
        val hasMedia: Boolean,
        val trackId: String?,
        val isPlaying: Boolean,
        val appVisible: Boolean,
        val screenInteractive: Boolean,
    )

    private data class ParsedTrackLyrics(
        val lyrics: Lyrics? = null,
        val offsetMs: Long = 0L,
    )

    private val windows = context.getSystemService(WindowManager::class.java)
    private val prefs = context.getSharedPreferences("desktop-lyrics-position", Context.MODE_PRIVATE)
    private var view: LinearLayout? = null
    private var label: TextView? = null
    private var lockButton: ImageView? = null
    private var closeButton: TextView? = null
    private var panelBackground: GradientDrawable? = null
    private var appliedLocked: Boolean? = null
    private var raw: String? = null
    private var lyrics: Lyrics? = null
    private val density = context.resources.displayMetrics.density
    private val position = WindowManager.LayoutParams(
        WindowManager.LayoutParams.MATCH_PARENT,
        WindowManager.LayoutParams.WRAP_CONTENT,
        WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
        overlayFlagsForLock(settings.state.value.desktopLyricsLocked),
        PixelFormat.TRANSLUCENT,
    ).apply {
        gravity = Gravity.TOP or Gravity.START
        x = 0
        y = clampOverlayY(
            y = prefs.getInt("y", (context.resources.displayMetrics.heightPixels * 0.7).toInt()),
            screenHeightPx = context.resources.displayMetrics.heightPixels,
            minY = dp(24),
            bottomMarginPx = dp(100),
        )
    }
    private val screen = MutableStateFlow(context.getSystemService(PowerManager::class.java).isInteractive)
    private val dismissSignal = MutableStateFlow(0L)
    private val pauseTick = MutableStateFlow(0L)
    private var visibilityMachine = DesktopLyricsVisibilityMachine()
    private var pauseHideJob: Job? = null
    private var scheduledPauseAnchorMs: Long? = null

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            screen.value = intent?.action == Intent.ACTION_SCREEN_ON
        }
    }

    init {
        ContextCompat.registerReceiver(
            context,
            receiver,
            IntentFilter().apply {
                addAction(Intent.ACTION_SCREEN_OFF)
                addAction(Intent.ACTION_SCREEN_ON)
            },
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
    }

    private val job = scope.launch {
        val parsedTracks = store.state
            .map { it.item?.stableId }
            .distinctUntilChanged()
            .flatMapLatest { id -> if (id == null) flowOf(null) else metadata.observe(id) }
            .map { track ->
                ParsedTrackLyrics(
                    lyrics = parseLyricsCached(track?.lyrics),
                    offsetMs = track?.lyricOffsetMs ?: 0L,
                )
            }
            .distinctUntilChanged()

        val gateInputs = combine(
            store.state.map { Triple(it.hasMedia, it.item?.stableId, it.isPlaying) }.distinctUntilChanged(),
            settings.state.map { it.desktopLyrics }.distinctUntilChanged(),
            MusicAppVisibility.visible,
            screen,
        ) { (hasMedia, trackId, isPlaying), desktopLyrics, visible, interactive ->
            GateInput(
                desktopLyrics = desktopLyrics,
                hasMedia = hasMedia,
                trackId = trackId,
                isPlaying = isPlaying,
                appVisible = visible,
                screenInteractive = interactive,
            )
        }.distinctUntilChanged()

        combine(gateInputs, dismissSignal, pauseTick) { gate, _, _ ->
            val nowMs = SystemClock.elapsedRealtime()
            visibilityMachine = visibilityMachine.onState(
                enabled = gate.desktopLyrics,
                hasMedia = gate.hasMedia,
                trackId = gate.trackId,
                isPlaying = gate.isPlaying,
                nowMs = nowMs,
            )
            syncPauseAutoHideTimer(gate, nowMs)
            val eligible = visibilityMachine.shouldShow(
                enabled = gate.desktopLyrics,
                hasMedia = gate.hasMedia,
                appVisible = gate.appVisible,
                screenInteractive = gate.screenInteractive,
                canDrawOverlays = true,
                nowMs = nowMs,
            )
            eligible && Settings.canDrawOverlays(context)
        }
            .distinctUntilChanged()
            .flatMapLatest { allowed ->
                if (!allowed) {
                    flowOf<DesktopLyricsRenderState>(DesktopLyricsRenderState.Hidden)
                } else {
                    combine(store.state, settings.state, parsedTracks) { state, preference, parsed ->
                        buildRenderState(state, preference, parsed)
                    }
                }
            }
            .distinctUntilChanged()
            .collect { render(it) }
    }

    private fun parseLyricsCached(rawLyrics: String?): Lyrics? {
        if (rawLyrics == raw) return lyrics
        raw = rawLyrics
        lyrics = rawLyrics?.let { runCatching { LrcParser.parse(it) }.getOrNull() }
        return lyrics
    }

    private fun syncPauseAutoHideTimer(gate: GateInput, nowMs: Long) {
        val anchor = visibilityMachine.pausedSinceMs
        val remaining = visibilityMachine.remainingPauseMs(nowMs)
        if (!gate.desktopLyrics || !gate.hasMedia || gate.isPlaying || visibilityMachine.sessionDismissed || anchor == null || remaining == null) {
            pauseHideJob?.cancel()
            pauseHideJob = null
            scheduledPauseAnchorMs = null
            return
        }
        if (scheduledPauseAnchorMs == anchor && pauseHideJob?.isActive == true) return
        pauseHideJob?.cancel()
        scheduledPauseAnchorMs = anchor
        pauseHideJob = scope.launch {
            delay(remaining)
            pauseHideJob = null
            scheduledPauseAnchorMs = null
            pauseTick.value = pauseTick.value + 1L
        }
    }

    private fun buildRenderState(
        state: MusicPlaybackState,
        preference: MusicAudioPreference,
        parsed: ParsedTrackLyrics,
    ): DesktopLyricsRenderState {
        val index = parsed.lyrics?.activeIndex(state.positionMs, parsed.offsetMs) ?: -1
        val rawLine = parsed.lyrics?.lines?.getOrNull(index)?.text
            ?: if (parsed.lyrics?.synced == false) parsed.lyrics.plain.lineSequence().firstOrNull() else "等待歌词"
        val parts = splitDesktopLyricLine(rawLine, bilingual = preference.desktopLyricsBilingual)
        return DesktopLyricsRenderState.Visible(
            title = state.item?.title.orEmpty(),
            paused = !state.isPlaying,
            primaryLine = parts.primary,
            secondaryLine = parts.secondary,
            textSizeSp = preference.lyricSize,
            locked = preference.desktopLyricsLocked,
        )
    }

    private fun render(state: DesktopLyricsRenderState) {
        when (state) {
            DesktopLyricsRenderState.Hidden -> hide()
            is DesktopLyricsRenderState.Visible -> {
                show(locked = state.locked)
                applyLockedState(state.locked)
                label?.textSize = state.textSizeSp.toFloat()
                label?.text = buildLyricSpannable(
                    title = state.title,
                    paused = state.paused,
                    primary = state.primaryLine,
                    secondary = state.secondaryLine,
                )
            }
        }
    }

    private fun buildLyricSpannable(
        title: String,
        paused: Boolean,
        primary: String,
        secondary: String?,
    ): CharSequence {
        val pausedSuffix = if (paused) context.getString(R.string.desktop_lyrics_paused) else ""
        val base = context.getString(R.string.desktop_lyrics_content, title, pausedSuffix, primary)
        val builder = SpannableStringBuilder(base)
        val headerEnd = base.indexOf('\n')
        if (headerEnd > 0) {
            builder.setSpan(RelativeSizeSpan(0.74f), 0, headerEnd, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            builder.setSpan(ForegroundColorSpan(HEADER_TEXT_COLOR), 0, headerEnd, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        if (!secondary.isNullOrEmpty()) {
            val translationStart = builder.length + 1
            builder.append('\n').append(secondary)
            val translationEnd = builder.length
            builder.setSpan(RelativeSizeSpan(0.78f), translationStart, translationEnd, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            builder.setSpan(ForegroundColorSpan(TRANSLATION_TEXT_COLOR), translationStart, translationEnd, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        return builder
    }

    private fun dismissTemporarily() {
        visibilityMachine = visibilityMachine.onTemporaryDismiss()
        pauseHideJob?.cancel()
        pauseHideJob = null
        scheduledPauseAnchorMs = null
        dismissSignal.value = dismissSignal.value + 1L
    }

    private fun show(locked: Boolean) {
        if (view != null) return
        val backgroundDrawable = GradientDrawable().apply {
            setColor(overlayBackgroundColor(locked))
            cornerRadius = dp(16).toFloat()
        }
        val container = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16), dp(10), dp(8), dp(10))
            background = backgroundDrawable
            contentDescription = if (locked) "桌面歌词（已锁定）" else "桌面歌词，上下拖动可移动位置"
        }
        val text = DesktopLyricText(context).apply {
            setTextColor(Color.WHITE)
            maxLines = 4
            ellipsize = TextUtils.TruncateAt.END
            setLineSpacing(dp(2).toFloat(), 1.04f)
        }
        val lock = ImageView(context).apply {
            setImageDrawable(LockOutlineDrawable(density, ACTION_ICON_COLOR))
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            contentDescription = "锁定桌面歌词"
            visibility = if (locked) View.GONE else View.VISIBLE
            setOnClickListener { scope.launch { settings.setDesktopLyricsLocked(true) } }
        }
        val close = TextView(context).apply {
            this.text = "×"
            textSize = 22f
            gravity = Gravity.CENTER
            setTextColor(ACTION_ICON_COLOR)
            contentDescription = "暂时隐藏桌面歌词"
            visibility = if (locked) View.GONE else View.VISIBLE
            setOnClickListener { dismissTemporarily() }
        }
        container.addView(text, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        container.addView(lock, LinearLayout.LayoutParams(dp(40), dp(40)))
        container.addView(close, LinearLayout.LayoutParams(dp(40), dp(40)))

        var downY = 0f
        var startY = 0
        text.setOnTouchListener { _, event ->
            if (appliedLocked == true) return@setOnTouchListener false
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downY = event.rawY
                    startY = position.y
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    position.x = 0
                    position.y = clampOverlayY(
                        y = (startY + event.rawY - downY).toInt(),
                        screenHeightPx = context.resources.displayMetrics.heightPixels,
                        minY = dp(24),
                        bottomMarginPx = dp(100),
                    )
                    runCatching { windows.updateViewLayout(container, position) }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    prefs.edit().putInt("y", position.y).apply()
                    text.performClick()
                    true
                }
                else -> false
            }
        }

        position.flags = overlayFlagsForLock(locked)
        position.x = 0
        position.y = clampOverlayY(
            y = position.y,
            screenHeightPx = context.resources.displayMetrics.heightPixels,
            minY = dp(24),
            bottomMarginPx = dp(100),
        )
        try {
            windows.addView(container, position)
            view = container
            label = text
            lockButton = lock
            closeButton = close
            panelBackground = backgroundDrawable
            appliedLocked = locked
        } catch (_: Exception) {
        }
    }

    private fun applyLockedState(locked: Boolean) {
        if (appliedLocked == locked) return
        val container = view ?: return
        appliedLocked = locked
        position.flags = overlayFlagsForLock(locked)
        position.x = 0
        panelBackground?.setColor(overlayBackgroundColor(locked))
        lockButton?.visibility = if (locked) View.GONE else View.VISIBLE
        closeButton?.visibility = if (locked) View.GONE else View.VISIBLE
        container.contentDescription = if (locked) "桌面歌词（已锁定）" else "桌面歌词，上下拖动可移动位置"
        runCatching { windows.updateViewLayout(container, position) }
    }

    private fun hide() {
        view?.let { runCatching { windows.removeView(it) } }
        view = null
        label = null
        lockButton = null
        closeButton = null
        panelBackground = null
        appliedLocked = null
    }

    private fun dp(value: Int) = (value * density).toInt()

    fun release() {
        pauseHideJob?.cancel()
        pauseHideJob = null
        scheduledPauseAnchorMs = null
        job.cancel()
        runCatching { context.unregisterReceiver(receiver) }
        hide()
    }
}

private class DesktopLyricText(context: Context) : TextView(context) {
    override fun performClick(): Boolean {
        super.performClick()
        return true
    }
}

private class LockOutlineDrawable(
    private val density: Float,
    color: Int,
) : Drawable() {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.color = color
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val bodyRect = RectF()
    private val shacklePath = Path()

    override fun draw(canvas: Canvas) {
        val iconPx = 18f * density
        val left = bounds.exactCenterX() - iconPx / 2f
        val top = bounds.exactCenterY() - iconPx / 2f
        val scale = iconPx / 24f
        paint.strokeWidth = 1.6f * scale

        bodyRect.set(
            left + 5.5f * scale,
            top + 11f * scale,
            left + 18.5f * scale,
            top + 20f * scale,
        )
        canvas.drawRoundRect(bodyRect, 2.2f * scale, 2.2f * scale, paint)

        shacklePath.reset()
        shacklePath.moveTo(left + 8.4f * scale, top + 11f * scale)
        shacklePath.lineTo(left + 8.4f * scale, top + 7.8f * scale)
        shacklePath.cubicTo(
            left + 8.4f * scale,
            top + 5.5f * scale,
            left + 10.0f * scale,
            top + 4.2f * scale,
            left + 12.0f * scale,
            top + 4.2f * scale,
        )
        shacklePath.cubicTo(
            left + 14.0f * scale,
            top + 4.2f * scale,
            left + 15.6f * scale,
            top + 5.5f * scale,
            left + 15.6f * scale,
            top + 7.8f * scale,
        )
        shacklePath.lineTo(left + 15.6f * scale, top + 11f * scale)
        canvas.drawPath(shacklePath, paint)

        canvas.drawLine(
            left + 12f * scale,
            top + 14.4f * scale,
            left + 12f * scale,
            top + 16.6f * scale,
            paint,
        )
    }

    override fun setAlpha(alpha: Int) {
        paint.alpha = alpha
        invalidateSelf()
    }

    override fun setColorFilter(colorFilter: ColorFilter?) {
        paint.colorFilter = colorFilter
        invalidateSelf()
    }

    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}
