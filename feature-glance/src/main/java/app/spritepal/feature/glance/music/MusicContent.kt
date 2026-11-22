package app.spritepal.feature.glance.music

import android.os.SystemClock
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.spritepal.feature.glance.R
import app.spritepal.feature.glance.TimeText
import app.spritepal.feature.glance.ui.GlanceColors
import app.spritepal.feature.glance.ui.GlanceType
import app.spritepal.feature.glance.ui.Glyph
import app.spritepal.feature.glance.ui.GlyphIcon
import app.spritepal.feature.glance.ui.LocalGlance
import app.spritepal.feature.glance.ui.glass
import app.spritepal.rear.RearMedia
import kotlinx.coroutines.delay

/** What the player and the pill read and do; held by the sheet instance, which outlives the views. */
internal interface MusicUi {
    val media: RearMedia?
    /** Changes whenever what a tap or a scrub shows changes (read it to follow that). */
    val version: Int
    fun displayedPlaying(): Boolean
    fun position(elapsedMs: Long): Long
    fun playPause()
    fun next()
    fun previous()
    fun seek(positionMs: Long)
    fun open()
}

/**
 * The player, pulled up from the bottom: the cover (and its colours, washed into the glass),
 * title and artist, the progress with times (scrubbed where the player can seek), and previous,
 * play/pause and next, sized for thumbs and kept above the system's strip; in that strip, which
 * touches do not reach, only the player's name.
 */
