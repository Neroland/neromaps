package za.co.neroland.neromaps.server.layers;

import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;

import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import org.jetbrains.annotations.Nullable;

import za.co.neroland.nerolandcore.map.MapAlert;
import za.co.neroland.nerolandcore.map.MapAlerts;

import za.co.neroland.neromaps.network.MapNetwork;
import za.co.neroland.neromaps.network.Payloads;
import za.co.neroland.neromaps.server.MapServer;

/**
 * Located alerts (Core 1.27.0 {@link MapAlerts}): a mod raises one for a player (the owner or a member of the thing:
 * a stalled duct, a hot reactor) and NeroMaps passes it straight to that player's map while they are online, on a
 * protocol-2 client, with the {@code locatedAlerts} policy on. Never stored, logged or queued: an alert for an offline
 * player is dropped, and the client forgets it when its time runs out.
 */
public final class AlertService {

    private static final AtomicBoolean LISTENING = new AtomicBoolean();

    private AlertService() {
    }

    /** Subscribes to Core's alert hooks once (common init). */
    public static void init() {
        if (LISTENING.compareAndSet(false, true)) {
            MapAlerts.onAlert(AlertService::raised);
            MapAlerts.onCleared((player, c) -> {
                if (player != null && c != null) {
                    hint(player, c.moduleId(), false);
                    deliver(player, Payloads.LocatedAlert.cleared(c.moduleId(), c.id()));
                }
            });
        }
    }

    /** The wire form of a raised alert. */
    public static Payloads.LocatedAlert of(MapAlert a) {
        return new Payloads.LocatedAlert(false, a.id(), a.moduleId(), a.severity().ordinal(),
                a.dimension().identifier().toString(), a.x(), a.y(), a.z(), a.icon() == null ? "" : a.icon().toString(),
                LayerItems.label(a.label()), a.ttlSeconds());
    }

    /** Pure decision (tested): an alert goes out only with the policy on, the player online and on protocol 2. */
    public static boolean sends(boolean policyOn, boolean online, int protocol) {
        return policyOn && online && protocol >= 2;
    }

    private static void raised(UUID player, MapAlert alert) {
        if (player == null || alert == null) {
            return;
        }
        hint(player, alert.moduleId(), true);
        deliver(player, of(alert));
    }

    /**
     * The link module's {@code alerts} hint to that player alone (module id and raised/cleared only; nothing about the
     * alert's place or text, and nothing is kept to serve it). Only with the {@code locatedAlerts} policy on.
     */
    private static void hint(UUID player, String moduleId, boolean raised) {
        if (MapServer.server() != null && MapServer.policy().locatedAlerts()) {
            za.co.neroland.neromaps.link.MapsLinkEvents.alert(player, moduleId, raised);
        }
    }

    private static void deliver(@Nullable UUID player, Payloads.LocatedAlert payload) {
        MinecraftServer s = MapServer.server();
        if (s == null || player == null) {
            return;
        }
        ServerPlayer p = s.getPlayerList().getPlayer(player);
        if (p == null || !sends(MapServer.policy().locatedAlerts(), true, LayerService.protocol(player))) {
            return;
        }
        MapNetwork.send(p, payload);
    }
}
