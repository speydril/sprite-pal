package app.spritepal.ui

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import app.spritepal.R
import app.spritepal.feature.pet.PetConfig
import app.spritepal.rear.PanelConfig
import app.spritepal.rear.PanelInfo
import app.spritepal.rear.RearAction
import app.spritepal.rear.ShellGesture
import app.spritepal.stage.Biome

/** What the settings tab can change. */
class SettingsActions(
    val onScale: (Int) -> Unit,
    val onBackground: (String) -> Unit,
    val onInfo: (PanelInfo) -> Unit,
    val onStayOnWhenLocked: (Boolean) -> Unit,
    val onDim: (Int) -> Unit,
    val onGesture: (ShellGesture, String?) -> Unit,
    val onOpenNotificationAccess: () -> Unit,
)

/**
 * The settings tab, grouped and ordered by how often each is changed: the creature's look
 * first (fits above the fold with the preview at full size, so its effect is seen at once),
 * then what shows on the back, the screen's behaviour, and the swipes.
 */
@Composable
fun SettingsSection(
    config: PetConfig,
    panel: PanelConfig,
    /** The displayed image is used for automatic scenery when the type is unavailable. */
    creaturePath: String?,
    primaryType: String?,
    /** Every registered action (for labels). */
    actions: List<RearAction>,
    /** The ids of the actions that work on this phone: what a gesture is offered. */
    availableActionIds: List<String>,
    /** Notification access granted: notifications and music can show. */
    notificationAccess: Boolean,
    scrollState: ScrollState,
    on: SettingsActions,
) {
    Box(Modifier.fillMaxSize()) {
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(scrollState)
                .padding(start = Pal.Gutter, end = Pal.Gutter, top = 4.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(Pal.Gap),
        ) {
            PalCard {
                // worldScale is screen pixels per sprite pixel: 2 = smallest creature, most room.
                SettingBlock(
                    title = stringResource(R.string.settings_size),
                    body = stringResource(R.string.settings_size_body),
                    below = {
                        Segmented(
                            options = SIZE_STEPS,
                            selected = config.worldScale,
                            label = { stringResource(sizeName(it)) },
                            onSelect = on.onScale,
                        )
                    },
                )
                Divider()
                SettingBlock(
                    title = stringResource(R.string.settings_background),
                    body = stringResource(R.string.settings_background_body),
                    below = {
                        BackgroundChooser(backgroundChoice(config.background), creaturePath, primaryType, on.onBackground)
                    },
                )
            }
            PalCard {
                SettingBlock(
                    title = stringResource(R.string.settings_info),
                    body = stringResource(R.string.settings_info_body),
                    below = { InfoChips(panel.info, notificationAccess, on.onInfo, on.onOpenNotificationAccess) },
                )
            }
            PalCard {
                SwitchBlock(
                    title = stringResource(R.string.settings_locked),
                    body = stringResource(R.string.settings_locked_body),
                    checked = panel.stayOnWhenLocked,
                    onChange = on.onStayOnWhenLocked,
                )
                Divider()
                SettingBlock(
                    title = stringResource(R.string.settings_dim),
                    body = stringResource(R.string.settings_dim_body),
                    below = {
                        Segmented(
                            options = stepsIncluding(panel.dimAfterMinutes, DIM_STEPS),
                            selected = panel.dimAfterMinutes,
                            label = { if (it == 0) stringResource(R.string.dim_never) else stringResource(R.string.dim_minutes, it) },
                            onSelect = on.onDim,
                        )
                    },
                )
            }
            PalCard {
                SettingBlock(
                    title = stringResource(R.string.settings_gestures),
                    body = stringResource(R.string.settings_gestures_body),
                    below = { GestureRows(panel, actions, availableActionIds, on.onGesture) },
                )
            }
        }
        TopFade()
    }
}

/**
 * Clock, notifications, music: what the back screen shows around the creature, as three chips
 * on one line. Notifications and music need notification access; without it a line says so,
 * with a button to grant it.
 */
