package za.co.neroland.neromaps.client.screen;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import org.jetbrains.annotations.Nullable;

import za.co.neroland.neromaps.client.ClientMap;
import za.co.neroland.neromaps.colour.MapPalette;
import za.co.neroland.neromaps.network.Payloads;
import za.co.neroland.neromaps.platform.Services;
import za.co.neroland.neromaps.store.InkItem;
import za.co.neroland.neromaps.store.InkLimits;

/**
 * The text of one ink note (32 characters, filtered on the server like a waypoint name), placed at the block the
 * Note tool clicked. Client only; returns to the world map.
 */
public final class InkNoteScreen extends Screen {

    private final int sheet;
    private final int colour;
    private final int x;
    private final int z;
    private final @Nullable Screen parent;
    private @Nullable EditBox text;

    public InkNoteScreen(int sheet, int colour, int x, int z, @Nullable Screen parent) {
        super(Component.translatable("gui.neromaps.ink.note.title"));
        this.sheet = sheet;
        this.colour = colour & 0xFFFFFF;
        this.x = x;
        this.z = z;
        this.parent = parent;
    }

    private int top() {
        return Math.max(20, height / 2 - 40);
    }

    @Override
    protected void init() {
        int cx = width / 2;
        int top = top();
        EditBox box = new EditBox(font, cx - 100, top + 14, 200, 20, Component.translatable("gui.neromaps.ink.note"));
        box.setMaxLength(InkLimits.MAX_TEXT);
        text = addRenderableWidget(box);
        setFocused(box);
        int row = top + 40;
        addRenderableWidget(Button.builder(Component.translatable("gui.neromaps.signpost.save"), b -> save())
                .bounds(cx - 100, row, 98, 20).build());
        addRenderableWidget(Button.builder(Component.translatable("gui.neromaps.signpost.cancel"), b -> close())
                .bounds(cx + 2, row, 98, 20).build());
    }

    private void save() {
        String t = text == null ? "" : text.getValue().trim();
        if (!t.isEmpty()) {
            Services.NETWORK.sendToServer(new Payloads.InkAdd(sheet, InkItem.note(colour, x, z, t)));
        }
        close();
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
        g.text(font, Component.translatable("gui.neromaps.ink.note.at", x, z).getString(), cx - 100, top + 4,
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
