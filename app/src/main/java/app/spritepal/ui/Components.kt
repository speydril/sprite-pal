package app.spritepal.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** The one container style: a flat, slightly lifted surface. */
@Composable
fun PalCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(Pal.CardRadius))
            .background(Pal.Surface)
            .padding(Pal.Gutter),
        content = content,
    )
}

/** Small secondary action: outlined, accent text; 40dp to see, 48dp to touch. */
@Composable
fun SmallAction(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, busy: Boolean = false) {
    Box(
        modifier
            .minimumInteractiveComponentSize()
            .defaultMinSize(minHeight = 40.dp)
            .clip(RoundedCornerShape(Pal.ControlRadius))
            .border(1.dp, if (enabled) Pal.Accent.copy(alpha = 0.6f) else Pal.Outline, RoundedCornerShape(Pal.ControlRadius))
            .clickable(enabled = enabled && !busy, role = Role.Button, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        // The label stays (invisible) under the spinner so the button keeps its width.
        Text(
            text,
            style = MaterialTheme.typography.labelLarge,
            color = when {
                busy -> Color.Transparent
                enabled -> Pal.Accent
                else -> Pal.TextFaint
            },
        )
        if (busy) CircularProgressIndicator(Modifier.size(16.dp), color = Pal.Accent, strokeWidth = 2.dp)
    }
}

/**
 * Row of mutually exclusive options; the picked one is lifted with accent text. 48dp tall in
 * all. When [selected] is not among [options] nothing is shown as picked.
 */
@Composable
fun <T> Segmented(
    options: List<T>,
    selected: T,
    label: @Composable (T) -> String,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    leading: (@Composable (T) -> Unit)? = null,
    description: @Composable (T) -> String? = { null },
) {
    Row(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(Pal.ControlRadius))
            .background(Pal.SurfaceHigh)
            .padding(3.dp)
            .selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        options.forEach { option ->
            val on = option == selected
            val desc = description(option)
            Box(
                Modifier
                    .weight(1f)
                    .height(42.dp)
                    .clip(RoundedCornerShape(Pal.ControlRadius - 3.dp))
                    .background(if (on) Pal.Selected else Pal.SurfaceHigh)
                    .selectable(selected = on, role = Role.RadioButton) { onSelect(option) }
                    .then(if (desc != null) Modifier.semantics { contentDescription = desc } else Modifier),
                contentAlignment = Alignment.Center,
            ) {
              Row(verticalAlignment = Alignment.CenterVertically) {
                leading?.let {
                    it(option)
                    if (label(option).isNotEmpty()) Spacer(Modifier.width(5.dp))
                }
                FitText(
                    label(option),
                    style = MaterialTheme.typography.labelMedium.copy(textAlign = TextAlign.Center),
                    color = if (on) Pal.Accent else Pal.TextMuted,
                    modifier = Modifier.padding(horizontal = 2.dp),
                )
              }
            }
        }
    }
}

/** On/off chip with a pixel tick; dims and ignores taps when [enabled] is false. */
@Composable
fun ToggleChip(text: String, checked: Boolean, enabled: Boolean, onChange: (Boolean) -> Unit, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(50)
    Row(
        modifier
            .minimumInteractiveComponentSize()
            .alpha(if (enabled) 1f else 0.38f)
            .clip(shape)
            .background(if (checked) Pal.AccentDim else Pal.SurfaceHigh)
            .border(1.dp, if (checked) Pal.Accent else Pal.Outline, shape)
            .toggleable(value = checked, enabled = enabled, role = Role.Checkbox, onValueChange = onChange)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (checked) {
            PixelIcon(PixelGlyph.Check, Pal.Accent, size = 11.dp)
            Spacer(Modifier.width(6.dp))
        }
        Text(text, style = MaterialTheme.typography.labelMedium, color = if (checked) Pal.Accent else Pal.Text)
    }
}

/** Checklist marker: an empty ring when to do, an accent disc with a tick when done. */
@Composable
fun StatusMark(done: Boolean, modifier: Modifier = Modifier) {
    Box(
        modifier
            .size(22.dp)
            .clip(CircleShape)
            .then(if (done) Modifier.background(Pal.Accent) else Modifier.border(1.5.dp, Pal.TextFaint, CircleShape)),
        contentAlignment = Alignment.Center,
    ) {
        if (done) PixelIcon(PixelGlyph.Check, Pal.OnAccent, size = 12.dp)
    }
}

