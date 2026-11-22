import groovy.json.JsonOutput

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

    @get:OutputDirectory
    abstract val output: DirectoryProperty

    @TaskAction
    fun pack() {
        val src = source.get().asFile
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
            mapOf("id" to id, "v" to mask)
        }
        File(dest, "index.json").writeText(JsonOutput.toJson(mapOf("sprites" to entries)))
        logger.lifecycle("Packed ${entries.size} sprites from $src")
    }
}

val spriteDir = providers.gradleProperty("spriteDir").orElse("../Gen5")
val packSprites = tasks.register<PackSprites>("packSprites") {
    source.set(rootProject.layout.projectDirectory.dir(spriteDir))
}

androidComponents {
    onVariants { variant ->
        variant.sources.assets?.addGeneratedSourceDirectory(packSprites, PackSprites::output)
    }
}
