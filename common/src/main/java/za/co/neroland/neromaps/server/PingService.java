package za.co.neroland.neromaps.server;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import za.co.neroland.neromaps.network.MapNetwork;
import za.co.neroland.neromaps.network.Payloads;
import za.co.neroland.neromaps.server.layers.LayerService;
import za.co.neroland.neromaps.store.ConsentLedger;
import za.co.neroland.neromaps.store.ShareScope;

/**
 * Relays pings ({@link PingRules}). A ping goes to the players who share live positions with the sender both ways,
 * checked when it is sent, and to the sender; each recipient sees it for {@link PingRules#TTL_SECONDS}. Nothing is
 * stored and nothing is logged: the active count and the running id are memory only.
 */
public final class PingService {

    private static final PingRules.Active ACTIVE = new PingRules.Active();
    private static final Map<UUID, Integer> NEXT_ID = new HashMap<>();

    private PingService() {
    }

    /** One ping from {@code p} (rate-limited and protocol-checked by the caller). Server thread. */
    public static void ping(ServerPlayer p, Payloads.Ping msg) {
        MinecraftServer s = MapServer.server();
        if (s == null) {
            return;
        }
        UUID sender = p.getUUID();
        long now = System.currentTimeMillis();
        PingRules.Check check = PingRules.check(MapServer.policy().pings(), p.isSpectator(), MapServer.dimension(p),
                p.getBlockX(), p.getBlockZ(), msg.dimension(), msg.x(), msg.y(), msg.z(), ACTIVE.count(sender, now));
        if (check != PingRules.Check.OK) {
            MapNetwork.send(p, Payloads.Notice.of(check.key(), Integer.toString(PingRules.MAX_DISTANCE),
                    Integer.toString(PingRules.MAX_ACTIVE)));
            return;
        }
        ConsentLedger ledger = MapServer.ledger(s);
        List<UUID> online = new ArrayList<>();
        for (ServerPlayer o : s.getPlayerList().getPlayers()) {
            online.add(o.getUUID());
        }
        List<UUID> to = PingRules.recipients(sender, online,
                (a, b) -> ledger.hasGrant(a, b, ShareScope.Kind.LIVE_POSITION), true);
        if (to.isEmpty()) {
            MapNetwork.send(p, Payloads.Notice.of("neromaps.ping.nobody"));
            return;
        }
        ACTIVE.add(sender, now);
        int id = NEXT_ID.merge(sender, 1, (a, b) -> (a + b) & 0x7FFFFFFF);
        String name = MapServer.nameOf(s, sender);
        Payloads.Pinged relayed = new Payloads.Pinged(id, name, msg.dimension(), msg.x(), msg.y(), msg.z());
        for (UUID r : to) {
            ServerPlayer rp = s.getPlayerList().getPlayer(r);
            if (rp != null && LayerService.protocol(r) >= 2) {
                MapNetwork.send(rp, relayed);
            }
        }
        MapNetwork.send(p, new Payloads.Pinged(id, "", msg.dimension(), msg.x(), msg.y(), msg.z()));
    }

    /**
     * How many of {@code sender}'s own pings are still showing (a count only: the active list holds times, never a
     * place). What the link module's {@code alerts} section can tell about pings; nothing else about them is held.
     */
    public static int activeCount(UUID sender) {
        return ACTIVE.count(sender, System.currentTimeMillis());
    }

    /** Forgets a player's active pings and running id (leave, erasure). */
    public static void forget(UUID id) {
        ACTIVE.forget(id);
        NEXT_ID.remove(id);
    }

    /** Server stop. */
    public static void reset() {
        ACTIVE.clear();
        NEXT_ID.clear();
    }
}
