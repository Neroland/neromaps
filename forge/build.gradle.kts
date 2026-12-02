import za.co.neroland.gradle.nerolandNode

// A MinecraftForge node (:forge:<mc>). Everything shared - ForgeGradle, JarJar, the legacy renamer, common/ source,
// Maven publishing, Neroland Core, Sentry, mods.toml tokens, the wiki bundle, runs, ecjCheck - is
// za.co.neroland.forge; this file holds what NeroMaps does differently.
plugins {
    id("za.co.neroland.forge")
}

// Below 1.20.5 the jar manifest names only the common mixin config; the GUI overlay config is a 1.21.6+ feature.
if (nerolandNode.eval("<1.20.5")) {
    tasks.named<Jar>("jar") {
        manifest.attributes(mapOf("MixinConfigs" to "neromaps-common.mixins.json"))
    }
}
