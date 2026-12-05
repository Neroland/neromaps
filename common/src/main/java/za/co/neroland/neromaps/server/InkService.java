package za.co.neroland.neromaps.server;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

import za.co.neroland.neromaps.config.NeroMapsConfig;
import za.co.neroland.neromaps.network.MapNetwork;
import za.co.neroland.neromaps.network.Payloads;
import za.co.neroland.neromaps.server.layers.LayerService;
import za.co.neroland.neromaps.store.ConsentLedger;
import za.co.neroland.neromaps.store.InkLimits;
import za.co.neroland.neromaps.store.InkSheet;
import za.co.neroland.neromaps.store.MapPlayerState;
import za.co.neroland.neromaps.store.PlayerRecord;
import za.co.neroland.neromaps.store.PlayerStore;

/**
 * Map ink on the server: applies a player's validated edits to their own sheets in the one player store, and sends
 * each player their own sheets and the sheets shared with them (protocol 2 only; nothing while the {@code mapInk}
 * policy is off, when an empty index clears the client). Every change re-sends the whole changed sheet, the server's
 * copy. Nothing here logs: a sheet's name, text and points are the player's content. Server thread only.
 */
public final class InkService {

    /** Per online player: whether the last full sync ran with ink on (so a policy flip re-syncs). */
    private static final Map<UUID, Boolean> SYNCED = new HashMap<>();
    /** A per-session secret mixed into shared-sheet keys, so a key never encodes a UUID recoverably. */
    private static long salt = new java.security.SecureRandom().nextLong();

    private InkService() {
    }

    static void reset() {
        SYNCED.clear();
        salt = new java.security.SecureRandom().nextLong();
    }

    static void forget(UUID id) {
        SYNCED.remove(id);
    }

    static boolean enabled() {
        return MapServer.policy().mapInk();
    }

    private static boolean speaks2(ServerPlayer p) {
        return LayerService.protocol(p.getUUID()) >= 2;
    }

    /** The opaque key a viewer knows a shared sheet by: stable for the session, not reversible to the sharer. */
    public static String sharedKey(UUID sharer, int sheetId) {
        long h = sharer.getMostSignificantBits() * 0x9E3779B97F4A7C15L ^ salt;
        h = (h ^ sharer.getLeastSignificantBits()) * 0xC2B2AE3D27D4EB4FL;
        h ^= sheetId * 0x165667B19E3779F9L;
        h ^= h >>> 29;
        return Long.toString(h & Long.MAX_VALUE, 36) + "/" + sheetId;
    }

    // --- sync ----------------------------------------------------------------------------------------------------

    /** After a client hello: a full sync unless one already ran under the same policy. */
    static void hello(MinecraftServer s, ServerPlayer p) {
        Boolean last = SYNCED.get(p.getUUID());
        if (last == null || last != enabled()) {
            syncAll(s, p);
        }
    }

    /** The full ink view: the index, every own sheet and every sheet shared with the player. */
    public static void syncAll(MinecraftServer s, ServerPlayer p) {
        if (!speaks2(p)) {
            return;
        }
        boolean on = enabled();
        SYNCED.put(p.getUUID(), on);
        if (!on) {
            MapNetwork.send(p, new Payloads.InkIndex(List.of(), List.of()));
            return;
        }
        PlayerRecord r = PlayerStore.get(s).find(p.getUUID()).orElse(null);
        List<ConsentLedger.SharedSheet> shared = MapServer.ledger(s).inkSharedWith(p.getUUID());
        sendIndex(p, r, shared);
        if (r != null) {
            for (InkSheet sh : r.ink().sheets()) {
                MapNetwork.send(p, new Payloads.InkSheetData("", "", sh));
            }
        }
        for (ConsentLedger.SharedSheet ss : shared) {
            MapNetwork.send(p, new Payloads.InkSheetData(sharedKey(ss.sharer(), ss.sheet().id()),
                    MapServer.nameOf(s, ss.sharer()), ss.sheet()));
        }
    }

