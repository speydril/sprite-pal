package app.spritepal.rear

import android.app.Activity
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.hardware.display.DisplayManager
import android.os.Build
import android.os.PowerManager
import android.util.Log
import app.spritepal.BuildConfig
import app.spritepal.data.PetConfig
import app.spritepal.service.PanelService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.ArrayDeque
import java.util.Date
import java.util.Locale

/**
 * The one entry point the settings UI uses (main process only).
 *
 * [running] is the user's intent ("the pet is on"), persisted across reboots; whether the panel
 * is actually visible right now is in [diagnostics]. It is loaded from storage by the first call
 * that takes a Context — call [status] when the settings screen opens.
 */
object RearController {

    data class SetupStatus(
        val shizukuInstalled: Boolean,
        val shizukuRunning: Boolean,
        val shizukuGranted: Boolean,
        /** Xiaomi's rear launcher is installed AND allowed to run (not moved aside). */
        val xiaomiRearAppPresent: Boolean,
        val notificationsAllowed: Boolean,
        val batteryUnrestricted: Boolean,
        val rearDisplayPresent: Boolean,
        /**
         * Xiaomi's rear launcher is on this phone in any form, running or moved aside. With
         * [xiaomiRearAppPresent] false: true = moved aside, can be restored; false = this phone
         * does not have it at all.
         */
        val xiaomiRearAppInstalled: Boolean = xiaomiRearAppPresent,
    ) {
        val xiaomiRearApp: XiaomiRearAppState
            get() = when {
                xiaomiRearAppPresent -> XiaomiRearAppState.ACTIVE
                xiaomiRearAppInstalled -> XiaomiRearAppState.MOVED_ASIDE
                else -> XiaomiRearAppState.ABSENT
            }
    }

    /** The rear panel's logical display id on the Xiaomi 17 Pro (and presumably 18 Pro). */
    const val DEFAULT_REAR_DISPLAY = 1

    private const val TAG = "SpritePal/Controller"
    private const val PREFS = "rear_controller"
    private const val KEY_ON = "pet_on"
    private const val KEY_CONFIG = "config_json"
    private const val KEY_DEBUG_DISPLAY = "debug_display_id"

    private val _running = MutableStateFlow(false)
    val running: StateFlow<Boolean> = _running.asStateFlow()

    internal val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    @Volatile private var appContext: Context? = null
    private val log = ArrayDeque<String>()
    private val time = SimpleDateFormat("HH:mm:ss", Locale.US)

    fun status(context: Context): SetupStatus {
        val ctx = sync(context)
        val dm = ctx.getSystemService(DisplayManager::class.java)
        val pm = ctx.getSystemService(PowerManager::class.java)
        val xiaomi = xiaomiRearAppState(ctx)
        return SetupStatus(
            shizukuInstalled = ShizukuBridge.isInstalled(ctx),
            shizukuRunning = ShizukuBridge.isRunning(),
            shizukuGranted = ShizukuBridge.isGranted(),
            xiaomiRearAppPresent = xiaomi == XiaomiRearAppState.ACTIVE,
            notificationsAllowed = ctx.getSystemService(NotificationManager::class.java).areNotificationsEnabled(),
            batteryUnrestricted = pm.isIgnoringBatteryOptimizations(ctx.packageName),
            rearDisplayPresent = dm.getDisplay(displayId(ctx)) != null,
            xiaomiRearAppInstalled = xiaomi != XiaomiRearAppState.ABSENT,
        )
    }

    /**
     * Shows Shizuku's permission dialog when Shizuku is running; otherwise opens the Shizuku app
     * (if installed) so the user can start it. Does nothing if Shizuku is not installed.
     */
    fun requestShizukuPermission(activity: Activity) {
        sync(activity)
        if (ShizukuBridge.requestPermission()) return
        activity.packageManager.getLaunchIntentForPackage(ShizukuBridge.SHIZUKU_PACKAGE)?.let {
            runCatching { activity.startActivity(it) }
        }
    }

    /** Turn the pet on: persists the choice and lights the rear panel (explicit user start). */
    fun start(context: Context, config: PetConfig) {
        val ctx = sync(context)
        prefs(ctx).edit().putBoolean(KEY_ON, true).putString(KEY_CONFIG, config.toJson()).apply()
        _running.value = true
        record("start requested")
        PanelService.start(ctx, wake = true)
    }

    fun stop(context: Context) {
        val ctx = sync(context)
        prefs(ctx).edit().putBoolean(KEY_ON, false).apply()
        _running.value = false
        record("stop requested")
        ctx.sendBroadcast(Intent(RearActivity.ACTION_STOP).setPackage(ctx.packageName))
        ctx.stopService(Intent(ctx, PanelService::class.java))
        // If the activity did not finish itself (process frozen, receiver not yet registered),
        // remove its task from the shell side.
        // This also undoes a watchdog relaunch that was already in flight when the stop came:
        // the shell side runs place/ensure/remove one at a time, so the remove queues behind it.
        scope.launch {
            delay(1500)
            if (isOn(ctx)) return@launch
            // Checked again right before the call: binding may have taken a while, and a start
            // in the meantime must not lose its fresh panel.
            ShizukuBridge.call(ctx) { if (isOn(ctx)) "remove: skipped, started again" else it.removePanel() }
                .onSuccess { record(it) }
            if (!isOn(ctx)) ShizukuBridge.unbind() // no need to keep the shell process around
        }
    }

