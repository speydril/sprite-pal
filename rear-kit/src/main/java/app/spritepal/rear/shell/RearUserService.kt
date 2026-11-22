package app.spritepal.rear.shell

import android.content.Context
import android.content.pm.ApplicationInfo
import android.os.Build
import android.os.Process
import android.util.Log
import app.spritepal.rear.RearActivity
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.ArrayDeque
import java.util.Date
import java.util.Locale
import kotlin.system.exitProcess

/**
 * Runs inside a Shizuku-spawned process as the shell user (uid 2000), which is allowed to start
 * activities on other displays, move tasks between displays and wake a single display.
 *
 * Shizuku hands the constructor a Context for this app's package (supported since Shizuku 13);
 * that is where the package name comes from, since a library has no application id of its own.
 *
 * Commands are executed as argv lists (see [ArgvRunner]). The launch sequence follows what Magic
 * Rear (MIT, gitlab.com/896kb/ai-usage-companion) found to work on HyperOS.
 */
class RearUserService(context: Context) : IRearService.Stub() {

    private val pkg = context.packageName
    private val debuggable = context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0
    private val cls = RearActivity::class.java.name
    private val component = "$pkg/$cls"
    private val recent = ArrayDeque<String>()
    private val clock = SimpleDateFormat("HH:mm:ss", Locale.US)

    override fun destroy() {
        exitProcess(0)
    }

    @Synchronized
    override fun place(displayId: Int, configJson: String?, wake: Boolean): String {
        val config = sanitize(configJson)
        val existing = locate(displayId)
        if (existing != null && existing.displayId != displayId) {
            run("am", "display", "move-stack", existing.rootTaskId.toString(), displayId.toString())
        }
        // Debug-only fault injection to exercise the fallback on stock Android, which (unlike
        // HyperOS) never refuses the direct start: adb shell setprop debug.spritepal.skip_direct 1
        val skipDirect = debuggable && run("getprop", "debug.spritepal.skip_direct").trim() == "1"
        val direct = if (skipDirect) "Error: direct start skipped (debug.spritepal.skip_direct)" else run(
            "am", "start", "--display", displayId.toString(), "-n", component,
            "--es", RearActivity.EXTRA_CONFIG, config,
        )
        var where = if (skipDirect) locate(displayId) else waitForTask(displayId)
        var via = "direct"
        if (where?.displayId != displayId) {
            // HyperOS aborts a start aimed at the rear while the keyguard is up (and sometimes
            // otherwise). Start on the main display, then move the task over.
            if (where == null) {
                run("am", "start", "-n", component, "--es", RearActivity.EXTRA_CONFIG, config)
                where = waitForTask(displayId, anyDisplay = true)
            }
            if (where != null && where.displayId != displayId) {
                run("am", "display", "move-stack", where.rootTaskId.toString(), displayId.toString())
                where = waitForTask(displayId)
            }
            via = if (ShellParsers.amStartFailed(direct)) "fallback(direct refused)" else "fallback"
        }
        if (wake) wake(displayId)
        return note(
            when {
                where == null -> "place: FAILED, no task after $via start"
                where.displayId != displayId -> "place: task ${where.taskId} stuck on display ${where.displayId} ($via)"
                else -> "place: ok task ${where.taskId} on display $displayId via $via" + if (wake) ", woke" else ""
            },
        )
    }

    @Synchronized
    override fun ensureOnRear(displayId: Int, configJson: String?, allowRelaunch: Boolean, recoverCovered: Boolean): String {
        val stacks = run("am", "stack", "list")
        val where = ShellParsers.pickTask(ShellParsers.findTasks(stacks, pkg, cls), displayId)
        return when {
            where == null && allowRelaunch -> "ensure: task gone, relaunching -> " + place(displayId, configJson, false)
            where == null -> note("ensure: task gone, relaunch on cooldown")
            where.displayId == displayId && ShellParsers.coveredOn(stacks, pkg, cls, displayId) -> when {
                // An action handed the display to another app (a camera, say): leave it there.
                !recoverCovered -> COVERED_LENT // not noted, it would flood the log
                // Something else (Xiaomi's rear launcher) came up over the panel. Starting the
                // activity again brings its task back to the front. Same cooldown as a relaunch,
                // so a system that keeps doing this is not fought every tick.
                allowRelaunch -> "ensure: covered by another app, relaunching -> " + place(displayId, configJson, false)
                else -> note("ensure: covered by another app, relaunch on cooldown")
            }
            where.displayId == displayId -> "ensure: ok" // not noted, it would flood the log
            else -> {
                run("am", "display", "move-stack", where.rootTaskId.toString(), displayId.toString())
                val after = locate(displayId)
                note(
                    "ensure: task ${where.taskId} was on display ${where.displayId}, moved -> " +
                        if (after?.displayId == displayId) "ok" else "still on ${after?.displayId}",
                )
            }
        }
    }

    override fun wake(displayId: Int): String {
        // Only this display. Never KEYCODE_SLEEP with -d: on HyperOS it sleeps the front too.
        run("input", "-d", displayId.toString(), "keyevent", "KEYCODE_WAKEUP")
        return note("wake: display $displayId")
    }

