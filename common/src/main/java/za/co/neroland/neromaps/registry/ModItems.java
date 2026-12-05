package za.co.neroland.neromaps.registry;

import java.util.function.Supplier;

import net.minecraft.core.registries.Registries;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;

import za.co.neroland.nerolandcore.registry.RegistrationProvider;
import za.co.neroland.nerolandcore.registry.RegistrationProvider.RegistryEntry;

import za.co.neroland.neromaps.NeroMapsCommon;
import za.co.neroland.neromaps.atlas.AtlasItem;
import za.co.neroland.neromaps.atlas.AtlasUpgradeItem;
import za.co.neroland.neromaps.item.ChartFragmentItem;
import za.co.neroland.neromaps.item.ChartItem;
import za.co.neroland.neromaps.item.SurveyKitItem;
import za.co.neroland.neromaps.item.TooltipBlockItem;
import za.co.neroland.neromaps.item.WaypointCompassItem;

/**
 * NeroMaps items, registered through Core's registration seam: the Waypoint Compass, the six block items,
 * the atlas (blank and filled) and its two upgrades, the Survey Kit (Instrument Maps), and the Chart and Chart
 * Fragment (Charts; registered but not in the creative tab, since an empty chart or fragment is unreadable).
 */
public final class ModItems {

    public static final RegistrationProvider<Item> ITEMS =
            RegistrationProvider.get(Registries.ITEM, NeroMapsCommon.MOD_ID);

    public static final RegistryEntry<Item> WAYPOINT_COMPASS = ITEMS.register(MapIds.WAYPOINT_COMPASS,
            key -> new WaypointCompassItem(new Item.Properties().setId(key).stacksTo(1)));

    public static final RegistryEntry<Item> SURVEY_KIT = ITEMS.register(MapIds.SURVEY_KIT,
            key -> new SurveyKitItem(new Item.Properties().setId(key).stacksTo(1)));

    /** Charts are made at the desk or handed out by other mods; neither is in the creative tab (the tab has no data). */
    public static final RegistryEntry<Item> CHART = ITEMS.register(MapIds.CHART,
            key -> new ChartItem(new Item.Properties().setId(key).stacksTo(1)));
    public static final RegistryEntry<Item> CHART_FRAGMENT = ITEMS.register(MapIds.CHART_FRAGMENT,
            key -> new ChartFragmentItem(new Item.Properties().setId(key).stacksTo(1)));

    public static final RegistryEntry<Item> CARTOGRAPHY_DESK = block(MapIds.CARTOGRAPHY_DESK, ModBlocks.CARTOGRAPHY_DESK);
    public static final RegistryEntry<Item> WALL_MAP = block(MapIds.WALL_MAP, ModBlocks.WALL_MAP);
    public static final RegistryEntry<Item> SIGNPOST = block(MapIds.SIGNPOST, ModBlocks.SIGNPOST);
    public static final RegistryEntry<Item> MAP_TABLE = block(MapIds.MAP_TABLE, ModBlocks.MAP_TABLE);
    public static final RegistryEntry<Item> TRAIL_MARKER = block(MapIds.TRAIL_MARKER, ModBlocks.TRAIL_MARKER);
    public static final RegistryEntry<Item> PLANET_GLOBE = ITEMS.register(MapIds.PLANET_GLOBE,
            key -> new TooltipBlockItem(ModBlocks.PLANET_GLOBE.get(),
                    new Item.Properties().setId(key).useBlockDescriptionPrefix()));

    public static final RegistryEntry<Item> ATLAS_BLANK = ITEMS.register(MapIds.ATLAS_BLANK,
            key -> new AtlasItem(new Item.Properties().setId(key).stacksTo(16), true));
    public static final RegistryEntry<Item> ATLAS = ITEMS.register(MapIds.ATLAS,
            key -> new AtlasItem(new Item.Properties().setId(key).stacksTo(1), false));
    public static final RegistryEntry<Item> ATLAS_UPGRADE_PAGES = ITEMS.register(MapIds.ATLAS_UPGRADE_PAGES,
            key -> new AtlasUpgradeItem(new Item.Properties().setId(key), false));
    public static final RegistryEntry<Item> ATLAS_UPGRADE_BINDING = ITEMS.register(MapIds.ATLAS_UPGRADE_BINDING,
            key -> new AtlasUpgradeItem(new Item.Properties().setId(key).stacksTo(16), true));

    private ModItems() {
    }

    private static RegistryEntry<Item> block(String id, Supplier<Block> block) {
        return ITEMS.register(id, key -> new BlockItem(block.get(),
                new Item.Properties().setId(key).useBlockDescriptionPrefix()));
    }

    /** Forces registration and queues the items in NeroMaps' creative tab (common init step 3). */
    public static void init() {
        ModCreativeTab.add(CARTOGRAPHY_DESK::get);
        ModCreativeTab.add(WALL_MAP::get);
        ModCreativeTab.add(MAP_TABLE::get);
        ModCreativeTab.add(SIGNPOST::get);
        ModCreativeTab.add(TRAIL_MARKER::get);
        ModCreativeTab.add(PLANET_GLOBE::get);
        ModCreativeTab.add(ATLAS_BLANK::get);
        ModCreativeTab.add(ATLAS::get);
        ModCreativeTab.add(ATLAS_UPGRADE_PAGES::get);
        ModCreativeTab.add(ATLAS_UPGRADE_BINDING::get);
        ModCreativeTab.add(WAYPOINT_COMPASS::get);
        ModCreativeTab.add(SURVEY_KIT::get);
    }
}
