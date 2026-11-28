package app.spritepal.rear.service

import android.content.Context
import android.content.SharedPreferences
import android.content.pm.ApplicationInfo
import app.spritepal.rear.PanelConfig
import app.spritepal.rear.RearConfig
import app.spritepal.rear.RearKit
import java.io.File
import java.util.UUID

/**
 * What the kit remembers across restarts: whether the panel is on (the user's intent, not what
 * is visible right now), the last settings document, and a debug-only display override.
 * Read from both processes; written by the main process only.
 */
internal object PanelState {
    private const val PREFS = "rear_controller"
    private const val KEY_ON = "panel_on"
    /** Where builds before the module split kept [KEY_ON]; read once, then replaced. */
    private const val LEGACY_KEY_ON = "pet_on"
    private const val KEY_CONFIG = "config_json"
    private const val KEY_DEBUG_DISPLAY = "debug_display_id"
    private const val KEY_XIAOMI_ASIDE = "xiaomi_aside_wanted"

    /** The rear panel's logical display id on the Xiaomi 17 Pro and 18 Pro. */
    const val DEFAULT_REAR_DISPLAY = 1

    fun isOn(context: Context): Boolean {
        val p = prefs(context)
        return p.getBoolean(KEY_ON, p.getBoolean(LEGACY_KEY_ON, false))
    }

    /** Turns the panel on with [config] in one write, or off (keeping the config). */
    fun setOn(context: Context, on: Boolean, config: RearConfig? = null) {
        prefs(context).edit()
            .putBoolean(KEY_ON, on)
            .remove(LEGACY_KEY_ON)
            .apply { if (config != null) putString(KEY_CONFIG, config.toJson()) }
            .apply()
    }

    fun saveConfig(context: Context, config: RearConfig) {
        prefs(context).edit().putString(KEY_CONFIG, config.toJson()).apply()
    }

    /** The last saved document; older saved forms are read as described in [RearConfig.fromJson]. */
    fun savedConfig(context: Context): RearConfig =
        RearConfig.fromJson(prefs(context).getString(KEY_CONFIG, null), RearKit.registry.defaultPageId)

    fun savedPanel(context: Context): PanelConfig = savedConfig(context).panel

    /**
     * Whether the user lets the panel move Xiaomi's own rear screen aside while it shows (see
     * [XiaomiRearScreen]); null when they never chose.
     */
    fun xiaomiAsideChoice(context: Context): Boolean? {
        val p = prefs(context)
        return if (p.contains(KEY_XIAOMI_ASIDE)) p.getBoolean(KEY_XIAOMI_ASIDE, false) else null
    }

    fun setXiaomiAsideChoice(context: Context, wanted: Boolean) {
        prefs(context).edit().putBoolean(KEY_XIAOMI_ASIDE, wanted).apply()
    }

    /** The rear display id: [DEFAULT_REAR_DISPLAY], unless a debug build was told otherwise. */
    fun displayId(context: Context): Int {
        if (!isDebuggable(context)) return DEFAULT_REAR_DISPLAY
        return prefs(context).getInt(KEY_DEBUG_DISPLAY, DEFAULT_REAR_DISPLAY)
    }

    fun setDebugDisplayId(context: Context, id: Int?) {
        if (!isDebuggable(context)) return
        prefs(context).edit().apply { if (id == null) remove(KEY_DEBUG_DISPLAY) else putInt(KEY_DEBUG_DISPLAY, id) }.apply()
    }

    /**
     * The launch token (see RearLaunchConfig.sign), made on first use; main process only. In a
     * file of its own, not the preferences: the `:rear` process must see it however long it
     * has been running, and preferences are read once per process.
     */
    fun launchToken(context: Context): String {
        knownLaunchToken(context)?.let { return it }
        val token = UUID.randomUUID().toString()
        runCatching { tokenFile(context).writeText(token) }
        return token
    }

    /** The launch token if one was ever made; either process. */
    fun knownLaunchToken(context: Context): String? =
        runCatching { tokenFile(context).readText().trim().ifEmpty { null } }.getOrNull()

    private fun tokenFile(context: Context) = File(context.applicationContext.noBackupFilesDir, "rear_launch_token")

    fun isDebuggable(context: Context): Boolean =
        context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0

    private fun prefs(context: Context): SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}
