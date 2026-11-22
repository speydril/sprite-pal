package app.spritepal.rear

import app.spritepal.rear.service.ActionDispatch
import app.spritepal.rear.signals.AlertTracker
import app.spritepal.rear.signals.NotificationFacts
import app.spritepal.rear.signals.NotificationFilter
import app.spritepal.rear.signals.SignalComposer
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RearSignalsTest {
    private val icon = RearIcon.of(4, IntArray(16) { it * 16 })
    private val anna = RearNotification("k1", "com.chat", "Chat", "Anna", postTime = 100, alertTime = 100, color = 0xff25b04f.toInt(), icon = icon)
    private val media = RearMedia("com.music", "Music", "Song", "Artist", playing = true, canPlayPause = true, canNext = true, canPrevious = false)

    @Test fun `a full snapshot survives the trip as JSON`() {
        val s = RearSignals(RearClock(use24Hour = false), listOf(anna, anna.copy(key = "k2", icon = null, title = "Маша 🎉", clearable = false)), media)
        assertEquals(s, RearSignals.fromJson(s.toJson()))
    }

    @Test fun `whether a notification may be cleared travels, and older snapshots read as clearable`() {
        val pinned = anna.copy(clearable = false)
        assertFalse(RearSignals.fromJson(RearSignals(notifications = listOf(pinned)).toJson()).notifications[0].clearable)
        val old = """{"notifications":[{"key":"a","pkg":"p","app":"A","title":"T","post":5,"alert":5,"color":0}]}"""
        assertTrue(RearSignals.fromJson(old).notifications[0].clearable)
    }

    @Test fun `empty and garbage read as nothing`() {
        assertEquals(RearSignals.NONE, RearSignals.fromJson(null))
        assertEquals(RearSignals.NONE, RearSignals.fromJson(""))
        assertEquals(RearSignals.NONE, RearSignals.fromJson("{not json"))
        assertEquals(RearSignals.NONE, RearSignals.fromJson(RearSignals.NONE.toJson()))
    }

    @Test fun `unknown fields are ignored and bad entries dropped`() {
        val json = """{"future":1,"clock":{"h24":true,"x":2},"notifications":[{"title":"no key"},{"key":"a","post":5,"icon":"9:@@"}]}"""
        val s = RearSignals.fromJson(json)
        assertEquals(RearClock(true), s.clock)
        assertEquals(listOf("a"), s.notifications.map { it.key })
        assertNull("a broken icon is dropped, not the notification", s.notifications[0].icon)
        assertEquals(5L, s.notifications[0].alertTime)
    }

    @Test fun `no message text ever travels`() {
        val o = JSONObject(RearSignals(notifications = listOf(anna)).toJson()).getJSONArray("notifications").getJSONObject(0)
        assertEquals(setOf("key", "pkg", "app", "title", "post", "alert", "color", "clear", "icon"), o.keys().asSequence().toSet())
    }

    @Test fun `icons compare by content and keep their alpha`() {
        assertEquals(icon, RearIcon.of(4, IntArray(16) { it * 16 }))
        assertEquals(240, icon.alphaAt(3, 3))
        assertEquals(icon, RearSignals.fromJson(RearSignals(notifications = listOf(anna)).toJson()).notifications[0].icon)
    }

    @Test fun `at most the cap of notifications is read`() {
        val many = (1..30).map { anna.copy(key = "k$it") }
        val json = JSONObject().put("notifications", org.json.JSONArray(many.map { JSONObject(RearSignals(notifications = listOf(it)).toJson()).getJSONArray("notifications").get(0) }))
        assertEquals(RearSignals.MAX_NOTIFICATIONS, RearSignals.fromJson(json.toString()).notifications.size)
    }
}

class PanelInfoTest {
    @Test fun `everything shows by default and old documents read so`() {
        assertEquals(PanelInfo(), PanelConfig.fromJson("""{"dimAfterMinutes":5}""").info)
        assertEquals(PanelInfo(true, true, true), PanelInfo())
    }

