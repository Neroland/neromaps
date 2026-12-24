package za.co.neroland.neromaps.demo;

//? if >=26.3 {
import java.util.ArrayList;
import java.util.List;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.BarrelBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;

import za.co.neroland.nerolandcore.demo.DemoBuildContext;
import za.co.neroland.nerolandcore.demo.DemoFootprint;
import za.co.neroland.nerolandcore.demo.DemoModule;
import za.co.neroland.nerolandcore.demo.DemoRegistry;

import za.co.neroland.neromaps.NeroMapsCommon;
import za.co.neroland.neromaps.atlas.WallPrint;
import za.co.neroland.neromaps.block.MapBlockProperties;
import za.co.neroland.neromaps.block.SignpostBlockEntity;
import za.co.neroland.neromaps.block.WallMapBlockEntity;
import za.co.neroland.neromaps.command.MapGallery;
import za.co.neroland.neromaps.registry.ModBlocks;
import za.co.neroland.neromaps.registry.ModDataComponents;
import za.co.neroland.neromaps.registry.ModItems;
import za.co.neroland.neromaps.server.tiles.CaptureService;

// NeroMaps' exhibit in a Neroland Core Nero Mods Demo world: a small landscape south of the path, and the blocks that
// map it. North: a printed wall map, the Cartography Desk and a Planet Globe. South: a Map Table in front of the
// landscape, with a signpost and trail markers in it. The maps are live and obey fog of war: each visitor sees the
// ground they have explored. Only blocks, frames and labels are placed; nothing about a player is read or stored.
public final class NeroMapsDemoModule implements DemoModule {

    private static final DemoFootprint FOOTPRINT = DemoFootprint.of(40, 33);

    // The landscape's rectangle, and the row of its trail.
    private static final int LAND_X0 = 3;
    private static final int LAND_X1 = 36;
    private static final int LAND_Z0 = 21;
    private static final int LAND_Z1 = 31;
    private static final int TRAIL_Z = 22;

    // The wall map: five panels wide, three high, 32 blocks a panel (one block a pixel).
    private static final int MAP_X0 = 5;
    private static final int MAP_X1 = 9;
    private static final int MAP_Z = 6;

    public static void register() {
        try {
            DemoRegistry.register(new NeroMapsDemoModule());
        } catch (RuntimeException | LinkageError e) {
            NeroMapsCommon.LOGGER.warn("[NeroMaps] demo module not registered: {}", e.getClass().getSimpleName());
        }
    }

    @Override
    public String modId() {
        return NeroMapsCommon.MOD_ID;
    }

    @Override
    public Component displayName() {
        return Component.translatable("demo.neromaps.name");
    }

    @Override
    public Identifier icon() {
        return Identifier.fromNamespaceAndPath(NeroMapsCommon.MOD_ID, "textures/item/atlas.png");
    }

    @Override
    public DemoFootprint footprint() {
        return FOOTPRINT;
    }

    @Override
    public List<Component> guide() {
        return List.of(Component.translatable("demo.neromaps.guide.1"),
                Component.translatable("demo.neromaps.guide.2"),
                Component.translatable("demo.neromaps.guide.3"));
    }

    @Override
    public void build(DemoBuildContext ctx) {
        landscape(ctx);
        wallMap(ctx);
        desk(ctx);
        globe(ctx);
        mapTable(ctx);
        signpost(ctx);
    }

    // ------------------------------------------------------------------------------------------- the stops

