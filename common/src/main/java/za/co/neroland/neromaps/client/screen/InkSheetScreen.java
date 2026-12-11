package za.co.neroland.neromaps.client.screen;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import org.jetbrains.annotations.Nullable;

import za.co.neroland.neromaps.client.ClientMap;
import za.co.neroland.neromaps.client.NeroChrome;
import za.co.neroland.neromaps.colour.MapPalette;
import za.co.neroland.neromaps.engine.ControlStyle;
import za.co.neroland.neromaps.engine.TwoStep;
import za.co.neroland.neromaps.network.Payloads;
import za.co.neroland.neromaps.platform.Services;
import za.co.neroland.neromaps.store.InkSheet;
import za.co.neroland.neromaps.store.ShareScope;
import za.co.neroland.neromaps.text.NameFilter;

/**
 * One own ink sheet: rename it, offer it to an online player (they must accept before they see anything), clear
 * every item on it, or delete it (which also ends every share of it). Clear and Delete ask "Confirm?" on the first
 * click and act on a second click within a few seconds. Every action goes to the server, which owns the sheet. Client
 * only; returns to the world map.
 */
public final class InkSheetScreen extends Screen {

    private final InkSheet sheet;
    private final @Nullable Screen parent;
    private @Nullable EditBox name;
    private @Nullable EditBox player;
    private final TwoStep confirmClear = new TwoStep();
    private final TwoStep confirmDelete = new TwoStep();
    private final NeroChrome.Controls controls = new NeroChrome.Controls();
    private @Nullable Button clearButton;
    private @Nullable Button deleteButton;

    public InkSheetScreen(InkSheet sheet, @Nullable Screen parent) {
        super(Component.translatable("gui.neromaps.ink.sheet.title"));
        this.sheet = sheet;
        this.parent = parent;
    }

    private int top() {
        return Math.max(20, height / 2 - 80);
    }

    @Override
    protected void init() {
        int cx = width / 2;
        int top = top();
        controls.clear();
        name = new EditBox(font, cx - 100, top + 14, 148, 20, Component.translatable("gui.neromaps.ink.sheet.name"));
        name.setMaxLength(NameFilter.MAX_NAME);
        name.setValue(sheet.name());
        controls.field(addRenderableWidget(name));
        button(Button.builder(Component.translatable("gui.neromaps.ink.sheet.rename"), b -> {
            String n = name == null ? "" : name.getValue();
            if (!n.equals(sheet.name())) {
                Services.NETWORK.sendToServer(new Payloads.InkEdit(Payloads.InkEdit.RENAME, sheet.id(), n, "", 0,
                        true, 0, 0));
            }
            close();
        }).bounds(cx + 52, top + 14, 48, 20).build());
        int row = top + 50;
        player = new EditBox(font, cx - 100, row, 148, 20, Component.translatable("gui.neromaps.ink.sheet.player"));
        player.setMaxLength(16);
        player.setHint(Component.translatable("gui.neromaps.ink.sheet.player"));
        controls.field(addRenderableWidget(player));
        controls.hint(button(Button.builder(Component.translatable("gui.neromaps.ink.sheet.share"), b -> {
            String p = player == null ? "" : player.getValue().trim();
            if (!p.isEmpty()) {
                Services.NETWORK.sendToServer(new Payloads.ShareAction(Payloads.ShareAction.OFFER, p, 0L,
                        ShareScope.inkSheet(sheet.id()), false));
                close();
            }
        }).bounds(cx + 52, row, 48, 20).build()), Component.translatable("gui.neromaps.ink.sheet.share.tooltip"));
        row += 30;
        Button clear = button(Button.builder(Component.translatable("gui.neromaps.ink.sheet.clear"), b -> {
            confirmDelete.reset();
            if (confirmClear.press(System.currentTimeMillis())) {
                Services.NETWORK.sendToServer(Payloads.InkEdit.of(Payloads.InkEdit.CLEAR, sheet.id()));
                close();
            }
        }).bounds(cx - 100, row, 98, 20).build());
        clear.active = !sheet.items().isEmpty();
        controls.live(clear, () -> confirmClear.armed(System.currentTimeMillis()) ? ControlStyle.Kind.WARN
                : ControlStyle.Kind.OFF);
        controls.hint(clear, Component.translatable("gui.neromaps.ink.clear_sheet.tooltip"));
        clearButton = clear;
        Button delete = button(Button.builder(Component.translatable("gui.neromaps.ink.sheet.delete"), b -> {
            confirmClear.reset();
            if (confirmDelete.press(System.currentTimeMillis())) {
                Services.NETWORK.sendToServer(Payloads.InkEdit.of(Payloads.InkEdit.DELETE, sheet.id()));
                close();
            }
        }).bounds(cx + 2, row, 98, 20).build());
        controls.live(delete, () -> confirmDelete.armed(System.currentTimeMillis()) ? ControlStyle.Kind.WARN
                : ControlStyle.Kind.OFF);
        controls.hint(delete, Component.translatable("gui.neromaps.ink.sheet.delete.tooltip"));
        deleteButton = delete;
        row += 24;
        button(Button.builder(Component.translatable("gui.neromaps.signpost.cancel"), b -> close())
                .bounds(cx - 100, row, 200, 20).build());
    }

