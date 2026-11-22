package app.spritepal.feature.glance.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.spritepal.rear.RearNotification

/** Size of the app icon on a card. */
internal val CARD_ICON = 32.dp

/**
 * The inside of a notification card, the same in the shade and on the peek: the app icon, the
 * app's name small and dim with the time beside it, and the sender prominent beneath. App and
 * sender only: a notification's text never reaches the rear display.
 */
@Composable
internal fun CardBody(
    icons: List<RearNotification>,
    top: String,
    topTrailing: String?,
    bottom: String,
    modifier: Modifier = Modifier,
    trailing: (@Composable () -> Unit)? = null,
) {
    Row(modifier.padding(start = 12.dp, end = 14.dp, top = 11.dp, bottom = 11.dp), verticalAlignment = Alignment.CenterVertically) {
        IconStack(icons)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.Center) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                BasicText(top, Modifier.weight(1f), style = GlanceType.meta, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (topTrailing != null) {
                    Spacer(Modifier.width(8.dp))
                    BasicText(topTrailing, style = GlanceType.meta, maxLines = 1)
                }
            }
            Spacer(Modifier.height(1.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                BasicText(bottom, Modifier.weight(1f), style = GlanceType.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                trailing?.invoke()
            }
        }
    }
}

/** One icon, or up to three overlapping (a card standing for several arrivals). */
@Composable
private fun IconStack(icons: List<RearNotification>) {
    if (icons.size <= 1) {
        icons.firstOrNull()?.let { AppIcon(it, CARD_ICON) } ?: Box(Modifier.size(CARD_ICON))
        return
    }
    val step = 12.dp
    Box(Modifier.size(width = CARD_ICON + step * (icons.size - 1), height = CARD_ICON)) {
        // The newest in front, on the left; the ring keeps them apart on glass.
        icons.asReversed().forEachIndexed { i, n ->
            AppIcon(n, CARD_ICON, Modifier.offset(x = step * (icons.size - 1 - i)), ring = Color(0x66101218))
        }
    }
}
