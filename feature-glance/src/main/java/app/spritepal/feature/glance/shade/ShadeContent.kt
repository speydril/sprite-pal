package app.spritepal.feature.glance.shade

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import app.spritepal.feature.glance.R
import app.spritepal.feature.glance.RelativeTime
import app.spritepal.feature.glance.ui.CardBody
import app.spritepal.feature.glance.ui.GlanceColors
import app.spritepal.feature.glance.ui.GlanceType
import app.spritepal.feature.glance.ui.Glyph
import app.spritepal.feature.glance.ui.GlyphIcon
import app.spritepal.feature.glance.ui.LocalGlance
import app.spritepal.feature.glance.ui.glass
import app.spritepal.rear.RearNotification
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.sign

/** What the shade's content reads and does; held by the sheet instance, which outlives the view. */
internal interface ShadeUi {
    val items: List<RearNotification>
    val anyClearable: Boolean
    fun dismiss(key: String)
    fun clearAll()
    /** The shade has shown "Nothing new" for a moment: time to go. */
    fun emptyShown()
}

/**
 * The notification shade: a header ("Notifications", how many, Clear) over the cards, newest
 * first, scrolling when they do not fit above the system's bottom strip. A card swiped sideways
 * fades as it goes and, once far enough, is gone: the cards under it rise into its place while
 * the finger is still down. Cards that cannot be cleared show a pin and only give a little.
 */
@Composable
internal fun ShadeContent(ui: ShadeUi, listState: LazyListState) {
    val env = LocalGlance.current
    val density = LocalDensity.current
    val strip = env.geometry?.bottomStripPx ?: 0
    // Everything stays above the system's strip, where touches would not reach it.
    val maxHeight = with(density) { (env.heightPx - strip - 2 * env.metrics.gutterPx).coerceAtLeast(0).toDp() }
    val cardShape = RoundedCornerShape(with(density) { env.metrics.cardRadiusPx.toDp() })
    val items = ui.items
    val now = rememberMinuteClock(items)

    Column(Modifier.fillMaxWidth().heightIn(max = maxHeight)) {
        Header(count = items.size, showClear = ui.anyClearable, onClear = ui::clearAll)
        Spacer(Modifier.height(6.dp))
        if (items.isEmpty()) {
            Empty(cardShape)
            LaunchedEffect(Unit) {
                delay(EMPTY_CLOSE_MS)
                ui.emptyShown()
            }
        } else {
            StayAtTop(items, listState)
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxWidth().fadingEdges(listState),
                verticalArrangement = Arrangement.spacedBy(6.dp),
                contentPadding = PaddingValues(bottom = 2.dp),
            ) {
                items(items, key = { it.key }) { n ->
                    SwipeCard(
                        n = n,
                        now = now,
                        shape = cardShape,
                        onDismiss = { ui.dismiss(n.key) },
                        modifier = Modifier.animateItem(
                            fadeInSpec = tween(180),
                            placementSpec = spring(dampingRatio = 0.9f, stiffness = Spring.StiffnessMediumLow, visibilityThreshold = IntOffset.VisibilityThreshold),
                            fadeOutSpec = tween(140),
                        ),
                    )
                }
            }
        }
    }
}