    @Test fun `switches round-trip and partial objects keep defaults`() {
        val p = PanelConfig(info = PanelInfo(clock = false, notifications = true, music = false))
        assertEquals(p, PanelConfig.fromJson(p.toJson()))
        assertEquals(PanelInfo(clock = true, notifications = false, music = true), PanelConfig.fromJson("""{"info":{"notifications":false}}""").info)
    }

    @Test fun `the info key is the panel's, not a legacy page setting`() {
        val c = RearConfig.fromJson("""{"spriteId":"0006","info":{"clock":false}}""", "pet")
        assertFalse(c.panel.info.clock)
        assertFalse(c.pageConfig("pet")!!.contains("info"))
    }
}

class NotificationFilterTest {
    private val ok = NotificationFacts("com.chat", "messages", clearable = true, ongoing = false, foregroundService = false,
        groupSummary = false, importance = 4, media = false, secret = false, suspended = false)

    private fun shows(f: NotificationFacts) = NotificationFilter.worthShowing(f, "app.spritepal", "panel")

    @Test fun `a plain alerting notification shows`() = assertTrue(shows(ok))

    @Test fun `ongoing, service, summary, silent, media, secret and suspended ones do not`() {
        assertFalse(shows(ok.copy(ongoing = true)))
        assertFalse(shows(ok.copy(ongoing = true, clearable = false)))
        assertFalse(shows(ok.copy(foregroundService = true)))
        assertFalse(shows(ok.copy(groupSummary = true)))
        assertFalse(shows(ok.copy(importance = 2)))
        assertFalse(shows(ok.copy(importance = 1)))
        assertTrue(shows(ok.copy(importance = 3)))
        assertFalse(shows(ok.copy(media = true)))
        assertFalse(shows(ok.copy(secret = true)))
        assertFalse(shows(ok.copy(suspended = true)))
    }

    @Test fun `one the user cannot clear still shows (it travels as not clearable)`() {
        assertTrue(shows(ok.copy(clearable = false)))
    }

    @Test fun `only shown, clearable notifications may be dismissed from the rear`() {
        val shown = listOf(RearNotification("a", "p", "A", "t", 1, 1), RearNotification("pin", "p", "A", "t", 1, 1, clearable = false))
        assertTrue(NotificationFilter.mayDismiss("a", shown))
        assertFalse("not clearable", NotificationFilter.mayDismiss("pin", shown))
        assertFalse("never sent to the rear", NotificationFilter.mayDismiss("secret", shown))
        assertFalse(NotificationFilter.mayDismiss("a", emptyList()))
    }

    @Test fun `the facts read never include the text, and a snapshot carries none of it`() {
        // NotificationFacts has no field for text at all; RearNotification only the title.
        val names = NotificationFacts::class.java.declaredFields.map { it.name.lowercase() } +
            RearNotification::class.java.declaredFields.map { it.name.lowercase() }
        assertTrue(names.toString(), names.none { "text" in it || "message" in it || "body" in it })
    }

    @Test fun `only the kit's own status notification is skipped from our package`() {
        assertFalse(shows(ok.copy(packageName = "app.spritepal", channelId = "panel")))
        assertTrue(shows(ok.copy(packageName = "app.spritepal", channelId = "debug_samples")))
    }

    @Test fun `titles are one line and capped without splitting an emoji`() {
        assertEquals("Anna B", NotificationFilter.cleanTitle("  Anna\n  B "))
        assertEquals("", NotificationFilter.cleanTitle(null))
        val long = "a".repeat(NotificationFilter.MAX_TITLE - 1) + "🎉🎉"
        val cut = NotificationFilter.cleanTitle(long)
        assertTrue(cut.endsWith("…"))
        assertFalse(Character.isHighSurrogate(cut[cut.length - 2]))
    }

