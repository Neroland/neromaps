package za.co.neroland.neromaps.menu;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.inventory.ResultContainer;
import net.minecraft.world.inventory.SimpleContainerData;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import za.co.neroland.neromaps.atlas.AtlasData;
import za.co.neroland.neromaps.atlas.AtlasItem;
import za.co.neroland.neromaps.atlas.WallPrint;
import za.co.neroland.neromaps.config.NeroMapsConfig;
import za.co.neroland.neromaps.item.ChartData;
import za.co.neroland.neromaps.item.ChartFragment;
import za.co.neroland.neromaps.item.ChartFragmentItem;
import za.co.neroland.neromaps.item.ChartJoin;
import za.co.neroland.neromaps.item.ChartRules;
import za.co.neroland.neromaps.registry.ModBlocks;
import za.co.neroland.neromaps.registry.ModDataComponents;
import za.co.neroland.neromaps.registry.ModItems;
import za.co.neroland.neromaps.registry.ModMenus;
import za.co.neroland.neromaps.registry.ModSounds;
import za.co.neroland.neromaps.server.MapServer;
import za.co.neroland.neromaps.store.PlayerRecord;
import za.co.neroland.neromaps.store.PlayerStore;
import za.co.neroland.neromaps.store.Waypoint;
import za.co.neroland.neromaps.text.NameFilter;

/**
 * The Cartography Desk menu. Six tabs share three input slots, nine fragment slots and one output:
 * <ul>
 *   <li><b>Copy</b>: a filled atlas (kept) + a blank atlas (used) gives a copy at the blank's capacity;</li>
 *   <li><b>Merge</b>: two filled atlases of one dimension (both used) give their union at the first's capacity;</li>
 *   <li><b>Label</b>: an atlas + the typed label (filtered like a waypoint name) gives the labelled atlas;</li>
 *   <li><b>Print</b>: a filled atlas (kept) + paper gives a Wall Map printed with the atlas's area; a sign instead of
 *       paper gives a Signpost;</li>
 *   <li><b>Chart</b>: paper (used) gives a Chart of the 32 x 32-chunk square around the player with only the
 *       player's <b>own</b> explored chunks (never granted or public ones) and, optionally, one of the player's own
 *       waypoints in the square as its mark. The server draws it ({@link ChartRules#draw}); the client shows the
 *       server's result;</li>
 *   <li><b>Join</b>: every piece of a chart fragment set in the nine fragment slots (all used) gives the Chart
 *       ({@link ChartJoin}).</li>
 * </ul>
 * The inputs belong to the open menu, never to the desk, and go back to the player when it closes. The label arrives
 * in a validated, rate-limited payload; the tab and print span are vanilla menu buttons.
 *
 * <p><b>Slots:</b> 0 atlas A, 1 atlas B, 2 paper/sign, 3 output, 4..30 inventory, 31..39 hotbar, 40..48 chart
 * fragments (shown on the Join tab only).
 */
public class CartographyDeskMenu extends AbstractContainerMenu {

    public static final int MODE_COPY = 0;
    public static final int MODE_MERGE = 1;
    public static final int MODE_LABEL = 2;
    public static final int MODE_PRINT = 3;
    public static final int MODE_CHART = 4;
    public static final int MODE_JOIN = 5;
    public static final int BUTTON_SPAN = 10;

    public static final int SLOT_A = 0;
    public static final int SLOT_B = 1;
    public static final int SLOT_PAPER = 2;
    public static final int SLOT_OUT = 3;
    public static final int INPUTS = 3;
    public static final int FRAGMENTS = 9;
    /** First fragment slot index (after the player's inventory). */
    public static final int SLOT_FRAGMENT = 40;
    /** Top-left of the 3 x 3 fragment grid (over the preview area). */
    public static final int FRAGMENT_X = 86;
    public static final int FRAGMENT_Y = 42;

    public static final int WIDTH = 176;
    public static final int HEIGHT = 186;

    private static final int DATA_MODE = 0;
    private static final int DATA_SPAN = 1;

    private final ContainerLevelAccess access;
    private final SimpleContainer input = new SimpleContainer(INPUTS) {
        @Override
        public void setChanged() {
            super.setChanged();
            slotsChanged(this);
        }
    };
    private final SimpleContainer fragments = new SimpleContainer(FRAGMENTS) {
        @Override
        public void setChanged() {
            super.setChanged();
            slotsChanged(this);
        }
    };
    private final Player player;
    private int chartMark = -1;
    private final ResultContainer result = new ResultContainer();
    private final ContainerData data = new SimpleContainerData(2);
    private String label = "";