    /** Adds a button the screen handles and {@link #controls} draws. */
    private Button button(Button b) {
        return controls.add(addWidget(b));
    }

    /** Clear and Delete read "Confirm?" while armed, and their own name once the few seconds run out. */
    private void confirmLabels() {
        long now = System.currentTimeMillis();
        Button c = clearButton;
        if (c != null) {
            c.setMessage(Component.translatable(confirmClear.armed(now) ? "gui.neromaps.ink.sheet.delete_confirm"
                    : "gui.neromaps.ink.sheet.clear"));
        }
        Button d = deleteButton;
        if (d != null) {
            d.setMessage(Component.translatable(confirmDelete.armed(now) ? "gui.neromaps.ink.sheet.delete_confirm"
                    : "gui.neromaps.ink.sheet.delete"));
        }
    }

    private void close() {
        ClientMap.setScreen(Minecraft.getInstance(), parent);
    }

    @Override
    public void onClose() {
        close();
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    private void drawLabels(GuiGraphicsExtractor g, int mouseX, int mouseY) {
        int cx = width / 2;
        int top = top();
        confirmLabels();
        controls.drawFieldPlates(g);
        controls.draw(g, font, mouseX, mouseY);
        g.text(font, title.getString(), cx - 100, top - 4, MapPalette.TEXT);
        g.text(font, Component.translatable("gui.neromaps.ink.sheet.count", sheet.items().size(),
                za.co.neroland.neromaps.store.InkLimits.MAX_ITEMS).getString(), cx - 100, top + 4,
                MapPalette.TEXT_SECONDARY);
        g.text(font, Component.translatable("gui.neromaps.ink.sheet.share_header").getString(), cx - 100, top + 40,
                MapPalette.TEXT_SECONDARY);
        controls.drawHint(g, font, mouseX, mouseY, width, height);
    }

    //? if >=26.1 {
    //? if >=26.4 {
    @Override
    public void extractRenderState(GuiGraphicsExtractor g) {
        int mouseX = g.mouseX();
        int mouseY = g.mouseY();
        float partialTick = g.partialTicks();
    //?} else {
    /*@Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
    *///?}
        //? if >=26.4 {
        super.extractRenderState(g);
        //?} else {
        /*super.extractRenderState(g, mouseX, mouseY, partialTick);
        *///?}
        drawLabels(g, mouseX, mouseY);
    }
    //?} else {
    /*@Override
    public void render(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        super.render(g, mouseX, mouseY, partialTick);
        drawLabels(g, mouseX, mouseY);
    }
    *///?}
}
