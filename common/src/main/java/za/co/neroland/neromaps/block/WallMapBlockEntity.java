package za.co.neroland.neromaps.block;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

import org.jetbrains.annotations.Nullable;

import za.co.neroland.neromaps.atlas.PooledCoverage;
import za.co.neroland.neromaps.atlas.WallPrint;
import za.co.neroland.neromaps.item.ChartData;
import za.co.neroland.neromaps.registry.ModBlockEntities;
import za.co.neroland.neromaps.registry.ModDataComponents;
import za.co.neroland.neromaps.registry.ModSounds;
import za.co.neroland.neromaps.store.InkItem;
import za.co.neroland.neromaps.store.InkLimits;
import za.co.neroland.neromaps.survival.PlacedIndex;

/**
 * One panel of a wall-map array. Stores the array's {@link WallPrint} (an area and a dimension), the print's stamp
 * (game time of placement, so the newest print wins when two arrays join) and this panel's place in the array. No
 * owner, no player name, nothing a player typed but the note texts of printed ink. The server re-lays the array out
 * when a panel's connection mask changes; the client reads the same fields from the update tag.
 *
 * <p>Map ink printed onto the array is a copy: each panel keeps the items of the printed sheet that cross its own
 * area (at most {@link InkLimits#MAX_PANEL_ITEMS} items and {@link InkLimits#MAX_PANEL_POINTS} points), with no
 * sheet id, name or author, and the print it was made on: it shows only while the array still shows that print (a
 * new print hides it; a chunk loading late never loses it). It is world data, like the print itself, and stays when
 * its author's data is erased. A new ink print replaces it; the clear action removes it.
 *
 * <p><b>Pooled charts.</b> Every panel also keeps a copy of the array's {@link PooledCoverage}: the chunks of Charts
 * players pinned to the wall, in the dimension it shows. The wall draws those to anyone who looks at it. The pool names
 * nobody (one dimension id and region bits), so it is world data too. Arrays that join pool their charts together;
 * a new print of another dimension drops the pool. Clients learn only how many chunks are pooled, never which.
 */
public class WallMapBlockEntity extends BlockEntity {

    /** Largest array side. */
    public static final int MAX_SIDE = 8;

    private @Nullable WallPrint print;
    private long stamp;
    private int col;
    private int row;
    private int cols = 1;
    private int rows = 1;
    private boolean dirty = true;
    private int lastMask = -1;
    private int ticks;
    /** The printed ink crossing this panel (owner-less copy, world data). */
    private List<InkItem> ink = List.of();
    /** The print the ink was made on; the ink shows only while {@link #print} is the same. */
    private @Nullable WallPrint inkPrint;

    /** The array's pooled chart coverage (server; every member holds the same copy). */
    private PooledCoverage pool = PooledCoverage.EMPTY;
    /** Pooled chunks: the server's count, and the client's only knowledge of the pool. */
    private int pooledChunks;

    private static final com.mojang.serialization.Codec<List<InkItem>> INK_CODEC = InkItem.CODEC.listOf();

