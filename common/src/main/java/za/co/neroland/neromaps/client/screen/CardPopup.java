package za.co.neroland.neromaps.client.screen;

import java.util.List;
import java.util.Set;
import java.util.function.Function;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;

import org.jetbrains.annotations.Nullable;

import za.co.neroland.neromaps.client.ClientState;
import za.co.neroland.neromaps.colour.MapPalette;
import za.co.neroland.neromaps.engine.CardModel;
import za.co.neroland.neromaps.network.Payloads;
import za.co.neroland.neromaps.platform.Services;

/**
 * A marker card on the world map: a small panel anchored where the marker was clicked. It asks the server for the
 * card ({@link Payloads.CardRequest}), shows a loading line, then the title and the {@link CardModel} rows (always as
 * literal text), and one button per action the card lists. Pressing one sends {@link Payloads.CardAction} and shows
 * the result line with fixed strings. Esc or a click outside closes it. Nothing is kept once it closes. Client only.
 */
final class CardPopup {

    static final int W = 210;
    private static final int LINE = 10;
    private static final int PAD = 5;
    private static final long TIMEOUT_MILLIS = 5_000L;
    /** Lang keys a card answer or result may name; anything else from the wire shows as "unavailable". */
    private static final Set<String> KEYS = Set.of("neromaps.card.unavailable", "neromaps.card.too_large",
            "neromaps.card.error.not_owner", "neromaps.card.error.gate_locked", "neromaps.card.error.validation",
            "neromaps.card.error.action_disabled", "neromaps.card.error.player_offline_required",
            "neromaps.card.error.internal");

    private boolean open;
    private String layer = "";
    private String marker = "";
    private String dimension = "";
    private String title = "";
    private List<String> actions = List.of();
    private int anchorX;
    private int anchorY;
    private long sentAt;
    private @Nullable String pendingAction;
    private @Nullable Payloads.CardResult seenResult;
    private @Nullable Payloads.CardAnswer modelFor;
    private List<CardModel.Row> rows = List.of();
    /** Bounds as last laid out. */
    private int x;
    private int y;
    private int h;

    boolean isOpen() {
        return open;
    }

    /** Opens the card of {@code item} at a screen point and asks the server for it. */
    void open(Payloads.LayerItem item, String dimension, String title, int sx, int sy) {
        ClientState.INSTANCE.extras().clearCard();
        open = true;
        layer = item.layer();
        marker = item.id();
        this.dimension = dimension;
        this.title = CardModel.clip(CardModel.clean(title), 48);
        actions = List.copyOf(item.cardActions());
        anchorX = sx;
        anchorY = sy;
        pendingAction = null;
        seenResult = null;
        modelFor = null;
        rows = List.of();
        request();
    }

    private void request() {
        sentAt = System.currentTimeMillis();
        Services.NETWORK.sendToServer(new Payloads.CardRequest(layer, marker));
    }

    void close() {
        if (open) {
            open = false;
            ClientState.INSTANCE.extras().clearCard();
            rows = List.of();
            modelFor = null;
        }
    }

    /**
     * Closes the card when its marker is gone from the map (moved out of view, layer gone, dimension changed); true
     * when it closed.
     */
    boolean follow(ClientState st, String viewedDim) {
        if (open && (!viewedDim.equals(dimension) || !st.items(dimension).containsKey(layer + "|" + marker))) {
            close();
            return true;
        }
        return false;
    }

    private @Nullable Payloads.CardAnswer answer() {
        Payloads.CardAnswer a = ClientState.INSTANCE.extras().card();
        return a != null && a.layer().equals(layer) && a.marker().equals(marker) ? a : null;
    }

    private @Nullable Payloads.CardResult result() {
        Payloads.CardResult r = ClientState.INSTANCE.extras().cardResult();
        return r != null && r.layer().equals(layer) && r.marker().equals(marker) ? r : null;
    }

    private boolean ready() {
        Payloads.CardAnswer a = answer();
        return a != null && a.ok();
    }

    /** Lays the panel out next to its anchor, inside {@code (0, top)-(right, bottom)}. */
    void layout(int top, int right, int bottom) {
        Payloads.CardAnswer a = answer();
        if (a != modelFor) {
            modelFor = a;
            rows = a != null && a.ok() ? CardModel.rows(a.json()) : List.of();
        }
        int lines = 1 + Math.max(1, rows.size()) + 1;
        h = PAD * 2 + lines * LINE + (ready() && !actions.isEmpty() ? 24 : 0);
        x = anchorX + 10;
        if (x + W > right - 4) {
            x = Math.max(4, anchorX - 10 - W);
        }
        y = Math.max(top + 4, Math.min(anchorY - 10, bottom - h - 4));
    }