    /** Live update while running; also remembered for the next start / relaunch. */
    fun pushConfig(context: Context, config: PetConfig) {
        val ctx = sync(context)
        prefs(ctx).edit().putString(KEY_CONFIG, config.toJson()).apply()
        if (isOn(ctx)) {
            ctx.sendBroadcast(
                Intent(RearActivity.ACTION_CONFIG).setPackage(ctx.packageName)
                    .putExtra(RearActivity.EXTRA_CONFIG, config.toJson()),
            )
        }
    }

    suspend fun removeXiaomiRearApp(): Result<String> = shell { it.removeXiaomiRearApp() }

    suspend fun restoreXiaomiRearApp(): Result<String> = shell { it.restoreXiaomiRearApp() }

    /** Plain-text report for copy-to-clipboard. Never throws. */
    suspend fun diagnostics(context: Context): String = withContext(Dispatchers.Default) {
        val ctx = sync(context)
        val target = displayId(ctx)
        buildString {
            appendLine("Sprite Pal ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE}) ${if (BuildConfig.DEBUG) "debug" else "release"}")
            appendLine("time: ${Date()}")
            appendLine("device: ${Build.MANUFACTURER} ${Build.MODEL} (${Build.DEVICE}), Android ${Build.VERSION.RELEASE} / SDK ${Build.VERSION.SDK_INT}")
            appendLine("build: ${Build.DISPLAY}  os: ${getprop("ro.mi.os.version.name")} ${getprop("ro.mi.os.version.incremental")}")
            appendLine("pet on: ${isOn(ctx)}  target display: $target")
            appendLine("config: ${lastConfig(ctx).toJson()}")
            appendLine("setup: ${runCatching { status(ctx) }.getOrElse { "error $it" }}")
            appendLine("displays (app view):")
            val dm = ctx.getSystemService(DisplayManager::class.java)
            dm.displays.forEach { d ->
                val g = runCatching { RearGeometry.read(d) }.getOrNull()
                appendLine("  id=${d.displayId} \"${d.name}\" state=${d.state} flags=0x${d.flags.toString(16)} geometry=$g")
            }
            if (dm.getDisplay(target) == null) appendLine("  target display $target NOT visible to the app")
            appendLine("controller/watchdog log:")
            synchronized(log) { log.forEach { appendLine("  $it") } }
            appendLine("shell side:")
            ShizukuBridge.call(ctx) { it.diagnostics() }
                .onSuccess { append(it.prependIndent("  ")) }
                .onFailure { appendLine("  unavailable: ${it.message}") }
        }
    }

    // ---- internal, for PanelService / BootReceiver / tile ------------------------------------

    internal fun isOn(context: Context): Boolean = prefs(context).getBoolean(KEY_ON, false)

    internal fun lastConfig(context: Context): PetConfig = PetConfig.fromJson(prefs(context).getString(KEY_CONFIG, null))

    /** The rear display id: 1, unless a debug build was told otherwise (emulator testing). */
    internal fun displayId(context: Context): Int {
        if (!BuildConfig.DEBUG) return DEFAULT_REAR_DISPLAY
        return prefs(context).getInt(KEY_DEBUG_DISPLAY, DEFAULT_REAR_DISPLAY)
    }

    internal fun setDebugDisplayId(context: Context, id: Int?) {
        if (!BuildConfig.DEBUG) return
        prefs(context).edit().apply { if (id == null) remove(KEY_DEBUG_DISPLAY) else putInt(KEY_DEBUG_DISPLAY, id) }.apply()
    }

    internal fun record(message: String) {
        Log.i(TAG, message)
        synchronized(log) {
            log.addLast("${time.format(Date())} $message")
            while (log.size > 30) log.removeFirst()
        }
    }

    internal fun sync(context: Context): Context {
        val ctx = context.applicationContext ?: context
        if (appContext == null) {
            appContext = ctx
            _running.value = isOn(ctx)
            ShizukuBridge.onAvailable = {
                if (isOn(ctx)) runCatching { PanelService.check(ctx) }
            }
        }
        return ctx
    }

    private suspend fun shell(block: (app.spritepal.IRearService) -> String): Result<String> {
        val ctx = appContext ?: return Result.failure(IllegalStateException("RearController not initialised: call status(context) first"))
        return ShizukuBridge.call(ctx, block)
            .mapCatching { if (it.startsWith("FAILED")) throw IllegalStateException(it) else it }
            .onSuccess { record(it) }
            .onFailure { record("shell call failed: ${it.message}") }
    }

    private fun prefs(context: Context): SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /**
     * Active = installed for this user and not suspended, i.e. able to put itself on screen.
     * MATCH_UNINSTALLED_PACKAGES also finds it after `pm uninstall -k --user 0` (data kept).
     */
    private fun xiaomiRearAppState(context: Context): XiaomiRearAppState {
        val flags = runCatching {
            context.packageManager.getApplicationInfo(
                RearUserService.XIAOMI_REAR_APP,
                PackageManager.ApplicationInfoFlags.of(PackageManager.MATCH_UNINSTALLED_PACKAGES.toLong()),
            ).flags
        }.getOrNull()
        return XiaomiRearAppState.fromFlags(flags)
    }

    private fun getprop(name: String): String = runCatching {
        ProcessBuilder("getprop", name).start().inputStream.bufferedReader().readText().trim()
    }.getOrDefault("").ifEmpty { "-" }
}
