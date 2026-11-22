package app.spritepal.feature.glance.music

import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.spritepal.feature.glance.ui.GlanceType
import app.spritepal.feature.glance.ui.LocalGlance

/**
 * The now-playing pill (its frosted frame is the host's): the cover, the title and artist, and
 * play/pause. A tap on it, or a drag up, opens the player.
 */
@Composable
internal fun PillContent(ui: MusicUi) {
    val m = ui.media ?: return
    ui.version // follow taps
    val env = LocalGlance.current
    // As wide as its title needs and no wider, so it hides little of the creature's ground.
    val maxWidth = with(LocalDensity.current) { env.metrics.columnWidthPx.toDp() }
    val art = rememberArtwork(m.artwork)
    Row(
        Modifier
            .widthIn(max = maxWidth)
            .height(PILL_HEIGHT)
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = ui::open)
            .padding(start = 6.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Cover(art, 30.dp, CircleShape)
        Spacer(Modifier.width(9.dp))
        Column(Modifier.weight(1f, fill = false)) {
            BasicText(m.title, style = GlanceType.pillTitle, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (m.artist.isNotBlank()) BasicText(m.artist, style = GlanceType.pillArtist, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Spacer(Modifier.width(4.dp))
        PlayButton(playing = ui.displayedPlaying(), enabled = m.canPlayPause, size = 36.dp, solid = false, onClick = ui::playPause)
    }
}

private val PILL_HEIGHT = 44.dp
