package app.spritepal.rear.service

import android.content.Context
import android.hardware.display.DisplayManager
import android.os.Build
import app.spritepal.rear.RearController
import app.spritepal.rear.RearGeometry
import app.spritepal.rear.RearKit
import app.spritepal.rear.shell.ShizukuBridge
import java.util.Date

/** The plain-text report behind the Diagnostics screen's Copy button. */
internal object Diagnostics {

    /** Blocking (shell calls, getprop): call off the main thread. Never throws. */
    suspend fun report(context: Context): String {
        val target = PanelState.displayId(context)
        return buildString {
            appendLine(appLine(context))
            appendLine("time: ${Date()}")
            appendLine("device: ${Build.MANUFACTURER} ${Build.MODEL} (${Build.DEVICE}), Android ${Build.VERSION.RELEASE} / SDK ${Build.VERSION.SDK_INT}")
            appendLine("build: ${Build.DISPLAY}  os: ${getprop("ro.mi.os.version.name")} ${getprop("ro.mi.os.version.incremental")}")
            appendLine("panel on: ${PanelState.isOn(context)}  target display: $target")
            appendLine("pages: ${RearKit.registry.pages.map { it.id }}  actions: ${RearKit.registry.actions.map { it.id }}")
            appendLine("config: ${PanelState.savedConfig(context).toJson()}")
            appendLine("setup: ${runCatching { RearController.status(context) }.getOrElse { "error $it" }}")
            appendLine(app.spritepal.rear.signals.SignalHub.describe())
            appendLine("displays (app view):")
            val dm = context.getSystemService(DisplayManager::class.java)
            dm.displays.forEach { d ->
                val g = runCatching { RearGeometry.read(d) }.getOrNull()
                appendLine("  id=${d.displayId} \"${d.name}\" state=${d.state} flags=0x${d.flags.toString(16)} geometry=$g")
            }
            if (dm.getDisplay(target) == null) appendLine("  target display $target NOT visible to the app")
            appendLine("controller/watchdog log:")
            RearLog.snapshot().forEach { appendLine("  $it") }
            appendLine("shell side:")
            ShizukuBridge.call(context) { it.diagnostics() }
                .onSuccess { append(it.prependIndent("  ")) }
                .onFailure { appendLine("  unavailable: ${it.message}") }
        }
    }

    /** "Sprite Pal 0.1.0 (1) debug". */
    private fun appLine(context: Context): String {
        val pm = context.packageManager
        val label = context.applicationInfo.loadLabel(pm)
        val info = runCatching { pm.getPackageInfo(context.packageName, 0) }.getOrNull()
        val build = if (PanelState.isDebuggable(context)) "debug" else "release"
        return "$label ${info?.versionName} (${info?.longVersionCode}) $build"
    }

    private fun getprop(name: String): String = runCatching {
        ProcessBuilder("getprop", name).start().inputStream.bufferedReader().readText().trim()
    }.getOrDefault("").ifEmpty { "-" }
}
