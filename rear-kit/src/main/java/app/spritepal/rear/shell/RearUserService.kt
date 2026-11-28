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
        val before = locate(displayId)
        if (before != null && before.displayId != displayId) {
            run("am", "display", "move-stack", before.rootTaskId.toString(), displayId.toString())
        }
        // Debug-only fault injection to exercise the fallback on stock Android, which (unlike
        // HyperOS) never refuses the direct start: adb shell setprop debug.spritepal.skip_direct 1
        val skipDirect = debuggable && run("getprop", "debug.spritepal.skip_direct").trim() == "1"
        if (!skipDirect) {
            run("am", "start", "--display", displayId.toString(), "-n", component, "--es", RearActivity.EXTRA_CONFIG, config)
        }
        var state = if (skipDirect) panelState(displayId) else waitForUp(displayId)
        var via = "direct"
        if (state.what != Panel.UP) {
            // The direct start did not put the panel on screen. HyperOS refuses a start aimed at
            // the rear while the phone is locked, and says nothing ("rearDisplay check locked:
            // deny" in its own log; `am start` still prints "Starting"). Measured on an 18 Pro:
            // a task left behind by a dead process, or one sitting under Xiaomi's rear launcher,
            // then makes every later start look done while nothing shows. Clear it and start
            // afresh. Locked, that start names no display: it lands on the main display and
            // the task is moved over (measured on the 18 Pro: about half a second there).
            // Unlocked, that half second is the panel flashing up over whatever the owner is
            // doing on the front, and a start aimed at the rear is allowed: so it is aimed.
            val locked = keyguardShowing()
            via = "fallback(${state.what.name.lowercase()} after direct start, ${if (locked) "through the main display" else "afresh"})"
            if (state.what == Panel.COVERED && locked) {
                // Alive under Xiaomi's rear launcher on a locked phone. Nothing raises it now:
                // HyperOS refuses every start of ours aimed at the rear while locked, so
                // clearing the task (as below) only loses the panel until the unlock. Seen on
                // the phone: lock with Xiaomi's rear app active, panel removed, both restarts
                // denied. Leave it where it is; the tick after the unlock raises it.
                return note("place: waiting, task ${state.task?.taskId} is covered while the phone is locked")
            }
            if (state.what == Panel.HUSK || state.what == Panel.COVERED) removeOwnTasks()
            if (locked) {
                run("am", "start", "-n", component, "--es", RearActivity.EXTRA_CONFIG, config)
            } else {
                run("am", "start", "--display", displayId.toString(), "-n", component, "--es", RearActivity.EXTRA_CONFIG, config)
            }
            val started = waitForTask(displayId, anyDisplay = true)
            if (started != null && started.displayId != displayId) {
                run("am", "display", "move-stack", started.rootTaskId.toString(), displayId.toString())
            }
            state = waitForUp(displayId)
        }
        if (wake) wake(displayId)
        val task = state.task
        return note(
            when {
                task == null -> "place: FAILED, no task after $via start"
                task.displayId != displayId -> "place: task ${task.taskId} stuck on display ${task.displayId} ($via)"
                state.what != Panel.UP -> "place: FAILED, task ${task.taskId} is ${state.what.name.lowercase()} on display $displayId ($via)"
                else -> "place: ok task ${task.taskId} on display $displayId via $via" + if (wake) ", woke" else ""
            },
        )
    }

    @Synchronized
    override fun ensureOnRear(displayId: Int, configJson: String?, allowRelaunch: Boolean, guests: Array<String>?): String {
        val stacks = run("am", "stack", "list")
        // An action lent the display to these apps (the camera and its gallery): while only they
        // show there, the panel is left alone whatever state it is in. Checked first, because a
        // relaunch or a move-back would put the panel over them. Our own package never counts.
        val showing = ShellParsers.visiblePackagesOn(stacks, displayId) - pkg
        if (!guests.isNullOrEmpty() && showing.isNotEmpty() && guests.toSet().containsAll(showing)) {
            return GUEST_IN_FRONT // not noted, it would flood the log
        }
        val state = panelState(displayId, stacks)
        val task = state.task
        return when (state.what) {
            Panel.UP -> "ensure: ok" // not noted, it would flood the log
            Panel.GONE, Panel.HUSK -> {
                // A husk (task record, dead process) shows nothing and never will by itself.
                val why = if (state.what == Panel.HUSK) "process gone" else "task gone"
                if (allowRelaunch) "ensure: $why, relaunching -> " + place(displayId, configJson, false)
                else note("ensure: $why, relaunch on cooldown")
            }
            // Something that is not a guest (Xiaomi's rear launcher, say) came up over the panel.
            // Same cooldown as a relaunch, so a system that keeps doing this is not fought every tick.
            Panel.COVERED -> {
                val by = showing.sorted().joinToString().ifEmpty { "?" }
                if (allowRelaunch) "ensure: covered by another app ($by), relaunching -> " + place(displayId, configJson, false)
                else note("ensure: covered by another app ($by), relaunch on cooldown")
            }
            Panel.ELSEWHERE -> {
                run("am", "display", "move-stack", task!!.rootTaskId.toString(), displayId.toString())
                val after = locate(displayId)
                note(
                    "ensure: task ${task.taskId} was on display ${task.displayId}, moved -> " +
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
        val removed = removeOwnTasks()
        return note(if (removed.isEmpty()) "remove: no task" else "remove: removed $removed")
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

    @Synchronized
    override fun startCamera(displayId: Int): String {
        val component = camera()
        val out = run("am", "start", "--display", displayId.toString(), "-f", CameraTarget.START_FLAGS, "-n", component)
        return note(
            if (ShellParsers.amStartFailed(out)) "camera: FAILED to start $component on display $displayId: ${ShellParsers.oneLine(out).take(240)}"
            else "camera: started $component on display $displayId",
        )
    }

    @Synchronized
    override fun closeCamera(): String {
        val camPkg = CameraTarget.packageOf(camera())
        val stacks = run("am", "stack", "list")
        val tasks = ShellParsers.packageTasks(stacks, camPkg).map { it.taskId }
        // Answering Back, the camera only moves its task back: its tasks, the front-screen half
        // included, stay alive and that half would wait on the front screen next time. Remove
        // them, then kill what is left (am kill only touches a process in the background).
        // Found by Magic Rear (MIT), which does the same.
        val roots = ShellParsers.rootTasksOnlyOf(stacks, camPkg)
        roots.forEach { run("am", "stack", "remove", it.toString()) }
        run("am", "kill", camPkg)
        val left = ShellParsers.packageTasks(run("am", "stack", "list"), camPkg).map { it.taskId }
        return note(
            "camera: closed $camPkg, tasks $tasks, removed roots $roots, killed" +
                if (left.isEmpty()) "" else "; still there: $left",
        )
    }

    /** The camera component: fixed, unless a debug build names a stand-in (see CameraTarget). */
    private fun camera(): String =
        CameraTarget.component(if (debuggable) run("getprop", CameraTarget.DEBUG_PROPERTY) else null)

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

    /** What the panel is really doing, which is more than "a task exists". */
    private enum class Panel {
        /** On the display, its process alive, nothing else showing over it. */
        UP,
        /** A task record whose process is gone: looks placed, shows nothing. */
        HUSK,
        /** Alive on the display but hidden under another app's visible task. */
        COVERED,
        /** Alive, on another display. */
        ELSEWHERE,
        GONE,
    }

    private class PanelState(val what: Panel, val task: ShellParsers.TaskLocation?)

    private fun panelState(displayId: Int, stacks: String = run("am", "stack", "list")): PanelState {
        val task = ShellParsers.pickTask(ShellParsers.findTasks(stacks, pkg, cls), displayId)
        val what = when {
            task == null -> Panel.GONE
            run("pidof", "$pkg$REAR_PROCESS_SUFFIX").trim().isEmpty() -> Panel.HUSK
            task.displayId != displayId -> Panel.ELSEWHERE
            ShellParsers.coveredOn(stacks, pkg, cls, displayId) -> Panel.COVERED
            else -> Panel.UP
        }
        return PanelState(what, task)
    }

    private fun waitForUp(displayId: Int): PanelState {
        var last = PanelState(Panel.GONE, null)
        repeat(10) {
            Thread.sleep(300)
            last = panelState(displayId)
            if (last.what == Panel.UP) return last
        }
        return last
    }

    private fun keyguardShowing(): Boolean = run("dumpsys", "window").contains("isKeyguardShowing=true")

    private fun removeOwnTasks(): List<Int> {
        val tasks = ShellParsers.findTasks(run("am", "stack", "list"), pkg, cls)
        tasks.map { it.rootTaskId }.distinct().forEach { run("am", "stack", "remove", it.toString()) }
        return tasks.map { it.taskId }
    }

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
        /** What ensureOnRear says while only the apps the display is lent to show there. */
        const val GUEST_IN_FRONT = "ensure: guest in front, lent"
        /** The rear activity's process, as its manifest entry names it (android:process=":rear"). */
        private const val REAR_PROCESS_SUFFIX = ":rear"
    }
}
