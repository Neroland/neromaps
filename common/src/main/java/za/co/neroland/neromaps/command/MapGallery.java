package za.co.neroland.neromaps.command;

import java.util.List;
import java.util.OptionalInt;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.context.CommandContext;

import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

import za.co.neroland.neromaps.block.MapBlockProperties;
import za.co.neroland.neromaps.item.ChartData;
import za.co.neroland.neromaps.item.ChartFragment;
import za.co.neroland.neromaps.registry.ModBlocks;
import za.co.neroland.neromaps.registry.ModDataComponents;
import za.co.neroland.neromaps.registry.ModItems;
import za.co.neroland.neromaps.server.tiles.CaptureService;

/**
 * {@code /neromaps gallery} [+ {@code clear}]: a labelled showroom of every NeroMaps block and item, a few blocks east
 * of the sender, for screenshots and test worlds. Operators in creative only (checked here, in the body).
 *
 * <p>It is a photograph: it places blocks, item frames and label stands in a fixed footprint and nothing else. It
 * writes nothing to the player store (no waypoint, explored chunk, measured chunk, ink sheet, share or milestone), and
 * it never touches a block entity that is not one of NeroMaps' own. Running it again in the same spot rebuilds in
 * place; {@code clear}, run where {@code gallery} was run, sets exactly the footprint back to air and removes the
 * gallery's frames and labels in it. The Survey Office is NeroColonies' to build, so the gallery shows a plaque.
 *
 * <p>Layout (relative to the north-west corner {@code (x0, fy, z0)}): a back wall on row 0 with the wall maps (1 x 1,
 * 2 x 1 and 3 x 2) and the item frames on its south face; the free-standing blocks on row 4; the Survey Office plaque
 * on row 8.
 */
public final class MapGallery {

    private static final int OFFSET_EAST = 4;
    private static final int HALF_DEPTH = 5;
    static final int FOOT_MIN_X = -1;
    static final int FOOT_MAX_X = 22;
    static final int FOOT_MIN_Z = -1;
    static final int FOOT_MAX_Z = 10;
    static final int FOOT_HEIGHT = 5;
    /** The chart's mark label key (a translation key, as a fragment's mark must be). */
    static final String MARK_KEY = "neromaps.gallery.mark";
    /** The example fragment set's id. */
    static final String SET = "neromaps:gallery";

    private MapGallery() {
    }

    /** Places blank wall maps at the given positions, joined into arrays. The blocks behind them must be there already. */
    public static void placeWallMaps(ServerLevel level, List<BlockPos> maps, Direction facing) {
        BlockState map = ModBlocks.WALL_MAP.get().defaultBlockState().setValue(MapBlockProperties.FACING, facing);
        for (BlockPos p : maps) {
            level.setBlockAndUpdate(p, map);
        }
        for (BlockPos p : maps) {
            // each map joins its neighbours, whatever order they were placed in
            BlockState joined = Block.updateFromNeighbourShapes(level.getBlockState(p), level, p);
            level.setBlock(p, joined, Block.UPDATE_CLIENTS);
        }
    }

