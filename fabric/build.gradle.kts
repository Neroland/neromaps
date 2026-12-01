import dev.kikugie.stonecutter.build.StonecutterBuildExtension
import groovy.json.JsonOutput
import net.fabricmc.loom.api.LoomGradleExtensionAPI

// fabric: Fabric Loom. De-obfuscated 26.x: NO `mappings` line. Shares the common
// module's source directly (single copy -> no drift).

plugins {
    // Two Loom flavours from the same plugin jar: `fabric-loom` for de-obfuscated 26.x (no mappings, no
    // remap) and `fabric-loom-remap` for obfuscated 1.21.x (Mojang mappings + remapJar to intermediary).
    // Neither is applied here; the node picks one below from its Minecraft version.
    id("net.fabricmc.fabric-loom") apply false
    id("net.fabricmc.fabric-loom-remap") apply false
    id("eclipse")   // for eclipse.synchronizationTasks (VS Code / Buildship import hook)
    id("maven-publish")
}

val stonecutter = extensions.getByType<StonecutterBuildExtension>()
fun rootProp(name: String): String = rootProject.property(name).toString()
fun prop(name: String): String? = findProperty(name)?.toString()?.takeIf { it.isNotEmpty() }

// MC version comes from the Stonecutter node (e.g. :fabric:26.1.2), not a global property.
val mc: String = stonecutter.current.version
val preComponents = stonecutter.eval(mc, "<1.20.5")
// Minecraft before 26.1 ships obfuscated, so those cells need mappings and a remapped jar.
val obfuscated = mc.startsWith("1.")
apply(plugin = if (obfuscated) "net.fabricmc.fabric-loom-remap" else "net.fabricmc.fabric-loom")
// Loom is applied above (not in the plugins block), so it has no generated accessors: reach it by type.
val loom = extensions.getByType<LoomGradleExtensionAPI>()
// Upper bound of this cell's Minecraft range: the next minor line (26.1.2 -> 26.2, 26.2 -> 26.3), same
// expression as Neroland Core, so each cell's jar declares only its own MC line.
val mcCeiling = prop("mc_ceiling_$mc") ?: mc.split('.').filter { it.isNotEmpty() }.let { "${it[0]}.${it[1].toInt() + 1}" }
// Lowest Minecraft this jar accepts: the compiled version, or an older hotfix sibling (gradle.properties).
// 1.21.x cells spell out their [floor, ceiling) range there (mc_floor_<v> / mc_ceiling_<v>).
val mcFloor = prop("mc_floor_$mc") ?: mc
val fabricApi = prop("fabric_api_version_$mc")
val nerolandcoreVersion = findProperty("nerolandcore_version")?.toString()

// This node's projectDir is <loader>/versions/<v>; the authoritative loader source +
// resources live in the BRANCH root (fabric/). Resolve branch-root paths via the parent.
val branchDir = project.parent!!.projectDir

// Distinct, descriptive jar name per cell (the node project is named after the MC version, so the
// default jar would be "<mc>-<version>.jar" and COLLIDE with the neoforge cell of the same version).
base { archivesName = "neromaps-fabric-$mc" }

// Publish this cell's jar as a Maven artifact so other Nero mods can declare NeroMaps a dependency:
// `za.co.neroland.neromaps:neromaps-fabric-<mc>:<version>`. Mirrors Neroland Core's publishing setup.
// `./gradlew publishToMavenLocal` installs all nine cells locally for dev. Dependency-free POM on purpose.
publishing {
    publications {
        register<MavenPublication>("mod") {
            groupId = rootProp("mod_group_id")
            artifactId = "neromaps-fabric-$mc"
            version = rootProp("mod_version")
            // 1.21.x consumers remap NeroMaps with modImplementation, so they need the intermediary jar.
            artifact(tasks.named(if (obfuscated) "remapJar" else "jar"))
        }
    }
    // Remote target so a fresh CI runner / clone (empty ~/.m2) can resolve NeroMaps — GitHub Packages
    // Maven for the NeroMaps repo. `publishToMavenLocal` still works for local dev; `publish` (or
    // publishModPublicationToGitHubPackagesRepository) pushes here. Auth: gradle props gpr.user/gpr.key,
    // else env GITHUB_ACTOR/GITHUB_TOKEN (both present in GitHub Actions). Lazy getOrNull() means a
    // build that doesn't touch this repo (e.g. a contributor with no token) won't fail at configuration.
    // Privacy (POPIA/GDPR): publishes only build artifacts + version strings, no personal data.
    repositories {
        maven {
            name = "GitHubPackages"
            url = uri("https://maven.pkg.github.com/Neroland/neromaps")
            credentials {
                username = providers.gradleProperty("gpr.user").orElse(providers.environmentVariable("GITHUB_ACTOR")).orNull
                password = providers.gradleProperty("gpr.key").orElse(providers.environmentVariable("GITHUB_TOKEN")).orNull
            }
        }
    }
}

