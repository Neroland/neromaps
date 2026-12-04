package za.co.neroland.neromaps.server.layers;

import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import com.google.gson.JsonObject;

import net.minecraft.server.level.ServerPlayer;

import org.jetbrains.annotations.Nullable;

import za.co.neroland.nerolandcore.link.LinkActionHandler;
import za.co.neroland.nerolandcore.link.LinkActionResult;
import za.co.neroland.nerolandcore.link.LinkSnapshotProvider;
import za.co.neroland.nerolandcore.link.NeroLinkRegistry;
import za.co.neroland.nerolandcore.map.MapCard;

import za.co.neroland.neromaps.network.MapNetwork;
import za.co.neroland.neromaps.network.Payloads;
import za.co.neroland.neromaps.server.MapServer;

/**
 * Marker cards (Core 1.27.0 {@link MapCard}). A card is only a pointer to a NeroLink module section; NeroMaps keeps it
 * on the server beside the marker last sent to that viewer ({@link LayerService#card}) and answers a card request by
 * asking Core's {@link NeroLinkRegistry} <b>as the viewer</b> (their own UUID as the snapshot's player id). So a card
 * shows exactly what that module already shows the player in the companion app. An action runs only when the card the
 * viewer was sent lists it, through the module's own handler, which re-checks ownership, gates and claims itself.
 *
 * <p>The module id, section and parameters never reach the client; the snapshot JSON does (capped at
 * {@link Payloads#MAX_CARD_BYTES}). Nothing is stored or logged: no JSON, no action, no player.
 */
public final class CardService {

    private CardService() {
    }

    // --- pure, tested ----------------------------------------------------------------------------------------

    /** The card behind {@code layer|markerId} in a viewer's last-sent cards, or null. */
    public static @Nullable MapCard find(Map<String, MapCard> cards, String layer, String markerId) {
        if (cards == null || layer == null || markerId == null) {
            return null;
        }
        return cards.get(layer + "|" + markerId);
    }

    /** True only for an action id the card itself lists. */
    public static boolean allows(@Nullable MapCard card, String actionId) {
        return card != null && actionId != null && card.actions().contains(actionId);
    }

    /** The answer for a snapshot's JSON: the JSON when it fits, else the too-large notice. */
    public static Payloads.CardAnswer answer(String layer, String marker, @Nullable JsonObject json) {
        if (json == null) {
            return Payloads.CardAnswer.failed(layer, marker, "neromaps.card.unavailable");
        }
        String text = json.toString();
        if (text.getBytes(StandardCharsets.UTF_8).length > Payloads.MAX_CARD_BYTES) {
            return Payloads.CardAnswer.failed(layer, marker, "neromaps.card.too_large");
        }
        return new Payloads.CardAnswer(layer, marker, true, text, "");
    }

    /** The notice for an action's result: done, or failed with the module's stable error code as a lang key. */
    public static Payloads.Notice notice(@Nullable LinkActionResult r) {
        if (r != null && r.ok()) {
            return Payloads.Notice.of("neromaps.card.action.done");
        }
        String code = r == null || r.error() == null ? "internal" : r.error().name().toLowerCase(java.util.Locale.ROOT);
        return Payloads.Notice.of("neromaps.card.action.failed", "neromaps.card.error." + code);
    }

    // --- server (server thread) ------------------------------------------------------------------------------

    /** A card request: answered only for a marker this viewer was sent with a card, and only while cards are on. */
    public static void request(ServerPlayer p, Payloads.CardRequest msg) {
        if (!MapServer.policy().markerCards()) {
            return;
        }
        UUID viewer = p.getUUID();
        MapCard card = LayerService.card(viewer, msg.layer(), msg.marker());
        if (card == null) {
            MapNetwork.send(p, Payloads.CardAnswer.failed(msg.layer(), msg.marker(), "neromaps.card.unavailable"));
            return;
        }
        JsonObject json = null;
        try {
            Optional<LinkSnapshotProvider> provider = NeroLinkRegistry.snapshotProvider(card.moduleId());
            if (provider.isPresent() && provider.get().sections().contains(card.section())) {
                json = provider.get().snapshot(viewer, card.section(), card.params());
            }
        } catch (RuntimeException | LinkageError e) {
            json = null; // a failing module shows "unavailable"; nothing about the viewer or the card is logged
        }
        MapNetwork.send(p, answer(msg.layer(), msg.marker(), json));
    }

    /** A card action: run only when the card this viewer was sent lists it, as the viewer, through the module. */
    public static void action(ServerPlayer p, Payloads.CardAction msg) {
        if (!MapServer.policy().markerCards()) {
            return;
        }
        UUID viewer = p.getUUID();
        MapCard card = LayerService.card(viewer, msg.layer(), msg.marker());
        if (!allows(card, msg.action())) {
            MapNetwork.send(p, Payloads.Notice.of("neromaps.card.unavailable"));
            return;
        }
        LinkActionResult result = null;
        try {
            Optional<LinkActionHandler> handler = NeroLinkRegistry.actionHandler(card.moduleId());
            if (handler.isPresent() && handler.get().actionIds().contains(msg.action())) {
                JsonObject params = new JsonObject();
                for (Map.Entry<String, String> e : card.params().entrySet()) {
                    params.addProperty(e.getKey(), e.getValue());
                }
                result = handler.get().execute(viewer, msg.action(), params);
            } else {
                result = LinkActionResult.error(LinkActionResult.Error.ACTION_DISABLED, "");
            }
        } catch (RuntimeException | LinkageError e) {
            result = null;
        }
        MapNetwork.send(p, notice(result));
    }
}
