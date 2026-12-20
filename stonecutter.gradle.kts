// Stonecutter controller: the root project's build script (Stonecutter repoints rootProject.buildFileName here).
// The shared node configuration (Java release per line, repositories, common/ processing and renames, resource
// overlays, legacy datapack rewrites, Eclipse projects) is za.co.neroland.controller; this file holds what NeroMaps
// does differently.
plugins {
    id("za.co.neroland.controller")
}

// The version checked out in the IDE / used by a plain `build`. Switch with the generated
// `stonecutterSwitchTo<v>` tasks (or the IDE button). A string LITERAL: Stonecutter rewrites it in place on switch.
stonecutter active "26.4.1"

neroland {
    dependsOnCore = true
    // No recipe viewer integration, no Blockbench models, no generated assets.
    recipeViewers = false
    syncModels = false
    genAssetsScripts = emptyList()
    // The NeroLink module's wiki section serves the bundled wiki/ pages.
    wikiResources = true
    mixinConfigs = listOf("neromaps-common.mixins.json", "neromaps-gui.mixins.json")
    // NeoForge mods.toml uses `mandatory` below 1.20.5.
    legacyDependencyBelow = "1.20.5"
    forgeJarJarMetadataSplit = false
    // 1.20.x Fabric cells share the 1.21.1 access widener.
    fabricLegacyAccessWidener = { if (it == "1.20" || it.startsWith("1.20.")) "1.21.1.accesswidener" else "$it.accesswidener" }
    legacyItemModels = false
    legacyLootMatchTool = false

    // Mechanical renames for older lines, applied after Neroland Core's baseline.
    rename("1.20.5", """void saveAdditional\(((?:net\.minecraft\.nbt\.)?CompoundTag \w+), (?:net\.minecraft\.core\.)?HolderLookup\.Provider registries\)""", "void saveAdditional(\$1)")
    rename("1.20.5", """protected void loadAdditional\(((?:net\.minecraft\.nbt\.)?CompoundTag \w+), (?:net\.minecraft\.core\.)?HolderLookup\.Provider registries\)""", "public void load(\$1)")
    rename("1.20.5", """super\.saveAdditional\((\w+), registries\)""", "super.saveAdditional(\$1)")
    rename("1.20.5", """super\.loadAdditional\((\w+), registries\)""", "super.load(\$1)")
    rename("1.20.5", """(ValueInput|ValueOutput)\.of\((\w+), registries\)""", "\$1.of(\$2, null)")
    rename("1.20.5", """CompoundTag getUpdateTag\(HolderLookup\.Provider registries\)""", "CompoundTag getUpdateTag()")
    rename("1.20.5", """super\.getUpdateTag\(registries\)""", "super.getUpdateTag()")
    rename("1.20.5", """saveCustomOnly\(registries\)""", "saveWithoutMetadata()")
    rename("1.20.5", """import net\.minecraft\.world\.level\.chunk\.status\.ChunkStatus;""", "import net.minecraft.world.level.chunk.ChunkStatus;")
    rename("1.20.5", """\.getEffect\(\)\.value\(\)""", ".getEffect()")
    rename("1.20.5", """\bprotected (BlockState rotate|BlockState mirror|RenderShape getRenderShape|BlockState updateShape|void onRemove|VoxelShape getShape)\(""", "public \$1(")
    rename("1.20.5", """protected InteractionResult useWithoutItem\((BlockState state, Level level, BlockPos pos, Player player,)\s*BlockHitResult""", "public InteractionResult use(\$1 net.minecraft.world.InteractionHand hand, BlockHitResult")
    rename("1.20.5", """\bc\.vertex\(pose,""", "c.vertex(pose.pose(),")
    rename("1.20.5", """\.normal\(pose,""", ".normal(pose.normal(),")
    rename("1.20.5", """(Type<(\w+)> TYPE\s*=\s*Wire\.type\([^;\r\n]+)\);""", "\$1, \$2.class);")
    rename("1.20.5", """\b(\w+)\.get\((ModDataComponents\.[A-Z_]+)\.get\(\)\)""", "\$2.read(\$1)")
    rename("1.20.5", """\b(\w+)\.set\((ModDataComponents\.[A-Z_]+)\.get\(\),\s*""", "\$2.write(\$1, ")
    rename("1.20.5", """\.getOrThrow\(\)""", ".result().orElseThrow()")
    // 1.21.2 made blocks/items carry their registry key in their Properties (mandatory .setId(key)); before
    // it the method does not exist and the id comes from registration alone.
    rename("1.21.2", """\.setId\(key\)""", "")
    // --- Renames carried over from the template (generic, no class of this mod referenced) ---
    // 1.21.11 moved RenderType into renderer.rendertype and its factories into RenderTypes.
    rename("1.21.11", """import net\.minecraft\.client\.renderer\.rendertype\.RenderTypes;\r?\n""", "")
    rename("1.21.11", """net\.minecraft\.client\.renderer\.rendertype\.RenderType\b""", "net.minecraft.client.renderer.RenderType")
    rename("1.21.11", """\bRenderTypes\.(entity\w*)\(""", "RenderType.\$1(")
    // 26.1 moved CameraRenderState into renderer.state.level, and renamed GuiGraphics' centred text and outline.
    rename("26.1", """net\.minecraft\.client\.renderer\.state\.level\.CameraRenderState""", "net.minecraft.client.renderer.state.CameraRenderState")
    rename("26.1", """\bg\.centeredText\(""", "g.drawCenteredString(")
    // GuiGraphics' outline was renderOutline, except on 1.21.9-1.21.10 (submitOutline).
    rename("1.21.11", """\bg\.outline\(""", "g.submitOutline(")
    rename("1.21.9", """\bg\.submitOutline\(""", "g.renderOutline(")
    rename("26.1", """\bg\.outline\(""", "g.renderOutline(")
    // 1.21.9's authlib made GameProfile a record (name()); before it the accessor is getName().
    rename("1.21.9", """getGameProfile\(\)\.name\(\)""", "getGameProfile().getName()")
    // 1.21.11 replaced the integer permission levels with PermissionCheck; before it, ask for level 2 directly.
    rename("1.21.11", """Commands\.hasPermission\(Commands\.LEVEL_GAMEMASTERS\)\.test\((\w+)\.createCommandSourceStack\(\)\)""", "\$1.hasPermissions(Commands.LEVEL_GAMEMASTERS)")
    rename("1.21.11", """\.requires\(Commands\.hasPermission\(Commands\.LEVEL_GAMEMASTERS\)\)""", ".requires(s -> s.hasPermission(Commands.LEVEL_GAMEMASTERS))")
    rename("1.21.11", """Commands\.hasPermission\(Commands\.LEVEL_GAMEMASTERS\)\.test\((\w+)\.getSource\(\)\)""", "\$1.getSource().hasPermission(Commands.LEVEL_GAMEMASTERS)")
    rename("1.21.11", """Commands\.hasPermission\(Commands\.LEVEL_GAMEMASTERS\)\.test\((\w+)\)""", "\$1.hasPermission(Commands.LEVEL_GAMEMASTERS)")
    // 1.21.5 renamed Entity.moveTo(x, y, z, yaw, pitch) to snapTo.
    rename("1.21.5", """\.snapTo\(""", ".moveTo(")
    // ServerPlayer.level() returns the ServerLevel from 1.21.6; before it that is serverLevel().
    rename("1.21.6", """\bServerLevel (\w+) = (\w+)\.level\(\);""", "ServerLevel \$1 = \$2.serverLevel();")
    rename("1.21.6", """\bplayer\.level\(\)\.players\(\)""", "player.serverLevel().players()")
    // 1.21.2 added Item.Properties.useBlockDescriptionPrefix(); before it a BlockItem already uses the block's name.
    rename("1.21.2", """\.useBlockDescriptionPrefix\(\)""", "")
    // 1.21.6 GUI pipelines: before it, blit took a RenderType factory; RenderPipelines arrived at 1.21.5.
    rename("1.21.6", """\bRenderPipelines\.GUI_TEXTURED\b""", "net.minecraft.client.renderer.RenderType::guiTextured")
    rename("1.21.5", """import net\.minecraft\.client\.renderer\.RenderPipelines;\r?\n""", "")
    // Before 1.21.9 block-entity renderers draw from one render(..) call; the client/render/compat look-alikes
    // run the renderers' extract + submit steps from it (see LegacyBlockEntityRenderer). Same as NeroArcade.
    rename("1.21.9", """import net\.minecraft\.client\.renderer\.(?:blockentity\.state\.|feature\.|state\.)?(SubmitNodeCollector|BlockEntityRenderState|ModelFeatureRenderer|CameraRenderState);""", "import za.co.neroland.neromaps.client.render.compat.\$1;")
    rename("1.21.9", """implements(\s+)BlockEntityRenderer<""", "implements\$1za.co.neroland.neromaps.client.render.compat.LegacyBlockEntityRenderer<")
    rename("1.21.9", """\bBlockEntityRenderer\.super\.""", "za.co.neroland.neromaps.client.render.compat.LegacyBlockEntityRenderer.super.")
    // 26.1 renamed the GUI render passes to extract*; before it container screens draw through renderBg(..)
    // (client/screen/compat/LegacyContainerScreen runs the screens' extractContents(..) from there).
    rename("26.1", """extends(\s+)AbstractContainerScreen<""", "extends\$1za.co.neroland.neromaps.client.screen.compat.LegacyContainerScreen<")
    rename("26.1", """\bextractLabels\(""", "renderLabels(")
}