    private static void wallMap(DemoBuildContext ctx) {
        floor(ctx, 3, 5, 11, 12);
        backdrop(ctx, MAP_X0 - 1, MAP_X1 + 1, 5, MAP_Z - 1);
        List<BlockPos> panels = new ArrayList<>();
        for (int x = MAP_X0; x <= MAP_X1; x++) {
            for (int y = 2; y <= 4; y++) {
                panels.add(ctx.at(x, y, MAP_Z));
            }
        }
        MapGallery.placeWallMaps(ctx.level(), panels, Direction.SOUTH);
        ItemStack printed = new ItemStack(ModBlocks.WALL_MAP.get());
        printed.set(ModDataComponents.WALL_PRINT.get(), new WallPrint(CaptureService.dimension(ctx.level()),
                ctx.at(FOOTPRINT.sizeX() / 2, 0, 0).getX(), ctx.at(0, 0, FOOTPRINT.sizeZ() / 2).getZ(), 32));
        if (ctx.level().getBlockEntity(panels.get(0)) instanceof WallMapBlockEntity map) {
            map.placed(printed);
        }
        sign(ctx, "wall_map", 7, 6, MAP_Z);
    }

    private static void desk(DemoBuildContext ctx) {
        floor(ctx, 15, 5, 24, 12);
        backdrop(ctx, 15, 24, 4, 5);
        ctx.set(ctx.at(19, 1, 8), ModBlocks.CARTOGRAPHY_DESK.get().defaultBlockState()
                .setValue(MapBlockProperties.FACING, Direction.SOUTH));
        BlockPos barrel = ctx.at(21, 1, 8);
        ctx.set(barrel, Blocks.BARREL.defaultBlockState().setValue(BarrelBlock.FACING, Direction.UP));
        if (ctx.level().getBlockEntity(barrel) instanceof BarrelBlockEntity supplies) {
            supplies.setItem(0, new ItemStack(Items.PAPER, 64));
            supplies.setItem(1, new ItemStack(ModItems.ATLAS_BLANK.get(), 4));
            supplies.setItem(2, new ItemStack(Items.OAK_SIGN, 16));
            supplies.setItem(3, new ItemStack(ModItems.WAYPOINT_COMPASS.get()));
            supplies.setItem(4, new ItemStack(ModItems.SURVEY_KIT.get()));
            supplies.setChanged();
        }
        List<ItemStack> shown = List.of(new ItemStack(ModItems.ATLAS_BLANK.get()), new ItemStack(ModItems.ATLAS.get()),
                new ItemStack(ModItems.WAYPOINT_COMPASS.get()), new ItemStack(ModItems.SURVEY_KIT.get()));
        for (int i = 0; i < shown.size(); i++) {
            ItemFrame frame = new ItemFrame(ctx.level(), ctx.at(17 + i + i / 2, 3, 6), Direction.SOUTH);
            frame.setItem(shown.get(i), false);
            ctx.level().addFreshEntity(frame);
        }
        sign(ctx, "desk", 19, 5, 7);
    }

    private static void globe(DemoBuildContext ctx) {
        floor(ctx, 28, 5, 36, 12);
        backdrop(ctx, 28, 36, 4, 5);
        ctx.set(ctx.at(32, 1, 8), Blocks.CHISELED_POLISHED_BLACKSTONE.defaultBlockState());
        ctx.set(ctx.at(32, 2, 8), ModBlocks.PLANET_GLOBE.get().defaultBlockState());
        for (int x : new int[] {30, 34}) {
            ctx.set(ctx.at(x, 1, 7), Blocks.POLISHED_BLACKSTONE_WALL.defaultBlockState());
            ctx.set(ctx.at(x, 2, 7), Blocks.SOUL_LANTERN.defaultBlockState());
        }
        sign(ctx, "globe", 32, 4, 8);
    }

    private static void mapTable(DemoBuildContext ctx) {
        floor(ctx, 5, 18, 11, 20);
        ctx.set(ctx.at(8, 1, 19), ModBlocks.MAP_TABLE.get().defaultBlockState());
        sign(ctx, "map_table", 8, 3, 20);
    }

