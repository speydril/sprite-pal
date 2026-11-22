import groovy.json.JsonOutput
import groovy.json.JsonSlurper

// The creature as a rear page: PetPage, PetView and its helpers, the sprite catalog, and the
// packing of sprite images into this module's assets (merged into the APK at the same paths).
plugins {
    id("com.android.library")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "app.spritepal.feature.pet"
    compileSdk = 36

    defaultConfig {
        minSdk = 34
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    testOptions {
        unitTests.isReturnDefaultValues = true
    }
}

kotlin {
    jvmToolchain(17)
}

dependencies {
    // PetPage is a RearPage; PetConfig's backgrounds are stage Biome ids.
    api(project(":rear-kit"))
    api(project(":stage"))

    testImplementation(kotlin("test"))
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
}

// ---------------------------------------------------------------------------------------------
// Sprites are not part of this project. They are read from a folder next to it at build time
// (default ../Gen5, override with -PspriteDir=/path) and packed into generated assets:
//   sprites/<variant dirs>/<id>.png   the images, untouched
//   sprites/index.json                {"sprites":[{"id":"0025","v":255}, ...]}
// "v" is a bitmask of which of the 8 variants exist; bit n is set when the file for combination
// n exists, where n = back(1) | shiny(2) | female(4).
// ---------------------------------------------------------------------------------------------
abstract class PackSprites : DefaultTask() {
    @get:InputDirectory
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val source: DirectoryProperty

    @get:InputFiles
    @get:PathSensitive(PathSensitivity.ABSOLUTE)
    abstract val labelsFiles: ConfigurableFileCollection

    @get:OutputDirectory
    abstract val output: DirectoryProperty

    @TaskAction
    fun pack() {
        val src = source.get().asFile
        val labels = labelsFiles.firstOrNull { it.isFile }?.let(::readLabels).orEmpty()
        val out = output.get().asFile
        out.deleteRecursively()
        val dest = File(out, "sprites").apply { mkdirs() }
        val variantDirs = (0 until 8).map { n ->
            buildString {
                if (n and 1 != 0) append("back/")
                if (n and 2 != 0) append("shiny/")
                if (n and 4 != 0) append("female/")
            }
        }
        val ids = (src.listFiles { f -> f.isFile && f.name.endsWith(".png") } ?: emptyArray())
            .map { it.name.removeSuffix(".png") }
            .sorted()
        if (ids.isEmpty()) throw GradleException("No sprites found in $src (expected <id>.png files)")
        val entries = ids.map { id ->
            var mask = 0
            variantDirs.forEachIndexed { n, dir ->
                val file = File(src, "$dir$id.png")
                if (file.isFile) {
                    mask = mask or (1 shl n)
                    file.copyTo(File(dest, "$dir$id.png"), overwrite = true)
                }
            }
            val numberId = id.substringBefore('-').takeIf { it.length == 4 && it.all(Char::isDigit) }
            val number = numberId?.toIntOrNull()?.toString()
            mapOf("id" to id, "v" to mask) + labels[number].orEmpty() +
                labels[numberId].orEmpty() + labels[id].orEmpty()
        }
        File(dest, "index.json").writeText(JsonOutput.toJson(mapOf("sprites" to entries)))
        logger.lifecycle("Packed ${entries.size} sprites from $src")
    }

    private fun readLabels(file: File): Map<String, Map<String, Any>> {
        val entries = JsonSlurper().parse(file, "UTF-8") as? Map<*, *>
            ?: throw GradleException("Expected an object keyed by sprite number or ID in $file")
        return entries.entries.associate { (id, value) ->
            val fields = value as? Map<*, *>
                ?: throw GradleException("Expected an object for sprite $id in $file")
            id.toString() to buildMap {
                for (key in listOf("label", "labelDe")) {
                    (fields[key] as? String)?.trim()?.takeIf(String::isNotEmpty)?.let { put(key, it) }
                }
                val types = (fields["types"] as? List<*>)?.mapNotNull {
                    (it as? String)?.trim()?.takeIf(String::isNotEmpty)
                }
                if (types != null) put("types", types)
            }
        }
    }
}

val spriteDir = providers.gradleProperty("spriteDir").orElse("../Gen5")
val labelsFile = providers.gradleProperty("labelsFile")
val packSprites = tasks.register<PackSprites>("packSprites") {
    val projectDir = rootProject.layout.projectDirectory
    source.set(projectDir.dir(spriteDir))
    labelsFiles.from(labelsFile.map { listOf(projectDir.file(it).asFile) }.orElse(source.map { dir ->
        val folder = dir.asFile
        listOfNotNull(folder.resolve("creatures.json"), folder.parentFile?.resolve("creatures.json"))
    }))
}

androidComponents {
    onVariants { variant ->
        variant.sources.assets?.addGeneratedSourceDirectory(packSprites, PackSprites::output)
    }
}
