package za.co.neroland.neromaps.client.screen;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
//? if >=26.4 {
import net.minecraft.client.gui.GuiPipeline;
//?} else {
/*import net.minecraft.client.renderer.RenderPipelines;
*///?}
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;

import org.jetbrains.annotations.Nullable;

import za.co.neroland.neromaps.atlas.AtlasData;
import za.co.neroland.neromaps.atlas.AtlasItem;
import za.co.neroland.neromaps.client.ClientMap;
import za.co.neroland.neromaps.client.ClientState;
import za.co.neroland.neromaps.client.NeroChrome;
import za.co.neroland.neromaps.colour.MapPalette;
import za.co.neroland.neromaps.engine.ControlStyle;
import za.co.neroland.neromaps.item.ChartData;
import za.co.neroland.neromaps.item.ChartItem;
import za.co.neroland.neromaps.item.ChartJoin;
import za.co.neroland.neromaps.item.ChartRules;
import za.co.neroland.neromaps.menu.CartographyDeskMenu;
import za.co.neroland.neromaps.network.Payloads;
import za.co.neroland.neromaps.platform.Services;
import za.co.neroland.neromaps.policy.PolicySnapshot;
import za.co.neroland.neromaps.store.ExploredMap;
import za.co.neroland.neromaps.store.Waypoint;

/**
 * The Cartography Desk screen on Fable's {@code cartography_desk.png}: six tabs (Copy,
 * Merge, Label, Print, Chart, Join), the slots each tab uses (the others dimmed), the label field on the Label tab,
 * the span button on the Print tab, the mark button on the Chart tab, the 3 x 3 fragment grid and the missing pieces
 * on the Join tab, and a 64 x 64 preview of the atlas or chart coverage. The preview draws only what the item holds,
 * which is only what its maker could see. Every tab and button has a hint and is drawn in the Neroland look (the open
 * tab reads as on). CLIENT-ONLY.
 */
public class CartographyDeskScreen extends AbstractContainerScreen<CartographyDeskMenu> {

    private static final Identifier TEXTURE = Identifier.fromNamespaceAndPath("neromaps",
            "textures/gui/cartography_desk.png");
    private static final String[] TABS = {"copy", "merge", "label", "print", "chart", "join"};
    private static final int PREVIEW_X = 81;
    private static final int PREVIEW_Y = 37;
    private static final int PREVIEW = 64;

    /** The whole tab row: six tabs, one pixel apart. */
    private static final int TABS_WIDTH = 166;

    private final Button[] tabs = new Button[TABS.length];
    private @Nullable Button markButton;
    /** The Chart tab's chosen mark: a waypoint id, or -1 for none. */
    private int markId = -1;
    private @Nullable EditBox labelBox;
    private @Nullable Button spanButton;
    private @Nullable AtlasData cachedA;
    private @Nullable AtlasData cachedB;
    private final boolean[] gridA = new boolean[PREVIEW * PREVIEW];
    private final boolean[] gridB = new boolean[PREVIEW * PREVIEW];
    /** The tabs and buttons, drawn in the Neroland look over the panel; the label field gets a plate. */
    private final NeroChrome.Controls controls = new NeroChrome.Controls();