    @Test fun `newest alert first, capped`() {
        val list = (1..20).map { RearNotification("k$it", "p", "A", "t", postTime = it.toLong(), alertTime = (it % 7).toLong()) }
        val o = NotificationFilter.ordered(list)
        assertEquals(RearSignals.MAX_NOTIFICATIONS, o.size)
        assertTrue(o.zipWithNext().all { (a, b) -> a.alertTime >= b.alertTime })
    }
}

class AlertTrackerTest {
    @Test fun `new keys alert, updates alert again unless only-once, and gone keys are forgotten`() {
        val t = AlertTracker()
        assertEquals(10L, t.alertTime("a", 10, onlyAlertOnce = false))
        assertEquals(10L, t.alertTime("a", 10, onlyAlertOnce = false)) // the same post seen again
        assertEquals(20L, t.alertTime("a", 20, onlyAlertOnce = false)) // a new message
        assertEquals(20L, t.alertTime("a", 30, onlyAlertOnce = true)) // a quiet refresh
        t.retain(emptySet())
        assertEquals(40L, t.alertTime("a", 40, onlyAlertOnce = true)) // back as new
    }
}

class SignalComposerTest {
    private val n = RearNotification("k", "p", "App", "T", 1, 1)
    private val m = RearMedia("p", "App", "S", "A", true, true, true, true)

    @Test fun `what is switched off is left out`() {
        assertEquals(RearSignals(RearClock(true), listOf(n), m), SignalComposer.compose(PanelInfo(), true, listOf(n), m))
        assertNull(SignalComposer.compose(PanelInfo(clock = false), true, listOf(n), m).clock)
        assertTrue(SignalComposer.compose(PanelInfo(notifications = false), true, listOf(n), m).notifications.isEmpty())
        assertNull(SignalComposer.compose(PanelInfo(music = false), true, listOf(n), m).media)
        assertEquals(RearClock(false), SignalComposer.compose(PanelInfo(), false, emptyList(), null).clock)
    }
}

class BuiltInActionsTest {
    private val noScope = object : RearActionScope {
        override val context get() = throw AssertionError("not needed")
        override val displayId = 1
        override suspend fun shell(call: (app.spritepal.rear.shell.IRearService) -> String) = Result.failure<String>(AssertionError())
        override fun lendRear(guests: Set<String>, onReturn: (suspend (RearActionScope) -> String)?) = Unit
    }

    @Test fun `dismissing a notification is built in, needs no shell, is not offered for swipes, needs a key`() {
        val a = RearKit.registry.action(NotificationActions.DISMISS)!!
        assertFalse(a.needsShell)
        assertFalse(a.offeredForGestures)
        assertTrue(kotlinx.coroutines.runBlocking { a.run(noScope, null) }.startsWith("skipped"))
    }

    @Test fun `actions that take no argument ignore one`() {
        val plain = object : RearAction {
            override val id = "plain"
            override val labelRes = 0
            override suspend fun run(scope: RearActionScope) = "ran"
        }
        assertEquals("ran", kotlinx.coroutines.runBlocking { plain.run(noScope, "anything") })
    }

    @Test fun `the kit's registry starts and holds the media controls, not offered for swipes`() {
        val ids = RearKit.registry.actions.map { it.id }
        assertTrue(ids.containsAll(listOf("wake", "camera", MediaActions.PLAY_PAUSE, MediaActions.NEXT, MediaActions.PREVIOUS)))
        for (id in listOf(MediaActions.PLAY_PAUSE, MediaActions.NEXT, MediaActions.PREVIOUS)) {
            val a = RearKit.registry.action(id)!!
            assertFalse(a.needsShell)
            assertFalse(a.offeredForGestures)
        }
    }

    @Test fun `an action without the shell runs while Shizuku is not ready`() {
        val media = RearKit.registry.action(MediaActions.NEXT)!!
        assertEquals(ActionDispatch.Decision.Run(media), ActionDispatch.decide(media, true, panelOn = true, shellReady = false))
        assertTrue(ActionDispatch.decide(media, true, panelOn = false, shellReady = true) is ActionDispatch.Decision.Skip)
    }
}
