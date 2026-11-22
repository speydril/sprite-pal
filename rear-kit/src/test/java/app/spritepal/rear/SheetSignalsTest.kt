package app.spritepal.rear

import android.content.Context
import android.view.View
import app.spritepal.rear.signals.ArtworkKey
import app.spritepal.rear.signals.MediaSeek
import app.spritepal.rear.signals.NotificationFilter
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class MediaSignalsTest {
    private val full = RearMedia(
        "com.music", "Music", "Song", "Artist", playing = true, canPlayPause = true, canNext = true, canPrevious = false,
        durationMs = 200_000, positionMs = 30_000, speed = 1f, positionUpdatedAt = 5_000_000, canSeek = true,
        artwork = RearArtwork("/data/cache/rear-artwork/cover-1a2b.webp", "1a2b"),
    )

    @Test fun `position, length, speed, seeking and artwork survive the trip`() {
        val s = RearSignals(media = full)
        assertEquals(s, RearSignals.fromJson(s.toJson()))
        val paused = full.copy(playing = false, speed = 0f, artwork = null, canSeek = false)
        assertEquals(paused, RearSignals.fromJson(RearSignals(media = paused).toJson()).media)
    }

    @Test fun `an older snapshot without them reads as nothing known`() {
        val old = """{"media":{"pkg":"p","app":"A","title":"T","artist":"","playing":true,"pp":true,"next":true,"prev":true}}"""
        val m = RearSignals.fromJson(old).media!!
        assertEquals(0L, m.durationMs)
        assertFalse(m.hasPosition)
        assertEquals(-1L, m.positionAt(123))
        assertFalse(m.canSeek)
        assertNull(m.artwork)
    }

    @Test fun `bad values are made safe`() {
        val json = """{"media":{"pkg":"p","title":"T","dur":-5,"pos":-99,"spd":-2,"art":{"path":"","ver":"x"}}}"""
        val m = RearSignals.fromJson(json).media!!
        assertEquals(0L, m.durationMs)
        assertEquals(-1L, m.positionMs)
        assertEquals(0f, m.speed, 0f)
        assertNull(m.artwork)
    }

    @Test fun `the position moves on at the reported speed while playing, within the track`() {
        assertEquals(30_000L, full.positionAt(5_000_000))
        assertEquals(40_000L, full.positionAt(5_010_000))
        assertEquals(50_000L, full.copy(speed = 2f).positionAt(5_010_000))
        assertEquals("paused stands still", 30_000L, full.copy(playing = false, speed = 0f).positionAt(5_100_000))
        assertEquals("never past the end", 200_000L, full.positionAt(9_000_000))
        assertEquals("a clock before the report does not go back", 30_000L, full.positionAt(4_000_000))
        assertEquals("a stream without a length just runs", 1_030_000L, full.copy(durationMs = 0).positionAt(6_000_000))
    }

    @Test fun `seek positions are plain digits in ms, kept within the track`() {
        assertEquals(83_000L, MediaSeek.parse("83000"))
        assertEquals(0L, MediaSeek.parse("0"))
        for (bad in listOf(null, "", "-5", "1e5", " 5", "5 ", "12345678901", "0x10", "٣")) assertNull(bad, MediaSeek.parse(bad))
        assertEquals(200L, MediaSeek.clamp(500, 200))
        assertEquals(500L, MediaSeek.clamp(500, 0))
    }

    @Test fun `covers are scaled down to fit, never up`() {
        assertEquals(256 to 256, ArtworkKey.fit(1024, 1024, 256))
        assertEquals(256 to 144, ArtworkKey.fit(1920, 1080, 256))
        assertEquals(100 to 80, ArtworkKey.fit(100, 80, 256))
    }

    @Test fun `the same cover gives the same key, another picture or track another`() {
        val a = ArtworkKey.of("p", "Song", 64, 64) { x, y -> x * 31 + y }
        assertEquals(a, ArtworkKey.of("p", "Song", 64, 64) { x, y -> x * 31 + y })
        assertTrue(a != ArtworkKey.of("p", "Song", 64, 64) { x, y -> x * 31 + y + 1 })
        assertTrue(a != ArtworkKey.of("p", "Other", 64, 64) { x, y -> x * 31 + y })
    }
}

class NotificationsSwitchTest {
    @Test fun `switched-off notifications travel as such, and older snapshots read as on`() {
        val off = app.spritepal.rear.signals.SignalComposer.compose(PanelInfo(notifications = false), true, emptyList(), null)
        assertFalse(off.notificationsEnabled)
        assertFalse(RearSignals.fromJson(off.toJson()).notificationsEnabled)
        assertTrue(RearSignals.fromJson("""{"clock":{"h24":true}}""").notificationsEnabled)
        assertTrue(app.spritepal.rear.signals.SignalComposer.compose(PanelInfo(), true, emptyList(), null).notificationsEnabled)
    }
}

class ArtworkFileTest {
    private val cache: File = Files.createTempDirectory("cache").toFile()
    private val dir = RearArtwork.artworkDir(cache).apply { mkdirs() }

    @Test fun `only a file in the kit's own artwork folder is opened`() {
        val ok = File(dir, "cover-1.webp").apply { writeBytes(byteArrayOf(1, 2, 3)) }
        assertEquals(ok.canonicalFile, RearArtwork(ok.absolutePath, "1").open(cache))
        val outside = File(cache, "secret.db").apply { writeBytes(byteArrayOf(9)) }
        assertNull(RearArtwork(outside.absolutePath, "1").open(cache))
        assertNull("no way out by ..", RearArtwork("${dir.absolutePath}/../secret.db", "1").open(cache))
        assertNull("gone", RearArtwork(File(dir, "cover-2.webp").absolutePath, "2").open(cache))
        assertNull("not a file", RearArtwork(dir.absolutePath, "3").open(cache))
    }
}

