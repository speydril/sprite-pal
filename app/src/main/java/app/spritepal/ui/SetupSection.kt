package app.spritepal.ui

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import app.spritepal.R
import app.spritepal.rear.SetupStatus
import app.spritepal.rear.XiaomiRearAppState

/** What the setup rows can ask the host activity to do. */
class SetupActions(
    val getShizuku: () -> Unit,
    val requestShizuku: () -> Unit,
    val requestNotifications: () -> Unit,
    val openBatterySettings: () -> Unit,
    val moveXiaomiApp: (aside: Boolean) -> Unit,
    val openNotificationAccess: () -> Unit,
)

@Composable
fun SetupCard(
    status: SetupStatus,
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    xiaomiBusy: Boolean,
    xiaomiError: String?,
    actions: SetupActions,
    modifier: Modifier = Modifier,
) {
    val rows = setupRows(status)
    val required = rows.filterNot { it.optional }
    val doneCount = required.count { isDone(it, status) }
    val complete = doneCount == required.size
    PalCard(modifier.animateContentSize()) {
        if (complete && !expanded) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 48.dp)
                    .clip(RoundedCornerShape(Pal.ControlRadius))
                    .clickable(role = Role.Button) { onExpandedChange(true) },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                StatusMark(done = true)
                Spacer(Modifier.width(12.dp))
                Text(stringResource(R.string.setup_complete), style = MaterialTheme.typography.bodyMedium, color = Pal.Text, modifier = Modifier.weight(1f))
                Text(stringResource(R.string.setup_show), style = MaterialTheme.typography.labelMedium, color = Pal.Accent)
            }
            return@PalCard
        }
        SectionHeader(stringResource(R.string.setup_title)) {
            Text(stringResource(R.string.setup_progress, doneCount, required.size), style = MaterialTheme.typography.labelMedium, color = Pal.TextMuted)
            if (complete) {
                Spacer(Modifier.width(4.dp))
                Box(
                    Modifier
                        .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                        .clip(RoundedCornerShape(Pal.ControlRadius))
                        .clickable(role = Role.Button) { onExpandedChange(false) }
                        .padding(horizontal = 8.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(stringResource(R.string.setup_hide), style = MaterialTheme.typography.labelMedium, color = Pal.Accent)
                }
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(20.dp)) {
            rows.forEach { item ->
                when (item) {
                    SetupItem.BACK_SCREEN -> SetupRow(
                        done = false,
                        title = stringResource(R.string.setup_back_title),
                        body = stringResource(R.string.setup_back_body),
                    )
                    SetupItem.SHIZUKU -> ShizukuRow(status, actions)
                    SetupItem.NOTIFICATIONS -> SetupRow(
                        done = status.notificationsAllowed,
                        title = stringResource(R.string.setup_notifications_title),
                        body = stringResource(R.string.setup_notifications_body),
                        action = stringResource(R.string.setup_allow) to actions.requestNotifications,
                    )
                    // Autostart cannot be read, so its instruction and the button stay even
                    // once battery use is unrestricted.
                    SetupItem.BATTERY -> SetupRow(
                        done = status.batteryUnrestricted,
                        title = stringResource(R.string.setup_battery_title),
                        body = stringResource(R.string.setup_battery_body),
                        detail = stringResource(if (status.batteryUnrestricted) R.string.setup_battery_autostart else R.string.setup_battery_todo),
                        action = stringResource(R.string.setup_battery_open) to actions.openBatterySettings,
                        showActionWhenDone = true,
                    )
                    SetupItem.XIAOMI_APP -> XiaomiRow(status, xiaomiBusy, xiaomiError, actions)
                    SetupItem.NOTIFICATION_ACCESS -> SetupRow(
                        done = status.notificationAccess,
                        title = stringResource(R.string.setup_access_title),
                        body = stringResource(R.string.setup_access_body),
                        detail = stringResource(if (status.notificationAccess) R.string.setup_access_done else R.string.setup_access_detail),
                        action = stringResource(R.string.setup_access_open) to actions.openNotificationAccess,
                    )
                }
            }
        }
    }
}

