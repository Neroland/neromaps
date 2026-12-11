package za.co.neroland.neromaps.neoforge;

import net.minecraft.resources.Identifier;
import net.neoforged.bus.api.IEventBus;
//? if >=1.20.5 {
import net.neoforged.neoforge.client.event.ClientTickEvent;
//?}
//? if <26.4 {
/*import net.neoforged.neoforge.client.event.EntityRenderersEvent;
*///?}
//? if >=1.20.4 <26.4 {
/*import net.neoforged.neoforge.client.event.RegisterMenuScreensEvent;
*///?}
import net.neoforged.neoforge.client.event.RegisterClientCommandsEvent;
//? if >=1.20.5 <26.4 {
/*import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
*///?}
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.common.NeoForge;

import za.co.neroland.neromaps.NeroMapsCommon;
import za.co.neroland.neromaps.client.ClientCommands;
import za.co.neroland.neromaps.client.ClientMap;
import za.co.neroland.neromaps.client.ColourTables;
import za.co.neroland.neromaps.client.MapKeys;
import za.co.neroland.neromaps.client.hud.MinimapHud;

/**
 * NeoForge client-only setup: minimap HUD layer, key mappings, client tick and the client-only commands. Loaded
 * only on the physical client (the entry point gates on {@code Dist.CLIENT}).
 */
public final class NeoForgeClientSetup {

    private NeoForgeClientSetup() {
    }

    public static void init(IEventBus modEventBus) {
        za.co.neroland.neromaps.client.ClientState.install();
        //? if >=26.4 {
        modEventBus.addListener((net.neoforged.neoforge.client.event.RegisterHudLayersEvent event) -> event.registerAboveAll(
                Identifier.fromNamespaceAndPath(NeroMapsCommon.MOD_ID, "minimap"), g -> MinimapHud.render(g)));
        //?} else if >=1.20.5 {
        /*modEventBus.addListener((RegisterGuiLayersEvent event) -> event.registerAboveAll(
                Identifier.fromNamespaceAndPath(NeroMapsCommon.MOD_ID, "minimap"), (g, delta) -> MinimapHud.render(g)));
        *///?} else {
        /*modEventBus.addListener((net.neoforged.neoforge.client.event.RegisterGuiOverlaysEvent event) ->
                event.registerAboveAll(Identifier.fromNamespaceAndPath(NeroMapsCommon.MOD_ID, "minimap"),
                        (gui, graphics, delta, width, height) -> MinimapHud.render(graphics)));
        *///?}
        modEventBus.addListener((RegisterKeyMappingsEvent event) -> MapKeys.all().forEach(event::register));
        //? if >=26.4 {
        // 26.4 keeps menu screens and block entity renderers in client registries, filled through RegisterEvent.
        modEventBus.addListener(NeoForgeClientSetup::onRegisterClient);
        //?} else if >=1.20.4 {
        /*modEventBus.addListener((RegisterMenuScreensEvent event) -> event.register(
                za.co.neroland.neromaps.registry.ModMenus.CARTOGRAPHY_DESK.get(),
                za.co.neroland.neromaps.client.screen.CartographyDeskScreen::new));
        *///?} else {
        /*modEventBus.addListener((net.neoforged.fml.event.lifecycle.FMLClientSetupEvent event) ->
                event.enqueueWork(() -> net.minecraft.client.gui.screens.MenuScreens.register(
                        za.co.neroland.neromaps.registry.ModMenus.CARTOGRAPHY_DESK.get(),
                        za.co.neroland.neromaps.client.screen.CartographyDeskScreen::new)));
        *///?}
        //? if <26.4 {
        /*modEventBus.addListener((EntityRenderersEvent.RegisterRenderers event) -> {
            event.registerBlockEntityRenderer(za.co.neroland.neromaps.registry.ModBlockEntities.WALL_MAP.get(),
                    ctx -> new za.co.neroland.neromaps.client.render.WallMapRenderer());
            event.registerBlockEntityRenderer(za.co.neroland.neromaps.registry.ModBlockEntities.MAP_TABLE.get(),
                    ctx -> new za.co.neroland.neromaps.client.render.MapTableRenderer());
            event.registerBlockEntityRenderer(za.co.neroland.neromaps.registry.ModBlockEntities.PLANET_GLOBE.get(),
                    ctx -> new za.co.neroland.neromaps.client.render.PlanetGlobeRenderer());
        });
        *///?}
        // Register the colour table with the resource reload during startup. NeoForge freezes the listener list
        // after loading, so registering it lazily from the first client tick throws (MC-NEROMAPS-1).
        ClientMap.colourTablesRegisteredByLoader = true;
        //? if >=1.21.4 {
        modEventBus.addListener((net.neoforged.neoforge.client.event.AddClientReloadListenersEvent event) ->
                event.addListener(Identifier.fromNamespaceAndPath(NeroMapsCommon.MOD_ID, "colour_tables"),
                        ColourTables.INSTANCE));
        //?} else {
        /*modEventBus.addListener((net.neoforged.neoforge.client.event.RegisterClientReloadListenersEvent event) ->
                event.registerReloadListener(ColourTables.INSTANCE));
        *///?}
        //? if >=1.20.5 {
        NeoForge.EVENT_BUS.addListener((ClientTickEvent.Post event) -> ClientMap.tick());
        //?} else {
        /*NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.TickEvent.ClientTickEvent event) -> {
            if (event.phase == net.neoforged.neoforge.event.TickEvent.Phase.END) {
                ClientMap.tick();
            }
        });
        *///?}
        NeoForge.EVENT_BUS.addListener((RegisterClientCommandsEvent event) ->
                ClientCommands.register(event.getDispatcher()));
    }
    //? if >=26.4 {

