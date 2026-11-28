package app.spritepal.ui

import androidx.compose.foundation.border
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.spritepal.R
import app.spritepal.feature.pet.PetConfig
import app.spritepal.feature.pet.sprites.SpriteEntry
import kotlin.math.roundToInt

/** What a problem strip can do about its problem. */
class AttentionActions(
    val setup: SetupActions,
    val openSetup: () -> Unit,
)

/**
 * Everything that stays put above the tabs: the name and the on/off button, the live preview
 * (shrinks while a list is scrolled), the caption, and a strip when something needs fixing.
 * Takes nothing of the picker's state (search, filter, favourites and recents are read inside
 * the creature tab) and reads the collapse only at layout, so neither typing in search nor
 * scrolling a list recomposes it.
 */
@Composable
fun Header(
    config: PetConfig,
    showClock: Boolean,
    selected: SpriteEntry?,
    live: LiveState,
    power: PowerState,
    attention: Attention?,
    collapse: PreviewCollapse,
    onPower: () -> Unit,
    attentionActions: AttentionActions,
) {
    // Width is read during layout, not composition: collapsing relayouts, never recomposes.
    // Remembered so the preview gets the same modifier on every recomposition.
    val previewWidth = remember(collapse) { Modifier.layoutWidthFraction { collapse.widthFraction } }
    val preferGerman = LocalConfiguration.current.locales[0].language == "de"
    val caption = creatureCaption(selected, config, preferGerman)
    val showNameLine = caption.name != null && (caption.number != null || caption.alternateName != null)
    Column(Modifier.padding(horizontal = Pal.Gutter), horizontalAlignment = Alignment.CenterHorizontally) {
        TopBar(power, onPower)
        PreviewPanel(config, showClock, live, previewWidth)
        Spacer(Modifier.height(6.dp))
        if (showNameLine) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                val alternate = caption.alternateName
                Text(
                    caption.name.orEmpty(),
                    style = MaterialTheme.typography.titleSmall,
                    color = Pal.Text,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = if (alternate == null) Modifier else Modifier.weight(1f, fill = false),
                )
                if (alternate != null) {
                    Spacer(Modifier.width(8.dp))
                    Text(
                        alternate,
                        style = MaterialTheme.typography.labelMedium,
                        color = Pal.TextMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                }
            }
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                captionText(caption, includeName = !showNameLine),
                style = MaterialTheme.typography.labelSmall,
                color = Pal.TextMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f).padding(end = 12.dp),
            )
            Text(stringResource(R.string.preview_lens_hint), style = MaterialTheme.typography.labelSmall, color = Pal.TextFaint, maxLines = 1)
        }
        if (attention != null) {
            Spacer(Modifier.height(8.dp))
            AttentionStrip(attention, attentionActions)
        }
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun TopBar(power: PowerState, onPower: () -> Unit) {
    Row(Modifier.fillMaxWidth().height(60.dp), verticalAlignment = Alignment.CenterVertically) {
        PixelIcon(PixelGlyph.Pal, Pal.Accent, size = 22.dp)
        Spacer(Modifier.width(10.dp))
        Text(stringResource(R.string.app_name), style = MaterialTheme.typography.titleLarge, color = Pal.Text, modifier = Modifier.weight(1f))
        PowerButton(power, onPower)
    }
}

/** On/off for the pet on the back. Always in the top bar, so it is one tap from anywhere. */
@Composable
private fun PowerButton(power: PowerState, onClick: () -> Unit) {
    PrimaryButton(
        text = stringResource(
            when (power) {
                PowerState.READY, PowerState.BLOCKED -> R.string.action_show
                PowerState.STARTING -> R.string.action_starting
                PowerState.ON -> R.string.action_stop
                PowerState.STOPPING -> R.string.action_stopping
            },
        ),
        onClick = onClick,
        outlined = power == PowerState.ON || power == PowerState.STOPPING,
        muted = power == PowerState.BLOCKED,
        busy = power == PowerState.STARTING || power == PowerState.STOPPING,
        minHeight = 42.dp,
        onClickLabel = if (power == PowerState.BLOCKED) stringResource(R.string.power_open_setup) else null,
    )
}

/**
 * One line on what is wrong and the button that fixes it: straight to Shizuku where that is
 * the fix, to the Setup tab where the choice needs its explanation.
 */