    @Synchronized
    override fun removePanel(): String {
        val tasks = ShellParsers.findTasks(run("am", "stack", "list"), pkg, cls)
        if (tasks.isEmpty()) return note("remove: no task")
        tasks.map { it.rootTaskId }.distinct().forEach { run("am", "stack", "remove", it.toString()) }
        return note("remove: removed ${tasks.map { it.taskId }}")
    }

    override fun removeXiaomiRearApp(): String {
        val out = run("pm", "uninstall", "-k", "--user", "0", XIAOMI_REAR_APP).trim()
        if (out.contains("Success")) return note("ok: remove $XIAOMI_REAR_APP: ${out.take(120)}")
        // HyperOS on Android 17 refuses that from shell ("only root can delete system app for a
        // particular user"), and refuses `pm disable-user` too. Suspending is still allowed, and
        // a suspended app cannot bring its launcher up; what is already running is stopped.
        // (Found by Magic Rear, MIT.) restoreXiaomiRearApp lifts the suspension.
        val suspended = run("pm", "suspend", "--user", "0", XIAOMI_REAR_APP).trim()
        if (!suspended.contains("suspended state: true")) {
            return note("FAILED: remove $XIAOMI_REAR_APP: ${out.take(120)}; suspend: ${suspended.take(120)}")
        }
        run("am", "force-stop", XIAOMI_REAR_APP)
        return note("ok: suspended $XIAOMI_REAR_APP (uninstall refused: ${out.take(80)})")
    }

    override fun restoreXiaomiRearApp(): String {
        val out = run("pm", "install-existing", "--user", "0", XIAOMI_REAR_APP).trim()
        // Installed is not the same as allowed to run: lift a suspension as well.
        val lifted = run("pm", "unsuspend", "--user", "0", XIAOMI_REAR_APP).trim()
        // Success prints "Package <pkg> installed for user: 0" / "... new suspended state: false".
        val ok = out.contains("installed for user") || lifted.contains("suspended state: false")
        return note("${if (ok) "ok" else "FAILED"}: restore $XIAOMI_REAR_APP: ${out.take(100)}; unsuspend: ${lifted.take(100)}")
    }

    override fun diagnostics(): String = buildString {
        appendLine("shell uid=${Process.myUid()} pid=${Process.myPid()}")
        val stacks = run("am", "stack", "list")
        appendLine("our tasks: " + ShellParsers.findTasks(stacks, pkg, cls).ifEmpty { "none" })
        appendLine("root tasks:")
        stacks.lineSequence().filter { it.trimStart().startsWith("RootTask") || it.trimStart().startsWith("Stack") }
            .forEach { appendLine("  " + it.trim()) }
        appendLine("displays (dumpsys display):")
        ShellParsers.parseDisplays(run("dumpsys", "display")).forEach { appendLine("  $it") }
        if (Build.MANUFACTURER.equals("Xiaomi", ignoreCase = true)) {
            // Read only: the format of HyperOS's background-freezer allow-list, for the day an
            // explicit "keep running" step is added.
            appendLine("$MILLET_KEY: " + run("settings", "get", "system", MILLET_KEY).trim().take(400))
            appendLine("$XIAOMI_REAR_APP: " + run("pm", "list", "packages", "--user", "0", XIAOMI_REAR_APP).trim().ifEmpty { "not installed for user 0" })
        }
        appendLine("recent shell results:")
        synchronized(recent) { recent.forEach { appendLine("  $it") } }
    }

    // ---------------------------------------------------------------------------------------

    private fun run(vararg argv: String): String = ArgvRunner.run(*argv)

    private fun locate(preferDisplay: Int): ShellParsers.TaskLocation? =
        ShellParsers.pickTask(ShellParsers.findTasks(run("am", "stack", "list"), pkg, cls), preferDisplay)

    private fun waitForTask(displayId: Int, anyDisplay: Boolean = false): ShellParsers.TaskLocation? {
        var last: ShellParsers.TaskLocation? = null
        repeat(10) {
            Thread.sleep(300)
            last = locate(displayId)
            if (last != null && (anyDisplay || last?.displayId == displayId)) return last
        }
        return last
    }

    /** Only well-formed JSON objects go into the launch extra; anything else becomes "{}". */
    private fun sanitize(json: String?): String = try {
        JSONObject(json ?: "{}").toString()
    } catch (_: Exception) {
        "{}"
    }

    private fun note(s: String): String {
        Log.i(TAG, s)
        synchronized(recent) {
            recent.addLast("${clock.format(Date())} $s")
            while (recent.size > 20) recent.removeFirst()
        }
        return s
    }

    companion object {
        private const val TAG = "SpritePal/Shell"
        const val XIAOMI_REAR_APP = "com.xiaomi.subscreencenter"
        private const val MILLET_KEY = "MILLET_NO_RESTRICT_APP"
        /** What ensureOnRear says when the panel is covered on a lent display. */
        const val COVERED_LENT = "ensure: covered, lent"
    }
}
