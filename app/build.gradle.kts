import groovy.json.JsonOutput

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "app.spritepal"
    compileSdk = 36

    defaultConfig {
        applicationId = "app.spritepal"
        minSdk = 34
        targetSdk = 36
        versionCode = 1
        versionName = "0.1.0"
        ndk { abiFilters += listOf("arm64-v8a") }
    }

    buildTypes {
        debug {
            // The emulator used for testing is arm64 too, so one ABI covers both.
        }
        release {
            isMinifyEnabled = false
            // Personal sideload build: signed with the debug key so `assembleRelease` just works.
            signingConfig = signingConfigs.getByName("debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        aidl = true
        buildConfig = true
        compose = true
    }

    testOptions {
        unitTests.isReturnDefaultValues = true
    }
}

kotlin {
    jvmToolchain(17)
}

dependencies {
    implementation(project(":pet"))
    implementation(project(":stage"))

    implementation("androidx.core:core-ktx:1.16.0")
    implementation("androidx.activity:activity-compose:1.10.1")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.9.2")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")

    implementation(platform("androidx.compose:compose-bom:2025.08.00"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.ui:ui-tooling-preview")
    debugImplementation("androidx.compose.ui:ui-tooling")

    // Shell-level calls for the rear display, lent by the Shizuku app.
    implementation("dev.rikka.shizuku:api:13.1.5")
    implementation("dev.rikka.shizuku:provider:13.1.5")
    // Needed only to set one hidden MIUI window flag (double-tap on the rear screen).
    implementation("org.lsposed.hiddenapibypass:hiddenapibypass:6.1")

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