    /** Client-side reconstruction (the {@code MenuType} factory). */
    public CartographyDeskMenu(int containerId, Inventory inventory) {
        this(containerId, inventory, ContainerLevelAccess.NULL);
    }

    public CartographyDeskMenu(int containerId, Inventory inventory, ContainerLevelAccess access) {
        super(ModMenus.CARTOGRAPHY_DESK.get(), containerId);
        this.access = access;
        this.player = inventory.player;
        data.set(DATA_SPAN, 1);
        //? if >=26.4 {
        /*addSlot(new Slot(input, SLOT_A, 15, 41, Slot.Section.INPUT) {
        *///?} else {
        addSlot(new Slot(input, SLOT_A, 15, 41) {
        //?}
            @Override
            public boolean mayPlace(ItemStack stack) {
                return stack.getItem() instanceof AtlasItem;
            }

            @Override
            public int getMaxStackSize() {
                return 1;
            }
        });
        //? if >=26.4 {
        /*addSlot(new Slot(input, SLOT_B, 15, 63, Slot.Section.INPUT) {
        *///?} else {
        addSlot(new Slot(input, SLOT_B, 15, 63) {
        //?}
            @Override
            public boolean mayPlace(ItemStack stack) {
                return stack.getItem() instanceof AtlasItem;
            }
        });
        //? if >=26.4 {
        /*addSlot(new Slot(input, SLOT_PAPER, 37, 63, Slot.Section.INPUT) {
        *///?} else {
        addSlot(new Slot(input, SLOT_PAPER, 37, 63) {
        //?}
            @Override
            public boolean mayPlace(ItemStack stack) {
                return stack.is(Items.PAPER) || stack.is(ItemTags.SIGNS);
            }
        });
        //? if >=26.4 {
        /*addSlot(new Slot(result, 0, 151, 61, Slot.Section.RESULT) {
        *///?} else {
        addSlot(new Slot(result, 0, 151, 61) {
        //?}
            @Override
            public boolean mayPlace(ItemStack stack) {
                return false;
            }

            @Override
            public void onTake(Player player, ItemStack stack) {
                consume(player);
                super.onTake(player, stack);
            }
        });
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 9; col++) {
                //? if >=26.4 {
                /*addSlot(new Slot(inventory, col + row * 9 + 9, 8 + col * 18, 106 + row * 18, Slot.Section.INVENTORY));
                *///?} else {
                addSlot(new Slot(inventory, col + row * 9 + 9, 8 + col * 18, 106 + row * 18));
                //?}
            }
        }
        for (int col = 0; col < 9; col++) {
            //? if >=26.4 {
            /*addSlot(new Slot(inventory, col, 8 + col * 18, 164, Slot.Section.HOTBAR));
            *///?} else {
            addSlot(new Slot(inventory, col, 8 + col * 18, 164));
            //?}
        }
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 3; col++) {
                //? if >=26.4 {
                /*addSlot(new Slot(fragments, col + row * 3, FRAGMENT_X + col * 18, FRAGMENT_Y + row * 18,
                        Slot.Section.CONTAINER) {
                *///?} else {
                addSlot(new Slot(fragments, col + row * 3, FRAGMENT_X + col * 18, FRAGMENT_Y + row * 18) {
                //?}
                    @Override
                    public boolean mayPlace(ItemStack stack) {
                        return stack.getItem() instanceof ChartFragmentItem;
                    }

                    @Override
                    public int getMaxStackSize() {
                        return 1;
                    }

                    @Override
                    public boolean isActive() {
                        return mode() == MODE_JOIN;
                    }
                });
            }
        }
        addDataSlots(data);
    }

    public int mode() {
        return data.get(DATA_MODE);
    }

    /** Blocks each panel of a printed wall map covers. */
    public int span() {
        return WallPrint.SPANS[Math.floorMod(data.get(DATA_SPAN), WallPrint.SPANS.length)];
    }

    public Container inputs() {
        return input;
    }

    @Override
    public boolean clickMenuButton(Player player, int id) {
        if (id >= MODE_COPY && id <= MODE_JOIN) {
            data.set(DATA_MODE, id);
        } else if (id == BUTTON_SPAN) {
            data.set(DATA_SPAN, (data.get(DATA_SPAN) + 1) % WallPrint.SPANS.length);
        } else {
            return false;
        }
        slotsChanged(input);
        return true;
    }

    /** The label typed on the Label tab (server: from the validated payload). */
    public void setLabel(String raw) {
        String clean = NameFilter.clean(raw == null ? "" : raw, AtlasData.MAX_LABEL);
        if (!clean.isEmpty() && NameFilter.check(clean, NeroMapsConfig.nameDenyList()) != NameFilter.Verdict.OK) {
            clean = "";
        }
        label = clean;
        slotsChanged(input);
    }

    /**
     * The Chart tab's mark (server: from the validated payload): kept only when it is one of the player's own
     * waypoints inside the chart's square when the chart is drawn; anything else draws no mark.
     */
    public void setChartMark(int waypointId) {
        chartMark = Math.max(-1, waypointId);
        slotsChanged(input);
    }

    public int chartMark() {
        return chartMark;
    }

    /** The fragments in the join slots, as the join rule sees them (both sides; pure over the slot contents). */
    public ChartJoin.Result joinState() {
        List<ChartFragment> list = new ArrayList<>(FRAGMENTS);
        for (int i = 0; i < FRAGMENTS; i++) {
            ItemStack f = fragments.getItem(i);
            list.add(f.getItem() instanceof ChartFragmentItem ? ChartFragmentItem.data(f) : null);
        }
        return ChartJoin.join(list);
    }

    @Override
    public void slotsChanged(Container container) {
        super.slotsChanged(container);
        if (container == input || container == fragments) {
            if (mode() == MODE_CHART && player.level().isClientSide()) {
                return; // only the server can draw a chart (it needs the player's own map); it syncs the result
            }
            result.setItem(0, compute());
            broadcastChanges();
        }
    }

    /** The output for the current tab and inputs, or empty. Pure over the slot contents. */
    ItemStack compute() {
        ItemStack a = input.getItem(SLOT_A);
        ItemStack b = input.getItem(SLOT_B);
        ItemStack p = input.getItem(SLOT_PAPER);
        AtlasData da = a.getItem() instanceof AtlasItem ? AtlasItem.data(a) : null;
        AtlasData db = b.getItem() instanceof AtlasItem ? AtlasItem.data(b) : null;
        switch (mode()) {
            case MODE_COPY -> {
                if (da != null && da.filled() && db != null && b.is(ModItems.ATLAS_BLANK.get())) {
                    return atlas(new AtlasData(da.dimension(), da.regions(), db.pages(), db.binding(), da.label()));
                }
            }
            case MODE_MERGE -> {
                if (da != null && db != null && da.filled() && db.filled() && da.dimension().equals(db.dimension())) {
                    return atlas(da.merge(db));
                }
            }
            case MODE_LABEL -> {
                if (da != null && !label.isEmpty()) {
                    ItemStack out = a.copyWithCount(1);
                    out.set(ModDataComponents.ATLAS.get(), da.withLabel(label));
                    return out;
                }
            }
            case MODE_PRINT -> {
                if (p.is(ItemTags.SIGNS)) {
                    return new ItemStack(ModBlocks.SIGNPOST.get());
                }
                int[] e = da == null ? null : da.extent();
                if (da != null && e != null && p.is(Items.PAPER)) {
                    ItemStack out = new ItemStack(ModItems.WALL_MAP.get());
                    int cx = ((e[0] + e[2] + 1) * 16) / 2;
                    int cz = ((e[1] + e[3] + 1) * 16) / 2;
                    out.set(ModDataComponents.WALL_PRINT.get(), new WallPrint(da.dimension(), cx, cz, span()));
                    return out;
                }
            }
            case MODE_CHART -> {
                if (p.is(Items.PAPER) && p.getCount() >= ChartRules.PAPER_COST) {
                    return drawChart();
                }
            }
            case MODE_JOIN -> {
                ChartJoin.Result j = joinState();
                if (j.state() == ChartJoin.State.COMPLETE && j.chart() != null) {
                    return chart(j.chart());
                }
            }
            default -> {
            }
        }
        return ItemStack.EMPTY;
    }

    /** The server draws the chart from the player's own record; empty on the client or with nothing to show. */
    private ItemStack drawChart() {
        if (!(player instanceof ServerPlayer sp) || !MapServer.policy().charts()) {
            return ItemStack.EMPTY;
        }
        MinecraftServer server = sp.level().getServer();
        if (server == null) {
            return ItemStack.EMPTY;
        }
        PlayerRecord own = PlayerStore.get(server).find(sp.getUUID()).orElse(null);
        if (own == null) {
            return ItemStack.EMPTY;
        }
        String dim = MapServer.dimension(sp);
        int cx = sp.getBlockX() >> 4;
        int cz = sp.getBlockZ() >> 4;
        ChartData.Mark mark = null;
        if (chartMark >= 0) {
            for (Waypoint w : ChartRules.markCandidates(own.waypoints(), dim, cx, cz)) {
                if (w.id() == chartMark) {
                    mark = ChartRules.markOf(w);
                }
            }
        }
        ChartData c = ChartRules.draw(own.explored(), dim, cx, cz, mark);
        return c.chunkCount() == 0 && c.mark() == null ? ItemStack.EMPTY : chart(c);
    }

    private static ItemStack chart(ChartData d) {
        ItemStack out = new ItemStack(ModItems.CHART.get());
        out.set(ModDataComponents.CHART.get(), d);
        return out;
    }

    private static ItemStack atlas(AtlasData d) {
        ItemStack out = new ItemStack(ModItems.ATLAS.get());
        out.set(ModDataComponents.ATLAS.get(), d);
        return out;
    }

    /** Uses the inputs for the output just taken, and plays the tab's sound. */
    private void consume(Player player) {
        String sound;
        switch (mode()) {
            case MODE_COPY -> {
                input.removeItem(SLOT_B, 1);
                sound = "desk.copy";
            }
            case MODE_MERGE -> {
                input.removeItem(SLOT_A, 1);
                input.removeItem(SLOT_B, 1);
                sound = "atlas.merge";
            }
            case MODE_LABEL -> {
                input.removeItem(SLOT_A, 1);
                sound = "signpost.write";
            }
            case MODE_CHART -> {
                input.removeItem(SLOT_PAPER, ChartRules.PAPER_COST);
                sound = "desk.print";
            }
            case MODE_JOIN -> {
                for (int i = 0; i < FRAGMENTS; i++) {
                    fragments.removeItemNoUpdate(i);
                }
                fragments.setChanged();
                sound = "atlas.merge";
            }
            default -> {
                input.removeItem(SLOT_PAPER, 1);
                sound = "desk.print";
            }
        }
        SoundEvent e = ModSounds.get(sound);
        access.execute((level, pos) -> {
            if (e != null) {
                level.playSound(null, pos, e, SoundSource.BLOCKS, 0.8f, 1f);
            }
        });
    }

    @Override
    public boolean stillValid(Player player) {
        return stillValid(access, player, ModBlocks.CARTOGRAPHY_DESK.get());
    }

    @Override
    public void removed(Player player) {
        super.removed(player);
        result.removeItemNoUpdate(0);
        access.execute((level, pos) -> {
            clearContainer(player, input);
            clearContainer(player, fragments);
        });
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        Slot slot = slots.get(index);
        if (slot == null || !slot.hasItem()) {
            return ItemStack.EMPTY;
        }
        ItemStack stack = slot.getItem();
        ItemStack copy = stack.copy();
        int end = SLOT_FRAGMENT; // the player's inventory ends where the fragment slots begin
        if (index == SLOT_OUT) {
            if (!moveItemStackTo(stack, SLOT_OUT + 1, end, true)) {
                return ItemStack.EMPTY;
            }
            slot.onTake(player, copy);
            return copy;
        }
        if (index < INPUTS || index >= SLOT_FRAGMENT) {
            if (!moveItemStackTo(stack, SLOT_OUT + 1, end, false)) {
                return ItemStack.EMPTY;
            }
        } else if (stack.getItem() instanceof ChartFragmentItem) {
            if (mode() != MODE_JOIN || !moveItemStackTo(stack, SLOT_FRAGMENT, SLOT_FRAGMENT + FRAGMENTS, false)) {
                return ItemStack.EMPTY;
            }
        } else if (!moveItemStackTo(stack, 0, INPUTS, false)) {
            return ItemStack.EMPTY;
        }
        if (stack.isEmpty()) {
            slot.setByPlayer(ItemStack.EMPTY);
        } else {
            slot.setChanged();
        }
        return copy;
    }
}
