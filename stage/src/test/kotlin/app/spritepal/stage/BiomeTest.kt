package app.spritepal.stage

import app.spritepal.pet.Activity
import app.spritepal.pet.FxKind
import app.spritepal.pet.FxSpawn
import app.spritepal.pet.PetFrame
import app.spritepal.pet.SpritePose
import java.lang.management.ManagementFactory
import java.util.zip.CRC32
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class BiomeTest {
    private val blob = TestSprites.blob()
    private val nobody = SpriteDrawer { _, _, _, _, _, _, _, _ -> }

    private fun standing(s: Stage, x: Float = s.width / 2f) =
        PetFrame(x, s.floorY.toFloat(), SpritePose(), false, Activity.IDLE)

    private fun background(s: Stage): IntArray {
        val f = Stage::class.java.getDeclaredField("background")
        f.isAccessible = true
        return f.get(s) as IntArray
    }

    /**
     * The meadow is the original scene and must stay pixel-identical: checksums of its cached
     * background over the whole day (all drift offsets) at several sizes, captured from the
     * renderer before biomes existed. The one deliberate difference: the old code skipped a
     * grass tuft that landed exactly on the rightmost column, which only shows in the 64x48
     * sweep (checksum updated after a pixel diff confirmed that was the only change).
     */
    @Test
    fun meadowBackgroundIsUnchanged() {
        val expected = mapOf(
            (181 to 115) to 1069106191L,
            (301 to 190) to 3961980520L,
            (456 to 298) to 3244689223L,
            (64 to 48) to 853386036L,
            (181 to 119) to 1674958954L,
        )
        for ((size, want) in expected) {
            val (w, h) = size
            val crc = CRC32()
            val s = Stage(w, h, nobody)
            for (m in 0 until 1440 step 37) {
                s.renderScenery(0f, m / 60, m % 60)
                for (c in background(s)) {
                    crc.update(c ushr 24); crc.update(c ushr 16); crc.update(c ushr 8); crc.update(c)
                }
            }
            assertEquals(want, crc.value, "meadow at ${w}x$h changed")
        }
    }

    @Test
    fun everyBiomeRendersOpaqueFramesAtEveryHourAndSize() {
        for (biome in Biome.entries) for ((w, h) in listOf(64 to 48, 181 to 119, 302 to 191, 456 to 298)) {
            val s = Stage(w, h, TestSprites.StandInDrawer)
            s.setStyle(StageStyle(biome = biome))
            for (hour in 0 until 24) {
                s.spawn(FxKind.entries.map { FxSpawn(it, w / 2f, h / 2f) })
                s.render(0.37f, standing(s), blob, null, hour, 17)
                val bad = s.pixels.indexOfFirst { it ushr 24 != 0xFF }
                assertEquals(-1, bad, "$biome ${w}x$h hour $hour: transparent pixel at $bad")
            }
        }
    }

    @Test
    fun floorIsTheSameInEveryBiome() {
        for ((w, h) in listOf(64 to 48, 181 to 119, 302 to 191, 456 to 298)) {
            val s = Stage(w, h)
            val f = s.floorY
            for (biome in Biome.entries) {
                s.setStyle(StageStyle(biome = biome))
                assertEquals(f, s.floorY)
            }
        }
    }

    @Test
    fun groundStartsExactlyAtTheFloorInEveryBiome() {
        // Rows below the floor are ground in every biome: nothing of the sky shows through.
        for (biome in Biome.entries) {
            val s = Stage(181, 119, nobody)
            s.setStyle(StageStyle(biome = biome))
            s.renderScenery(0f, 12, 0)
            val sky = s.pixels[2 * s.width + 5]
            for (y in s.floorY + 1 until s.height) for (x in 0 until s.width) {
                assertTrue(s.pixels[y * s.width + x] != sky || biome == Biome.CAVE, "$biome sky colour at $x,$y")
            }
        }
    }

    @Test
    fun biomesLookDifferent() {
        val frames = Biome.entries.map { b ->
            val s = Stage(181, 119, nobody)
            s.setStyle(StageStyle(biome = b))
            s.renderScenery(0f, 12, 0)
            b to s.pixels.copyOf()
        }
        for (i in frames.indices) for (j in i + 1 until frames.size) {
            val a = frames[i].second
            val b = frames[j].second
            val differ = a.indices.count { a[it] != b[it] }
            assertTrue(differ > a.size / 3, "${frames[i].first} vs ${frames[j].first}: only $differ pixels differ")
        }
    }

    @Test
    fun everyCreatureTypeHasItsOwnSelectableBiome() {
        val types = ("normal fighting flying poison ground rock bug ghost steel " +
            "fire water grass electric psychic ice dragon dark fairy").split(' ')
        val choices = types.map { type ->
            val biome = requireNotNull(Biome.forCreatureType(type))
            assertEquals(biome, Biome.fromId(biome.id))
            assertEquals(type, biome.creatureType)
            biome
        }
        assertEquals(types.size, choices.toSet().size)
        assertNull(Biome.forCreatureType(null))
        assertNull(Biome.forCreatureType("unknown"))
    }

    @Test
    fun blackStyleWinsOverBiome() {
        for (biome in Biome.entries) {
            val s = Stage(181, 119, nobody)
            s.setStyle(StageStyle(black = true, biome = biome))
            s.renderScenery(0.1f, 23, 0)
            assertTrue(s.pixels.all { it == BLACK }, "$biome with black style")
        }
    }

    @Test
    fun everyBiomeIsDeterministic() {
        for (biome in Biome.entries) {
            fun run(): Long {
                val s = Stage(181, 119, TestSprites.StandInDrawer)
                s.setStyle(StageStyle(biome = biome))
                val crc = CRC32()
                for (i in 0 until 60) {
                    s.render(0.1f, standing(s, 50f + i), blob, null, (i / 3) % 24, i % 60)
                    for (c in s.pixels) crc.update(c)
                }
                return crc.value
            }
            assertEquals(run(), run(), "$biome")
        }
    }

    @Test
    fun ambientMotionIsVisibleInEveryAnimatedBiome() {
        // Over a minute, frames with a constant creature must differ for biomes with motion.
        for (biome in Biome.entries) {
            val s = Stage(302, 191, nobody)
            s.setStyle(StageStyle(biome = biome))
            val hour = if (Scenes.of(biome).ambient == AmbientKind.FIREFLIES) 23 else 12
            s.render(0f, standing(s), blob, null, hour, 0)
            val first = s.pixels.copyOf()
            var changed = false
            repeat(240) {
                s.render(0.25f, standing(s), blob, null, hour, 0)
                if (!s.pixels.contentEquals(first)) changed = true
            }
            val animated = Scenes.of(biome).ambient != AmbientKind.NONE
            assertEquals(animated, changed, "$biome animated=$animated changed=$changed")
        }
    }

    @Test
    fun renderDoesNotAllocateInAnyBiome() {
        val bean = ManagementFactory.getThreadMXBean() as? com.sun.management.ThreadMXBean ?: return
        if (!bean.isThreadAllocatedMemorySupported) return
        for (biome in Biome.entries) {
            val s = Stage(302, 191, TestSprites.StandInDrawer)
            s.setStyle(StageStyle(biome = biome))
            val frame = standing(s)
            val fx = FxKind.entries.map { FxSpawn(it, 80f, 50f) }
            repeat(200) { s.spawn(fx); s.render(1 / 30f, frame, blob, blob, 23, 0); s.wouldChange(1 / 30f, frame, 23, 0) }
            val tid = Thread.currentThread().id
            val before = bean.getThreadAllocatedBytes(tid)
            for (i in 0 until 600) {
                if (i % 20 == 0) s.spawn(fx)
                s.render(1 / 30f, frame, blob, blob, if (i < 300) 23 else 12, 0)
                s.wouldChange(1 / 30f, frame, 23, 0)
            }
            val used = bean.getThreadAllocatedBytes(tid) - before
            assertTrue(used < 16_384, "$biome: render allocated $used bytes over 600 frames")
        }
    }
}