    static int build(CommandContext<CommandSourceStack> c) {
        CommandSourceStack source = c.getSource();
        ServerPlayer player = allowed(source);
        if (player == null) {
            return 0;
        }
        ServerLevel level = source.getLevel();
        BlockPos origin = player.blockPosition();
        int x0 = origin.getX() + OFFSET_EAST;
        int z0 = origin.getZ() - HALF_DEPTH;
        int fy = origin.getY();
        if (foreignContents(level, x0, z0, fy)) {
            source.sendFailure(Component.translatable("neromaps.gallery.occupied"));
            return 0;
        }
        removeGalleryEntities(level, x0, z0, fy);
        clearBlocks(level, x0, z0, fy);

        BlockState floor = Blocks.POLISHED_DEEPSLATE.defaultBlockState();
        BlockState rim = Blocks.DEEPSLATE_TILES.defaultBlockState();
        for (int dx = FOOT_MIN_X; dx <= FOOT_MAX_X; dx++) {
            for (int dz = FOOT_MIN_Z; dz <= FOOT_MAX_Z; dz++) {
                boolean edge = dx == FOOT_MIN_X || dx == FOOT_MAX_X || dz == FOOT_MIN_Z || dz == FOOT_MAX_Z;
                level.setBlockAndUpdate(new BlockPos(x0 + dx, fy, z0 + dz), edge ? rim : floor);
            }
        }

        // The back wall (row 0) and, on its south face, the wall map arrays.
        BlockState wall = Blocks.POLISHED_BLACKSTONE_BRICKS.defaultBlockState();
        for (int dx = 0; dx <= 21; dx++) {
            for (int dy = 1; dy <= 3; dy++) {
                level.setBlockAndUpdate(new BlockPos(x0 + dx, fy + dy, z0), wall);
            }
        }
        List<BlockPos> maps = new java.util.ArrayList<>();
        maps.add(new BlockPos(x0 + 1, fy + 2, z0 + 1));                       // 1 x 1
        maps.add(new BlockPos(x0 + 3, fy + 2, z0 + 1));                       // 2 x 1
        maps.add(new BlockPos(x0 + 4, fy + 2, z0 + 1));
        for (int dx = 6; dx <= 8; dx++) {                                       // 3 x 2
            maps.add(new BlockPos(x0 + dx, fy + 1, z0 + 1));
            maps.add(new BlockPos(x0 + dx, fy + 2, z0 + 1));
        }
        placeWallMaps(level, maps, Direction.SOUTH);
        label(level, new BlockPos(x0 + 1, fy + 3, z0 + 2), "neromaps.gallery.label.wall_map_1");
        label(level, new BlockPos(x0 + 3, fy + 3, z0 + 2), "neromaps.gallery.label.wall_map_2");
        label(level, new BlockPos(x0 + 7, fy + 3, z0 + 2), "neromaps.gallery.label.wall_map_3");

        // Every item, in frames on the back wall.
        List<ItemStack> items = items(level, x0, z0, fy);
        for (int i = 0; i < items.size(); i++) {
            BlockPos at = new BlockPos(x0 + 11 + i, fy + 2, z0 + 1);
            ItemFrame frame = new ItemFrame(level, at, Direction.SOUTH);
            frame.setItem(items.get(i));
            level.addFreshEntity(frame);
        }
        label(level, new BlockPos(x0 + 16, fy + 3, z0 + 2), "neromaps.gallery.label.items");

        // The free-standing blocks (row 4).
        placeLabelled(level, new BlockPos(x0 + 1, fy + 1, z0 + 4), ModBlocks.CARTOGRAPHY_DESK.get().defaultBlockState()
                .setValue(MapBlockProperties.FACING, Direction.NORTH), "neromaps.gallery.label.desk");
        placeLabelled(level, new BlockPos(x0 + 5, fy + 1, z0 + 4), ModBlocks.MAP_TABLE.get().defaultBlockState(),
                "neromaps.gallery.label.map_table");
        placeLabelled(level, new BlockPos(x0 + 9, fy + 1, z0 + 4), ModBlocks.PLANET_GLOBE.get().defaultBlockState(),
                "neromaps.gallery.label.globe");
        placeLabelled(level, new BlockPos(x0 + 13, fy + 1, z0 + 4), ModBlocks.SIGNPOST.get().defaultBlockState(),
                "neromaps.gallery.label.signpost");
        placeLabelled(level, new BlockPos(x0 + 17, fy + 1, z0 + 4), ModBlocks.TRAIL_MARKER.get().defaultBlockState(),
                "neromaps.gallery.label.trail_marker");

        // The Survey Office plaque (row 8): NeroColonies builds it, the gallery only names it.
        placeLabelled(level, new BlockPos(x0 + 9, fy + 1, z0 + 8), Blocks.CHISELED_POLISHED_BLACKSTONE.defaultBlockState(),
                "neromaps.gallery.label.survey_office");

        source.sendSuccess(() -> Component.translatable("neromaps.gallery.built"), false);
        return Command.SINGLE_SUCCESS;
    }

    static int clear(CommandContext<CommandSourceStack> c) {
        CommandSourceStack source = c.getSource();
        ServerPlayer player = allowed(source);
        if (player == null) {
            return 0;
        }
        ServerLevel level = source.getLevel();
        BlockPos origin = player.blockPosition();
        int x0 = origin.getX() + OFFSET_EAST;
        int z0 = origin.getZ() - HALF_DEPTH;
        int fy = origin.getY();
        if (foreignContents(level, x0, z0, fy)) {
            source.sendFailure(Component.translatable("neromaps.gallery.occupied"));
            return 0;
        }
        int entities = removeGalleryEntities(level, x0, z0, fy);
        int blocks = clearBlocks(level, x0, z0, fy);
        source.sendSuccess(() -> Component.translatable("neromaps.gallery.cleared", Integer.toString(blocks),
                Integer.toString(entities)), false);
        return Command.SINGLE_SUCCESS;
    }

    /** The sender, when they are a player, an operator and in creative; otherwise a refusal and {@code null}. */
    private static ServerPlayer allowed(CommandSourceStack source) {
        ServerPlayer player = source.getPlayer();
        if (player == null) {
            source.sendFailure(Component.translatable("neromaps.gallery.player_only"));
            return null;
        }
        //? if >=26.4 {
        if (!Commands.hasPermission(new net.minecraft.server.permissions.PermissionCheck.Require(
                net.minecraft.server.permissions.Permissions.COMMANDS_GAMEMASTER)).test(source) || !player.isCreative()) {
        //?} else {
        /*if (!Commands.hasPermission(Commands.LEVEL_GAMEMASTERS).test(source) || !player.isCreative()) {
        *///?}
            source.sendFailure(Component.translatable("neromaps.gallery.creative_op"));
            return null;
        }
        return player;
    }