@Composable
fun SectionHeader(title: String, modifier: Modifier = Modifier, trailing: @Composable RowScope.() -> Unit = {}) {
    Row(modifier.fillMaxWidth().padding(bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, style = MaterialTheme.typography.titleMedium, color = Pal.Text, modifier = Modifier.weight(1f))
        trailing()
    }
}

/** A setting with an on/off switch; the whole row toggles it. */
@Composable
fun SwitchBlock(title: String, body: String, checked: Boolean, onChange: (Boolean) -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(Pal.ControlRadius))
            .toggleable(value = checked, role = Role.Switch, onValueChange = onChange)
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyMedium, color = Pal.Text)
            Text(body, style = MaterialTheme.typography.bodySmall, color = Pal.TextMuted)
        }
        Spacer(Modifier.width(12.dp))
        Switch(
            checked = checked,
            onCheckedChange = null,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Pal.OnAccent,
                checkedTrackColor = Pal.Accent,
                checkedBorderColor = Pal.Accent,
                uncheckedThumbColor = Pal.TextMuted,
                uncheckedTrackColor = Pal.SurfaceHigh,
                uncheckedBorderColor = Pal.Outline,
            ),
        )
    }
}

/**
 * One line of text that shrinks (down to [minSize]) rather than cut off when the space is
 * short: long form names, large font scales, narrow screens. Ellipsis only past that.
 */
@Composable
fun FitText(
    text: String,
    style: TextStyle,
    color: Color,
    modifier: Modifier = Modifier,
    minSize: TextUnit = 8.sp,
) {
    val max = style.fontSize.takeIf { it != TextUnit.Unspecified } ?: 12.sp
    BasicText(
        text = text,
        modifier = modifier,
        style = style.copy(color = color),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        autoSize = TextAutoSize.StepBased(minFontSize = minOf(minSize.value, max.value).sp, maxFontSize = max, stepSize = 0.5.sp),
    )
}

@Composable
fun SettingBlock(title: String, body: String, modifier: Modifier = Modifier, trailing: (@Composable () -> Unit)? = null, below: (@Composable () -> Unit)? = null) {
    Column(modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.bodyMedium, color = Pal.Text)
                Text(body, style = MaterialTheme.typography.bodySmall, color = Pal.TextMuted)
            }
            if (trailing != null) {
                Spacer(Modifier.width(12.dp))
                trailing()
            }
        }
        if (below != null) {
            Spacer(Modifier.height(10.dp))
            below()
        }
    }
}

/**
 * The big control. Filled accent by default; [outlined] with a live dot for "on". [muted]
 * looks off but still takes taps (it explains or leads somewhere). While [busy] it keeps its
 * look, shows a spinner and ignores taps.
 */
@Composable
fun PrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    outlined: Boolean = false,
    muted: Boolean = false,
    busy: Boolean = false,
    minHeight: Dp = 52.dp,
    onClickLabel: String? = null,
) {
    val shape = RoundedCornerShape(14.dp)
    val faint = !enabled || muted
    val bg = when {
        faint -> Pal.SurfaceHigh
        outlined -> Pal.Surface
        else -> Pal.Accent
    }
    val fg = when {
        faint -> Pal.TextFaint
        outlined -> Pal.Accent
        else -> Pal.OnAccent
    }
    Row(
        modifier
            .minimumInteractiveComponentSize()
            .defaultMinSize(minHeight = minHeight)
            .clip(shape)
            .background(bg)
            .then(if (outlined && !faint) Modifier.border(1.5.dp, Pal.Accent, shape) else Modifier)
            .clickable(enabled = enabled && !busy, role = Role.Button, onClickLabel = onClickLabel, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        when {
            busy -> {
                CircularProgressIndicator(Modifier.size(14.dp), color = fg, strokeWidth = 2.dp)
                Spacer(Modifier.width(10.dp))
            }
            outlined && !faint -> {
                Box(Modifier.size(8.dp).clip(CircleShape).background(Pal.Accent))
                Spacer(Modifier.width(10.dp))
            }
        }
        Text(text, style = MaterialTheme.typography.labelLarge, color = fg, textAlign = TextAlign.Center, maxLines = 1)
    }
}

/** Soft edge where a list slides under what is pinned above it. */
@Composable
fun TopFade(modifier: Modifier = Modifier) {
    Box(
        modifier
            .fillMaxWidth()
            .height(12.dp)
            .background(Brush.verticalGradient(listOf(Pal.Background, Pal.Background.copy(alpha = 0f)))),
    )
}
