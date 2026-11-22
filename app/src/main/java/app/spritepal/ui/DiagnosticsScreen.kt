package app.spritepal.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.spritepal.R
import kotlinx.coroutines.delay

/** The phone's own report, in monospace, ready to copy and send. */
@Composable
fun DiagnosticsScreen(text: String?, onBack: () -> Unit, onRefresh: () -> Unit, onCopy: (String) -> Unit) {
    var copied by remember { mutableStateOf(false) }
    LaunchedEffect(copied) {
        if (copied) {
            delay(1800)
            copied = false
        }
    }
    Column(
        Modifier
            .fillMaxSize()
            .background(Pal.Background)
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(horizontal = Pal.Gutter),
    ) {
        val backLabel = stringResource(R.string.diagnostics_back)
        Row(Modifier.fillMaxWidth().height(56.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .size(48.dp)
                    .clip(RoundedCornerShape(Pal.ControlRadius))
                    .clickable(role = Role.Button, onClick = onBack)
                    .semantics { contentDescription = backLabel },
                contentAlignment = Alignment.Center,
            ) {
                PixelIcon(PixelGlyph.Back, Pal.Text, size = 16.dp)
            }
            Spacer(Modifier.width(4.dp))
            Text(stringResource(R.string.diagnostics), style = MaterialTheme.typography.titleLarge, color = Pal.Text)
        }
        Text(stringResource(R.string.diagnostics_intro), style = MaterialTheme.typography.bodySmall, color = Pal.TextMuted)
        Spacer(Modifier.height(12.dp))
        Box(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .clip(RoundedCornerShape(Pal.CardRadius))
                .background(Pal.Surface),
        ) {
            if (text == null) {
                Text(
                    stringResource(R.string.diagnostics_loading),
                    style = MaterialTheme.typography.labelMedium,
                    color = Pal.TextMuted,
                    modifier = Modifier.padding(Pal.Gutter),
                )
            } else {
                SelectionContainer {
                    Text(
                        text,
                        fontFamily = Pal.Mono,
                        fontSize = 11.sp,
                        lineHeight = 15.sp,
                        color = Pal.Text,
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .padding(12.dp),
                    )
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        Row(Modifier.fillMaxWidth().padding(bottom = 12.dp), horizontalArrangement = Arrangement.spacedBy(Pal.Gap)) {
            PrimaryButton(
                text = stringResource(if (copied) R.string.diagnostics_copied else R.string.diagnostics_copy),
                enabled = text != null,
                onClick = { text?.let { onCopy(it); copied = true } },
                modifier = Modifier.weight(1f),
            )
            SmallAction(stringResource(R.string.diagnostics_refresh), onRefresh, Modifier.height(52.dp), enabled = text != null)
        }
    }
}
