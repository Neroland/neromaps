import net.fabricmc.loom.api.LoomGradleExtensionAPI
import net.fabricmc.loom.api.fabricapi.FabricApiExtension
import za.co.neroland.gradle.nerolandNode
// A Fabric node (:fabric:<mc>). Everything shared - Loom (loom-remap on obfuscated lines), common/ source, Maven
// publishing, Neroland Core, Sentry, fabric.mod.json tokens, the wiki bundle, the access widener, runs, ecjCheck -
// is za.co.neroland.fabric; this file holds what NeroMaps does differently.
plugins {
    id("za.co.neroland.fabric")
}

// ------------------------------------------------------------------------------------------------------------
// Gallery capture (DEV ONLY, LOCAL ONLY, Fabric 26.4.1 cell only). A Fabric client game test in its own `gametest`
// source set (fabric/src/gametest) opens the game, builds the gallery scene and writes 1920x1080 PNGs to art/gallery/.
//   ./gradlew :fabric:26.4.1:captureGallery        (see art/gallery/README.md)
// It opens a game window, so it is opt-in: nothing here is a dependency of build/check/assemble/publish, and the
// gametest source set is never packed into `jar`.
// ------------------------------------------------------------------------------------------------------------
if (nerolandNode.mc == "26.4.1") {
    val galleryBranchDir = project.parent!!.projectDir
    (project.extensions.getByName("fabricApi") as FabricApiExtension).configureTests {
        createSourceSet.set(true)
        modId.set("neromaps_gallery")
        enableGameTests.set(false)
        enableClientGameTests.set(true)
        eula.set(true)
        clearRunDirectory.set(false) // never let Loom delete a run dir; this one is runs/gallery (ignored)
    }
    sourceSets.maybeCreate("gametest").apply {
        java.setSrcDirs(listOf("$galleryBranchDir/src/gametest/java"))
        resources.setSrcDirs(listOf("$galleryBranchDir/src/gametest/resources"))
    }
    val galleryRunDir = "runs/gallery"
    extensions.getByType<LoomGradleExtensionAPI>().runs.matching { it.name == "clientGameTest" }.configureEach {
        runDir(galleryRunDir)
        property("neroland.gallery.outDir", rootProject.file("art/gallery").absolutePath)
    }
    // Capture runs must not report to Sentry: seed the run dir's mod configs with telemetry off.
    val prepareGalleryRun = tasks.register("prepareGalleryRun") {
        doLast {
            val cfgDir = file("$galleryRunDir/config")
            cfgDir.mkdirs()
            listOf("neromaps", "nerolandcore").forEach { id ->
                val f = File(cfgDir, "$id.properties")
                var text = if (f.exists()) f.readText(Charsets.UTF_8) else ""
                text = if (text.contains("telemetryEnabled="))
                    text.replace(Regex("""(?m)^telemetryEnabled=.*$"""), "telemetryEnabled=false")
                else
                    text + "telemetryEnabled=false\n"
                f.writeText(text, Charsets.UTF_8)
            }
            // OpenGL for the capture: the Vulkan backend loses the device on some drivers when a screen opens.
            val options = file("$galleryRunDir/options.txt")
            val backend = "preferredGraphicsBackend:\"opengl\""
            val lines = if (options.exists()) options.readLines(Charsets.UTF_8) else emptyList()
            options.writeText((lines.filterNot { it.startsWith("preferredGraphicsBackend:") } + backend)
                .joinToString("\n", postfix = "\n"), Charsets.UTF_8)
        }
    }
    tasks.matching { it.name == "runClientGameTest" }.configureEach { dependsOn(prepareGalleryRun) }
    tasks.register("captureGallery") {
        group = "gallery"
        description = "Opens the game (Fabric 26.4.1) and captures the gallery images into art/gallery/. Local only."
        dependsOn(prepareGalleryRun, "runClientGameTest")
    }
    val captureGalleryPath = "${project.path}:captureGallery"
    gradle.taskGraph.whenReady {
        if (hasTask(captureGalleryPath)) {
            tasks.named<JavaExec>("runClientGameTest").configure {
                systemProperty("neroland.gallery.capture", "true")
            }
        }
    }

    // The Nero Mods Demo exhibit, through the real world list, picker and demo world; same rules as captureGallery.
    //   ./gradlew :fabric:26.4.1:captureDemo          (shots go to build/demo-capture/, listed in demo_shots.json)
    val demoOutDir = layout.buildDirectory.dir("demo-capture")
    tasks.register("captureDemo") {
        group = "gallery"
        description = "Opens the game (Fabric 26.4.1), builds the Nero Mods Demo world and screenshots it. Local only."
        dependsOn(prepareGalleryRun, "runClientGameTest")
    }
    val captureDemoPath = "${project.path}:captureDemo"
    gradle.taskGraph.whenReady {
        if (hasTask(captureDemoPath)) {
            tasks.named<JavaExec>("runClientGameTest").configure {
                systemProperty("neroland.demo.capture", "true")
                systemProperty("neroland.demo.outDir", demoOutDir.get().asFile.absolutePath)
            }
        }
    }
}