    /** Every NeroMaps item: the chart and its fragment set point at the gallery itself. */
    private static List<ItemStack> items(ServerLevel level, int x0, int z0, int fy) {
        String dim = CaptureService.dimension(level);
        int ox = (x0 >> 4) - 1;
        int oz = (z0 >> 4) - 1;
        long[] cover = new long[ChartData.WORDS];
        for (int dz = 0; dz < 4; dz++) {
            for (int dx = 0; dx < 4; dx++) {
                int bit = dz * ChartData.SIDE + dx;
                cover[bit >> 6] |= 1L << (bit & 63);
            }
        }
        ChartData chart = ChartData.of(dim, ox, oz, cover,
                new ChartData.Mark(x0 + 1, OptionalInt.of(fy + 1), z0 + 4, MARK_KEY, true));
        List<ItemStack> out = new java.util.ArrayList<>();
        out.add(new ItemStack(ModItems.WAYPOINT_COMPASS.get()));
        out.add(new ItemStack(ModItems.SURVEY_KIT.get()));
        ItemStack chartStack = new ItemStack(ModItems.CHART.get());
        chartStack.set(ModDataComponents.CHART.get(), chart);
        out.add(chartStack);
        for (int i = 1; i <= 3; i++) {
            ItemStack f = new ItemStack(ModItems.CHART_FRAGMENT.get());
            f.set(ModDataComponents.CHART_FRAGMENT.get(), ChartFragment.of(SET, i, 3, chart));
            out.add(f);
        }
        out.add(new ItemStack(ModItems.ATLAS_BLANK.get()));
        out.add(new ItemStack(ModItems.ATLAS.get()));
        out.add(new ItemStack(ModItems.ATLAS_UPGRADE_PAGES.get()));
        out.add(new ItemStack(ModItems.ATLAS_UPGRADE_BINDING.get()));
        return out;
    }

    /** True when the footprint holds a block entity that is not one of NeroMaps' own blocks (a chest, say). */
    private static boolean foreignContents(ServerLevel level, int x0, int z0, int fy) {
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int dx = FOOT_MIN_X; dx <= FOOT_MAX_X; dx++) {
            for (int dz = FOOT_MIN_Z; dz <= FOOT_MAX_Z; dz++) {
                for (int dy = 0; dy <= FOOT_HEIGHT; dy++) {
                    p.set(x0 + dx, fy + dy, z0 + dz);
                    if (level.getBlockEntity(p) != null && !ours(level.getBlockState(p))) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    private static boolean ours(BlockState s) {
        return s.is(ModBlocks.WALL_MAP.get()) || s.is(ModBlocks.SIGNPOST.get()) || s.is(ModBlocks.PLANET_GLOBE.get())
                || s.is(ModBlocks.CARTOGRAPHY_DESK.get()) || s.is(ModBlocks.MAP_TABLE.get())
                || s.is(ModBlocks.TRAIL_MARKER.get());
    }

    /** Sets the footprint, floor layer up, to air. The ground below the floor is left alone. */
    private static int clearBlocks(ServerLevel level, int x0, int z0, int fy) {
        BlockState air = Blocks.AIR.defaultBlockState();
        int cleared = 0;
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        // top down, so nothing that needs support is left hanging for a tick
        for (int dy = FOOT_HEIGHT; dy >= 0; dy--) {
            for (int dx = FOOT_MIN_X; dx <= FOOT_MAX_X; dx++) {
                for (int dz = FOOT_MIN_Z; dz <= FOOT_MAX_Z; dz++) {
                    p.set(x0 + dx, fy + dy, z0 + dz);
                    if (!level.getBlockState(p).isAir()) {
                        level.setBlock(p, air, Block.UPDATE_CLIENTS);
                        cleared++;
                    }
                }
            }
        }
        return cleared;
    }

    /** Removes the gallery's label stands and item frames inside the footprint (those two entity kinds only). */
    private static int removeGalleryEntities(ServerLevel level, int x0, int z0, int fy) {
        AABB box = new AABB(x0 + FOOT_MIN_X, fy, z0 + FOOT_MIN_Z, x0 + FOOT_MAX_X + 1, fy + FOOT_HEIGHT + 3,
                z0 + FOOT_MAX_Z + 1);
        int removed = 0;
        for (ArmorStand stand : level.getEntitiesOfClass(ArmorStand.class, box)) {
            if (stand.isInvisible() && stand.isNoGravity()) {
                stand.discard();
                removed++;
            }
        }
        for (ItemFrame frame : level.getEntitiesOfClass(ItemFrame.class, box)) {
            frame.setItem(ItemStack.EMPTY); // discarded, never dropped
            frame.discard();
            removed++;
        }
        return removed;
    }

    private static void placeLabelled(ServerLevel level, BlockPos pos, BlockState state, String key) {
        level.setBlockAndUpdate(pos, state);
        label(level, pos.above(), key);
    }

    /** A floating label: an invisible, named, gravity-free armour stand. The text is a lang key, never player text. */
    private static void label(ServerLevel level, BlockPos pos, String key) {
        ArmorStand stand = new ArmorStand(level, pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5);
        stand.setCustomName(Component.translatable(key));
        stand.setCustomNameVisible(true);
        stand.setInvisible(true);
        stand.setNoGravity(true);
        //? if >=26.3 {
        stand.setPermanentlyInvulnerable(true);
        //?} else {
        /*stand.setInvulnerable(true);
        *///?}
        level.addFreshEntity(stand);
    }
}
