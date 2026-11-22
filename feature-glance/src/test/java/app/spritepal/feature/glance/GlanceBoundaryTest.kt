package app.spritepal.feature.glance

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The glance layer and the creature are separate features that only the app puts side by side.
 * Fails when:
 *  - this module's build file depends on any module of ours but the kit;
 *  - any of its sources names a package of the creature's modules (pet, stage, feature.pet);
 *  - the creature's feature module names this module, or depends on it.
 */
class GlanceBoundaryTest {
    private val moduleDir = File(System.getProperty("moduleDir") ?: ".")
    private val rootDir = File(System.getProperty("rootDir") ?: "..")

    @Test fun `this module depends on the kit only`() {
        val projects = Regex("""project\("([^"]+)"\)""").findAll(File(moduleDir, "build.gradle.kts").readText()).map { it.groupValues[1] }.toList()
        assertEquals(listOf(":rear-kit"), projects)
    }

    @Test fun `no source here names the creature's packages`() {
        val forbidden = listOf("pet", "stage", "feature.pet").map { "app.spritepal.$it" }
        val offenders = sources(File(moduleDir, "src")).filter { f -> forbidden.any { p -> Regex(Regex.escape(p) + """\b""").containsMatchIn(f.readText()) } }
        assertTrue("these files reference the creature's packages: $offenders", offenders.isEmpty())
    }

    @Test fun `the creature's module does not know this one`() {
        val pet = File(rootDir, "feature-pet")
        assertTrue("missing $pet", pet.isDirectory)
        assertTrue(!File(pet, "build.gradle.kts").readText().contains(":feature-glance"))
        val marker = "app.spritepal.feature." + "glance"
        val offenders = sources(File(pet, "src")).filter { it.readText().contains(marker) }
        assertTrue("these creature files reference the glance layer: $offenders", offenders.isEmpty())
    }

    private fun sources(dir: File) = dir.walkTopDown().filter { it.isFile && it.extension in setOf("kt", "xml", "kts") }.toList()
}