    public CartographyDeskScreen(CartographyDeskMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title, CartographyDeskMenu.WIDTH, CartographyDeskMenu.HEIGHT);
        this.inventoryLabelX = 8;
        this.inventoryLabelY = 98;
    }

    @Override
    protected void init() {
        super.init();
        controls.clear();
        int[] widths = new int[TABS.length];
        for (int i = 0; i < TABS.length; i++) {
            widths[i] = font.width(Component.translatable("gui.neromaps.desk.tab." + TABS[i]));
        }
        widths = ControlStyle.tabWidths(widths, TABS_WIDTH - (TABS.length - 1));
        int tabX = leftPos + (CartographyDeskMenu.WIDTH - TABS_WIDTH) / 2;
        for (int i = 0; i < TABS.length; i++) {
            int id = i;
            tabs[i] = controls.add(addWidget(Button.builder(Component.translatable("gui.neromaps.desk.tab." + TABS[i]),
                    b -> {
                        if (menu.mode() != id) {
                            click(id);
                        }
                    }).bounds(tabX, topPos + 19, widths[i], 14).build()));
            tabX += widths[i] + 1;
            controls.live(tabs[i], () -> menu.mode() == id ? ControlStyle.Kind.ON : ControlStyle.Kind.OFF);
            controls.hint(tabs[i], Component.translatable("gui.neromaps.desk.tab." + TABS[i] + ".tooltip"));
        }
        labelBox = new EditBox(font, leftPos + 14, topPos + 84, 60, 14,
                Component.translatable("gui.neromaps.desk.label_hint"));
        labelBox.setMaxLength(AtlasData.MAX_LABEL);
        labelBox.setResponder(text -> Services.NETWORK.sendToServer(new Payloads.DeskLabel(text)));
        controls.hint(controls.field(addRenderableWidget(labelBox)),
                Component.translatable("gui.neromaps.desk.label_hint"));
        spanButton = controls.hint(controls.add(addWidget(Button.builder(spanLabel(),
                b -> click(CartographyDeskMenu.BUTTON_SPAN)).bounds(leftPos + 14, topPos + 84, 60, 14).build())),
                Component.translatable("gui.neromaps.desk.span.tooltip"));
        markButton = controls.hint(controls.add(addWidget(Button.builder(markLabel(), b -> cycleMark())
                .bounds(leftPos + 14, topPos + 84, 60, 14).build())),
                Component.translatable("gui.neromaps.desk.mark.tooltip"));
        markId = menu.chartMark();
        refresh();
    }

    private void click(int id) {
        if (minecraft != null && minecraft.gameMode != null) {
            minecraft.gameMode.handleInventoryButtonClick(menu.containerId, id);
        }
    }

    private Component spanLabel() {
        return Component.translatable("gui.neromaps.desk.span", menu.span());
    }

    /** The player's own waypoints that may mark a chart drawn here (the server checks the same rule). */
    private java.util.List<Waypoint> markCandidates() {
        if (minecraft == null || minecraft.player == null) {
            return java.util.List.of();
        }
        return ChartRules.markCandidates(ClientState.INSTANCE.own(), ClientMap.dimensionId(),
                minecraft.player.getBlockX() >> 4, minecraft.player.getBlockZ() >> 4);
    }

    private void cycleMark() {
        java.util.List<Waypoint> list = markCandidates();
        int next = -1;
        if (!list.isEmpty()) {
            int at = -1;
            for (int i = 0; i < list.size(); i++) {
                if (list.get(i).id() == markId) {
                    at = i;
                }
            }
            next = at + 1 < list.size() ? list.get(at + 1).id() : -1;
        }
        markId = next;
        Services.NETWORK.sendToServer(new Payloads.DeskChartMark(markId < 0 ? Payloads.DeskChartMark.NONE : markId));
        if (markButton != null) {
            markButton.setMessage(markLabel());
        }
    }

    private Component markLabel() {
        for (Waypoint w : markCandidates()) {
            if (w.id() == markId) {
                return Component.translatable("gui.neromaps.desk.mark", Component.literal(w.name()));
            }
        }
        return Component.translatable("gui.neromaps.desk.mark.none");
    }

    private void refresh() {
        int mode = menu.mode();
        if (markButton != null) {
            //? if >=26.4 {
            markButton.setVisible(mode == CartographyDeskMenu.MODE_CHART);
            markButton.active = markButton.isVisible() && !markCandidates().isEmpty();
            //?} else {
            /*markButton.visible = mode == CartographyDeskMenu.MODE_CHART;
            markButton.active = markButton.visible && !markCandidates().isEmpty();
            *///?}
            markButton.setMessage(markLabel());
        }
        if (labelBox != null) {
            //? if >=26.4 {
            labelBox.setVisible(mode == CartographyDeskMenu.MODE_LABEL);
            labelBox.active = labelBox.isVisible();
            //?} else {
            /*labelBox.visible = mode == CartographyDeskMenu.MODE_LABEL;
            labelBox.active = labelBox.visible;
            *///?}
        }
        if (spanButton != null) {
            //? if >=26.4 {
            spanButton.setVisible(mode == CartographyDeskMenu.MODE_PRINT);
            //?} else {
            /*spanButton.visible = mode == CartographyDeskMenu.MODE_PRINT;
            *///?}
            spanButton.setMessage(spanLabel());
        }
    }

    @Override
    protected void containerTick() {
        super.containerTick();
        refresh();
    }

    private static void blit(GuiGraphicsExtractor g, int x, int y, int u, int v, int w, int h) {
        //? if >=1.21.2 {
        //? if >=26.4 {
        g.blit(GuiPipeline.TEXTURED, TEXTURE, x, y, u, v, w, h, w, h, 256, 256);
        //?} else {
        /*g.blit(RenderPipelines.GUI_TEXTURED, TEXTURE, x, y, u, v, w, h, w, h, 256, 256);
        *///?}
        //?} else {
        /*g.blit(TEXTURE, x, y, w, h, u, v, w, h, 256, 256);
        *///?}
    }

    //? if >=26.4 {
    @Override
    public void extractContents(GuiGraphicsExtractor g) {
        int mouseX = g.mouseX();
        int mouseY = g.mouseY();
        float partialTick = g.partialTicks();
    //?} else {
    /*@Override
    public void extractContents(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
    *///?}
        int x = leftPos;
        int y = topPos;
        blit(g, x, y, 0, 0, CartographyDeskMenu.WIDTH, CartographyDeskMenu.HEIGHT);
        int mode = menu.mode();
        blit(g, x + 7 + mode * 27, y + 19, 176, 0, 26, 14);
        // dim the slots this tab does not use
        boolean usesA = mode <= CartographyDeskMenu.MODE_PRINT;
        boolean usesB = mode == CartographyDeskMenu.MODE_COPY || mode == CartographyDeskMenu.MODE_MERGE;
        boolean usesPaper = mode == CartographyDeskMenu.MODE_PRINT || mode == CartographyDeskMenu.MODE_CHART;
        if (!usesA) {
            g.fill(x + 14, y + 40, x + 32, y + 58, 0x80141C26);
        }
        if (!usesB) {
            g.fill(x + 14, y + 62, x + 32, y + 80, 0x80141C26);
        }
        if (!usesPaper) {
            g.fill(x + 36, y + 62, x + 54, y + 80, 0x80141C26);
        }
        if (mode == CartographyDeskMenu.MODE_JOIN) {
            drawFragmentGrid(g, x, y);
        } else if (mode == CartographyDeskMenu.MODE_CHART) {
            drawChartPreview(g, x + PREVIEW_X, y + PREVIEW_Y);
        } else {
            drawPreview(g, x + PREVIEW_X, y + PREVIEW_Y, mode);
        }
        //? if >=26.4 {
        super.extractContents(g);
        //?} else {
        /*super.extractContents(g, mouseX, mouseY, partialTick);
        *///?}
        controls.drawFieldPlates(g);
        controls.draw(g, font, mouseX, mouseY);
        controls.drawHint(g, font, mouseX, mouseY, width, height);
    }

    /** Slot frames for the nine fragment slots (drawn over the preview area, which the Join tab does not use). */
    private static void drawFragmentGrid(GuiGraphicsExtractor g, int x, int y) {
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 3; col++) {
                int sx = x + CartographyDeskMenu.FRAGMENT_X + col * 18 - 1;
                int sy = y + CartographyDeskMenu.FRAGMENT_Y + row * 18 - 1;
                g.fill(sx, sy, sx + 18, sy + 18, 0xFF373737);
                g.fill(sx + 1, sy + 1, sx + 18, sy + 18, 0xFFFFFFFF);
                g.fill(sx + 1, sy + 1, sx + 17, sy + 17, 0xFF8B8B8B);
            }
        }
    }

    /** The chart the server drew for this tab (the output slot): two pixels per chunk, the mark as a bright dot. */
    private void drawChartPreview(GuiGraphicsExtractor g, int px, int py) {
        g.fill(px, py, px + PREVIEW, py + PREVIEW, MapPalette.VOID);
        ItemStack out = menu.getSlot(CartographyDeskMenu.SLOT_OUT).getItem();
        if (!(out.getItem() instanceof ChartItem)) {
            return;
        }
        ChartData c = ChartItem.data(out);
        if (!c.readable()) {
            return;
        }
        int cell = PREVIEW / ChartData.SIDE;
        c.forEachChunk((cx, cz) -> {
            int gx = px + (cx - c.originX()) * cell;
            int gz = py + (cz - c.originZ()) * cell;
            g.fill(gx, gz, gx + cell, gz + cell, MapPalette.MAP_ACCENT);
        });
        ChartData.Mark m = c.mark();
        if (m != null) {
            int mx = px + ((m.x() >> 4) - c.originX()) * cell;
            int mz = py + ((m.z() >> 4) - c.originZ()) * cell;
            g.fill(mx - 1, mz - 1, mx + cell + 1, mz + cell + 1, MapPalette.MAP_ACCENT_BRIGHT);
        }
    }

    private void drawPreview(GuiGraphicsExtractor g, int px, int py, int mode) {
        g.fill(px, py, px + PREVIEW, py + PREVIEW, MapPalette.VOID);
        AtlasData a = atlasIn(CartographyDeskMenu.SLOT_A);
        AtlasData b = mode == CartographyDeskMenu.MODE_MERGE ? atlasIn(CartographyDeskMenu.SLOT_B) : null;
        if (a != cachedA || b != cachedB) {
            cachedA = a;
            cachedB = b;
            int[] box = union(a == null ? null : a.extent(), b == null ? null : b.extent());
            rasterise(a, box, gridA);
            rasterise(b, box, gridB);
        }
        for (int row = 0; row < PREVIEW; row++) {
            for (int col = 0; col < PREVIEW; col++) {
                int i = row * PREVIEW + col;
                if (gridA[i] || gridB[i]) {
                    int c = gridA[i] && gridB[i] ? MapPalette.MAP_ACCENT_BRIGHT
                            : gridA[i] ? MapPalette.MAP_ACCENT : MapPalette.M_SKY;
                    int end = col;
                    while (end + 1 < PREVIEW && (gridA[row * PREVIEW + end + 1] || gridB[row * PREVIEW + end + 1])
                            && gridA[row * PREVIEW + end + 1] == gridA[i] && gridB[row * PREVIEW + end + 1] == gridB[i]) {
                        end++;
                    }
                    g.fill(px + col, py + row, px + end + 1, py + row + 1, c);
                    col = end;
                }
            }
        }
    }

    private @Nullable AtlasData atlasIn(int slot) {
        ItemStack s = menu.inputs().getItem(slot);
        if (!(s.getItem() instanceof AtlasItem)) {
            return null;
        }
        AtlasData d = AtlasItem.data(s);
        return d.filled() ? d : null;
    }

    private static int @Nullable [] union(int @Nullable [] a, int @Nullable [] b) {
        if (a == null) {
            return b;
        }
        if (b == null) {
            return a;
        }
        return new int[] {Math.min(a[0], b[0]), Math.min(a[1], b[1]), Math.max(a[2], b[2]), Math.max(a[3], b[3])};
    }

    /** Downsamples covered chunks to the 64 x 64 preview (a cell is lit when any chunk in it is covered). */
    private static void rasterise(@Nullable AtlasData d, int @Nullable [] box, boolean[] grid) {
        java.util.Arrays.fill(grid, false);
        if (d == null || box == null) {
            return;
        }
        int w = box[2] - box[0] + 1;
        int h = box[3] - box[1] + 1;
        int side = Math.max(1, Math.max(w, h));
        for (AtlasData.Region r : d.regions()) {
            long[] bits = r.bits();
            for (int i = 0; i < ExploredMap.WORDS * 64; i++) {
                if ((bits[i >>> 6] & (1L << (i & 63))) == 0) {
                    continue;
                }
                int cx = (r.regionX() << ExploredMap.REGION_SHIFT) + (i & (ExploredMap.REGION_CHUNKS - 1)) - box[0];
                int cz = (r.regionZ() << ExploredMap.REGION_SHIFT) + (i >>> ExploredMap.REGION_SHIFT) - box[1];
                int gx = (int) ((long) cx * PREVIEW / side);
                int gz = (int) ((long) cz * PREVIEW / side);
                if (gx >= 0 && gz >= 0 && gx < PREVIEW && gz < PREVIEW) {
                    grid[gz * PREVIEW + gx] = true;
                }
            }
        }
    }

    //? if >=26.4 {
    @Override
    protected void extractLabels(GuiGraphicsExtractor g) {
        int mouseX = g.mouseX();
        int mouseY = g.mouseY();
    //?} else {
    /*@Override
    protected void extractLabels(GuiGraphicsExtractor g, int mouseX, int mouseY) {
    *///?}
        g.text(font, title, 8, 6, MapPalette.TEXT, false);
        g.text(font, playerInventoryTitle, inventoryLabelX, inventoryLabelY, MapPalette.TEXT_SECONDARY, false);
        int mode = menu.mode();
        if (mode == CartographyDeskMenu.MODE_CHART && !ClientState.INSTANCE.allows(PolicySnapshot.Feature.CHARTS)) {
            g.text(font, Component.translatable("gui.neromaps.desk.chart.locked"), PREVIEW_X, PREVIEW_Y + PREVIEW / 2 - 4,
                    MapPalette.TEXT_SECONDARY, false);
        } else if (mode == CartographyDeskMenu.MODE_JOIN) {
            Component line = joinLine(menu.joinState());
            if (line != null) {
                g.text(font, line, 8, 84, MapPalette.TEXT_SECONDARY, false);
            }
        }
    }

    /** The Join tab's status line: what is missing, or why the pieces do not fit. Null when there is nothing to say. */
    private static @Nullable Component joinLine(ChartJoin.Result r) {
        return switch (r.state()) {
            case EMPTY -> null;
            case UNREADABLE -> Component.translatable("gui.neromaps.desk.join.unreadable");
            case MIXED -> Component.translatable("gui.neromaps.desk.join.mixed");
            case INCOMPLETE -> r.missing().size() > 4
                    ? Component.translatable("gui.neromaps.desk.join.missing_many", r.missing().size())
                    : Component.translatable("gui.neromaps.desk.join.missing",
                            String.join(", ", r.missing().stream().map(String::valueOf).toList()));
            case COMPLETE -> Component.translatable("gui.neromaps.desk.join.complete");
        };
    }

    //? if >=1.21.9 {
    @Override
    public boolean keyPressed(net.minecraft.client.input.KeyEvent event) {
        //? if >=26.4 {
        if (labelBox != null && labelBox.isVisible() && labelBox.isFocused() && !event.isEscape()) {
        //?} else {
        /*if (labelBox != null && labelBox.visible && labelBox.isFocused() && !event.isEscape()) {
        *///?}
            labelBox.keyPressed(event);
            return true; // typing "e" never closes the desk
        }
        return super.keyPressed(event);
    }
    //?} else {
    /*@Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (labelBox != null && labelBox.visible && labelBox.isFocused() && keyCode != 256) {
            labelBox.keyPressed(keyCode, scanCode, modifiers);
            return true; // typing "e" never closes the desk
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }
    *///?}
}
