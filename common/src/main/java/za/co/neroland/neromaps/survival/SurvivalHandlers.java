package za.co.neroland.neromaps.survival;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;

import za.co.neroland.neromaps.block.SignpostBlockEntity;
import za.co.neroland.neromaps.block.WallMapBlockEntity;
import za.co.neroland.neromaps.menu.CartographyDeskMenu;
import za.co.neroland.neromaps.network.MapNetwork;
import za.co.neroland.neromaps.network.Payloads;
import za.co.neroland.neromaps.network.RateLimiter;
import za.co.neroland.neromaps.registry.ModSounds;
import za.co.neroland.neromaps.server.InkRules;
import za.co.neroland.neromaps.server.MapServer;
import za.co.neroland.neromaps.store.InkSheet;
import za.co.neroland.neromaps.store.PlayerStore;

/** Serverbound handlers of the survival layer: validated against the sender, rate-limited, server thread. */
public final class SurvivalHandlers {

    static final RateLimiter LABELS = new RateLimiter(20, 100);
    static final RateLimiter SIGNPOSTS = new RateLimiter(5, 500);
    static final RateLimiter CHART_MARKS = new RateLimiter(10, 100);
    /** How close a player must be to edit a signpost (squared distance to the block centre). */
    static final double REACH_SQ = 8.0 * 8.0;

    private SurvivalHandlers() {
    }

    /** Drops a player's rate windows (logout, erasure). */
    public static void forget(java.util.UUID id) {
        LABELS.forget(id);
        SIGNPOSTS.forget(id);
        CHART_MARKS.forget(id);
    }

    public static void deskLabel(Payloads.DeskLabel msg, ServerPlayer p) {
        if (p.containerMenu instanceof CartographyDeskMenu menu && LABELS.tryAcquire(p.getUUID())) {
            menu.setLabel(msg.label());
        }
    }

    /**
     * The Chart tab's mark choice. Only the open desk menu takes it, and the menu itself keeps the id only when it is
     * one of the sender's own waypoints inside the chart's square ({@link CartographyDeskMenu#setChartMark}).
     */
    public static void deskChartMark(Payloads.DeskChartMark msg, ServerPlayer p) {
        if (p.containerMenu instanceof CartographyDeskMenu menu && CHART_MARKS.tryAcquire(p.getUUID())) {
            menu.setChartMark(msg.waypointId());
        }
    }

    public static void signpostEdit(Payloads.SignpostEdit msg, ServerPlayer p) {
        if (!SIGNPOSTS.tryAcquire(p.getUUID())) {
            return;
        }
        BlockPos pos = BlockPos.of(msg.pos());
        if (p.distanceToSqr(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5) > REACH_SQ
                || !p.level().isLoaded(pos) || !(p.level().getBlockEntity(pos) instanceof SignpostBlockEntity be)) {
            return;
        }
        if (!mayEdit(p, pos)) {
            return;
        }
        if (be.edit(msg.label(), msg.glyph(), msg.colour(), msg.shown())) {
            SoundEvent e = ModSounds.get("signpost.write");
            if (e != null) {
                p.level().playSound(null, pos, e, SoundSource.BLOCKS, 0.8f, 1f);
            }
        }
    }

    /**
     * Prints one of the sender's own ink sheets onto a wall-map array, or clears its ink ({@code sheet} 0). Checked like
     * a signpost edit (reach, a loaded wall map, build permission at that position), then the policy, that the wall
     * shows a print, and that the sheet is the sender's own and of the print's dimension. Only the items are copied,
     * with no author, id or name.
     */
    public static void inkPrint(Payloads.InkPrint msg, ServerPlayer p) {
        if (!za.co.neroland.neromaps.server.ServerHandlers.inkEditAllowed(p)) {
            return;
        }
        BlockPos pos = BlockPos.of(msg.pos());
        if (p.distanceToSqr(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5) > REACH_SQ
                || !p.level().isLoaded(pos) || !(p.level().getBlockEntity(pos) instanceof WallMapBlockEntity be)) {
            return;
        }
        if (!mayEdit(p, pos)) {
            return;
        }
        za.co.neroland.neromaps.atlas.WallPrint print = be.print();
        if (print == null) {
            return;
        }
        InkSheet sheet = null;
        if (msg.sheet() != 0) {
            net.minecraft.server.MinecraftServer s = p.level().getServer();
            if (s == null) {
                return;
            }
            sheet = PlayerStore.get(s).find(p.getUUID()).flatMap(r -> r.ink().sheet(msg.sheet())).orElse(null);
            if (sheet == null) {
                MapNetwork.send(p, Payloads.Notice.of("neromaps.ink.not_found"));
                return;
            }
        }
        InkRules.Verdict v = InkRules.print(MapServer.policy().mapInk(), msg.sheet(), print.dimension(),
                sheet == null ? "" : sheet.dimension());
        if (v != InkRules.Verdict.OK) {
            MapNetwork.send(p, Payloads.Notice.of(v == InkRules.Verdict.DISABLED ? "gui.neromaps.locked.map_ink"
                    : "neromaps.ink.print_dimension"));
            return;
        }
        if (sheet == null) {
            be.clearInk();
            MapNetwork.send(p, Payloads.Notice.of("neromaps.ink.print_cleared"));
        } else {
            int n = be.printInk(sheet.items());
            MapNetwork.send(p, Payloads.Notice.of("neromaps.ink.printed", Integer.toString(n),
                    Integer.toString(sheet.items().size())));
        }
        SoundEvent e = ModSounds.get("wall_map.set");
        if (e != null) {
            p.level().playSound(null, pos, e, SoundSource.BLOCKS, 0.8f, 1.2f);
        }
    }

    /**
     * The checks vanilla makes before a player may change a block at {@code pos}: not a spectator, allowed to build
     * (adventure mode is not), and allowed to interact there ({@code mayInteract} covers spawn protection and is what
     * protection mods hook).
     */
    static boolean mayEdit(ServerPlayer p, BlockPos pos) {
        return !p.isSpectator() && p.mayBuild() && p.level().mayInteract(p, pos);
    }
}