class IconMaskTest {
    @Test fun `masks travel deflated at the size cards show them, and older raw ones still read`() {
        val alpha = IntArray(RearIcon.SIZE * RearIcon.SIZE) { i -> if ((i % RearIcon.SIZE) in 10..37 && (i / RearIcon.SIZE) in 8..40) 255 else 0 }
        val icon = RearIcon.of(RearIcon.SIZE, alpha)
        val n = RearNotification("k", "p", "A", "T", 1, 1, icon = icon)
        val json = RearSignals(notifications = listOf(n)).toJson()
        assertEquals(icon, RearSignals.fromJson(json).notifications[0].icon)
        val encoded = JSONObject(json).getJSONArray("notifications").getJSONObject(0).getString("icon")
        assertTrue("deflated: ${encoded.length} chars", encoded.startsWith("48:z:") && encoded.length < 600)
        val raw = "4:" + java.util.Base64.getEncoder().encodeToString(ByteArray(16) { 0x40 })
        val old = """{"notifications":[{"key":"a","post":1,"icon":"$raw"}]}"""
        assertEquals(0x40, RearSignals.fromJson(old).notifications[0].icon!!.alphaAt(3, 3))
    }

    @Test fun `a truncated or oversized mask is dropped, not the notification`() {
        val icon = RearIcon.of(8, IntArray(64) { 200 })
        val good = JSONObject(RearSignals(notifications = listOf(RearNotification("k", "p", "A", "T", 1, 1, icon = icon))).toJson())
            .getJSONArray("notifications").getJSONObject(0).getString("icon")
        val lying = good.replaceFirst("8:", "9:")
        val s = RearSignals.fromJson("""{"notifications":[{"key":"a","post":1,"icon":"$lying"}]}""")
        assertEquals(1, s.notifications.size)
        assertNull(s.notifications[0].icon)
    }
}

class FreshNotificationsTest {
    private fun n(key: String, alert: Long) = RearNotification(key, "p", "A", key, alert, alert)

    @Test fun `what is there at the start is not news, later arrivals are, newest first`() {
        val f = FreshNotifications()
        assertTrue(f.update(listOf(n("a", 1), n("b", 2))).isEmpty())
        assertTrue(f.update(listOf(n("a", 1), n("b", 2))).isEmpty())
        val fresh = f.update(listOf(n("c", 5), n("d", 9), n("a", 1)))
        assertEquals(listOf("d", "c"), fresh.map { it.key })
    }

    @Test fun `a repost that alerts again is news, coming back unchanged is not`() {
        val f = FreshNotifications()
        f.update(listOf(n("a", 1)))
        assertEquals(listOf("a"), f.update(listOf(n("a", 7))).map { it.key })
        assertTrue(f.update(emptyList()).isEmpty())
        assertTrue("back unchanged", f.update(listOf(n("a", 7))).isEmpty())
    }
}

class DismissAllTest {
    @Test fun `dismiss all takes the clearable ones of what was shown, nothing else`() {
        val shown = listOf(
            RearNotification("a", "p", "A", "t", 1, 1),
            RearNotification("pin", "p", "A", "t", 1, 1, clearable = false),
            RearNotification("b", "p", "A", "t", 1, 1),
        )
        assertEquals(listOf("a", "b"), NotificationFilter.dismissibleKeys(shown))
        assertTrue(NotificationFilter.dismissibleKeys(emptyList()).isEmpty())
    }

    @Test fun `dismiss all and seek are built in, for a sheet's own controls`() {
        for (id in listOf(NotificationActions.DISMISS_ALL, MediaActions.SEEK)) {
            val a = RearKit.registry.action(id)!!
            assertFalse(a.needsShell)
            assertFalse(a.offeredForGestures)
        }
        assertEquals("notifications.dismissall", NotificationActions.DISMISS_ALL)
    }
}

class SheetRegistryTest {
    private class Sheet(override val id: String, override val edge: SheetEdge) : RearSheet {
        override fun create(host: RearSheetHost): RearSheetInstance = object : RearSheetInstance {
            override fun createView(context: Context): View = error("not needed")
        }
    }

    @Test fun `sheets register in order, one per edge, with valid ids`() {
        val r = RearRegistry().register(Sheet("shade", SheetEdge.TOP)).register(Sheet("music", SheetEdge.BOTTOM))
        assertEquals(listOf("shade", "music"), r.sheets.map { it.id })
        assertEquals(SheetEdge.BOTTOM, r.sheet("music")!!.edge)
        assertThrows(IllegalArgumentException::class.java) { r.register(Sheet("shade", SheetEdge.BOTTOM)) }
        assertThrows(IllegalArgumentException::class.java) { r.register(Sheet("other", SheetEdge.TOP)) }
        assertThrows(IllegalArgumentException::class.java) { RearRegistry().register(Sheet("Shade", SheetEdge.TOP)) }
    }

    @Test fun `glass sizes keep to the free column and follow the display's corners`() {
        val phone = RearGeometry(912, 596, 296, 106, 63, 97, lensMeasured = true, cornerMeasured = true)
        val m = RearGlass.of(phone, 912, 2.8125f)
        assertTrue(m.columnLeftPx > 296 && m.columnRightPx < 912 - 63)
        assertEquals(106 - m.gutterPx, m.panelRadiusPx)
        assertTrue(m.cardRadiusPx in 1 until m.panelRadiusPx)
        val front = RearGlass.of(null, 1080, 3f)
        assertEquals(front.gutterPx, front.columnLeftPx)
    }
}
