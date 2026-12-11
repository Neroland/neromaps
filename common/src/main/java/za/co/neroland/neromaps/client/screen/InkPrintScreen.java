package za.co.neroland.neromaps.client.screen;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import za.co.neroland.neromaps.client.ClientMap;
import za.co.neroland.neromaps.client.ClientState;
import za.co.neroland.neromaps.client.NeroChrome;
import za.co.neroland.neromaps.colour.MapPalette;
import za.co.neroland.neromaps.network.Payloads;
import za.co.neroland.neromaps.platform.Services;
import za.co.neroland.neromaps.store.InkSheet;

/**
 * Prints one of the player's own ink sheets onto a Wall Map, or clears the ink printed on it. Only sheets of the
 * wall's dimension are listed; the server checks reach, the wall, the policy and that the sheet is the sender's own,
 * and copies the items without any author. Client only.
 */
public final class InkPrintScreen extends Screen {

    /** Sheet buttons shown at most (the sheet cap is 16; two columns of eight). */
    private static final int MAX_ROWS = 8;

    private final Payloads.InkPrintOpen open;
    private final List<InkSheet> sheets = new ArrayList<>();

    /** Every button of this screen, drawn in the Neroland look; text fields get a plate. */
    private final NeroChrome.Controls controls = new NeroChrome.Controls();

    public InkPrintScreen(Payloads.InkPrintOpen open) {
        super(Component.translatable("gui.neromaps.ink.print.title"));
        this.open = open;
        for (InkSheet s : ClientState.INSTANCE.ink().ownSheets()) {
            if (s.dimension().equals(open.dimension())) {
                sheets.add(s);
            }
        }
    }

    private int top() {
        return Math.max(20, height / 2 - 90);
    }

    @Override
    protected void init() {
        int cx = width / 2;
        int row = top() + 16;
        controls.clear();
        for (int i = 0; i < sheets.size() && i < MAX_ROWS * 2; i++) {
            InkSheet s = sheets.get(i);
            int x = i < MAX_ROWS ? cx - 152 : cx + 2;
            int y = row + (i % MAX_ROWS) * 22;
            button(Button.builder(Component.translatable("gui.neromaps.ink.print.sheet", s.name(),
                    s.items().size()), b -> print(s.id())).bounds(x, y, 150, 20).build());
        }
        int bottom = row + Math.min(MAX_ROWS, Math.max(1, sheets.size())) * 22 + 8;
        Button clear = button(Button.builder(Component.translatable("gui.neromaps.ink.print.clear"),
                b -> print(0)).bounds(cx - 152, bottom, 150, 20).build());
        controls.hint(clear, Component.translatable("gui.neromaps.ink.print.clear.tooltip"));
        clear.active = open.hasInk();
        button(Button.builder(Component.translatable("gui.neromaps.signpost.cancel"), b -> close())
                .bounds(cx + 2, bottom, 150, 20).build());
    }

    private void print(int sheet) {
        Services.NETWORK.sendToServer(new Payloads.InkPrint(open.pos(), sheet));
        close();
    }

    private void close() {
        ClientMap.setScreen(Minecraft.getInstance(), null);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    /** Adds a button the screen handles and {@link #controls} draws. */
    private Button button(Button b) {
        return controls.add(addWidget(b));
    }

    private void drawLabels(GuiGraphicsExtractor g, int mouseX, int mouseY) {
        controls.drawFieldPlates(g);
        controls.draw(g, font, mouseX, mouseY);
        int cx = width / 2;
        int top = top();
        g.text(font, title.getString(), cx - 152, top - 4, MapPalette.TEXT);
        String hint = sheets.isEmpty() ? Component.translatable("gui.neromaps.ink.print.none").getString()
                : Component.translatable("gui.neromaps.ink.print.hint").getString();
        g.text(font, hint, cx - 152, top + 6, MapPalette.TEXT_SECONDARY);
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