@Composable
private fun Header(count: Int, showClear: Boolean, onClear: () -> Unit) {
    Row(Modifier.fillMaxWidth().height(44.dp).padding(start = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        BasicText(stringResource(R.string.glance_notifications), style = GlanceType.header, maxLines = 1)
        if (count > 0) {
            Spacer(Modifier.width(8.dp))
            BasicText(count.toString(), style = GlanceType.count, maxLines = 1)
        }
        Spacer(Modifier.weight(1f))
        if (showClear) ClearButton(onClear)
    }
}

/** "Clear": a tap, at the header's far end, away from the cards a thumb swipes. */
@Composable
private fun ClearButton(onClear: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val label = stringResource(R.string.glance_clear)
    Box(
        Modifier
            .sizeIn(minWidth = 64.dp, minHeight = 48.dp)
            .clickable(interactionSource = interaction, indication = null, onClick = onClear)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.CenterEnd,
    ) {
        Box(
            Modifier.height(30.dp).glass(RoundedCornerShape(15.dp), pressed = pressed).padding(horizontal = 14.dp),
            contentAlignment = Alignment.Center,
        ) {
            BasicText(label, style = GlanceType.button)
        }
    }
}

@Composable
private fun Empty(shape: RoundedCornerShape) {
    Box(Modifier.fillMaxWidth().height(60.dp).glass(shape), contentAlignment = Alignment.Center) {
        BasicText(stringResource(R.string.glance_nothing_new), style = GlanceType.empty)
    }
}

/**
 * One card, swiped sideways to dismiss. Past [COMMIT_SHARE] of its width it is dismissed at once,
 * under the finger; let go earlier, it goes when flung or past [RELEASE_SHARE], else springs back.
 */
@Composable
private fun SwipeCard(n: RearNotification, now: Long, shape: RoundedCornerShape, onDismiss: () -> Unit, modifier: Modifier) {
    var offset by remember { mutableFloatStateOf(0f) }
    var width by remember { mutableIntStateOf(1) }
    var gone by remember { mutableStateOf(false) }
    // The finger's own travel on a card that cannot go (the card shows only a little of it).
    var raw by remember { mutableFloatStateOf(0f) }
    val scope = rememberCoroutineScope()
    val flingPx = with(LocalDensity.current) { FLING_DP_PER_SEC.dp.toPx() }
    val give = with(LocalDensity.current) { PINNED_GIVE_DP.dp.toPx() }

    fun dismiss(velocity: Float) {
        if (gone) return
        gone = true
        onDismiss()
        val target = sign(if (offset != 0f) offset else velocity) * width * 1.15f
        scope.launch { animate(offset, target, velocity, tween(170)) { v, _ -> offset = v } }
    }

    val drag = rememberDraggableState { delta ->
        if (gone) return@rememberDraggableState
        if (!n.clearable) {
            // It cannot go: it gives a little and holds.
            raw += delta
            offset = give * (1f - exp(-abs(raw) / give)) * sign(raw)
            return@rememberDraggableState
        }
        offset += delta
        if (abs(offset) > width * COMMIT_SHARE) dismiss(0f)
    }

    Box(
        modifier
            .fillMaxWidth()
            .onSizeChanged { width = it.width.coerceAtLeast(1) }
            .graphicsLayer {
                translationX = offset
                alpha = if (n.clearable) (1f - abs(offset) / width * 0.85f).coerceIn(0f, 1f) else 1f
                compositingStrategy = if (offset != 0f && n.clearable) CompositingStrategy.Offscreen else CompositingStrategy.Auto
            }
            .drawWithContent {
                drawContent()
                // Moved sideways, the card dissolves into the edge of its column instead of
                // being cut off there.
                if (offset == 0f || !n.clearable) return@drawWithContent
                val fade = EDGE_DISSOLVE_DP.dp.toPx()
                val edge = if (offset > 0f) size.width - offset else -offset
                val brush = if (offset > 0f) {
                    Brush.horizontalGradient(listOf(Color.Black, Color.Transparent), startX = edge - fade, endX = edge)
                } else {
                    Brush.horizontalGradient(listOf(Color.Transparent, Color.Black), startX = edge, endX = edge + fade)
                }
                drawRect(brush, blendMode = BlendMode.DstIn)
            }
            .draggable(
                state = drag,
                orientation = Orientation.Horizontal,
                onDragStarted = { raw = 0f },
                onDragStopped = { velocity ->
                    if (gone) return@draggable
                    if (n.clearable && (abs(offset) > width * RELEASE_SHARE || abs(velocity) > flingPx)) {
                        dismiss(velocity)
                    } else {
                        animate(offset, 0f, velocity, spring(dampingRatio = 0.8f, stiffness = Spring.StiffnessMedium)) { v, _ -> offset = v }
                        raw = 0f
                    }
                },
            )
            .glass(shape),
    ) {
        CardBody(
            icons = listOf(n),
            top = n.appLabel,
            topTrailing = RelativeTime.of(n.alertTime, now),
            bottom = n.title.ifBlank { n.appLabel },
            trailing = if (n.clearable) null else ({ Pin() }),
        )
    }
}

@Composable
private fun Pin() {
    val label = stringResource(R.string.glance_cannot_clear)
    Spacer(Modifier.width(6.dp))
    GlyphIcon(Glyph.PIN, GlanceColors.secondary, Modifier.size(14.dp).semantics { contentDescription = label })
}

/**
 * A new arrival goes in at the top. A list keeps the card it shows first in place when cards are
 * added above it, which would hide the newcomer above the window; so while the list is at its top,
 * it stays there and the newcomer shows (fading in, the others moving down).
 */
@Composable
private fun StayAtTop(items: List<RearNotification>, state: LazyListState) {
    val first = items.firstOrNull()?.key
    val seen = remember { arrayOf(first, true) } // [the first card last laid out, the list was at its top]
    LaunchedEffect(state) {
        snapshotFlow { state.firstVisibleItemIndex == 0 && state.firstVisibleItemScrollOffset == 0 }.collect { seen[1] = it }
    }
    // After this composition is applied and before it is laid out: the request joins the very
    // measure that brings the new cards in, so no frame shows the list in the wrong place.
    SideEffect {
        if (first != seen[0]) {
            if (seen[1] == true && !state.isScrollInProgress) state.requestScrollToItem(0)
            seen[0] = first
        }
    }
}

/**
 * Where the list continues beyond its window, its cards fade out at that edge instead of being
 * cut by a hard line.
 */
private fun Modifier.fadingEdges(state: LazyListState): Modifier =
    graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
        .drawWithContent {
            drawContent()
            val fade = FADE_DP.dp.toPx().coerceAtMost(size.height / 3f)
            if (state.canScrollForward) {
                drawRect(
                    Brush.verticalGradient(listOf(Color.Black, Color.Transparent), startY = size.height - fade, endY = size.height),
                    topLeft = Offset(0f, size.height - fade),
                    blendMode = BlendMode.DstIn,
                )
            }
            if (state.canScrollBackward) {
                drawRect(
                    Brush.verticalGradient(listOf(Color.Transparent, Color.Black), startY = 0f, endY = fade),
                    size = Size(size.width, fade),
                    blendMode = BlendMode.DstIn,
                )
            }
        }

/** The wall clock, moving on only when a card's "5 min" would change (never faster than a minute). */
@Composable
private fun rememberMinuteClock(items: List<RearNotification>): Long {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(items) {
        while (items.isNotEmpty()) {
            val t = System.currentTimeMillis()
            now = t
            val next = items.minOf { RelativeTime.nextChangeAt(it.alertTime, t) }
            delay((next - t).coerceIn(1_000L, 60_000L))
        }
    }
    return now
}

private const val FADE_DP = 36f
private const val EDGE_DISSOLVE_DP = 40f
private const val COMMIT_SHARE = 0.55f
private const val RELEASE_SHARE = 0.32f
private const val FLING_DP_PER_SEC = 650f
private const val PINNED_GIVE_DP = 18f
private const val EMPTY_CLOSE_MS = 1_300L