@Composable
private fun InfoChips(info: PanelInfo, access: Boolean, onInfo: (PanelInfo) -> Unit, onOpenAccess: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(Pal.Gap)) {
            ToggleChip(stringResource(R.string.settings_info_clock), info.clock, enabled = true, onChange = { onInfo(info.copy(clock = it)) })
            ToggleChip(stringResource(R.string.settings_info_notifications), info.notifications, enabled = true, onChange = { onInfo(info.copy(notifications = it)) })
            ToggleChip(stringResource(R.string.settings_info_music), info.music, enabled = true, onChange = { onInfo(info.copy(music = it)) })
        }
        if (!access && (info.notifications || info.music)) {
            Text(stringResource(R.string.settings_info_needs_access), style = MaterialTheme.typography.bodySmall, color = Pal.TextMuted)
            SmallAction(stringResource(R.string.setup_access_open), onOpenAccess)
        }
    }
}

/**
 * One labelled row per shell gesture: "Nothing" or one of the actions that work on this phone.
 * A gesture never chosen shows its default (swipe left: the camera, where there is one). A saved
 * choice that does not work here is shown as it is, with a line saying the swipe does nothing.
 */
@Composable
private fun GestureRows(
    panel: PanelConfig,
    actions: List<RearAction>,
    availableIds: List<String>,
    onGesture: (ShellGesture, String?) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        ShellGesture.entries.forEach { gesture ->
            val bound = panel.actionFor(gesture) { it in availableIds }
            val label: @Composable (String?) -> String = { id ->
                when (val action = actions.firstOrNull { it.id == id }) {
                    null -> id ?: stringResource(R.string.gesture_nothing)
                    else -> stringResource(action.labelRes)
                }
            }
            Text(
                stringResource(gestureName(gesture)),
                style = MaterialTheme.typography.labelMedium,
                color = Pal.TextMuted,
            )
            Segmented(
                options = gestureChoices(availableIds, bound),
                selected = bound,
                label = label,
                onSelect = { onGesture(gesture, it) },
            )
            if (bound != null && bound !in availableIds) {
                Text(
                    stringResource(R.string.gesture_unavailable, label(bound)),
                    style = MaterialTheme.typography.bodySmall,
                    color = Pal.TextMuted,
                )
            }
        }
    }
}

private fun gestureName(g: ShellGesture): Int = when (g) {
    ShellGesture.SWIPE_LEFT -> R.string.gesture_swipe_left
    ShellGesture.SWIPE_RIGHT -> R.string.gesture_swipe_right
}

private val TYPE_BACKGROUND_CHOICES = Biome.entries.filter { it.creatureType != null }.map { it.id }
private val STANDARD_BACKGROUND_CHOICES = BACKGROUND_CHOICES - TYPE_BACKGROUND_CHOICES.toSet()

@Composable
private fun BackgroundChooser(
    selected: String,
    creaturePath: String?,
    primaryType: String?,
    onSelect: (String) -> Unit,
) {
    val context = LocalContext.current.applicationContext
    val typedBiome = Biome.forCreatureType(primaryType)
    val autoBiome = typedBiome ?: key(creaturePath) {
        val imageBiome by produceState(creaturePath?.let(SceneThumbnails::cachedAutoBiome)) {
            value = creaturePath?.let {
                SceneThumbnails.cachedAutoBiome(it) ?: SceneThumbnails.autoBiome(context, it)
            }
        }
        imageBiome
    }
    var showTypes by rememberSaveable { mutableStateOf(selected in TYPE_BACKGROUND_CHOICES) }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val gap = Pal.Gap
        val columns = ((maxWidth + gap) / (TILE_MIN_WIDTH + gap)).toInt().coerceIn(2, 4)
        Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(gap)) {
            BackgroundRows(STANDARD_BACKGROUND_CHOICES, selected, autoBiome, columns, onSelect)
            TextButton(onClick = { showTypes = !showTypes }, modifier = Modifier.align(Alignment.CenterHorizontally)) {
                val title = if (showTypes) R.string.bg_hide_types else R.string.bg_show_types
                val selectedType = Biome.fromId(selected)?.takeIf { it.creatureType != null }
                Text(if (!showTypes && selectedType != null) {
                    stringResource(R.string.bg_show_types_selected, stringResource(biomeName(selectedType)))
                } else {
                    stringResource(title)
                })
            }
            if (showTypes) BackgroundRows(TYPE_BACKGROUND_CHOICES, selected, autoBiome, columns, onSelect)
        }
    }
}

@Composable
private fun BackgroundRows(
    choices: List<String>,
    selected: String,
    autoBiome: Biome?,
    columns: Int,
    onSelect: (String) -> Unit,
) {
    choices.chunked(columns).forEach { row ->
        Row(horizontalArrangement = Arrangement.spacedBy(Pal.Gap)) {
            row.forEach { choice ->
                BackgroundTile(
                    label = backgroundLabel(choice, autoBiome),
                    look = sceneLook(choice, autoBiome),
                    selected = choice == selected,
                    onClick = { onSelect(choice) },
                    modifier = Modifier.weight(1f),
                )
            }
            repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
        }
    }
}

