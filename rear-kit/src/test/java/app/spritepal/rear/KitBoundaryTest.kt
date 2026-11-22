package app.spritepal.rear

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The kit must not know what is shown on the rear display. Fails when:
 *  - rear-kit's build file depends on another module of this project;
 *  - any rear-kit source (main or test) names a package of the pet, stage or feature modules;
 *  - rear-kit's main code, comments, resource names or manifest use the word "pet" anywhere
 *    outside string literals (user-facing wording is the app's, via resource overrides).
 */
class KitBoundaryTest {
    private val kitDir = File(System.getProperty("kitDir") ?: ".")
    // Assembled, so this file does not match its own check.
    private val forbiddenPackages = listOf("pet", "stage", "feature").map { "app.spritepal.$it" }

    @Test fun `the kit depends on no other module of this project`() {
        val build = File(kitDir, "build.gradle.kts").readText()
        assertTrue("rear-kit/build.gradle.kts must not use project(...)", !build.contains("project("))
    }

    @Test fun `no kit source names a feature package`() {
        val offenders = sources("src").filter { f -> forbiddenPackages.any { f.readText().contains(it) } }
        assertTrue("these files reference feature packages: $offenders", offenders.isEmpty())
    }

    @Test fun `the kit's own code never says pet`() {
        val main = File(kitDir, "src/main")
        assertTrue("missing $main", main.isDirectory)
        val offenders = main.walkTopDown().filter { it.isFile }.mapNotNull { f ->
            val text = when (f.extension) {
                "kt", "aidl" -> stripStringLiterals(f.readText())
                "xml" -> xmlNames(f.readText())
                else -> return@mapNotNull null
            }
            val hits = words(text).filter { it == "pet" || it == "pets" }.toList()
            if (hits.isEmpty()) null else f.relativeTo(kitDir).path
        }.toList()
        assertTrue("these kit files use the word 'pet': $offenders", offenders.isEmpty())
    }

    private fun sources(dir: String) = File(kitDir, dir).walkTopDown()
        .filter { it.isFile && it.extension in setOf("kt", "aidl", "xml", "kts") }.toList()

    private fun stripStringLiterals(code: String): String = code
        .replace(Regex("\"\"\"[\\s\\S]*?\"\"\""), "\"\"")
        .replace(Regex("\"(?:\\\\.|[^\"\\\\\\n])*\""), "\"\"")

    /** In XML only names count: resource names, component names, comments. */
    private fun xmlNames(xml: String): String {
        val names = Regex("""(?:name|android:name)="([^"]*)"""").findAll(xml).map { it.groupValues[1] }
        val comments = Regex("<!--([\\s\\S]*?)-->").findAll(xml).map { it.groupValues[1] }
        return (names + comments).joinToString("\n")
    }

    /** Every word, with camelCase and snake_case split apart, lower-cased. */
    private fun words(text: String): Sequence<String> = Regex("[A-Za-z]+").findAll(text)
        .flatMap { it.value.split(Regex("(?<=[a-z])(?=[A-Z])|(?<=[A-Z])(?=[A-Z][a-z])")).asSequence() }
        .map { it.lowercase() }

    @Test fun `the word check catches identifiers and spares look-alikes`() {
        fun says(code: String) = words(stripStringLiterals(code)).any { it == "pet" || it == "pets" }
        assertTrue(says("val petView = 1"))
        assertTrue(says("class RearPetPage"))
        assertTrue(says("const val PET_ON = 1"))
        assertTrue(says("// the pet sleeps"))
        assertTrue(!says("repeat(10) { competent() }"))
        assertTrue(!says("val key = \"pet_on\""))
    }
}