    private static void sendIndex(ServerPlayer p, PlayerRecord r, List<ConsentLedger.SharedSheet> shared) {
        List<Integer> own = new ArrayList<>();
        if (r != null) {
            for (InkSheet sh : r.ink().sheets()) {
                own.add(sh.id());
            }
        }
        List<String> keys = new ArrayList<>();
        for (ConsentLedger.SharedSheet ss : shared) {
            if (keys.size() >= Payloads.MAX_SHARED_SHEETS) {
                break;
            }
            keys.add(sharedKey(ss.sharer(), ss.sheet().id()));
        }
        MapNetwork.send(p, new Payloads.InkIndex(own, keys));
    }

    /** The owner's index only (after a sheet came or went). */
    private static void index(MinecraftServer s, ServerPlayer p) {
        za.co.neroland.neromaps.link.MapsLinkEvents.ink(p.getUUID());
        if (!speaks2(p) || !enabled()) {
            return;
        }
        sendIndex(p, PlayerStore.get(s).find(p.getUUID()).orElse(null),
                MapServer.ledger(s).inkSharedWith(p.getUUID()));
    }

    /** Sends one sheet's new state to its owner and to every online viewer of it. */
    private static void sheetChanged(MinecraftServer s, ServerPlayer owner, int sheetId) {
        InkSheet sh = PlayerStore.get(s).find(owner.getUUID()).flatMap(r -> r.ink().sheet(sheetId)).orElse(null);
        if (sh == null) {
            return;
        }
        if (speaks2(owner)) {
            MapNetwork.send(owner, new Payloads.InkSheetData("", "", sh));
        }
        String key = sharedKey(owner.getUUID(), sheetId);
        String label = MapServer.nameOf(s, owner.getUUID());
        za.co.neroland.neromaps.link.MapsLinkEvents.ink(owner.getUUID());
        for (UUID to : MapServer.ledger(s).inkViewersOf(owner.getUUID(), sheetId)) {
            za.co.neroland.neromaps.link.MapsLinkEvents.ink(to); // each viewer is told only about their own view
            ServerPlayer v = s.getPlayerList().getPlayer(to);
            if (v != null && speaks2(v)) {
                MapNetwork.send(v, new Payloads.InkSheetData(key, label, sh));
            }
        }
    }

    /**
     * The owner changed a sheet's visibility (in game or through the link): only the owner's view changes, so only the
     * owner's client gets the sheet again (a viewer's copy keeps its own visibility on their client).
     */
    public static void visibilityChanged(MinecraftServer s, UUID owner, int sheetId) {
        za.co.neroland.neromaps.link.MapsLinkEvents.ink(owner);
        ServerPlayer p = s.getPlayerList().getPlayer(owner);
        if (p == null || !speaks2(p) || !enabled()) {
            return;
        }
        PlayerStore.get(s).find(owner).flatMap(rec -> rec.ink().sheet(sheetId))
                .ifPresent(sh -> MapNetwork.send(p, new Payloads.InkSheetData("", "", sh)));
    }

    // --- edits ---------------------------------------------------------------------------------------------------

    private static List<String> dimensions(MinecraftServer s) {
        List<String> out = new ArrayList<>();
        for (ServerLevel level : s.getAllLevels()) {
            out.add(level.dimension().identifier().toString());
        }
        return out;
    }

    static void tell(ServerPlayer p, String key, String... args) {
        MapNetwork.send(p, Payloads.Notice.of(key, args));
    }

    static void refuse(ServerPlayer p, InkRules.Verdict v) {
        switch (v) {
            case DISABLED -> tell(p, "gui.neromaps.locked.map_ink");
            case BAD_DIMENSION -> tell(p, "neromaps.ink.bad_dimension");
            case BAD_ITEM -> tell(p, "neromaps.ink.invalid");
            default -> { }
        }
    }

