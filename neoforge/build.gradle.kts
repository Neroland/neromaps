import za.co.neroland.gradle.nerolandNode

// A NeoForge node (:neoforge:<mc>). Everything shared - ModDevGradle, the jar name, common/ source, Maven publishing,
// Neroland Core, Sentry JarJar, unit tests, neoforge.mods.toml tokens, the wiki bundle, runs, ecjCheck - is
// za.co.neroland.neoforge; this file holds what NeroMaps does differently.
//
// 26.2 note: until NeoForge 26.2 is on the public Maven, self-build the 26.2.x branch
// (`./gradlew :neoforge:publishToMavenLocal`) and set neo_version_26.2 to the version it prints.
plugins {
    id("za.co.neroland.neoforge")
}

// The unit tests read fixtures from common/src/test/resources.
sourceSets.test.get().resources.srcDir("${rootProject.projectDir}/common/src/test/resources")

tasks.named<Test>("test") {
    // Minecraft 1.20.2's registries refuse to initialise without a game bootstrap, which these plain-JVM tests
    // do not run. The suites that build registry keys (fake layer worlds) run on every other cell.
    if (nerolandNode.mc == "1.20.2") {
        filter {
            excludeTestsMatching("za.co.neroland.neromaps.link.MapsLinkLayersTest")
            excludeTestsMatching("za.co.neroland.neromaps.server.layers.LayerItemsTest")
            excludeTestsMatching("za.co.neroland.neromaps.server.layers.Protocol2ServicesTest")
        }
    }
}