@Composable
private fun BackgroundTile(label: String, look: SceneLook?, selected: Boolean, onClick: () -> Unit, modifier: Modifier) {
    val shape = RoundedCornerShape(Pal.ControlRadius)
    Column(
        modifier
            .clip(shape)
            .background(if (selected) Pal.AccentDim else Pal.SurfaceHigh)
            .then(if (selected) Modifier.border(2.dp, Pal.Accent, shape) else Modifier)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .padding(4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        SceneThumb(
            look,
            Modifier
                .fillMaxWidth()
                .aspectRatio(TILE_ASPECT)
                .clip(RoundedCornerShape(Pal.ControlRadius - 4.dp)),
        )
        FitText(
            label,
            style = MaterialTheme.typography.labelMedium,
            color = if (selected) Pal.Accent else Pal.Text,
            modifier = Modifier.padding(top = 6.dp, bottom = 4.dp, start = 2.dp, end = 2.dp),
        )
    }
}

/** "Auto: beach", "Forest", "Black". Auto alone while its scene is still being worked out. */
@Composable
private fun backgroundLabel(choice: String, autoBiome: Biome?): String = when (choice) {
    PetConfig.BACKGROUND_AUTO ->
        autoBiome?.let { stringResource(R.string.bg_auto_resolved, stringResource(biomeName(it)).lowercase()) }
            ?: stringResource(R.string.bg_auto)
    PetConfig.BACKGROUND_BLACK -> stringResource(R.string.bg_black)
    else -> Biome.fromId(choice)?.let { biome ->
        biome.creatureType?.replaceFirstChar { it.uppercase() } ?: stringResource(biomeName(biome))
    } ?: choice
}

private fun biomeName(b: Biome): Int = when (b) {
    Biome.MEADOW -> R.string.bg_meadow
    Biome.FOREST -> R.string.bg_forest
    Biome.BEACH -> R.string.bg_beach
    Biome.VOLCANO -> R.string.bg_volcano
    Biome.DESERT -> R.string.bg_desert
    Biome.SNOW -> R.string.bg_snow
    Biome.CAVE -> R.string.bg_cave
    Biome.MOUNTAIN -> R.string.bg_mountain
    Biome.CLOUDS -> R.string.bg_clouds
    Biome.BLOSSOM -> R.string.bg_blossom
    Biome.TYPE_BUG -> R.string.bg_type_bug
    Biome.TYPE_DARK -> R.string.bg_type_dark
    Biome.TYPE_DRAGON -> R.string.bg_type_dragon
    Biome.TYPE_ELECTRIC -> R.string.bg_type_electric
    Biome.TYPE_FAIRY -> R.string.bg_type_fairy
    Biome.TYPE_FIGHTING -> R.string.bg_type_fighting
    Biome.TYPE_FIRE -> R.string.bg_type_fire
    Biome.TYPE_FLYING -> R.string.bg_type_flying
    Biome.TYPE_GHOST -> R.string.bg_type_ghost
    Biome.TYPE_GRASS -> R.string.bg_type_grass
    Biome.TYPE_GROUND -> R.string.bg_type_ground
    Biome.TYPE_ICE -> R.string.bg_type_ice
    Biome.TYPE_NORMAL -> R.string.bg_type_normal
    Biome.TYPE_POISON -> R.string.bg_type_poison
    Biome.TYPE_PSYCHIC -> R.string.bg_type_psychic
    Biome.TYPE_ROCK -> R.string.bg_type_rock
    Biome.TYPE_STEEL -> R.string.bg_type_steel
    Biome.TYPE_WATER -> R.string.bg_type_water
}

private val TILE_MIN_WIDTH = 72.dp
private const val TILE_ASPECT = 1.75f

@Composable
private fun Divider() {
    Spacer(Modifier.height(14.dp))
    HorizontalDivider(color = Pal.Outline, thickness = 1.dp)
    Spacer(Modifier.height(14.dp))
}

private fun sizeName(scale: Int): Int = when (scale) {
    2 -> R.string.size_small
    3 -> R.string.size_medium
    4 -> R.string.size_large
    else -> R.string.size_huge
}
