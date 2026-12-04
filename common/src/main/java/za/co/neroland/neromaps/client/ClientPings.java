package za.co.neroland.neromaps.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.HitResult;

import za.co.neroland.neromaps.compat.PlayerMessages;
import za.co.neroland.neromaps.network.Payloads;
import za.co.neroland.neromaps.platform.Services;
import za.co.neroland.neromaps.policy.PolicySnapshot;
import za.co.neroland.neromaps.server.PingRules;

/**
 * Sending pings: the ping key (the block under the crosshair within {@link PingRules#PICK_RANGE} blocks) and the world
 * map's middle click. The client only checks what it can to spare a round trip; the server checks everything again
 * and decides who receives it. Client only.
 */
public final class ClientPings {

    private ClientPings() {
    }

    /** The ping key: pings the block the crosshair is on. */
    public static void key(Minecraft mc) {
        LocalPlayer p = mc.player;
        if (p == null || mc.level == null || !available(p)) {
            return;
        }
        HitResult hit = p.pick(PingRules.PICK_RANGE, 1.0f, false);
        if (hit == null || hit.getType() == HitResult.Type.MISS) {
            PlayerMessages.overlay(p, Component.translatable("neromaps.ping.no_target"));
            return;
        }
        BlockPos at = BlockPos.containing(hit.getLocation());
        send(p, ClientMap.dimensionId(), at.getX(), at.getY(), at.getZ());
    }

    /** True when this server relays pings; otherwise says why on the action bar. */
    public static boolean available(LocalPlayer p) {
        ClientState st = ClientState.INSTANCE;
        if (!st.serverHasMod() || st.extras().serverProtocol() < 2) {
            PlayerMessages.overlay(p, Component.translatable("neromaps.ping.no_server"));
            return false;
        }
        if (!st.allows(PolicySnapshot.Feature.PINGS)) {
            PlayerMessages.overlay(p, Component.translatable(PolicySnapshot.Feature.PINGS.lockKey()));
            return false;
        }
        return true;
    }

    /** Sends a ping at a spot in {@code dimension} (the player's own; the server refuses any other). */
    public static void send(LocalPlayer p, String dimension, int x, int y, int z) {
        long dx = (long) x - p.getBlockX();
        long dz = (long) z - p.getBlockZ();
        if (dx * dx + dz * dz > (long) PingRules.MAX_DISTANCE * PingRules.MAX_DISTANCE) {
            PlayerMessages.overlay(p, Component.translatable("neromaps.ping.refused.too_far",
                    Integer.toString(PingRules.MAX_DISTANCE)));
            return;
        }
        Services.NETWORK.sendToServer(new Payloads.Ping(dimension, x, y, z));
    }
}