    /** Adds one button per action once the card is shown. */
    void buttons(Function<Button, Button> add, Font font) {
        if (!open || !ready() || actions.isEmpty()) {
            return;
        }
        int bw = Math.max(30, (W - PAD * 2 - (actions.size() - 1) * 4) / actions.size());
        int bx = x + PAD;
        int by = y + h - PAD - 20;
        for (String id : actions) {
            String label = CardModel.clip(CardModel.humanise(id), 24);
            add.apply(Button.builder(Component.literal(font.plainSubstrByWidth(label, bw - 6)), b -> act(id))
                    .bounds(bx, by, bw, 20).build());
            bx += bw + 4;
        }
    }

    private void act(String action) {
        pendingAction = action;
        Services.NETWORK.sendToServer(new Payloads.CardAction(layer, marker, action));
    }

    /** The panel's background, drawn under the widgets. */
    void drawBackground(GuiGraphicsExtractor g) {
        if (!open) {
            return;
        }
        g.fill(x - 1, y - 1, x + W + 1, y + h + 1, MapPalette.PANEL_EDGE);
        g.fill(x, y, x + W, y + h, (MapPalette.PANEL & 0xFFFFFF) | 0xF0000000);
    }

    /** The title, rows and status line, over the background. Refreshes the card after a successful action. */
    void drawText(GuiGraphicsExtractor g, Font font) {
        if (!open) {
            return;
        }
        int tx = x + PAD;
        int ty = y + PAD;
        g.text(font, font.plainSubstrByWidth(title, W - PAD * 2), tx, ty, MapPalette.MAP_ACCENT_BRIGHT);
        ty += LINE;
        Payloads.CardAnswer a = answer();
        long now = System.currentTimeMillis();
        if (a == null) {
            String key = now - sentAt > TIMEOUT_MILLIS ? "neromaps.card.unavailable" : "gui.neromaps.card.loading";
            g.text(font, Component.translatable(key).getString(), tx, ty, MapPalette.TEXT_SECONDARY);
            ty += LINE;
        } else if (!a.ok()) {
            g.text(font, font.plainSubstrByWidth(Component.translatable(safeKey(a.errorKey())).getString(),
                    W - PAD * 2), tx, ty, MapPalette.TEXT_SECONDARY);
            ty += LINE;
        } else if (rows.isEmpty()) {
            g.text(font, Component.translatable("gui.neromaps.card.empty").getString(), tx, ty,
                    MapPalette.TEXT_SECONDARY);
            ty += LINE;
        } else {
            int labelW = (W - PAD * 2) * 2 / 5;
            for (CardModel.Row r : rows) {
                g.text(font, font.plainSubstrByWidth(r.label(), labelW - 4), tx, ty, MapPalette.TEXT_SECONDARY);
                g.text(font, font.plainSubstrByWidth(r.value(), W - PAD * 2 - labelW), tx + labelW, ty,
                        MapPalette.TEXT);
                ty += LINE;
            }
        }
        Payloads.CardResult res = result();
        if (res != null && res != seenResult) {
            seenResult = res;
            pendingAction = null;
            if (res.status() == Payloads.CardResult.DONE) {
                request(); // show what the action changed
            }
        }
        String status = statusLine(res);
        if (status != null) {
            int colour = res != null && res.status() == Payloads.CardResult.DONE ? MapPalette.M_GREEN
                    : MapPalette.TEXT_SECONDARY;
            g.text(font, font.plainSubstrByWidth(status, W - PAD * 2), tx, ty, colour);
        }
    }

    private @Nullable String statusLine(@Nullable Payloads.CardResult res) {
        if (pendingAction != null) {
            return Component.translatable("gui.neromaps.card.working").getString();
        }
        if (res == null) {
            return null;
        }
        return switch (res.status()) {
            case Payloads.CardResult.DONE -> Component.translatable("neromaps.card.action.done").getString();
            case Payloads.CardResult.REFUSED -> Component.translatable("neromaps.card.action.failed",
                    Component.translatable(safeKey(res.reasonKey()))).getString();
            default -> Component.translatable("neromaps.card.unavailable").getString();
        };
    }

    /** {@code key} when it is one of the card's fixed lang keys, else "unavailable". */
    static String safeKey(String key) {
        return key != null && KEYS.contains(key) ? key : "neromaps.card.unavailable";
    }

    boolean contains(double mx, double my) {
        return open && mx >= x - 1 && mx <= x + W + 1 && my >= y - 1 && my <= y + h + 1;
    }
}