// Pull in the shared common source + resources.
sourceSets.main.get().java.srcDir(rootProject.extra["commonJava"]!!)
sourceSets.main.get().resources.srcDir(rootProject.extra["commonResources"]!!)

dependencies {
    "minecraft"("com.mojang:minecraft:$mc")
    if (obfuscated) {
        // Obfuscated 1.21.x: Mojang's official names, remapped to intermediary on jar. Mod dependencies
        // (loader, Fabric API, Core) go through modImplementation so Loom remaps them.
        "mappings"(loom.officialMojangMappings())
        "modImplementation"("net.fabricmc:fabric-loader:${rootProp("fabric_loader_version")}")
        if (fabricApi != null) {
            "modImplementation"("net.fabricmc.fabric-api:fabric-api:$fabricApi")
        }
        "modImplementation"("za.co.neroland.nerolandcore:nerolandcore-fabric-$mc:$nerolandcoreVersion")
    } else {
        // NOTE: no `mappings` — de-obfuscated 26.x needs none (Fabric Loom 1.17+).
        implementation("net.fabricmc:fabric-loader:${rootProp("fabric_loader_version")}")
        if (fabricApi != null) {
            implementation("net.fabricmc.fabric-api:fabric-api:$fabricApi")
        }

        // Neroland Core — REQUIRED shared foundation (config schema). Plain `implementation` (NOT
        // `include`) — this de-obf 26.x Loom setup omits `mappings`, so there is no intermediary→named
        // remap and `modImplementation` isn't available. Core ships as its own mod and loads BEFORE
        // NeroMaps (see fabric.mod.json depends).
        implementation("za.co.neroland.nerolandcore:nerolandcore-fabric-$mc:$nerolandcoreVersion")
    }

    // Sentry SDK (telemetry/NeroMapsTelemetry): compile against it + embed it as a jar-in-jar so the
    // shipped Fabric jar carries it. Counterpart to the NeoForge JarJar bundling.
    implementation("io.sentry:sentry:8.64.0")
    "include"("io.sentry:sentry:8.64.0")
}

// Expand fabric.mod.json from src/main/templates into a generated resources dir.
// The template is NOT under src/main/resources, so the IDE never copies a RAW
// (token-laden) fabric.mod.json into bin/main. eclipse.synchronizationTasks runs
// this on VS Code/Buildship import, so bin/main gets the EXPANDED manifest and
// Run & Debug works — while values stay dynamic (sourced from gradle.properties).
val generateModMetadata = tasks.register<ProcessResources>("generateModMetadata") {
    val props = mapOf(
        "java_version" to project.extra["javaRelease"],
        "mod_id" to rootProp("mod_id"),
        "mod_version" to rootProp("mod_version"),
        "mod_name" to rootProp("mod_name"),
        "mod_authors" to rootProp("mod_authors"),
        "mod_license" to rootProp("mod_license"),
        "fabric_loader_version" to rootProp("fabric_loader_version"),
        "minecraft_version" to mcFloor,
        "minecraft_version_ceiling" to mcCeiling,
        "nerolandcore_version" to nerolandcoreVersion,
    )
    inputs.properties(props)
    expand(props)
    from("$branchDir/src/main/templates")
    into(layout.buildDirectory.dir("generated/sources/modMetadata"))
}
sourceSets.main.get().resources.srcDir(generateModMetadata)

// Bundle the public wiki/*.md pages (plus a generated index.json) under assets/neromaps/wiki so the
// NeroLink module's wiki section can serve them (WIKI CONTRACT v1).
val generateWikiResources = tasks.register<Copy>("generateWikiResources") {
    val wikiSrcDir = file("${rootProject.projectDir}/wiki")
    from(wikiSrcDir) {
        include("*.md")
        into("assets/neromaps/wiki")
    }
    into(layout.buildDirectory.dir("generated/sources/wiki"))
    doLast {
        val outDir = layout.buildDirectory.dir("generated/sources/wiki/assets/neromaps/wiki").get().asFile
        outDir.mkdirs()
        val entries = mutableListOf<Pair<String, String>>()
        (wikiSrcDir.listFiles() ?: emptyArray())
                .filter { it.isFile && it.name.endsWith(".md") }
                .sortedBy { it.name }
                .forEach { f ->
                    val slug = f.name.substring(0, f.name.length - 3)
                    var title = slug.replace('-', ' ')
                    for (line in f.readLines(Charsets.UTF_8)) {
                        val t = line.trim()
                        if (t.startsWith("# ")) {
                            title = t.substring(2).trim()
                            break
                        }
                        if (t.isNotEmpty()) {
                            break
                        }
                    }
                    entries += slug to title
                }
        val sb = StringBuilder("{\n  \"pages\": [\n")
        entries.forEachIndexed { i, e ->
            sb.append("    {\"slug\": ").append(JsonOutput.toJson(e.first))
                    .append(", \"title\": ").append(JsonOutput.toJson(e.second)).append("}")
                    .append(if (i < entries.size - 1) "," else "").append("\n")
        }
        sb.append("  ]\n}\n")
        File(outDir, "index.json").writeText(sb.toString(), Charsets.UTF_8)
    }
}
sourceSets.main.get().resources.srcDir(generateWikiResources)
eclipse.synchronizationTasks(generateWikiResources)
eclipse.synchronizationTasks(generateModMetadata)

