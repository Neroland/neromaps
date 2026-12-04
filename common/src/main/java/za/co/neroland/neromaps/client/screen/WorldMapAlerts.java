package za.co.neroland.neromaps.client.screen;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;

import org.jetbrains.annotations.Nullable;

import za.co.neroland.neromaps.client.ClientExtras;
import za.co.neroland.neromaps.client.ClientState;
import za.co.neroland.neromaps.colour.MapPalette;
import za.co.neroland.neromaps.engine.AlertGeometry;
import za.co.neroland.neromaps.network.Payloads;

/**
 * Located alerts and pings on the world map: a pulsing ring and a diamond at the spot (in the severity colour), a pin
 * on the map's edge pointing at an alert of the viewed dimension that is off screen, and the hover text: the
 * provider's title exactly as it sent it, or who pinged. Alerts are memory only and never logged. Client only.
 */
final class WorldMapAlerts {

    /** Segments of the expanding ring. */
    private static final int RING_SEGMENTS = 20;
    private static final double[] COS = new double[RING_SEGMENTS + 1];
    private static final double[] SIN = new double[RING_SEGMENTS + 1];

    static {
        for (int i = 0; i <= RING_SEGMENTS; i++) {
            double a = 2 * Math.PI * i / RING_SEGMENTS;
            COS[i] = Math.cos(a);
            SIN[i] = Math.sin(a);
        }
    }

    private final float[] pin = new float[4];

    /**
     * Draws the alerts of {@code dim} and returns the hover text of the one under the cursor, or null. The visible map
     * is {@code (0, 0)-(mapRight, mapBottom)}.
     */
    @Nullable String draw(GuiGraphicsExtractor g, InkTools ink, String dim, double left, double top, float ppb,
            int width, int height, int mapRight, int mapBottom, int mouseX, int mouseY, double seconds,
            boolean animate) {
        String hover = null;
        ClientExtras.Alert[] view = ClientState.INSTANCE.extras().alertView(System.currentTimeMillis());
        for (ClientExtras.Alert a : view) {
            Payloads.LocatedAlert al = a.alert();
            if (!sameDimension(al.dimension(), dim)) {
                continue;
            }
            boolean ping = a.ping();
            int sev = al.severity();
            int colour = AlertGeometry.colour(sev, ping);
            float x = (float) ((al.x() + 0.5 - left) * ppb);
            float y = (float) ((al.z() + 0.5 - top) * ppb);
            if (AlertGeometry.screenPin(x, y, 0, 0, mapRight, mapBottom, 10, pin) == AlertGeometry.MARK_EDGE) {
                int px = Math.round(pin[0]);
                int py = Math.round(pin[1]);
                diamond(g, px, py, AlertGeometry.pulsed(sev, ping, seconds, animate));
                int tx = px + Math.round(pin[2] * 7);
                int ty = py + Math.round(pin[3] * 7);
                g.fill(tx - 1, ty - 1, tx + 2, ty + 2, colour);
                if (Math.abs(mouseX - px) <= 5 && Math.abs(mouseY - py) <= 5) {
                    hover = title(a);
                }
                continue;
            }
            double phase = AlertGeometry.ringPhase(sev, ping, seconds, animate);
            float r = AlertGeometry.ringRadius(phase);
            int ringColour = AlertGeometry.ringColour(sev, ping, phase);
            for (int i = 0; i < RING_SEGMENTS; i++) {
                ink.line(g, x + COS[i] * r, y + SIN[i] * r, x + COS[i + 1] * r, y + SIN[i + 1] * r, 2, ringColour,
                        width, height);
            }
            diamond(g, Math.round(x), Math.round(y), colour);
            if (Math.abs(mouseX - x) <= 6 && Math.abs(mouseY - y) <= 6) {
                hover = title(a);
            }
        }
        return hover;
    }

    /**
     * True when alert dimension {@code id} is the map's dimension {@code viewed}: the same id, or the file-safe name the
     * world map lists another cached dimension under.
     */
    static boolean sameDimension(String id, String viewed) {
        if (id.equals(viewed)) {
            return true;
        }
        int c = id.indexOf(':');
        if (c < 0) {
            return false;
        }
        return viewed.equals(za.co.neroland.neromaps.cache.TileDiskCache.safe(id.substring(0, c)) + ":"
                + za.co.neroland.neromaps.cache.TileDiskCache.safe(id.substring(c + 1)));
    }

    /** A small diamond: a dark outline, then the colour. */
    static void diamond(GuiGraphicsExtractor g, int x, int y, int colour) {
        for (int k = -4; k <= 4; k++) {
            int span = 4 - Math.abs(k);
            g.fill(x - span - 1, y + k, x + span + 2, y + k + 1, MapPalette.G_DARK);
        }
        for (int k = -3; k <= 3; k++) {
            int span = 3 - Math.abs(k);
            g.fill(x - span, y + k, x + span + 1, y + k + 1, colour);
        }
    }

    /**
     * What an alert says: a ping names its sender (or says it is the player's own); a module's alert shows its title
     * exactly as the module supplied it, or names the module when it sent none.
     */
    static String title(ClientExtras.Alert a) {
        Payloads.LocatedAlert al = a.alert();
        if (a.ping()) {
            return a.ownPing() ? Component.translatable("gui.neromaps.alert.ping.own").getString()
                    : Component.translatable("gui.neromaps.alert.ping.from", al.label().text()).getString();
        }
        Payloads.Label l = al.label();
        if (l.text().isEmpty()) {
            return Component.translatable("gui.neromaps.alert.untitled", al.module()).getString();
        }
        return l.literal() ? l.text() : Component.translatable(l.text(), l.args().toArray()).getString();
    }
}