@Composable
private fun XiaomiRow(status: SetupStatus, busy: Boolean, error: String?, actions: SetupActions) {
    // Only listed when the app is on the phone, so "not active" means moved aside.
    val aside = status.xiaomiRearApp != XiaomiRearAppState.ACTIVE
    SetupRow(
        done = aside,
        title = stringResource(R.string.setup_xiaomi_title),
        body = stringResource(if (aside) R.string.setup_xiaomi_done else R.string.setup_xiaomi_body),
        detail = stringResource(if (aside) R.string.setup_xiaomi_done_detail else R.string.setup_xiaomi_detail),
        error = error?.let { stringResource(R.string.setup_xiaomi_failed, it) },
        // Restore stays available when done, unlike the other rows.
        action = stringResource(if (aside) R.string.setup_xiaomi_restore else R.string.setup_xiaomi_move) to
            { actions.moveXiaomiApp(!aside) },
        showActionWhenDone = true,
        busy = busy,
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ShizukuRow(status: SetupStatus, actions: SetupActions) {
    val step = shizukuStep(status)
    val (detail: Int?, action) = when (step) {
        ShizukuStep.NOT_INSTALLED -> R.string.setup_shizuku_install to (R.string.setup_shizuku_get to actions.getShizuku)
        ShizukuStep.NOT_RUNNING -> R.string.setup_shizuku_start to (R.string.setup_shizuku_open to actions.requestShizuku)
        ShizukuStep.NOT_ALLOWED -> R.string.setup_shizuku_allow to (R.string.setup_allow to actions.requestShizuku)
        ShizukuStep.READY -> null to null
    }
    SetupRow(
        done = step == ShizukuStep.READY,
        title = stringResource(R.string.setup_shizuku_title),
        body = stringResource(R.string.setup_shizuku_body),
        detail = detail?.let { stringResource(it) },
        action = action?.let { stringResource(it.first) to it.second },
    ) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(14.dp), modifier = Modifier.padding(top = 6.dp)) {
            StepTick(stringResource(R.string.setup_shizuku_step_installed), status.shizukuInstalled || status.shizukuRunning)
            StepTick(stringResource(R.string.setup_shizuku_step_running), status.shizukuRunning)
            StepTick(stringResource(R.string.setup_shizuku_step_allowed), status.shizukuGranted)
        }
    }
}

@Composable
private fun StepTick(text: String, done: Boolean) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        if (done) {
            PixelIcon(PixelGlyph.Check, Pal.Accent, size = 10.dp)
        } else {
            Box(Modifier.width(10.dp).height(2.dp).background(Pal.TextFaint))
        }
        Spacer(Modifier.width(5.dp))
        Text(text, style = MaterialTheme.typography.labelSmall, color = if (done) Pal.Text else Pal.TextFaint)
    }
}

@Composable
private fun SetupRow(
    done: Boolean,
    title: String,
    body: String,
    detail: String? = null,
    error: String? = null,
    action: Pair<String, () -> Unit>? = null,
    showActionWhenDone: Boolean = false,
    busy: Boolean = false,
    extra: @Composable () -> Unit = {},
) {
    Row(Modifier.fillMaxWidth()) {
        StatusMark(done, Modifier.padding(top = 1.dp))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyMedium, color = Pal.Text)
            Text(body, style = MaterialTheme.typography.bodySmall, color = Pal.TextMuted)
            extra()
            if (detail != null) {
                Spacer(Modifier.height(4.dp))
                Text(detail, style = MaterialTheme.typography.bodySmall, color = if (done) Pal.TextMuted else Pal.Text)
            }
            if (error != null) {
                Spacer(Modifier.height(6.dp))
                Text(error, style = MaterialTheme.typography.bodySmall, color = Pal.Error)
            }
            if (action != null && (!done || showActionWhenDone)) {
                // SmallAction carries 4dp of touch margin above and below its outline.
                Spacer(Modifier.height(4.dp))
                SmallAction(action.first, action.second, busy = busy)
            }
        }
    }
}