@Composable
private fun AttentionStrip(attention: Attention, actions: AttentionActions) {
    val (message, action) = when (attention) {
        Attention.NO_BACK_SCREEN -> R.string.attention_no_back_screen to null
        Attention.SHIZUKU_NOT_INSTALLED -> R.string.attention_shizuku_install to (R.string.setup_shizuku_get to actions.setup.getShizuku)
        Attention.BACK_SCREEN_EMPTY -> R.string.attention_back_screen_empty to (R.string.setup_shizuku_open to actions.setup.requestShizuku)
        Attention.SHIZUKU_NOT_RUNNING -> R.string.attention_shizuku_start to (R.string.setup_shizuku_open to actions.setup.requestShizuku)
        Attention.SHIZUKU_NOT_ALLOWED -> R.string.attention_shizuku_allow to (R.string.setup_allow to actions.setup.requestShizuku)
        Attention.XIAOMI_WILL_COVER -> R.string.attention_xiaomi to (R.string.attention_open_setup to actions.openSetup)
    }
    val shape = RoundedCornerShape(Pal.ControlRadius)
    Row(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Pal.Surface)
            .border(1.dp, Pal.Accent.copy(alpha = 0.35f), shape)
            .padding(start = 14.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            stringResource(message),
            style = MaterialTheme.typography.bodySmall,
            color = Pal.Text,
            modifier = Modifier.weight(1f).padding(vertical = 8.dp),
        )
        if (action != null) {
            Spacer(Modifier.width(8.dp))
            SmallAction(stringResource(action.first), action.second)
        }
    }
}

/** "#641 · Incarnate form · shiny · Flying". */
@Composable
private fun captionText(c: CreatureCaption, includeName: Boolean): String {
    val sep = stringResource(R.string.caption_separator)
    val parts = buildList {
        if (includeName) c.name?.let { add(it) }
        c.number?.let { add(stringResource(R.string.caption_number, it)) }
        c.form?.let { add(stringResource(R.string.caption_form, it.replaceFirstChar { ch -> ch.uppercaseChar() })) }
        if (c.shiny) add(stringResource(R.string.caption_shiny))
        if (c.female) add(stringResource(R.string.caption_female))
        if (c.types.isNotEmpty()) add(c.types.joinToString(" / "))
    }
    return parts.joinToString(sep)
}

/** Fills [fraction] of the available width, reading it at layout time; centred by the parent. */
private fun Modifier.layoutWidthFraction(fraction: () -> Float): Modifier = layout { measurable, constraints ->
    val w = (constraints.maxWidth * fraction()).roundToInt().coerceIn(constraints.minWidth, constraints.maxWidth)
    val placeable = measurable.measure(constraints.copy(minWidth = w, maxWidth = w))
    layout(placeable.width, placeable.height) { placeable.place(0, 0) }
}

/**
 * Shrinks the preview (to [MIN_FRACTION] of its width) as the list below is scrolled up, and
 * grows it back once the list is pulled down at its top, so the lists get room while browsing.
 */
@Stable
class PreviewCollapse(private val rangePx: Float) : NestedScrollConnection {
    private var offset by mutableFloatStateOf(0f)

    val widthFraction: Float get() = 1f - (1f - MIN_FRACTION) * (offset / rangePx)

    /** Back to full size, as when a tab is opened at its top. */
    fun expand() {
        offset = 0f
    }

    /** Smallest size, as while the keyboard is up and the results need the room. */
    fun collapse() {
        offset = rangePx
    }

    override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
        if (available.y >= 0f) return Offset.Zero
        val next = (offset - available.y).coerceAtMost(rangePx)
        val used = next - offset
        offset = next
        return Offset(0f, -used)
    }

    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
        if (available.y <= 0f) return Offset.Zero
        val next = (offset - available.y).coerceAtLeast(0f)
        val used = offset - next
        offset = next
        return Offset(0f, used)
    }

    companion object {
        const val MIN_FRACTION = 0.55f
    }
}

@Composable
fun rememberPreviewCollapse(): PreviewCollapse {
    val range = with(LocalDensity.current) { 160.dp.toPx() }
    return remember(range) { PreviewCollapse(range) }
}