    private static void onRegisterClient(net.neoforged.neoforge.registries.RegisterEvent event) {
        event.register(net.minecraft.client.core.registries.ClientRegistries.MENU_SCREEN, helper ->
                helper.register(net.minecraft.core.registries.BuiltInRegistries.MENU.getKey(
                        za.co.neroland.neromaps.registry.ModMenus.CARTOGRAPHY_DESK.get()),
                        (net.minecraft.client.gui.screens.MenuScreens.ScreenConstructor<
                                za.co.neroland.neromaps.menu.CartographyDeskMenu,
                                za.co.neroland.neromaps.client.screen.CartographyDeskScreen>)
                                za.co.neroland.neromaps.client.screen.CartographyDeskScreen::new));
        event.register(net.minecraft.client.core.registries.ClientRegistries.BLOCK_ENTITY_RENDERER, helper -> {
            blockEntityRenderer(helper, za.co.neroland.neromaps.registry.ModBlockEntities.WALL_MAP.get(),
                    ctx -> new za.co.neroland.neromaps.client.render.WallMapRenderer());
            blockEntityRenderer(helper, za.co.neroland.neromaps.registry.ModBlockEntities.MAP_TABLE.get(),
                    ctx -> new za.co.neroland.neromaps.client.render.MapTableRenderer());
            blockEntityRenderer(helper, za.co.neroland.neromaps.registry.ModBlockEntities.PLANET_GLOBE.get(),
                    ctx -> new za.co.neroland.neromaps.client.render.PlanetGlobeRenderer());
        });
    }

    private static <T extends net.minecraft.world.level.block.entity.BlockEntity,
            S extends net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState>
            void blockEntityRenderer(net.neoforged.neoforge.registries.RegisterEvent.RegisterHelper<
                    net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider<?, ?>> helper,
                    net.minecraft.world.level.block.entity.BlockEntityType<? extends T> type,
                    net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider<T, S> provider) {
        helper.register(net.minecraft.core.registries.BuiltInRegistries.BLOCK_ENTITY_TYPE.getKey(type), provider);
    }
    //?}
}
