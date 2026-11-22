package app.spritepal.rear.shell

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ShellParsersTest {
    private val pkg = "app.spritepal"
    private val cls = "app.spritepal.rear.RearActivity"

    @Test fun findsOurTaskOnRear() {
        val tasks = ShellParsers.findTasks(Fixtures.STACK_ON_REAR, pkg, cls)
        assertEquals(listOf(ShellParsers.TaskLocation(taskId = 72, rootTaskId = 72, displayId = 2)), tasks)
    }

    @Test fun findsOurTaskAfterHoistToFront() {
        val tasks = ShellParsers.findTasks(Fixtures.STACK_ON_FRONT, pkg, cls)
        assertEquals(listOf(ShellParsers.TaskLocation(72, 72, 0)), tasks)
    }

    @Test fun ignoresOtherApps() {
        assertTrue(ShellParsers.findTasks(Fixtures.STACK_ON_REAR, "com.android.settings", "com.android.settings.Settings").isEmpty())
        // The launcher is there, on display 0.
        val launcher = ShellParsers.findTasks(
            Fixtures.STACK_ON_REAR,
            "com.google.android.apps.nexuslauncher",
            "com.google.android.apps.nexuslauncher.NexusLauncherActivity",
        )
        assertEquals(listOf(ShellParsers.TaskLocation(2, 1, 0)), launcher)
    }

    @Test fun packagePrefixDoesNotMatchLongerPackage() {
        val text = """
            RootTask id=9 bounds=[0,0][904,572] displayId=1 userId=0
              taskId=9: app.spritepal.evil/app.spritepal.rear.RearActivity bounds=[0,0][904,572] userId=0 visible=true topActivity=ComponentInfo{app.spritepal.evil/app.spritepal.rear.RearActivity}
        """.trimIndent()
        assertTrue(ShellParsers.findTasks(text, pkg, cls).isEmpty())
    }

    @Test fun matchesShortComponentFormAndLegacyStackHeader() {
        // Synthetic: older releases print "Stack id=" and short component names.
        val text = """
            Stack id=5 bounds=[0,0][904,572] displayId=1 type=standard mode=fullscreen
              taskId=31: app.spritepal/.rear.RearActivity bounds=[0,0][904,572] userId=0 visible=true
        """.trimIndent()
        assertEquals(listOf(ShellParsers.TaskLocation(31, 5, 1)), ShellParsers.findTasks(text, pkg, cls))
    }

    @Test fun matchesByTopActivityWhenBaseDiffers() {
        val text = """
            RootTask id=12 bounds=[0,0][1080,2400] displayId=0 userId=0
              taskId=12: app.spritepal/app.spritepal.ui.MainActivity bounds=[0,0][1080,2400] userId=0 visible=true topActivity=ComponentInfo{app.spritepal/app.spritepal.rear.RearActivity}
        """.trimIndent()
        assertEquals(listOf(ShellParsers.TaskLocation(12, 12, 0)), ShellParsers.findTasks(text, pkg, cls))
    }

    @Test fun emptyAndGarbageInput() {
        assertTrue(ShellParsers.findTasks("", pkg, cls).isEmpty())
        assertTrue(ShellParsers.findTasks("Error: unknown command 'stack'", pkg, cls).isEmpty())
        // A task line before any header has no display and is ignored.
        assertTrue(ShellParsers.findTasks("  taskId=3: app.spritepal/.rear.RearActivity", pkg, cls).isEmpty())
    }

    @Test fun pickTaskPrefersTargetDisplay() {
        val a = ShellParsers.TaskLocation(1, 1, 0)
        val b = ShellParsers.TaskLocation(2, 2, 1)
        assertEquals(b, ShellParsers.pickTask(listOf(a, b), 1))
        assertEquals(a, ShellParsers.pickTask(listOf(a, b), 5))
        assertNull(ShellParsers.pickTask(emptyList(), 1))
    }

    @Test fun parsesDisplaysFromDumpsys() {
        val displays = ShellParsers.parseDisplays(Fixtures.DUMPSYS_DISPLAY_LOGICAL)
        assertEquals(listOf(0, 2), displays.map { it.id })
        val rear = displays.single { it.id == 2 }
        assertEquals("Overlay #1", rear.name)
        assertEquals(904, rear.widthPx)
        assertEquals(572, rear.heightPx)
        assertEquals(450, rear.densityDpi)
        assertEquals("ON", rear.state)
        assertEquals(1080 to 2400, displays[0].widthPx to displays[0].heightPx)
    }

    @Test fun parsesDisplaysFromGetDisplays() {
        val displays = ShellParsers.parseDisplays(Fixtures.GET_DISPLAYS)
        assertEquals(listOf(0, 2), displays.map { it.id })
        assertEquals(420, displays[0].densityDpi)
    }

    @Test fun amStartResult() {
        assertFalse(ShellParsers.amStartFailed("Starting: Intent { cmp=app.spritepal/.rear.RearActivity (has extras) }"))
        assertFalse(
            ShellParsers.amStartFailed(
                "Starting: Intent { cmp=app.spritepal/.rear.RearActivity }\n" +
                    "Warning: Activity not started, its current task has been brought to the front",
            ),
        )
        // Captured on the emulator before the app was installed.
        assertTrue(
            ShellParsers.amStartFailed(
                "Starting: Intent { cmp=app.spritepal/.rear.RearActivity (has extras) }\nError type 3\n" +
                    "Error: Activity class {app.spritepal/app.spritepal.rear.RearActivity} does not exist.",
            ),
        )
        assertTrue(ShellParsers.amStartFailed("java.lang.SecurityException: Permission Denial: starting Intent"))
    }

    @Test fun shellQuote() {
        assertEquals("am", ShellParsers.shellQuote("am"))
        assertEquals("app.spritepal/app.spritepal.rear.RearActivity", ShellParsers.shellQuote("app.spritepal/app.spritepal.rear.RearActivity"))
        assertEquals("''", ShellParsers.shellQuote(""))
        assertEquals("'a b'", ShellParsers.shellQuote("a b"))
        assertEquals("'it'\\''s'", ShellParsers.shellQuote("it's"))
        assertEquals("'\$(reboot)'", ShellParsers.shellQuote("\$(reboot)"))
        assertEquals("'; rm -rf /'", ShellParsers.shellQuote("; rm -rf /"))
        assertEquals("'{\"spriteId\":\"0025\",\"shiny\":false}'", ShellParsers.shellQuote("{\"spriteId\":\"0025\",\"shiny\":false}"))
        assertEquals("'naïve'", ShellParsers.shellQuote("naïve")) // non-ASCII is always quoted
    }

    @Test fun shellQuoteRoundTripsThroughPosixRules() {
        val nasty = listOf("", "x", "a'b", "''", "\"", "\\", "\$HOME", "`id`", "a\nb", "{\"k\":\"it's\"}")
        for (s in nasty) assertEquals(s, posixUnquoteSingle(ShellParsers.shellQuote(s)))
    }

    @Test fun commandLine() {
        assertEquals(
            "am start --display 1 -n app.spritepal/app.spritepal.rear.RearActivity --es config '{\"a\":1}'",
            ShellParsers.commandLine(
                listOf("am", "start", "--display", "1", "-n", "app.spritepal/app.spritepal.rear.RearActivity", "--es", "config", "{\"a\":1}"),
            ),
        )
    }

    /** Minimal POSIX word parser for words made of unquoted safe chars and '...' segments. */
    private fun posixUnquoteSingle(word: String): String {
        val out = StringBuilder()
        var i = 0
        while (i < word.length) {
            val c = word[i]
            when {
                c == '\'' -> {
                    val end = word.indexOf('\'', i + 1)
                    require(end > i) { "unterminated quote in $word" }
                    out.append(word, i + 1, end)
                    i = end + 1
                }
                c == '\\' -> {
                    out.append(word[i + 1])
                    i += 2
                }
                else -> {
                    require(c.isLetterOrDigit() || c in "@%+=:,./_-") { "unsafe unquoted char '$c' in $word" }
                    out.append(c)
                    i++
                }
            }
        }
        return out.toString()
    }

    // Captured on a Xiaomi 18 Pro (HyperOS, Android 17) right after locking the phone.
    private val coveredOnPhone = """
        RootTask id=4 bounds=[0,0][912,596] displayId=1 userId=0
          taskId=4: com.xiaomi.subscreencenter/com.xiaomi.subscreencenter.SubScreenLauncher bounds=[0,0][912,596] userId=0 visible=true topActivity=ComponentInfo{com.xiaomi.subscreencenter/com.xiaomi.subscreencenter.SubScreenLauncher}
        RootTask id=976 bounds=[0,0][912,596] displayId=1 userId=0
          taskId=976: app.spritepal/app.spritepal.rear.RearActivity bounds=[0,0][912,596] userId=0 visible=false topActivity=ComponentInfo{app.spritepal/app.spritepal.rear.RearActivity}
        RootTask id=969 bounds=[0,0][1120,2436] displayId=0 userId=0
          taskId=969: app.spritepal/app.spritepal.ui.MainActivity bounds=[0,0][1120,2436] userId=0 visible=true topActivity=ComponentInfo{app.spritepal/app.spritepal.ui.MainActivity}
    """.trimIndent()

    @Test
    fun `panel hidden behind another app on the rear display is covered`() {
        assertTrue(ShellParsers.coveredOn(coveredOnPhone, "app.spritepal", "app.spritepal.rear.RearActivity", 1))
    }

    @Test
    fun `visible panel is not covered`() {
        val text = coveredOnPhone.replace("RearActivity bounds=[0,0][912,596] userId=0 visible=false", "RearActivity bounds=[0,0][912,596] userId=0 visible=true")
            .replace("SubScreenLauncher bounds=[0,0][912,596] userId=0 visible=true", "SubScreenLauncher bounds=[0,0][912,596] userId=0 visible=false")
        assertFalse(ShellParsers.coveredOn(text, "app.spritepal", "app.spritepal.rear.RearActivity", 1))
    }

    @Test
    fun `dark display where nothing is visible is not covered`() {
        val text = coveredOnPhone.replace("SubScreenLauncher bounds=[0,0][912,596] userId=0 visible=true", "SubScreenLauncher bounds=[0,0][912,596] userId=0 visible=false")
        assertFalse(ShellParsers.coveredOn(text, "app.spritepal", "app.spritepal.rear.RearActivity", 1))
    }

    @Test
    fun `visible apps on another display do not count as covering`() {
        assertFalse(ShellParsers.coveredOn(coveredOnPhone, "app.spritepal", "app.spritepal.rear.RearActivity", 2))
    }

    // ------------------------------------------------------------------ the camera's tasks

    private val standIn = "com.android.settings"

    @Test
    fun `what shows on the rear display while the guest is in front is the guest only`() {
        assertEquals(setOf(standIn), ShellParsers.visiblePackagesOn(Fixtures.STACK_GUEST_IN_FRONT, 2))
        // And the panel counts as covered there, which is why the shell checks guests first.
        assertTrue(ShellParsers.coveredOn(Fixtures.STACK_GUEST_IN_FRONT, pkg, cls, 2))
        // The front screen shows our settings screen, not the guest.
        assertEquals(setOf(pkg), ShellParsers.visiblePackagesOn(Fixtures.STACK_GUEST_IN_FRONT, 0))
    }

    @Test
    fun `a guest moved back no longer shows, but its task is still there to remove`() {
        assertEquals(setOf(pkg), ShellParsers.visiblePackagesOn(Fixtures.STACK_GUEST_MOVED_BACK, 2))
        assertFalse(ShellParsers.coveredOn(Fixtures.STACK_GUEST_MOVED_BACK, pkg, cls, 2))
        val left = ShellParsers.packageTasks(Fixtures.STACK_GUEST_MOVED_BACK, standIn)
        assertEquals(listOf(134), left.map { it.taskId })
        assertEquals(listOf(134), ShellParsers.rootTasksOnlyOf(Fixtures.STACK_GUEST_MOVED_BACK, standIn))
    }

    @Test
    fun `another app over the lent display is not a guest`() {
        assertEquals(setOf("com.google.android.deskclock"), ShellParsers.visiblePackagesOn(Fixtures.STACK_FOREIGN_OVER_GUEST, 2))
        assertTrue(ShellParsers.coveredOn(Fixtures.STACK_FOREIGN_OVER_GUEST, pkg, cls, 2))
    }

    @Test
    fun `task lines are read whoever owns them, unknown ones included`() {
        val tasks = ShellParsers.parseTasks(Fixtures.STACK_FOREIGN_OVER_GUEST)
        assertEquals(listOf(136, 135, 132, 131, 2, 4, 5), tasks.map { it.taskId })
        val clock = tasks.first()
        assertEquals(ShellParsers.TaskEntry(136, 136, 2, "com.google.android.deskclock", "com.google.android.deskclock", true), clock)
        val unknown = tasks.single { it.taskId == 4 }
        assertEquals(ShellParsers.TaskEntry(4, 3, 0, null, null, false), unknown)
        assertNull(unknown.shownPackage)
    }

    // Synthetic, in the format captured on the 18 Pro above: Xiaomi's camera on the rear with the
    // gallery on top of its task, its companion task on the front screen, and a split-screen root
    // on the front that holds a camera task beside another app's.
    private val cameraOnPhone = """
        RootTask id=990 bounds=[0,0][912,596] displayId=1 userId=0
          taskId=990: com.android.camera/com.android.camera.Camera bounds=[0,0][912,596] userId=0 visible=true topActivity=ComponentInfo{com.miui.gallery/com.miui.gallery.activity.ExternalPhotoPageActivity}
        RootTask id=976 bounds=[0,0][912,596] displayId=1 userId=0
          taskId=976: app.spritepal/app.spritepal.rear.RearActivity bounds=[0,0][912,596] userId=0 visible=false topActivity=ComponentInfo{app.spritepal/app.spritepal.rear.RearActivity}
        RootTask id=991 bounds=[0,0][1120,2436] displayId=0 userId=0
          taskId=991: com.android.camera/com.android.camera.RearScreenCompanion bounds=[0,0][1120,2436] userId=0 visible=true topActivity=ComponentInfo{com.android.camera/com.android.camera.RearScreenCompanion}
        RootTask id=12 bounds=[0,0][1120,2436] displayId=0 userId=0
          taskId=995: com.android.camera/com.android.camera.Camera bounds=[0,0][1120,1218] userId=0 visible=false
          taskId=996: com.android.chrome/com.google.android.apps.chrome.Main bounds=[0,1218][1120,2436] userId=0 visible=false
    """.trimIndent()

    @Test
    fun `the gallery on top of the camera's task is what shows, and both count as the camera`() {
        assertEquals(setOf("com.miui.gallery"), ShellParsers.visiblePackagesOn(cameraOnPhone, 1))
        val guests = CameraTarget.guests(CameraTarget.COMPONENT)
        assertTrue(guests.containsAll(ShellParsers.visiblePackagesOn(cameraOnPhone, 1)))
    }

    @Test
    fun `every camera task is found, but a root shared with another app is never removed`() {
        assertEquals(listOf(990, 991, 995), ShellParsers.packageTasks(cameraOnPhone, "com.android.camera").map { it.taskId })
        assertEquals(listOf(990, 991), ShellParsers.rootTasksOnlyOf(cameraOnPhone, "com.android.camera"))
        assertTrue(ShellParsers.packageTasks(cameraOnPhone, "com.android.cam").isEmpty())
    }

    @Test
    fun `command output folds onto one line for the log`() {
        // Captured on the emulator: the shell starting a stand-in activity that is not exported.
        val refused = "Starting: Intent { flg=0x30a08000 cmp=com.android.settings/.SubSettings }\n\n" +
            "Exception occurred while executing 'start':\n" +
            "java.lang.SecurityException: Permission Denial: starting Intent { flg=0x30a08000 cmp=com.android.settings/.SubSettings } from null (pid=24926, uid=2000) not exported from uid 1000\n" +
            "\tat com.android.server.wm.ActivityTaskSupervisor.checkStartAnyActivityPermission(ActivityTaskSupervisor.java:1243)\n"
        assertTrue(ShellParsers.amStartFailed(refused))
        assertEquals(
            "Exception occurred while executing 'start': | java.lang.SecurityException: Permission Denial: starting Intent { flg=0x30a08000 cmp=com.android.settings/.SubSettings } from null (pid=24926, uid=2000) not exported from uid 1000",
            ShellParsers.oneLine(refused),
        )
    }
}
