package app.spritepal.rear.shell

/**
 * Pure parsing of shell command output and shell quoting. No Android dependencies, so it is
 * unit-tested against captured text (see ShellParsersTest).
 */
object ShellParsers {

    /** One task of ours as seen by `am stack list`. [rootTaskId] is what `move-stack` takes. */
    data class TaskLocation(val taskId: Int, val rootTaskId: Int, val displayId: Int)

    data class DisplayEntry(
        val id: Int,
        val name: String,
        val widthPx: Int,
        val heightPx: Int,
        val densityDpi: Int?,
        val state: String?,
    )

    // "RootTask id=71 bounds=[0,0][904,572] displayId=2 userId=0"
    // Older releases print "Stack id=..." instead of "RootTask id=...".
    private val ROOT_HEADER = Regex("""^\s*(?:RootTask|Stack)\s+id=(\d+)\b.*?\bdisplayId=(\d+)""")

    // "  taskId=71: com.android.settings/com.android.settings.Settings bounds=... topActivity=ComponentInfo{pkg/cls}"
    private val TASK_LINE = Regex("""^\s*taskId=(\d+):\s+(\S+)(.*)$""")
    private val TOP_ACTIVITY = Regex("""topActivity=ComponentInfo\{([^}]+)\}""")

    /**
     * All tasks in `am stack list` output whose base or top activity is [pkg]/[cls].
     * Matches the short form ("pkg/.Cls") as well as the fully qualified one.
     */
    fun findTasks(stackList: String, pkg: String, cls: String): List<TaskLocation> {
        val wanted = componentForms(pkg, cls)
        val out = mutableListOf<TaskLocation>()
        var rootId = -1
        var displayId = -1
        for (line in stackList.lineSequence()) {
            val header = ROOT_HEADER.find(line)
            if (header != null) {
                rootId = header.groupValues[1].toInt()
                displayId = header.groupValues[2].toInt()
                continue
            }
            val t = TASK_LINE.find(line) ?: continue
            if (displayId < 0) continue
            val base = t.groupValues[2]
            val top = TOP_ACTIVITY.find(t.groupValues[3])?.groupValues?.get(1)
            if (base in wanted || top in wanted) {
                out += TaskLocation(t.groupValues[1].toInt(), rootId, displayId)
            }
        }
        return out
    }

    private val VISIBLE = Regex("""\bvisible=(true|false)\b""")

    /**
     * True when our task sits on [displayId] but is not what is showing there: it is not visible
     * while some other app's task on that display is. (HyperOS brings Xiaomi's rear launcher up
     * over third-party panels, on a lock among other times.) A display where nothing is visible
     * is simply off, and is not "covered".
     */
    fun coveredOn(stackList: String, pkg: String, cls: String, displayId: Int): Boolean {
        val wanted = componentForms(pkg, cls)
        var onDisplay = false
        var oursHidden = false
        var otherVisible = false
        for (line in stackList.lineSequence()) {
            val header = ROOT_HEADER.find(line)
            if (header != null) {
                onDisplay = header.groupValues[2].toInt() == displayId
                continue
            }
            if (!onDisplay) continue
            val t = TASK_LINE.find(line) ?: continue
            val visible = VISIBLE.find(t.groupValues[3])?.groupValues?.get(1) ?: continue
            val top = TOP_ACTIVITY.find(t.groupValues[3])?.groupValues?.get(1)
            val ours = t.groupValues[2] in wanted || top in wanted
            if (ours && visible == "false") oursHidden = true
            if (!ours && visible == "true") otherVisible = true
        }
        return oursHidden && otherVisible
    }

    /** Any task line of `am stack list`, whoever it belongs to. Packages are null for "unknown". */
    data class TaskEntry(
        val taskId: Int,
        val rootTaskId: Int,
        val displayId: Int,
        val basePackage: String?,
        val topPackage: String?,
        val visible: Boolean?,
    ) {
        /** What the task shows: its top activity's app, else its base activity's. */
        val shownPackage: String? get() = topPackage ?: basePackage

        fun belongsTo(pkg: String): Boolean = basePackage == pkg || topPackage == pkg
    }

    /** Every task line in `am stack list` output that sits under a root-task header. */
    fun parseTasks(stackList: String): List<TaskEntry> {
        val out = mutableListOf<TaskEntry>()
        var rootId = -1
        var displayId = -1
        for (line in stackList.lineSequence()) {
            val header = ROOT_HEADER.find(line)
            if (header != null) {
                rootId = header.groupValues[1].toInt()
                displayId = header.groupValues[2].toInt()
                continue
            }
            val t = TASK_LINE.find(line) ?: continue
            if (displayId < 0) continue
            val rest = t.groupValues[3]
            out += TaskEntry(
                taskId = t.groupValues[1].toInt(),
                rootTaskId = rootId,
                displayId = displayId,
                basePackage = packageOfComponent(t.groupValues[2]),
                topPackage = TOP_ACTIVITY.find(rest)?.groupValues?.get(1)?.let(::packageOfComponent),
                visible = VISIBLE.find(rest)?.groupValues?.get(1)?.toBooleanStrict(),
            )
        }
        return out
    }

