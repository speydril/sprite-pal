package app.spritepal.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import app.spritepal.R

/**
 * The tabs, always at the bottom: one tap to any part of the screen from anywhere, each part
 * keeping its own scroll position. Tapping the open tab again takes it back to its top.
 * Setup carries a count while required steps are left.
 */
@Composable
fun BottomNav(selected: Section, setupBadge: Int, onSelect: (Section) -> Unit) {
    Column(Modifier.fillMaxWidth().background(Pal.Surface)) {
        HorizontalDivider(color = Pal.Outline, thickness = 1.dp)
        Row(
            Modifier
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom))
                .height(68.dp)
                .padding(horizontal = 8.dp)
                .selectableGroup(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Section.entries.forEach { section ->
                NavItem(
                    section = section,
                    selected = section == selected,
                    badge = if (section == Section.SETUP) setupBadge else 0,
                    onClick = { onSelect(section) },
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun NavItem(section: Section, selected: Boolean, badge: Int, onClick: () -> Unit, modifier: Modifier) {
    val tint = if (selected) Pal.Accent else Pal.TextMuted
    val badgeText = if (badge > 0) pluralStringResource(R.plurals.nav_steps_left, badge, badge) else null
    Column(
        modifier
            .fillMaxHeight()
            .clip(RoundedCornerShape(Pal.ControlRadius))
            .selectable(selected = selected, role = Role.Tab, onClick = onClick)
            .then(if (badgeText != null) Modifier.semantics { stateDescription = badgeText } else Modifier),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Box(contentAlignment = Alignment.Center) {
            Box(
                Modifier
                    .size(width = 56.dp, height = 30.dp)
                    .clip(RoundedCornerShape(50))
                    .background(if (selected) Pal.Selected else Pal.Surface),
                contentAlignment = Alignment.Center,
            ) {
                PixelIcon(section.glyph, tint, size = 18.dp)
            }
            if (badge > 0) {
                Box(
                    Modifier
                        .align(Alignment.TopEnd)
                        .offset(x = 2.dp, y = (-2).dp)
                        .defaultMinSize(minWidth = 16.dp, minHeight = 16.dp)
                        .clip(CircleShape)
                        .background(Pal.Accent)
                        .padding(horizontal = 4.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(badge.toString(), style = MaterialTheme.typography.labelSmall, color = Pal.OnAccent)
                }
            }
        }
        Spacer(Modifier.height(4.dp))
        Text(stringResource(section.label), style = MaterialTheme.typography.labelMedium, color = tint)
    }
}

private val Section.glyph: PixelGlyph
    get() = when (this) {
        Section.CREATURE -> PixelGlyph.Pal
        Section.SETTINGS -> PixelGlyph.Gear
        Section.SETUP -> PixelGlyph.Wrench
    }

private val Section.label: Int
    get() = when (this) {
        Section.CREATURE -> R.string.nav_creature
        Section.SETTINGS -> R.string.nav_settings
        Section.SETUP -> R.string.nav_setup
    }