// The access widener's namespace differs by era: 26.x is `official` (de-obfuscated), 1.21.x is `named`
// (Mojang mappings, remapped to intermediary in remapJar). Each 1.21.x line has its own file under
// src/main/accesswidener/, swapped into the jar under the name fabric.mod.json declares.
val awVersion = if (preComponents || mc.startsWith("1.20.")) "1.21.1" else mc
val awFile = if (obfuscated) file("$branchDir/src/main/accesswidener/$awVersion.accesswidener")
        else file("$branchDir/src/main/resources/neromaps.accesswidener")
if (obfuscated) {
    tasks.named<ProcessResources>("processResources") {
        exclude("neromaps.accesswidener")
        from(awFile) { rename { "neromaps.accesswidener" } }
    }
}

loom.apply {
    accessWidenerPath.set(awFile)

    runs {
        maybeCreate("client").apply {
            client()
            // Do NOT let Loom write Eclipse *.launch files — they embed absolute machine
            // paths. The committed .vscode/launch.json (relative ${workspaceFolder}) is the
            // single source of truth for run/debug.
            ideConfigGenerated(false)
            runDir("runs/client")
        }
        maybeCreate("server").apply {
            server()
            ideConfigGenerated(false)
            runDir("runs/server")
        }
    }
}

// Loom creates each run's `runDir` lazily on first launch, but VS Code opens the
// debug terminal in that cwd BEFORE the program starts — so a never-yet-run config
// fails with "Starting directory (cwd) ... does not exist". Pre-create the dirs so
// the cwd always exists. Wired into (a) the Fabric preLaunchTask `configureLaunch`
// (runs before each launch) and (b) eclipse.synchronizationTasks (fresh IDE import).
val createFabricRunDirs = tasks.register("createFabricRunDirs") {
    description = "Pre-create Loom run directories so the IDE debug-terminal cwd exists before first launch."
    doLast {
        file("runs/client").mkdirs()
        file("runs/server").mkdirs()
    }
}
eclipse.synchronizationTasks(createFabricRunDirs)
tasks.matching { it.name == "configureLaunch" }.configureEach { dependsOn(createFabricRunDirs) }

// ecjCheck: run the Eclipse compiler over common + fabric main sources, with the same prefs as VS Code.
val ecj by configurations.creating
dependencies {
    ecj("org.eclipse.jdt:ecj:+")
}
tasks.register<JavaExec>("ecjCheck") {
    group = "verification"
    description = "Run the Eclipse (IDE) analyzer over common + fabric main sources and report its diagnostics."
    notCompatibleWithConfigurationCache("assembles the analysis classpath at execution time")
    dependsOn(tasks.named("compileJava"))
    classpath = ecj
    mainClass = "org.eclipse.jdt.internal.compiler.batch.Main"
    val exec = this
    doFirst {
        val main = sourceSets.main.get()
        val analysisCp = (main.compileClasspath.files + main.output.files)
                .filter { it.exists() }
                .joinToString(File.pathSeparator)
        // The source FILES, not the source dirs, so any source excludes apply here exactly as in
        // compileJava. Passed through an @argfile (forward slashes) to keep the Windows command line short.
        val ecjSources = project.layout.buildDirectory.file("tmp/ecjCheck/sources.txt").get().asFile
        ecjSources.parentFile.mkdirs()
        ecjSources.writeText(main.java.files.joinToString("\n") { it.absolutePath.replace('\\', '/') } + "\n")
        val srcDirs = listOf("@" + ecjSources.absolutePath.replace('\\', '/'))
        exec.args = listOf(
                "--release", "${project.extra["javaRelease"]}",
                "-proc:none",
                "-d", "none",
                "-properties", rootProject.file("tools/ecj.prefs").absolutePath,
                // No '-warn:' override — tools/ecj.prefs is the single source of truth for severities.
                // A CLI -warn:+token forces a category ON regardless of the prefs `ignore`, so the
                // framework-interop nullness categories would re-appear. nullanalysis=enabled in the
                // prefs already turns annotation-based analysis on for the genuine categories.
                "-annotationpath", "CLASSPATH",
                "-classpath", analysisCp,
        ) + srcDirs
    }
}