@Composable
internal fun MusicPanel(ui: MusicUi) {
    val m = ui.media ?: return
    val env = LocalGlance.current
    val density = LocalDensity.current
    val shape = RoundedCornerShape(with(density) { env.metrics.panelRadiusPx.toDp() })
    val belowControls = with(density) { ((env.geometry?.bottomStripPx ?: 0) - env.metrics.gutterPx).coerceAtLeast(0).toDp() }
    val art = rememberArtwork(m.artwork)
    val wash = rememberArtwork(m.artwork, wash = true)

    Box(Modifier.fillMaxWidth().clip(shape)) {
        if (wash != null) {
            // The cover's colours, washed into the glass and darkened so white text still reads.
            // Blurred once when the cover arrives (a live blur would redraw the panel non-stop).
            Image(
                bitmap = wash,
                contentDescription = null,
                modifier = Modifier.matchParentSize().graphicsLayer { alpha = 0.55f },
                contentScale = ContentScale.Crop,
                colorFilter = WASH,
                filterQuality = FilterQuality.Low,
            )
        }
        Column(Modifier.fillMaxWidth().glass(shape).padding(start = 14.dp, end = 14.dp, top = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Cover(art, 52.dp, RoundedCornerShape(10.dp))
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    BasicText(m.title, style = GlanceType.trackTitle, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    if (m.artist.isNotBlank()) BasicText(m.artist, style = GlanceType.trackArtist, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            Spacer(Modifier.height(6.dp))
            if (m.durationMs > 0L && m.hasPosition) Progress(ui, m) else Spacer(Modifier.height(PROGRESS_HEIGHT))
            Controls(ui, m)
            Box(Modifier.fillMaxWidth().height(belowControls.coerceAtLeast(10.dp)), contentAlignment = Alignment.Center) {
                if (belowControls >= 14.dp) {
                    // Which player it is; right whether it plays or is paused.
                    BasicText(m.appLabel, style = GlanceType.footnote, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

private val WASH = ColorFilter.colorMatrix(ColorMatrix().apply { setToScale(0.55f, 0.55f, 0.55f, 1f) })
private val PROGRESS_HEIGHT = 30.dp

@Composable
private fun Progress(ui: MusicUi, m: RearMedia) {
    val position by rememberPosition(ui, m)
    var scrub by remember { mutableStateOf<Float?>(null) }
    val shown = scrub?.let { (it * m.durationMs).toLong() } ?: position
    Row(Modifier.fillMaxWidth().height(PROGRESS_HEIGHT), verticalAlignment = Alignment.CenterVertically) {
        BasicText(TimeText.of(shown), Modifier.widthIn(min = 30.dp), style = GlanceType.time, maxLines = 1)
        Spacer(Modifier.width(8.dp))
        Bar(
            fraction = scrub ?: (if (m.durationMs > 0) (position.toFloat() / m.durationMs).coerceIn(0f, 1f) else 0f),
            seekable = m.canSeek,
            scrubbing = scrub != null,
            onScrub = { scrub = it },
            onSeek = { f ->
                scrub = null
                ui.seek((f * m.durationMs).toLong())
            },
            onCancel = { scrub = null },
            modifier = Modifier.weight(1f).height(PROGRESS_HEIGHT),
        )
        Spacer(Modifier.width(8.dp))
        BasicText(TimeText.of(m.durationMs), Modifier.widthIn(min = 30.dp), style = GlanceType.time.copy(textAlign = TextAlign.End), maxLines = 1)
    }
}

/** The progress bar; where the player can seek, a thumb to drag (or a tap to jump). */
@Composable
private fun Bar(
    fraction: Float,
    seekable: Boolean,
    scrubbing: Boolean,
    onScrub: (Float) -> Unit,
    onSeek: (Float) -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier,
) {
    val thumb by animateDpAsState(if (scrubbing) 14.dp else 9.dp, label = "thumb")
    val track by animateDpAsState(if (scrubbing) 6.dp else 4.dp, label = "track")
    var last by remember { mutableStateOf(0f) }
    val gestures = if (!seekable) Modifier else Modifier
        .pointerInput(Unit) {
            detectHorizontalDragGestures(
                onDragStart = { o -> last = (o.x / size.width).coerceIn(0f, 1f); onScrub(last) },
                onDragEnd = { onSeek(last) },
                onDragCancel = onCancel,
                onHorizontalDrag = { change, _ -> last = (change.position.x / size.width).coerceIn(0f, 1f); onScrub(last) },
            )
        }
        .pointerInput(Unit) { detectTapGestures(onTap = { o -> onSeek((o.x / size.width).coerceIn(0f, 1f)) }) }
    Canvas(modifier.then(gestures)) {
        val h = track.toPx()
        val y = (size.height - h) / 2f
        val r = CornerRadius(h / 2f)
        drawRoundRect(Color(0x38FFFFFF), Offset(0f, y), Size(size.width, h), r)
        val fill = size.width * fraction
        if (fill > 0f) drawRoundRect(Color(0xE6FFFFFF), Offset(0f, y), Size(fill.coerceAtLeast(h), h), r)
        if (seekable) drawCircle(Color.White, thumb.toPx() / 2f, Offset(fill.coerceIn(0f, size.width), size.height / 2f))
    }
}

/**
 * The playback position, worked out from the snapshot (no messages per second): read again only
 * when the shown second changes while playing, and not at all while paused.
 */
@Composable
private fun rememberPosition(ui: MusicUi, m: RearMedia): State<Long> {
    val state = remember { mutableLongStateOf(ui.position(SystemClock.elapsedRealtime())) }
    val version = ui.version
    LaunchedEffect(m, version) {
        while (true) {
            val p = ui.position(SystemClock.elapsedRealtime())
            state.longValue = p
            val speed = if (ui.displayedPlaying()) m.speed else 0f
            delay(PlaybackClock.nextTickMs(p, speed) ?: break)
        }
    }
    return state
}

@Composable
private fun Controls(ui: MusicUi, m: RearMedia) {
    ui.version // follow taps
    Row(
        Modifier.fillMaxWidth().height(56.dp),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        GlyphButton(Glyph.PREVIOUS, stringResource(R.string.glance_previous), enabled = m.canPrevious, onClick = ui::previous)
        PlayButton(playing = ui.displayedPlaying(), enabled = m.canPlayPause, size = 54.dp, solid = true, onClick = ui::playPause)
        GlyphButton(Glyph.NEXT, stringResource(R.string.glance_next), enabled = m.canNext, onClick = ui::next)
    }
}

/** A round transport button, 52 dp to touch; disabled: dim and inert. */
@Composable
private fun GlyphButton(glyph: Glyph, label: String, enabled: Boolean, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.88f else 1f, label = "press")
    Box(
        Modifier
            .size(52.dp)
            .scale(scale)
            .clip(CircleShape)
            .background(if (pressed) GlanceColors.veilPressed else Color.Transparent)
            .clickable(interactionSource = interaction, indication = null, enabled = enabled, onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        GlyphIcon(glyph, if (enabled) GlanceColors.primary else GlanceColors.disabled, Modifier.size(24.dp))
    }
}

/** Play/pause: solid on the player, glass on the pill. */
@Composable
internal fun PlayButton(playing: Boolean, enabled: Boolean, size: Dp, solid: Boolean, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.9f else 1f, label = "press")
    val label = stringResource(if (playing) R.string.glance_pause else R.string.glance_play)
    val fill = when {
        !enabled -> GlanceColors.veil
        solid -> GlanceColors.solid
        pressed -> GlanceColors.veilPressed
        else -> GlanceColors.veil
    }
    val ink = when {
        !enabled -> GlanceColors.disabled
        solid -> GlanceColors.onSolid
        else -> GlanceColors.primary
    }
    Box(
        Modifier
            .size(size)
            .scale(scale)
            .clip(CircleShape)
            .background(fill)
            .clickable(interactionSource = interaction, indication = null, enabled = enabled, onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        GlyphIcon(if (playing) Glyph.PAUSE else Glyph.PLAY, ink, Modifier.size(size * 0.42f))
    }
}
