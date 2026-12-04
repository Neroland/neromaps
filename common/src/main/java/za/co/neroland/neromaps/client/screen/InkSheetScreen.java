package za.co.neroland.neromaps.client.screen;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import org.jetbrains.annotations.Nullable;

import za.co.neroland.neromaps.client.ClientMap;
import za.co.neroland.neromaps.colour.MapPalette;
import za.co.neroland.neromaps.network.Payloads;
import za.co.neroland.neromaps.platform.Services;
import za.co.neroland.neromaps.store.InkSheet;
import za.co.neroland.neromaps.store.ShareScope;
import za.co.neroland.neromaps.text.NameFilter;

/**
 * One own ink sheet: rename it, offer it to an online player (they must accept before they see anything), clear
 * every item on it, or delete it (which also ends every share of it). Every action goes to the server, which owns
 * the sheet. Client only; returns to the world map.
 */
public final class InkSheetScreen extends Screen {

    private final InkSheet sheet;
    private final @Nullable Screen parent;
    private @Nullable EditBox name;
    private @Nullable EditBox player;
    private boolean confirmDelete;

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
        name = new EditBox(font, cx - 100, top + 14, 148, 20, Component.translatable("gui.neromaps.ink.sheet.name"));
        name.setMaxLength(NameFilter.MAX_NAME);
        name.setValue(sheet.name());
        addRenderableWidget(name);
        addRenderableWidget(Button.builder(Component.translatable("gui.neromaps.ink.sheet.rename"), b -> {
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
        addRenderableWidget(player);
        addRenderableWidget(Button.builder(Component.translatable("gui.neromaps.ink.sheet.share"), b -> {
            String p = player == null ? "" : player.getValue().trim();
            if (!p.isEmpty()) {
                Services.NETWORK.sendToServer(new Payloads.ShareAction(Payloads.ShareAction.OFFER, p, 0L,
                        ShareScope.inkSheet(sheet.id()), false));
                close();
            }
        }).bounds(cx + 52, row, 48, 20)
                .tooltip(Tooltip.create(Component.translatable("gui.neromaps.ink.sheet.share.tooltip"))).build());
        row += 30;
        addRenderableWidget(Button.builder(Component.translatable("gui.neromaps.ink.sheet.clear"), b -> {
            Services.NETWORK.sendToServer(Payloads.InkEdit.of(Payloads.InkEdit.CLEAR, sheet.id()));
            close();
        }).bounds(cx - 100, row, 98, 20).build());
        addRenderableWidget(Button.builder(deleteLabel(), b -> {
            if (!confirmDelete) {
                confirmDelete = true;
                b.setMessage(deleteLabel());
                return;
            }
            Services.NETWORK.sendToServer(Payloads.InkEdit.of(Payloads.InkEdit.DELETE, sheet.id()));
            close();
        }).bounds(cx + 2, row, 98, 20)
                .tooltip(Tooltip.create(Component.translatable("gui.neromaps.ink.sheet.delete.tooltip"))).build());
        row += 24;
        addRenderableWidget(Button.builder(Component.translatable("gui.neromaps.signpost.cancel"), b -> close())
                .bounds(cx - 100, row, 200, 20).build());
    }

    private Component deleteLabel() {
        return Component.translatable(confirmDelete ? "gui.neromaps.ink.sheet.delete_confirm"
                : "gui.neromaps.ink.sheet.delete");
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

    private void drawLabels(GuiGraphicsExtractor g) {
        int cx = width / 2;
        int top = top();
        g.text(font, title.getString(), cx - 100, top - 4, MapPalette.TEXT);
        g.text(font, Component.translatable("gui.neromaps.ink.sheet.count", sheet.items().size(),
                za.co.neroland.neromaps.store.InkLimits.MAX_ITEMS).getString(), cx - 100, top + 4,
                MapPalette.TEXT_SECONDARY);
        g.text(font, Component.translatable("gui.neromaps.ink.sheet.share_header").getString(), cx - 100, top + 40,
                MapPalette.TEXT_SECONDARY);
    }

    //? if >=26.1 {
    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        super.extractRenderState(g, mouseX, mouseY, partialTick);
        drawLabels(g);
    }
    //?} else {
    /*@Override
    public void render(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        super.render(g, mouseX, mouseY, partialTick);
        drawLabels(g);
    }
    *///?}
}