    public WallMapBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.WALL_MAP.get(), pos, state);
    }

    public @Nullable WallPrint print() {
        return print;
    }

    public int col() {
        return col;
    }

    public int row() {
        return row;
    }

    public int cols() {
        return cols;
    }

    public int rows() {
        return rows;
    }

    /** The array's pooled coverage (server side; empty on the client). */
    public PooledCoverage pool() {
        return pool;
    }

    /** How many chunks are pooled on the array (both sides; the client knows nothing else about the pool). */
    public int pooledChunks() {
        return pooledChunks;
    }

    /** The ink printed on this panel (block coordinates of the printed area). */
    public List<InkItem> ink() {
        return ink;
    }

    /** True when this panel has printed ink made on the print it shows now. */
    public boolean inkShown() {
        return !ink.isEmpty() && print != null && print.equals(inkPrint);
    }

    /** Placed from an item: a printed wall map brings its print (and wins the array). */
    public void placed(ItemStack stack) {
        WallPrint p = stack.get(ModDataComponents.WALL_PRINT.get());
        if (p != null && level != null) {
            print = p;
            stamp = level.getGameTime() + 1;
            setChanged();
            SoundEvent e = ModSounds.get("wall_map.set");
            if (e != null) {
                level.playSound(null, worldPosition, e, SoundSource.BLOCKS, 0.8f, 1f);
            }
        }
        dirty = true;
    }

    public void serverTick() {
        if (!(level instanceof ServerLevel sl)) {
            return;
        }
        if (++ticks % 20 == 0) {
            PlacedIndex.touchWallMap(sl, worldPosition, print != null);
        }
        int mask = getBlockState().getValue(MapBlockProperties.MASK);
        if (dirty || mask != lastMask) {
            dirty = false;
            lastMask = mask;
            relayout(sl);
        }
    }

    /** Flood the coplanar array this panel belongs to and give every member its place and the newest print. */
    private void relayout(ServerLevel sl) {
        Direction right = WallMapBlock.right(getBlockState().getValue(MapBlockProperties.FACING));
        List<WallMapBlockEntity> members = members(sl);
        int minU = Integer.MAX_VALUE;
        int maxU = Integer.MIN_VALUE;
        int minV = Integer.MAX_VALUE;
        int maxV = Integer.MIN_VALUE;
        WallPrint best = null;
        long bestStamp = Long.MIN_VALUE;
        for (WallMapBlockEntity m : members) {
            int u = along(m.worldPosition, right);
            int v = m.worldPosition.getY();
            minU = Math.min(minU, u);
            maxU = Math.max(maxU, u);
            minV = Math.min(minV, v);
            maxV = Math.max(maxV, v);
            if (m.print != null && m.stamp > bestStamp) {
                best = m.print;
                bestStamp = m.stamp;
            }
        }
        int c = maxU - minU + 1;
        int r = maxV - minV + 1;
        PooledCoverage pooled = PooledCoverage.EMPTY;
        if (best != null) {
            for (WallMapBlockEntity m : members) {
                pooled = pooled.union(m.pool, best.dimension());
            }
        }
        for (WallMapBlockEntity m : members) {
            m.setPool(pooled);
            m.apply(best, bestStamp == Long.MIN_VALUE ? 0 : bestStamp, along(m.worldPosition, right) - minU,
                    maxV - m.worldPosition.getY(), c, r);
            m.lastMask = m.getBlockState().getValue(MapBlockProperties.MASK);
            m.dirty = false;
        }
    }

    /** The panels of the coplanar array this panel belongs to (itself included), at most 8 x 8. */
    private List<WallMapBlockEntity> members(ServerLevel sl) {
        BlockState self = getBlockState();
        Direction facing = self.getValue(MapBlockProperties.FACING);
        Direction right = WallMapBlock.right(facing);
        List<WallMapBlockEntity> members = new ArrayList<>();
        Set<BlockPos> seen = new HashSet<>();
        ArrayDeque<BlockPos> open = new ArrayDeque<>();
        open.add(worldPosition);
        seen.add(worldPosition);
        while (!open.isEmpty() && members.size() < MAX_SIDE * MAX_SIDE) {
            BlockPos p = open.poll();
            BlockState st = sl.getBlockState(p);
            if (!st.is(self.getBlock()) || st.getValue(MapBlockProperties.FACING) != facing
                    || !(sl.getBlockEntity(p) instanceof WallMapBlockEntity be)) {
                continue;
            }
            members.add(be);
            for (Direction d : new Direction[] {Direction.UP, Direction.DOWN, right, right.getOpposite()}) {
                BlockPos n = p.relative(d);
                if (Math.abs(along(n, right) - along(worldPosition, right)) < MAX_SIDE
                        && Math.abs(n.getY() - worldPosition.getY()) < MAX_SIDE && seen.add(n)
                        && sl.isLoaded(n)) {
                    open.add(n);
                }
            }
        }
        return members;
    }

    /**
     * Prints map ink onto the whole array: each panel keeps the items crossing its own area, up to the panel caps,
     * replacing any ink it had. The caller has checked that the items belong to the print's dimension. Returns how many
     * items landed on at least one panel.
     */
    public int printInk(List<InkItem> items) {
        if (!(level instanceof ServerLevel sl) || print == null) {
            return 0;
        }
        relayout(sl); // the array as it stands now
        java.util.Set<Integer> used = new HashSet<>();
        for (WallMapBlockEntity m : members(sl)) {
            if (m.print == null) {
                continue;
            }
            int x0 = m.print.panelMinX(m.col, m.cols);
            int z0 = m.print.panelMinZ(m.row, m.rows);
            int span = m.print.span();
            List<InkItem> mine = new ArrayList<>();
            int points = 0;
            for (int i = 0; i < items.size(); i++) {
                InkItem it = items.get(i);
                if (!it.touches(x0, z0, x0 + span, z0 + span)) {
                    continue;
                }
                if (mine.size() >= InkLimits.MAX_PANEL_ITEMS
                        || points + it.pointCount() > InkLimits.MAX_PANEL_POINTS) {
                    break;
                }
                mine.add(it);
                points += it.pointCount();
                used.add(i);
            }
            m.setInk(List.copyOf(mine), m.print);
        }
        return used.size();
    }

    /**
     * Pins a chart to the whole array: the covered chunks inside the array's printed area join the pool (the chart
     * itself is not used up). The caller has checked the policy and the player's permission.
     */
    public PooledCoverage.Outcome poolChart(ChartData chart) {
        if (!(level instanceof ServerLevel sl) || print == null) {
            return new PooledCoverage.Outcome(PooledCoverage.Kind.WRONG_WORLD, 0, pool);
        }
        relayout(sl); // the array as it stands now
        int[] area = chunkArea(print, cols, rows);
        PooledCoverage.Outcome out = pool.merge(chart, print.dimension(), area[0], area[1], area[2], area[3]);
        if (out.kind() == PooledCoverage.Kind.MERGED) {
            for (WallMapBlockEntity m : members(sl)) {
                m.setPool(out.pool());
            }
        }
        return out;
    }

    /** Empties the pool of every panel of the array; true when there was anything to clear. */
    public boolean clearPool() {
        if (!(level instanceof ServerLevel sl)) {
            return false;
        }
        boolean any = false;
        for (WallMapBlockEntity m : members(sl)) {
            any |= !m.pool.isEmpty();
            m.setPool(PooledCoverage.EMPTY);
        }
        return any;
    }

    /**
     * The chunk rectangle {minX, minZ, maxX, maxZ} (inclusive) an array of {@code cols} x {@code rows} panels shows
     * for {@code p}.
     */
    public static int[] chunkArea(WallPrint p, int cols, int rows) {
        int x0 = p.panelMinX(0, cols);
        int z0 = p.panelMinZ(0, rows);
        int x1 = p.panelMinX(cols - 1, cols) + p.span() - 1;
        int z1 = p.panelMinZ(rows - 1, rows) + p.span() - 1;
        return new int[] {x0 >> 4, z0 >> 4, x1 >> 4, z1 >> 4};
    }

    private void setPool(PooledCoverage value) {
        if (pool.equals(value)) {
            return;
        }
        pool = value;
        pooledChunks = value.chunkCount();
        if (level != null) {
            setChanged();
            BlockState st = getBlockState();
            level.sendBlockUpdated(worldPosition, st, st, Block.UPDATE_CLIENTS);
        }
    }

    /** Removes the printed ink from every panel of the array. */
    public void clearInk() {
        if (!(level instanceof ServerLevel sl)) {
            return;
        }
        for (WallMapBlockEntity m : members(sl)) {
            m.setInk(List.of(), null);
        }
    }

    /** True when any panel of the array shows printed ink. */
    public boolean arrayHasInk() {
        if (!(level instanceof ServerLevel sl)) {
            return inkShown();
        }
        for (WallMapBlockEntity m : members(sl)) {
            if (m.inkShown()) {
                return true;
            }
        }
        return false;
    }

    private void setInk(List<InkItem> value, @Nullable WallPrint on) {
        if (ink.equals(value) && java.util.Objects.equals(inkPrint, on)) {
            return;
        }
        ink = value;
        inkPrint = value.isEmpty() ? null : on;
        if (level != null) {
            setChanged();
            BlockState st = getBlockState();
            level.sendBlockUpdated(worldPosition, st, st, Block.UPDATE_CLIENTS);
        }
    }

    private static int along(BlockPos p, Direction right) {
        return p.getX() * right.getStepX() + p.getZ() * right.getStepZ();
    }

    private void apply(@Nullable WallPrint p, long s, int c, int r, int cs, int rs) {
        boolean changed = !java.util.Objects.equals(print, p) || col != c || row != r || cols != cs || rows != rs;
        print = p;
        stamp = s;
        col = c;
        row = r;
        cols = cs;
        rows = rs;
        if (!changed || level == null) {
            return;
        }
        setChanged();
        BlockState st = getBlockState();
        boolean lit = p != null;
        if (st.getValue(MapBlockProperties.LIT) != lit) {
            level.setBlock(worldPosition, st.setValue(MapBlockProperties.LIT, lit), Block.UPDATE_CLIENTS);
        } else {
            level.sendBlockUpdated(worldPosition, st, st, Block.UPDATE_CLIENTS);
        }
    }

    private void write(CompoundTag tag) {
        if (print != null) {
            tag.putString("dim", print.dimension());
            tag.putInt("x", print.centreX());
            tag.putInt("z", print.centreZ());
            tag.putInt("span", print.span());
        }
        tag.putLong("stamp", stamp);
        tag.putInt("col", col);
        tag.putInt("row", row);
        tag.putInt("cols", cols);
        tag.putInt("rows", rows);
        if (!ink.isEmpty() && inkPrint != null) {
            INK_CODEC.encodeStart(NbtOps.INSTANCE, ink).result().ifPresent(t -> tag.put("ink", t));
            WallPrint.CODEC.encodeStart(NbtOps.INSTANCE, inkPrint).result().ifPresent(t -> tag.put("inkPrint", t));
        }
        if (pooledChunks > 0) {
            tag.putInt("pooled", pooledChunks); // a count only: the client never learns which chunks
        }
    }

    //? if >=1.21.6 {
    @Override
    protected void saveAdditional(ValueOutput output) {
        super.saveAdditional(output);
    //?} else {
    /*@Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        ValueOutput output = ValueOutput.of(tag, registries);
    *///?}
        if (print != null) {
            output.putString("dim", print.dimension());
            output.putInt("x", print.centreX());
            output.putInt("z", print.centreZ());
            output.putInt("span", print.span());
        }
        output.putLong("stamp", stamp);
        output.putInt("col", col);
        output.putInt("row", row);
        output.putInt("cols", cols);
        output.putInt("rows", rows);
        if (!ink.isEmpty() && inkPrint != null) {
            output.store("ink", INK_CODEC, ink);
            output.store("inkPrint", WallPrint.CODEC, inkPrint);
        }
        if (!pool.isEmpty()) {
            output.store("pool", PooledCoverage.CODEC, pool);
        }
    }

    //? if >=1.21.6 {
    @Override
    protected void loadAdditional(ValueInput input) {
        super.loadAdditional(input);
    //?} else {
    /*@Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        ValueInput input = ValueInput.of(tag, registries);
    *///?}
        String dim = input.getStringOr("dim", "");
        print = dim.isEmpty() ? null : new WallPrint(dim, input.getIntOr("x", 0), input.getIntOr("z", 0),
                input.getIntOr("span", 64));
        stamp = input.getLongOr("stamp", 0L);
        cols = Math.max(1, Math.min(MAX_SIDE, input.getIntOr("cols", 1)));
        rows = Math.max(1, Math.min(MAX_SIDE, input.getIntOr("rows", 1)));
        col = Math.max(0, Math.min(cols - 1, input.getIntOr("col", 0)));
        row = Math.max(0, Math.min(rows - 1, input.getIntOr("row", 0)));
        inkPrint = input.read("inkPrint", WallPrint.CODEC).orElse(null);
        ink = inkPrint == null ? List.of() : capped(input.read("ink", INK_CODEC).orElse(List.of()));
        pool = input.read("pool", PooledCoverage.CODEC).orElse(PooledCoverage.EMPTY);
        // the server's own pool, or the count an update tag carries to a client
        pooledChunks = pool.isEmpty() ? Math.max(0, input.getIntOr("pooled", 0)) : pool.chunkCount();
        dirty = true;
    }

    /** A stored or received copy, cut back to the panel caps and to valid items. */
    static List<InkItem> capped(List<InkItem> stored) {
        List<InkItem> out = new ArrayList<>();
        int points = 0;
        for (InkItem it : stored) {
            if (!it.valid()) {
                continue;
            }
            if (out.size() >= InkLimits.MAX_PANEL_ITEMS || points + it.pointCount() > InkLimits.MAX_PANEL_POINTS) {
                break;
            }
            out.add(it);
            points += it.pointCount();
        }
        return List.copyOf(out);
    }

    @Override
    //? if >=26.4 {
    public CompoundTag getUpdateTag(net.minecraft.core.HolderGetter.Provider registries) {
    //?} else {
    /*public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
    *///?}
        CompoundTag tag = new CompoundTag();
        write(tag);
        return tag;
    }

    @Override
    public @Nullable Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }
}
