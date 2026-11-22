package app.spritepal.feature.glance.shade

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import app.spritepal.feature.glance.R
import app.spritepal.feature.glance.RelativeTime
import app.spritepal.feature.glance.ui.CardBody

/**
 * The peek card's content (its frosted frame is the host's): one arrival as the shade shows it,
 * or several as one card, "3 new" over who they are from.
 */
@Composable
internal fun PeekContent(peek: State<PeekPlanner.Peek?>) {
    val p = peek.value ?: return
    if (p.count == 1) {
        val n = p.lead
        CardBody(
            icons = listOf(n),
            top = n.appLabel,
            topTrailing = RelativeTime.of(n.alertTime, System.currentTimeMillis()),
            bottom = n.title.ifBlank { n.appLabel },
            modifier = Modifier.fillMaxWidth(),
        )
    } else {
        CardBody(
            icons = p.icons,
            top = stringResource(R.string.glance_new_count, p.count),
            topTrailing = null,
            bottom = p.names.joinToString(", "),
            modifier = Modifier.fillMaxWidth(),
        )
    }
}