    /** The apps whose tasks are visible on [displayId] right now (what the user sees there). */
    fun visiblePackagesOn(stackList: String, displayId: Int): Set<String> =
        parseTasks(stackList).filter { it.displayId == displayId && it.visible == true }.mapNotNull { it.shownPackage }.toSet()

    /** Every task of [pkg] (base or top activity), on any display. */
    fun packageTasks(stackList: String, pkg: String): List<TaskEntry> = parseTasks(stackList).filter { it.belongsTo(pkg) }

    /**
     * The root tasks that hold tasks of [pkg] and nothing else, so `am stack remove` on them
     * takes nothing of another app's with it (a split-screen root, say, is left alone).
     */
    fun rootTasksOnlyOf(stackList: String, pkg: String): List<Int> =
        parseTasks(stackList).groupBy { it.rootTaskId }
            .filterValues { tasks -> tasks.all { it.belongsTo(pkg) } }
            .keys.toList()

    private fun packageOfComponent(component: String): String? =
        component.substringBefore('/', "").takeIf { it.isNotEmpty() }

    /** The task to act on: one already on [preferDisplay] if there is one, else the first. */
    fun pickTask(tasks: List<TaskLocation>, preferDisplay: Int): TaskLocation? =
        tasks.firstOrNull { it.displayId == preferDisplay } ?: tasks.firstOrNull()

    private fun componentForms(pkg: String, cls: String): Set<String> {
        val full = "$pkg/$cls"
        val short = if (cls.startsWith("$pkg.")) "$pkg/${cls.removePrefix(pkg)}" else full
        return setOf(full, short)
    }

    // DisplayInfo{"Overlay #1", displayId 2, ... real 904 x 572, ... state ON, ... density 450 (450.0 x 450.0) dpi
    private val DISPLAY_INFO = Regex("""DisplayInfo\{"([^"]*)", displayId (\d+),(.*)""")
    private val REAL = Regex("""\breal (\d+) x (\d+)""")
    private val STATE = Regex("""\bstate ([A-Z_]+)""")
    private val DENSITY = Regex("""\bdensity (\d+) \(""")

    /**
     * Logical displays from `dumpsys display` (mBaseDisplayInfo / mOverrideDisplayInfo lines) or
     * `cmd display get-displays`. One entry per id; the last line seen for an id wins, which in
     * dumpsys is the override info (what apps actually see).
     */
    fun parseDisplays(dump: String): List<DisplayEntry> {
        val byId = LinkedHashMap<Int, DisplayEntry>()
        for (line in dump.lineSequence()) {
            val m = DISPLAY_INFO.find(line) ?: continue
            val rest = m.groupValues[3]
            val real = REAL.find(rest) ?: continue
            val id = m.groupValues[2].toInt()
            byId[id] = DisplayEntry(
                id = id,
                name = m.groupValues[1],
                widthPx = real.groupValues[1].toInt(),
                heightPx = real.groupValues[2].toInt(),
                densityDpi = DENSITY.find(rest)?.groupValues?.get(1)?.toInt(),
                state = STATE.find(rest)?.groupValues?.get(1),
            )
        }
        return byId.values.toList()
    }

    /**
     * True when `am start` output says the launch did not happen. "Warning: Activity not
     * started, its current task has been brought to the front" counts as success (an existing
     * singleTask instance received the intent).
     */
    fun amStartFailed(output: String): Boolean =
        output.lineSequence().any { it.trimStart().startsWith("Error") } ||
            output.contains("Exception")

    /**
     * Command output folded onto one line for the log: blank lines, the "Starting: Intent ..."
     * echo and stack frames dropped, the rest joined with " | ".
     */
    fun oneLine(output: String): String = output.lineSequence().map { it.trim() }
        .filter { it.isNotEmpty() && !it.startsWith("Starting:") && !it.startsWith("at ") }
        .joinToString(" | ")

    /** POSIX single-quote [arg] for display/copy-paste ("it's" -> 'it'\''s'). */
    fun shellQuote(arg: String): String {
        if (arg.isNotEmpty() && arg.all { it in 'a'..'z' || it in 'A'..'Z' || it in '0'..'9' || it in SAFE }) return arg
        return "'" + arg.replace("'", "'\\''") + "'"
    }

    fun commandLine(argv: List<String>): String = argv.joinToString(" ") { shellQuote(it) }

    private const val SAFE = "@%+=:,./_-"
}