    static void refuse(ServerPlayer p, MapPlayerState.Result r) {
        switch (r) {
            case LIMIT -> tell(p, "neromaps.ink.limit", Integer.toString(InkLimits.MAX_SHEETS),
                    Integer.toString(InkLimits.MAX_ITEMS));
            case NAME_EMPTY -> tell(p, "neromaps.ink.name_empty");
            case NAME_DENIED -> tell(p, "neromaps.ink.name_denied");
            case NOT_FOUND -> tell(p, "neromaps.ink.not_found");
            case INVALID -> tell(p, "neromaps.ink.invalid");
            default -> { }
        }
    }

    /** One validated edit to the sender's own sheet. */
    static void edit(MinecraftServer s, ServerPlayer p, Payloads.InkEdit msg) {
        InkRules.Verdict v = InkRules.edit(enabled(), msg.op(), msg.dimension(), dimensions(s));
        if (v != InkRules.Verdict.OK) {
            refuse(p, v);
            return;
        }
        MapPlayerState state = PlayerStore.get(s);
        UUID me = p.getUUID();
        String deny = NeroMapsConfig.nameDenyList();
        MapPlayerState.Result r;
        switch (msg.op()) {
            case Payloads.InkEdit.CREATE -> {
                int[] id = new int[1];
                r = state.inkCreate(me, msg.text(), msg.dimension(), msg.colour(), deny, id);
                if (r == MapPlayerState.Result.OK) {
                    index(s, p);
                    sheetChanged(s, p, id[0]);
                }
            }
            case Payloads.InkEdit.RENAME -> {
                r = state.inkRename(me, msg.sheet(), msg.text(), deny);
                if (r == MapPlayerState.Result.OK) {
                    sheetChanged(s, p, msg.sheet());
                }
            }
            case Payloads.InkEdit.VISIBLE -> {
                r = state.inkSetVisible(me, msg.sheet(), msg.visible());
                if (r == MapPlayerState.Result.OK) {
                    visibilityChanged(s, me, msg.sheet());
                }
            }
            case Payloads.InkEdit.REMOVE_ITEM -> {
                r = state.inkRemove(me, msg.sheet(), msg.index(), msg.hash());
                if (r == MapPlayerState.Result.OK) {
                    sheetChanged(s, p, msg.sheet());
                } else if (r == MapPlayerState.Result.NOT_FOUND) {
                    // a stale client copy: send the server's again instead of a message
                    sheetChanged(s, p, msg.sheet());
                    return;
                }
            }
            case Payloads.InkEdit.CLEAR -> {
                r = state.inkClear(me, msg.sheet());
                if (r == MapPlayerState.Result.OK) {
                    sheetChanged(s, p, msg.sheet());
                }
            }
            case Payloads.InkEdit.DELETE -> {
                List<UUID> viewers = MapServer.ledger(s).inkViewersOf(me, msg.sheet());
                r = state.inkDelete(me, msg.sheet());
                if (r == MapPlayerState.Result.OK) {
                    index(s, p);
                    MapServer.syncShares(s, p);
                    za.co.neroland.neromaps.link.MapsLinkEvents.shares(me);
                    for (UUID to : viewers) {
                        MapServer.refresh(s, to);
                        za.co.neroland.neromaps.link.MapsLinkEvents.shares(to);
                        za.co.neroland.neromaps.link.MapsLinkEvents.ink(to);
                    }
                }
            }
            default -> r = MapPlayerState.Result.INVALID;
        }
        if (r != MapPlayerState.Result.OK) {
            refuse(p, r);
        }
    }

    /** One validated add to the sender's own sheet. */
    static void add(MinecraftServer s, ServerPlayer p, Payloads.InkAdd msg) {
        InkRules.Verdict v = InkRules.add(enabled(), msg.item());
        if (v != InkRules.Verdict.OK) {
            refuse(p, v);
            return;
        }
        MapPlayerState.Result r = PlayerStore.get(s).inkAdd(p.getUUID(), msg.sheet(), msg.item(),
                NeroMapsConfig.nameDenyList());
        if (r == MapPlayerState.Result.OK) {
            sheetChanged(s, p, msg.sheet());
        } else {
            refuse(p, r);
        }
    }
}
