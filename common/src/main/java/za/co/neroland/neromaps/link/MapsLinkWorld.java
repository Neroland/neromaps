package za.co.neroland.neromaps.link;

import java.util.List;
import java.util.UUID;

import com.google.gson.JsonArray;

import org.jetbrains.annotations.Nullable;

import za.co.neroland.neromaps.network.Payloads;
import za.co.neroland.neromaps.policy.PolicySnapshot;
import za.co.neroland.neromaps.server.layers.FieldService;
import za.co.neroland.neromaps.server.tiles.LinkHistory;
import za.co.neroland.neromaps.server.tiles.LinkTiles;
import za.co.neroland.neromaps.store.MapPlayerState;
import za.co.neroland.neromaps.store.ShareScope;

/**
 * Everything the {@code neromaps} link module reads or changes on the running server, behind one seam so the
 * snapshots and actions are plain Java over the store (tests drive a fake). Server thread only.
 */
public interface MapsLinkWorld {

    /** One server level the app may be told about. */
    record Dim(String id, int seaLevel, boolean roofed) { }

    /** An online player as the module may use them: the name is only ever shown to a consenting counterparty. */
    record Online(String name, String dim, double x, double y, double z, float yaw, boolean shareable) { }

    /** What changed, so the live world can resync in-game clients and publish link events. */
    enum Change { WAYPOINTS, SHARES, SHARE_REQUEST, REVOKED }

    MapPlayerState state();

    LinkTiles tiles();

    boolean publicMap();

    boolean capture();

    int waypointLimit();

    String denyList();

    List<Dim> dimensions();

    @Nullable Online online(UUID player);

    /** An online player by exact name (offers go to online players only, as in game). */
    @Nullable UUID onlineByName(String name);

    /** A counterparty's display name: their name while online, else a short non-UUID handle. */
    String nameOf(UUID player);

    /** Layer entries for {@code viewer} in bounds, from Core's map API, as that viewer; {@code online[0]} is set. */
    JsonArray layers(UUID viewer, String dim, int x0, int z0, int x1, int z1, boolean[] online);

    long nowMillis();

    long today();

    /** Starts the capture worker if it is not running (tile reads may come before any capture). */
    void ensureTiles();

    /** After a change made through the link: resync the players' clients and publish the matching link events. */
    void changed(Change change, UUID... players);

    // --- schema 2 ---------------------------------------------------------------------------------------------
    // Each of these goes through the same server-side service the in-game client is served by; the defaults are what a
    // server without the feature answers (nothing), so a test world only overrides what it exercises.

    /** A lang key in the server's language table (the key itself when it has none). */
    default String translate(String key) {
        return key;
    }

    /** The live map policy; the schema-2 sections honour its bits. */
    default PolicySnapshot policy() {
        return PolicySnapshot.CLIENT_ONLY;
    }

    /**
     * Lines of every layer {@code viewer} may see in {@code dim} within the bounds, through Core's guarded query as that
     * viewer (online, or offline with no position), at most {@code max}.
     */
    default List<Payloads.LayerItem> lines(UUID viewer, String dim, int x0, int z0, int x1, int z1, int max) {
        return List.of();
    }

    /** The viewer's own travel ranges while they are online; null while they are offline (ranges are live). */
    default @Nullable List<Payloads.RangeInfo> ranges(UUID viewer) {
        return null;
    }

    /** The system chart as {@code viewer} may see it. */
    default Payloads.SystemChart system(UUID viewer) {
        return new Payloads.SystemChart(List.of(), List.of());
    }

    /** Every registered field (the caller applies the {@code fields} policy). */
    default List<Payloads.FieldInfo> fieldCatalogue() {
        return List.of();
    }

    /**
     * A field provider's raw answer for {@code viewer}, before the cut; null for an unknown field or dimension or a
     * provider over its time budget.
     */
    default FieldService.@Nullable Raw fieldQuery(UUID viewer, String field, String dim, int x0, int z0, int x1,
            int z1) {
        return null;
    }

    /** The opaque key a viewer knows a shared ink sheet by (the in-game client's key for the same sheet). */
    default String inkKey(UUID sharer, int sheetId) {
        return Integer.toString(sheetId);
    }

    /** Time-lapse history for the {@code history} section, or null when the server keeps none. */
    default @Nullable LinkHistory history() {
        return null;
    }

    /** After the owner changed a sheet's visibility through the link: resync their client, publish the ink hint. */
    default void inkVisibilityChanged(UUID owner, int sheetId) {
    }

    /** How many of the player's own pings are still showing (a count; nothing else about pings is held). */
    default int activePings(UUID player) {
        return 0;
    }

    /** A share {@code sharer} offered was accepted through the link (records the sharer's map milestone). */
    default void shareAccepted(UUID sharer, ShareScope scope) {
    }
}
