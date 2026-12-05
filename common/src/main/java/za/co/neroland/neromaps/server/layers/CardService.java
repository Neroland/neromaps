package za.co.neroland.neromaps.server.layers;

import java.nio.charset.StandardCharsets;
import java.util.Collection;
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
 * {@link Payloads#MAX_CARD_BYTES}). An action's outcome goes back as a {@link Payloads.CardResult} carrying fixed lang
 * keys only. Core's action descriptors carry no per-action enabled flag; {@code allowOffline} does not apply (the viewer
 * is online). Nothing is stored or logged: no JSON, no action, no player.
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

    /** True when the module declares the card's section (a card never asks a module for a section it does not list). */
    public static boolean sectionDeclared(@Nullable Collection<String> sections, @Nullable MapCard card) {
        return card != null && sections != null && sections.contains(card.section());
    }

    /**
     * True only when the card the viewer was sent lists {@code actionId} <b>and</b> the module's handler declares it.
     */
    public static boolean actionDeclared(@Nullable Collection<String> actionIds, @Nullable MapCard card, String actionId) {
        return allows(card, actionId) && actionIds != null && actionIds.contains(actionId);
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

    /**
     * The result line for an action: done, refused with the module's stable error code as a fixed lang key, or
     * unavailable ({@code r} null: no such card, action or handler). The module's own message never travels.
     */
    public static Payloads.CardResult result(String layer, String marker, String action,
            @Nullable LinkActionResult r) {
        if (r == null) {
            return new Payloads.CardResult(layer, marker, action, Payloads.CardResult.UNAVAILABLE, "");
        }
        if (r.ok()) {
            return new Payloads.CardResult(layer, marker, action, Payloads.CardResult.DONE, "");
        }
        String code = r.error() == null ? "internal" : r.error().name().toLowerCase(java.util.Locale.ROOT);
        return new Payloads.CardResult(layer, marker, action, Payloads.CardResult.REFUSED,
                "neromaps.card.error." + code);
    }

    // --- server (server thread) ------------------------------------------------------------------------------

    /** A card request: answered only for a marker this viewer was sent with a card, and only while cards are on. */
    public static void request(ServerPlayer p, Payloads.CardRequest msg) {
        UUID viewer = p.getUUID();
        MapCard card = MapServer.policy().markerCards() ? LayerService.card(viewer, msg.layer(), msg.marker()) : null;
        if (card == null) {
            MapNetwork.send(p, Payloads.CardAnswer.failed(msg.layer(), msg.marker(), "neromaps.card.unavailable"));
            return;
        }
        JsonObject json = null;
        try {
            Optional<LinkSnapshotProvider> provider = NeroLinkRegistry.snapshotProvider(card.moduleId());
            if (provider.isPresent() && sectionDeclared(provider.get().sections(), card)) {
                json = provider.get().snapshot(viewer, card.section(), card.params());
            }
        } catch (RuntimeException | LinkageError e) {
            json = null; // a failing module shows "unavailable"; nothing about the viewer or the card is logged
        }
        MapNetwork.send(p, answer(msg.layer(), msg.marker(), json));
    }

    /** A card action: run only when the card this viewer was sent lists it, as the viewer, through the module. */
    public static void action(ServerPlayer p, Payloads.CardAction msg) {
        UUID viewer = p.getUUID();
        MapCard card = MapServer.policy().markerCards() ? LayerService.card(viewer, msg.layer(), msg.marker()) : null;
        if (!allows(card, msg.action())) {
            MapNetwork.send(p, result(msg.layer(), msg.marker(), msg.action(), null));
            return;
        }
        LinkActionResult result = null;
        try {
            Optional<LinkActionHandler> handler = NeroLinkRegistry.actionHandler(card.moduleId());
            if (handler.isPresent() && actionDeclared(handler.get().actionIds(), card, msg.action())) {
                JsonObject params = new JsonObject();
                for (Map.Entry<String, String> e : card.params().entrySet()) {
                    params.addProperty(e.getKey(), e.getValue());
                }
                result = handler.get().execute(viewer, msg.action(), params);
                if (result == null) {
                    result = LinkActionResult.error(LinkActionResult.Error.INTERNAL, "");
                }
            }
        } catch (RuntimeException | LinkageError e) {
            // a failing module is refused as "internal"; nothing about the viewer, the card or the action is logged
            result = LinkActionResult.error(LinkActionResult.Error.INTERNAL, "");
        }
        MapNetwork.send(p, result(msg.layer(), msg.marker(), msg.action(), result));
    }
}