    private static void signpost(DemoBuildContext ctx) {
        BlockPos post = ctx.at(24, 2, TRAIL_Z - 1);
        ctx.set(post, ModBlocks.SIGNPOST.get().defaultBlockState().setValue(MapBlockProperties.PLATES, 2));
        if (ctx.level().getBlockEntity(post) instanceof SignpostBlockEntity named) {
            named.edit("Mirror Lake", 0, 1, true);
        }
        int[] xs = {5, 14, 20, 28, 34};
        for (int i = 0; i < xs.length; i++) {
            ctx.set(ctx.at(xs[i], 2, TRAIL_Z + 1), ModBlocks.TRAIL_MARKER.get().defaultBlockState()
                    .setValue(MapBlockProperties.COLOUR, i));
        }
        sign(ctx, "signpost", 24, 4, TRAIL_Z - 1);
    }

    // ------------------------------------------------------------------------------------------- the landscape

    // Something for the maps to draw: a lake with a beach, meadow, three kinds of tree, a trail, two houses, a field
    // and a stone hill with snow on it. Everything is placed by formula, so every demo world gets the same one.
    private static void landscape(DemoBuildContext ctx) {
        for (int x = LAND_X0; x <= LAND_X1; x++) {
            for (int z = LAND_Z0; z <= LAND_Z1; z++) {
                column(ctx, x, z);
            }
        }
        house(ctx, 6, 25, Blocks.BRICK_STAIRS.defaultBlockState(), Blocks.BRICK_SLAB.defaultBlockState());
        for (int x = 12; x <= 14; x++) {
            for (int z = 26; z <= 28; z++) {
                ctx.set(ctx.at(x, 2, z), Blocks.HAY_BLOCK.defaultBlockState());
            }
        }
        tree(ctx, 4, 24, 3, Blocks.OAK_LOG, Blocks.OAK_LEAVES);
        tree(ctx, 12, 30, 4, Blocks.CHERRY_LOG, Blocks.CHERRY_LEAVES);
        tree(ctx, 4, 30, 4, Blocks.BIRCH_LOG, Blocks.BIRCH_LEAVES);
        tree(ctx, 15, 24, 3, Blocks.CHERRY_LOG, Blocks.CHERRY_LEAVES);
        tree(ctx, 27, 30, 4, Blocks.OAK_LOG, Blocks.OAK_LEAVES);
    }

    private static void column(DemoBuildContext ctx, int x, int z) {
        double lx = (x - 20.5) / 4.6;
        double lz = (z - 27.5) / 3.0;
        double lake = Math.sqrt(lx * lx + lz * lz);
        if (lake < 1.0) {
            ctx.set(ctx.at(x, 1, z), Blocks.WATER.defaultBlockState());
            return;
        }
        int height = height(x, z);
        for (int y = 1; y < height; y++) {
            ctx.set(ctx.at(x, y, z), Blocks.STONE.defaultBlockState());
        }
        BlockState top;
        if (z == TRAIL_Z) {
            top = Blocks.DIRT_PATH.defaultBlockState();
        } else if (lake < 1.35) {
            top = Blocks.SAND.defaultBlockState();
        } else if (height >= 6) {
            top = Blocks.SNOW_BLOCK.defaultBlockState();
        } else if (height >= 4) {
            top = Blocks.STONE.defaultBlockState();
        } else {
            top = Blocks.GRASS_BLOCK.defaultBlockState();
        }
        ctx.set(ctx.at(x, height, z), top);
    }

    private static int height(int x, int z) {
        double d = Math.sqrt((x - 32.0) * (x - 32.0) + (z - 28.0) * (z - 28.0));
        return z <= TRAIL_Z + 1 ? 1 : 1 + (int) Math.round(Math.max(0.0, 6.5 - d * 1.15));
    }

