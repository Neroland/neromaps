package za.co.neroland.neromaps.survival;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;

import za.co.neroland.neromaps.block.PlanetGlobeBlockEntity;
import za.co.neroland.neromaps.compat.PlayerMessages;
import za.co.neroland.neromaps.registry.ModSounds;
import za.co.neroland.neromaps.server.MapServer;
import za.co.neroland.neromaps.store.ExploredMap;
import za.co.neroland.neromaps.store.PlayerStore;

/**
 * Turning a Planet Globe (server side). Rate-limited, reach- and protection-checked like a Wall Map; the next
 * dimension comes from {@link GlobeRules#next} over the server's levels and the user's own explored map (with the
 * server's {@code publicMap} policy, every dimension counts as explored). Nothing about the user is written to the
 * globe or logged.
 */
public final class GlobeService {

    private GlobeService() {
    }

    public static void cycle(ServerPlayer p, BlockPos pos, PlanetGlobeBlockEntity be) {
        if (!SurvivalHandlers.GLOBES.tryAcquire(p.getUUID())) {
            return;
        }
        if (p.distanceToSqr(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5) > SurvivalHandlers.REACH_SQ
                || !SurvivalHandlers.mayEdit(p, pos)) {
            return;
        }
        MinecraftServer s = p.level().getServer();
        if (s == null) {
            return;
        }
        List<String> dims = new ArrayList<>();
        for (ServerLevel l : s.getAllLevels()) {
            dims.add(l.dimension().identifier().toString());
        }
        boolean everything = MapServer.policy().publicMap();
        ExploredMap explored = everything ? null
                : PlayerStore.get(s).find(p.getUUID()).map(r -> r.explored()).orElse(null);
        String standsIn = p.level().dimension().identifier().toString();
        String current = be.shownDimension();
        String next = GlobeRules.next(dims, current,
                d -> everything || (explored != null && explored.chunkCount(d) > 0));
        if (next.equals(current)) {
            PlayerMessages.overlay(p, Component.translatable("block.neromaps.planet_globe.nothing_else"));
            return;
        }
        be.show(next, standsIn);
        PlayerMessages.overlay(p, Component.translatable("block.neromaps.planet_globe.shows", next));
        SoundEvent e = ModSounds.get("ui.click");
        if (e != null) {
            p.level().playSound(null, pos, e, SoundSource.BLOCKS, 0.6f, 1.2f);
        }
    }
}