    // A 5 x 5 house on the meadow: plank walls, a door towards the trail and a gabled roof.
    private static void house(DemoBuildContext ctx, int x0, int z0, BlockState stair, BlockState slab) {
        BlockState planks = Blocks.SPRUCE_PLANKS.defaultBlockState();
        for (int x = x0; x < x0 + 5; x++) {
            for (int z = z0; z < z0 + 5; z++) {
                boolean edge = x == x0 || x == x0 + 4 || z == z0 || z == z0 + 4;
                boolean corner = (x == x0 || x == x0 + 4) && (z == z0 || z == z0 + 4);
                for (int y = 2; edge && y <= 3; y++) {
                    ctx.set(ctx.at(x, y, z), corner ? Blocks.SPRUCE_LOG.defaultBlockState() : planks);
                }
            }
        }
        for (int z = z0 + 1; z <= z0 + 3; z++) {
            ctx.set(ctx.at(x0, 4, z), planks);
            ctx.set(ctx.at(x0 + 4, 4, z), planks);
        }
        for (int x = x0 - 1; x <= x0 + 5; x++) {
            ctx.set(ctx.at(x, 4, z0), stair.setValue(StairBlock.FACING, Direction.SOUTH));
            ctx.set(ctx.at(x, 5, z0 + 1), stair.setValue(StairBlock.FACING, Direction.SOUTH));
            ctx.set(ctx.at(x, 6, z0 + 2), slab);
            ctx.set(ctx.at(x, 5, z0 + 3), stair.setValue(StairBlock.FACING, Direction.NORTH));
            ctx.set(ctx.at(x, 4, z0 + 4), stair.setValue(StairBlock.FACING, Direction.NORTH));
        }
        for (int x : new int[] {x0, x0 + 4}) {
            ctx.set(ctx.at(x, 5, z0 + 2), planks);
        }
        BlockState door = Blocks.SPRUCE_DOOR.defaultBlockState().setValue(DoorBlock.FACING, Direction.SOUTH);
        ctx.level().setBlock(ctx.at(x0 + 2, 2, z0), door, Block.UPDATE_CLIENTS);
        ctx.level().setBlock(ctx.at(x0 + 2, 3, z0), door.setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER),
                Block.UPDATE_CLIENTS);
        ctx.set(ctx.at(x0 + 2, 2, z0 + 2), Blocks.LANTERN.defaultBlockState());
    }

    private static void tree(DemoBuildContext ctx, int x, int z, int trunk, Block log, Block leaves) {
        int base = height(x, z);
        BlockState leaf = leaves.defaultBlockState().setValue(LeavesBlock.PERSISTENT, true);
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                ctx.set(ctx.at(x + dx, base + trunk, z + dz), leaf);
                if (dx == 0 || dz == 0) {
                    ctx.set(ctx.at(x + dx, base + trunk + 1, z + dz), leaf);
                }
            }
        }
        for (int y = 1; y <= trunk; y++) {
            ctx.set(ctx.at(x, base + y, z), log.defaultBlockState());
        }
    }

    // ------------------------------------------------------------------------------------------- shared pieces

    private static void floor(DemoBuildContext ctx, int x0, int z0, int x1, int z1) {
        for (int x = x0; x <= x1; x++) {
            for (int z = z0; z <= z1; z++) {
                boolean edge = x == x0 || x == x1 || z == z0 || z == z1;
                ctx.set(ctx.at(x, 0, z), (edge ? Blocks.DEEPSLATE_TILES : Blocks.POLISHED_DEEPSLATE)
                        .defaultBlockState());
            }
        }
    }

    private static void backdrop(DemoBuildContext ctx, int x0, int x1, int top, int z) {
        for (int x = x0; x <= x1; x++) {
            for (int y = 1; y <= top; y++) {
                boolean edge = x == x0 || x == x1;
                ctx.set(ctx.at(x, y, z), (edge ? Blocks.POLISHED_DEEPSLATE : Blocks.POLISHED_BLACKSTONE_BRICKS)
                        .defaultBlockState());
            }
        }
    }

    private static void sign(DemoBuildContext ctx, String stop, int x, int y, int z) {
        ctx.guide(ctx.at(x, y, z), List.of(Component.translatable("demo.neromaps." + stop + ".title"),
                Component.translatable("demo.neromaps." + stop + ".try")));
    }
}
//?}
