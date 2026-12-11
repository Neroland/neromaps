package za.co.neroland.neromaps.network;

import java.util.List;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

import za.co.neroland.neromaps.policy.PolicySnapshot;
import za.co.neroland.neromaps.store.DeathPoint;
import za.co.neroland.neromaps.store.InkItem;
import za.co.neroland.neromaps.store.InkLimits;
import za.co.neroland.neromaps.store.InkSheet;
import za.co.neroland.neromaps.store.ShareScope;
import za.co.neroland.neromaps.store.Waypoint;

/**
 * Every {@code neromaps:main} payload. Serverbound payloads are <b>intents</b>: the server validates each against the
 * sender (their own records only), the policy and a per-player rate limit. Clientbound payloads go only to the player
 * they describe and carry nothing that player may not see: their own waypoints and shares, names of players they
 * share with, positions only under a live mutual grant, layer items scoped by the providers, and terrain inside their
 * fog of war.
 */
public final class Payloads {

    public static final int MAX_WAYPOINTS = 4096;
    public static final int MAX_SHARE_LINES = 256;
    public static final int MAX_POSITIONS = 64;
    public static final int MAX_LAYERS = 256;
    public static final int MAX_LAYER_ITEMS = 2048;
    public static final int MAX_TILE_BYTES = 1 << 20;
    public static final int MAX_TILE_REQUEST = 32;
    /** Protocol 2: action ids one marker card lists (Core's {@code MapCard.MAX_ACTIONS}). */
    public static final int MAX_CARD_ACTIONS = 4;
    /** Highest {@code MapFlow} ordinal (FLOWING, IDLE, STALLED). */
    public static final int MAX_FLOW = 2;
    /** Fields in one catalogue (Core allows 8 per provider). */
    public static final int MAX_FIELDS = 64;
    /** Chunks in one field answer (Core's {@code MapFieldSink.MAX_CHUNKS_PER_QUERY}). */
    public static final int MAX_FIELD_CHUNKS = 4096;
    /** Ranges for one viewer across every provider. */
    public static final int MAX_RANGES = 32;
    /** Safe points on one range (Core's {@code MapRange.MAX_SAFE_POINTS}). */
    public static final int MAX_SAFE_POINTS = 8;
    /** Bodies and links on one merged system chart. */
    public static final int MAX_BODIES = 256;
    public static final int MAX_BODY_LINKS = 512;
    /** Label arguments carried with a range, body, link or alert label (Core's {@code MapLabel.MAX_ARGS}). */
    public static final int MAX_LABEL_ARGS = 4;
    /** Largest marker-card answer, in UTF-8 bytes. */
    public static final int MAX_CARD_BYTES = 16 * 1024;
    /** Shared ink sheets one viewer can see at once. */
    public static final int MAX_SHARED_SHEETS = 256;
    /** Time-lapse: the most snapshot days one {@link HistoryDates} lists (the newest). */
    public static final int MAX_HISTORY_DATES = 512;


    private Payloads() {
    }

    // ============================================================================================ shared

    static void writeWaypoint(FriendlyByteBuf b, Waypoint w) {
        b.writeVarInt(w.id());
        Wire.string(b, w.set());
        Wire.string(b, w.name());
        b.writeInt(w.colour());
        Wire.string(b, w.icon());
        Wire.string(b, w.dimension());
        b.writeVarInt(w.x());
        b.writeVarInt(w.y());
        b.writeVarInt(w.z());
        b.writeByte((w.shared() ? 1 : 0) | (w.beam() ? 2 : 0) | (w.distanceLabel() ? 4 : 0));
    }

    static Waypoint readWaypoint(FriendlyByteBuf b) {
        int id = b.readVarInt();
        String set = Wire.string(b);
        String name = Wire.string(b);
        int colour = b.readInt();
        String icon = Wire.string(b);
        String dim = Wire.string(b);
        int x = b.readVarInt();
        int y = b.readVarInt();
        int z = b.readVarInt();
        int f = b.readByte();
        return new Waypoint(id, set, name, colour, icon, dim, x, y, z, (f & 1) != 0, (f & 2) != 0, (f & 4) != 0);
    }

    static void death(FriendlyByteBuf b, DeathPoint d) {
        Wire.string(b, d.dimension());
        b.writeVarInt(d.x());
        b.writeVarInt(d.y());
        b.writeVarInt(d.z());
    }

    static DeathPoint death(FriendlyByteBuf b) {
        return new DeathPoint(Wire.string(b), b.readVarInt(), b.readVarInt(), b.readVarInt());
    }

    static void writeScope(FriendlyByteBuf b, ShareScope s) {
        b.writeByte(s.kind().ordinal());
        Wire.string(b, s.arg());
    }

    /**
     * One ink item: kind, colour, width, then the points as the first pair in full and every later pair as a zig-zag
     * delta (a drawn line moves a few blocks per point, so most pairs take two bytes). Text only for a note.
     */
    static void writeInkItem(FriendlyByteBuf b, InkItem it) {
        b.writeByte(it.kind().ordinal());
        b.writeInt(it.colour());
        b.writeByte(it.width());
        int n = it.pointCount();
        b.writeVarInt(n);
        int px = 0;
        int pz = 0;
        for (int i = 0; i < n; i++) {
            int x = it.x(i);
            int z = it.z(i);
            if (i == 0) {
                b.writeInt(x);
                b.writeInt(z);
            } else {
                b.writeVarInt(zigzag(x - px));
                b.writeVarInt(zigzag(z - pz));
            }
            px = x;
            pz = z;
        }
        if (it.kind() == InkItem.Kind.NOTE) {
            Wire.string(b, it.text());
        }
    }

    static InkItem readInkItem(FriendlyByteBuf b) {
        InkItem.Kind kind = InkItem.Kind.byOrdinal(b.readByte());
        int colour = b.readInt();
        int width = b.readByte();
        int n = b.readVarInt();
        if (n < 0 || n > InkLimits.MAX_POINTS) {
            throw new IllegalArgumentException("too many ink points: " + n);
        }
        int[] xz = new int[n * 2];
        for (int i = 0; i < n; i++) {
            if (i == 0) {
                xz[0] = b.readInt();
                xz[1] = b.readInt();
            } else {
                xz[i * 2] = xz[i * 2 - 2] + unzigzag(b.readVarInt());
                xz[i * 2 + 1] = xz[i * 2 - 1] + unzigzag(b.readVarInt());
            }
        }
        String text = kind == InkItem.Kind.NOTE ? Wire.string(b) : "";
        return new InkItem(kind, colour, width, xz, text);
    }

    static int zigzag(int v) {
        return (v << 1) ^ (v >> 31);
    }

    static int unzigzag(int v) {
        return (v >>> 1) ^ -(v & 1);
    }

    static void writeInkSheet(FriendlyByteBuf b, InkSheet s) {
        b.writeVarInt(s.id());
        Wire.string(b, s.name());
        Wire.string(b, s.dimension());
        b.writeInt(s.colour());
        b.writeBoolean(s.visible());
        Wire.list(b, s.items(), InkLimits.MAX_ITEMS, Payloads::writeInkItem);
    }

    static InkSheet readInkSheet(FriendlyByteBuf b) {
        int id = b.readVarInt();
        String name = Wire.string(b);
        String dim = Wire.string(b);
        int colour = b.readInt();
        boolean visible = b.readBoolean();
        return new InkSheet(id, name, dim, colour, visible, Wire.list(b, InkLimits.MAX_ITEMS, Payloads::readInkItem));
    }

    static ShareScope readScope(FriendlyByteBuf b) {
        return new ShareScope(ShareScope.Kind.byOrdinal(b.readByte()), Wire.string(b));
    }

    // ============================================================================================ S2C

    /** Sent at login, on dimension change and after {@code /neromaps reload}. */
    public record Hello(String worldId, PolicySnapshot policy, int protocol) implements CustomPacketPayload {
        /**
         * 2 (NeroMaps 1.0): lines, height bands, cards, fields, ranges, the system chart and located alerts. A client
         * answers a hello of 2 or more with {@link ClientHello}; until it does, the server sends it protocol-1
         * payloads only, and a client never sends a protocol-2 request to a server that said 1. 3 (NeroMaps 1.3): the
         * world spawn and the player's own respawn point ({@link SpawnPoints}), sent only to a client that said 3.
         */
        public static final int PROTOCOL = 3;
        public static final Type<Hello> TYPE = Wire.type("hello");
        public static final StreamCodec<FriendlyByteBuf, Hello> STREAM_CODEC = StreamCodec.of(
                (b, p) -> {
                    Wire.string(b, p.worldId);
                    b.writeVarInt(p.protocol);
                    b.writeVarInt(p.policy.revision());
                    b.writeVarInt(p.policy.flags());
                    b.writeVarInt(p.policy.waypointLimit());
                    b.writeVarInt(p.policy.exploreRadiusChunks());
                },
                b -> {
                    String world = Wire.string(b);
                    int protocol = b.readVarInt();
                    int rev = b.readVarInt();
                    int flags = b.readVarInt();
                    int limit = b.readVarInt();
                    int radius = b.readVarInt();
                    return new Hello(world, PolicySnapshot.of(rev, flags, limit, radius), protocol);
                });

        @Override
        public Type<Hello> type() {
            return TYPE;
        }
    }

    /** A waypoint someone shared with this player (the sharer's name is known to them: they accepted it). */
    public record SharedWaypoint(String sharerName, Waypoint waypoint) {
        static void write(FriendlyByteBuf b, SharedWaypoint s) {
            Wire.string(b, s.sharerName);
            writeWaypoint(b, s.waypoint);
        }

        static SharedWaypoint read(FriendlyByteBuf b) {
            return new SharedWaypoint(Wire.string(b), readWaypoint(b));
        }
    }

    /** The player's full waypoint view: their own, their death points and waypoints shared with them. */
    public record Waypoints(List<Waypoint> own, List<DeathPoint> deaths, List<SharedWaypoint> shared)
            implements CustomPacketPayload {
        public static final Type<Waypoints> TYPE = Wire.type("waypoints");
        public static final StreamCodec<FriendlyByteBuf, Waypoints> STREAM_CODEC = StreamCodec.of(
                (b, p) -> {
                    Wire.list(b, p.own, MAX_WAYPOINTS, Payloads::writeWaypoint);
                    Wire.list(b, p.deaths, DeathPoint.KEEP, Payloads::death);
                    Wire.list(b, p.shared, MAX_WAYPOINTS, SharedWaypoint::write);
                },
                b -> new Waypoints(Wire.list(b, MAX_WAYPOINTS, Payloads::readWaypoint),
                        Wire.list(b, DeathPoint.KEEP, Payloads::death),
                        Wire.list(b, MAX_WAYPOINTS, SharedWaypoint::read)));

        @Override
        public Type<Waypoints> type() {
            return TYPE;
        }
    }

    /** One share line: the other party's name and what is shared. {@code requestId} is set on pending lines only. */
    public record ShareLine(String name, ShareScope scope, long requestId) {
        static void write(FriendlyByteBuf b, ShareLine l) {
            Wire.string(b, l.name);
            writeScope(b, l.scope);
            b.writeLong(l.requestId);
        }

        static ShareLine read(FriendlyByteBuf b) {
            return new ShareLine(Wire.string(b), readScope(b), b.readLong());
        }
    }

    /** The player's consent state: what they share, what is shared with them, what waits, and their toggles. */
    public record Shares(List<ShareLine> outgoing, List<ShareLine> incoming, List<ShareLine> pending,
            boolean deathWaypoints, boolean acceptRequests) implements CustomPacketPayload {
        public static final Type<Shares> TYPE = Wire.type("shares");
        public static final StreamCodec<FriendlyByteBuf, Shares> STREAM_CODEC = StreamCodec.of(
                (b, p) -> {
                    Wire.list(b, p.outgoing, MAX_SHARE_LINES, ShareLine::write);
                    Wire.list(b, p.incoming, MAX_SHARE_LINES, ShareLine::write);
                    Wire.list(b, p.pending, MAX_SHARE_LINES, ShareLine::write);
                    b.writeBoolean(p.deathWaypoints);
                    b.writeBoolean(p.acceptRequests);
                },
                b -> new Shares(Wire.list(b, MAX_SHARE_LINES, ShareLine::read),
                        Wire.list(b, MAX_SHARE_LINES, ShareLine::read), Wire.list(b, MAX_SHARE_LINES, ShareLine::read),
                        b.readBoolean(), b.readBoolean()));

        @Override
        public Type<Shares> type() {
            return TYPE;
        }
    }

    /** Live positions under accepted grants (at most once a second). An entry without a position is "elsewhere". */
    public record Position(String name, String dimension, boolean known, int x, int z) {
        static void write(FriendlyByteBuf b, Position p) {
            Wire.string(b, p.name);
            Wire.string(b, p.dimension);
            b.writeBoolean(p.known);
            if (p.known) {
                b.writeVarInt(p.x);
                b.writeVarInt(p.z);
            }
        }

        static Position read(FriendlyByteBuf b) {
            String name = Wire.string(b);
            String dim = Wire.string(b);
            boolean known = b.readBoolean();
            return known ? new Position(name, dim, true, b.readVarInt(), b.readVarInt())
                    : new Position(name, dim, false, 0, 0);
        }
    }

    public record Positions(List<Position> positions) implements CustomPacketPayload {
        public static final Type<Positions> TYPE = Wire.type("positions");
        public static final StreamCodec<FriendlyByteBuf, Positions> STREAM_CODEC = StreamCodec.of(
                (b, p) -> Wire.list(b, p.positions, MAX_POSITIONS, Position::write),
                b -> new Positions(Wire.list(b, MAX_POSITIONS, Position::read)));

        @Override
        public Type<Positions> type() {
            return TYPE;
        }
    }

    /**
     * A spawn point to mark on the map: a dimension id and a block position, or {@link #NONE}. Never stored; built
     * from the server's own spawn data each time it is sent.
     */
    public record SpawnMark(boolean known, String dimension, int x, int y, int z) {
        public static final SpawnMark NONE = new SpawnMark(false, "", 0, 0, 0);

        public static SpawnMark at(String dimension, int x, int y, int z) {
            return new SpawnMark(true, dimension, x, y, z);
        }

        static void write(FriendlyByteBuf b, SpawnMark m) {
            b.writeBoolean(m.known);
            if (m.known) {
                Wire.string(b, m.dimension);
                b.writeVarInt(m.x);
                b.writeVarInt(m.y);
                b.writeVarInt(m.z);
            }
        }

        static SpawnMark read(FriendlyByteBuf b) {
            if (!b.readBoolean()) {
                return NONE;
            }
            String dim = Wire.string(b);
            return new SpawnMark(true, dim, b.readVarInt(), b.readVarInt(), b.readVarInt());
        }
    }

    /**
     * The world spawn and the receiving player's own respawn point (bed or respawn anchor), protocol 3. Sent only to
     * that player, when either changes; nothing about any other player.
     */
    public record SpawnPoints(SpawnMark worldSpawn, SpawnMark respawn) implements CustomPacketPayload {
        public static final Type<SpawnPoints> TYPE = Wire.type("spawn_points");
        public static final StreamCodec<FriendlyByteBuf, SpawnPoints> STREAM_CODEC = StreamCodec.of(
                (b, p) -> {
                    SpawnMark.write(b, p.worldSpawn);
                    SpawnMark.write(b, p.respawn);
                },
                b -> new SpawnPoints(SpawnMark.read(b), SpawnMark.read(b)));

        public static final SpawnPoints NONE = new SpawnPoints(SpawnMark.NONE, SpawnMark.NONE);

        @Override
        public Type<SpawnPoints> type() {
            return TYPE;
        }
    }

    /** A chat-worthy event: a lang key with string arguments; {@code requestId} adds accept/decline links. */
    public record Notice(String key, List<String> args, long requestId) implements CustomPacketPayload {
        public static final Type<Notice> TYPE = Wire.type("notice");
        public static final StreamCodec<FriendlyByteBuf, Notice> STREAM_CODEC = StreamCodec.of(
                (b, p) -> {
                    Wire.string(b, p.key);
                    Wire.strings(b, p.args, 8);
                    b.writeLong(p.requestId);
                },
                b -> new Notice(Wire.string(b), Wire.strings(b, 8), b.readLong()));

        public static Notice of(String key, String... args) {
            return new Notice(key, List.of(args), 0L);
        }

        @Override
        public Type<Notice> type() {
            return TYPE;
        }
    }

    /** The layers this server offers (one entry per registered layer of a present mod). */
    public record LayerInfo(String id, String titleKey, String icon, boolean defaultVisible, boolean defaultOnMinimap) {
        static void write(FriendlyByteBuf b, LayerInfo l) {
            Wire.string(b, l.id);
            Wire.string(b, l.titleKey);
            Wire.string(b, l.icon);
            b.writeByte((l.defaultVisible ? 1 : 0) | (l.defaultOnMinimap ? 2 : 0));
        }

        static LayerInfo read(FriendlyByteBuf b) {
            String id = Wire.string(b);
            String key = Wire.string(b);
            String icon = Wire.string(b);
            int f = b.readByte();
            return new LayerInfo(id, key, icon, (f & 1) != 0, (f & 2) != 0);
        }
    }

    public record LayerCatalogue(List<LayerInfo> layers) implements CustomPacketPayload {
        public static final Type<LayerCatalogue> TYPE = Wire.type("layer_catalogue");
        public static final StreamCodec<FriendlyByteBuf, LayerCatalogue> STREAM_CODEC = StreamCodec.of(
                (b, p) -> Wire.list(b, p.layers, MAX_LAYERS, LayerInfo::write),
                b -> new LayerCatalogue(Wire.list(b, MAX_LAYERS, LayerInfo::read)));

        @Override
        public Type<LayerCatalogue> type() {
            return TYPE;
        }
    }

    /**
     * One map item as the client draws it: a marker (point), an area outline or a line. {@code shape} 0 marker, 1 rect
     * {x0,z0,x1,z1}, 2 circle {cx,cz,r}, 3 chunk list {packed pairs}, 4 polygon {x,z,...}, 5 line {x,z,...} (protocol
     * 2). Labels are already resolved to a lang key (or literal) with arguments.
     *
     * <p>Protocol 2 adds an area's optional height band ({@code hasHeight}, {@code minY}, {@code maxY}), a line's
     * {@code directed} flag and {@code flow} ({@code MapFlow} ordinal), and for a marker whether it has a card and which
     * action ids that card offers. The card's module, section and parameters stay on the server. {@link #write} is the
     * protocol-1 form (none of these, and never a line); {@link #writeExt} the protocol-2 form.
     */
    public record LayerItem(String layer, String id, int shape, int x, int y, int z, String icon, String label,
            boolean literal, List<String> args, int argb, int fill, int border, int[] coords, String badge,
            boolean hasHeight, int minY, int maxY, boolean directed, int flow, boolean card, List<String> cardActions) {

        public static final int MARKER = 0;
        public static final int LINE = 5;

        public LayerItem {
            cardActions = cardActions == null ? List.of() : List.copyOf(cardActions);
            flow = Math.max(0, Math.min(MAX_FLOW, flow));
        }

        /** A protocol-1 item: no height band, no line, no card. */
        public LayerItem(String layer, String id, int shape, int x, int y, int z, String icon, String label,
                boolean literal, List<String> args, int argb, int fill, int border, int[] coords, String badge) {
            this(layer, id, shape, x, y, z, icon, label, literal, args, argb, fill, border, coords, badge, false, 0, 0,
                    false, 0, false, List.of());
        }

        static void writeExt(FriendlyByteBuf b, LayerItem i) {
            write(b, i);
            b.writeByte((i.hasHeight ? 1 : 0) | (i.directed ? 2 : 0) | (i.card ? 4 : 0));
            if (i.hasHeight) {
                b.writeVarInt(i.minY);
                b.writeVarInt(i.maxY);
            }
            b.writeByte(i.flow);
            if (i.card) {
                Wire.strings(b, i.cardActions, MAX_CARD_ACTIONS);
            }
        }

        static LayerItem readExt(FriendlyByteBuf b) {
            LayerItem base = read(b, LINE);
            int f = b.readByte();
            boolean height = (f & 1) != 0;
            int minY = height ? b.readVarInt() : 0;
            int maxY = height ? b.readVarInt() : 0;
            int flow = Wire.ordinal(b, MAX_FLOW + 1);
            boolean card = (f & 4) != 0;
            List<String> actions = card ? Wire.strings(b, MAX_CARD_ACTIONS) : List.of();
            return new LayerItem(base.layer, base.id, base.shape, base.x, base.y, base.z, base.icon, base.label,
                    base.literal, base.args, base.argb, base.fill, base.border, base.coords, base.badge, height,
                    Math.min(minY, maxY), Math.max(minY, maxY), (f & 2) != 0, flow, card, actions);
        }

        static void write(FriendlyByteBuf b, LayerItem i) {
            Wire.string(b, i.layer);
            Wire.string(b, i.id);
            b.writeByte(i.shape);
            b.writeVarInt(i.x);
            b.writeVarInt(i.y);
            b.writeVarInt(i.z);
            Wire.string(b, i.icon);
            Wire.string(b, i.label);
            b.writeBoolean(i.literal);
            Wire.strings(b, i.args, 4);
            b.writeInt(i.argb);
            b.writeInt(i.fill);
            b.writeInt(i.border);
            int n = Math.min(i.coords.length, 2048);
            b.writeVarInt(n);
            for (int k = 0; k < n; k++) {
                b.writeVarInt(i.coords[k]);
            }
            Wire.string(b, i.badge);
        }

        static LayerItem read(FriendlyByteBuf b) {
            return read(b, 4);
        }

        private static LayerItem read(FriendlyByteBuf b, int maxShape) {
            String layer = Wire.string(b);
            String id = Wire.string(b);
            int shape = Math.max(0, Math.min(maxShape, b.readByte()));
            int x = b.readVarInt();
            int y = b.readVarInt();
            int z = b.readVarInt();
            String icon = Wire.string(b);
            String label = Wire.string(b);
            boolean literal = b.readBoolean();
            List<String> args = Wire.strings(b, 4);
            int argb = b.readInt();
            int fill = b.readInt();
            int border = b.readInt();
            int n = b.readVarInt();
            if (n < 0 || n > 2048) {
                throw new IllegalArgumentException("too many coordinates: " + n);
            }
            int[] coords = new int[n];
            for (int k = 0; k < n; k++) {
                coords[k] = b.readVarInt();
            }
            return new LayerItem(layer, id, shape, x, y, z, icon, label, literal, args, argb, fill, border, coords,
                    Wire.string(b));
        }

        /** The client's identity for an item: layer and id. */
        public String key() {
            return layer + "|" + id;
        }

        @Override
        public boolean equals(Object o) {
            return o instanceof LayerItem i && i.shape == shape && i.x == x && i.y == y && i.z == z
                    && i.argb == argb && i.fill == fill && i.border == border && i.literal == literal
                    && i.layer.equals(layer) && i.id.equals(id) && i.icon.equals(icon) && i.label.equals(label)
                    && i.args.equals(args) && java.util.Arrays.equals(i.coords, coords) && i.badge.equals(badge)
                    && i.hasHeight == hasHeight && i.minY == minY && i.maxY == maxY && i.directed == directed
                    && i.flow == flow && i.card == card && i.cardActions.equals(cardActions);
        }

        @Override
        public int hashCode() {
            return (layer.hashCode() * 31 + id.hashCode()) * 31 + java.util.Arrays.hashCode(coords) + x * 7 + z;
        }

        @Override
        public String toString() {
            return "LayerItem[" + layer + "]";
        }
    }

    /** Changes to this player's layer items in one dimension; {@code reset} clears everything first. */
    public record LayerDelta(String dimension, boolean reset, List<LayerItem> upserts, List<String> removed)
            implements CustomPacketPayload {
        public static final Type<LayerDelta> TYPE = Wire.type("layer_delta");
        public static final StreamCodec<FriendlyByteBuf, LayerDelta> STREAM_CODEC = StreamCodec.of(
                (b, p) -> {
                    Wire.string(b, p.dimension);
                    b.writeBoolean(p.reset);
                    Wire.list(b, p.upserts, MAX_LAYER_ITEMS, LayerItem::write);
                    Wire.strings(b, p.removed, MAX_LAYER_ITEMS);
                },
                b -> new LayerDelta(Wire.string(b), b.readBoolean(), Wire.list(b, MAX_LAYER_ITEMS, LayerItem::read),
                        Wire.strings(b, MAX_LAYER_ITEMS)));

        @Override
        public Type<LayerDelta> type() {
            return TYPE;
        }

        /** The protocol-1 form of this delta: lines left out (a protocol-1 client cannot tell them from polygons). */
        public LayerDelta legacy() {
            List<LayerItem> kept = new java.util.ArrayList<>(upserts.size());
            for (LayerItem i : upserts) {
                if (i.shape() != LayerItem.LINE) {
                    kept.add(i);
                }
            }
            return new LayerDelta(dimension, reset, kept, removed);
        }
    }

    /**
     * {@link LayerDelta} in the protocol-2 item form ({@link LayerItem#writeExt}): lines, height bands and card flags.
     * Sent only to a client that announced protocol 2 ({@link ClientHello}); everyone else gets {@link LayerDelta}.
     */
    public record LayerDeltaV2(String dimension, boolean reset, List<LayerItem> upserts, List<String> removed)
            implements CustomPacketPayload {
        public static final Type<LayerDeltaV2> TYPE = Wire.type("layer_delta_v2");
        public static final StreamCodec<FriendlyByteBuf, LayerDeltaV2> STREAM_CODEC = StreamCodec.of(
                (b, p) -> {
                    Wire.string(b, p.dimension);
                    b.writeBoolean(p.reset);
                    Wire.list(b, p.upserts, MAX_LAYER_ITEMS, LayerItem::writeExt);
                    Wire.strings(b, p.removed, MAX_LAYER_ITEMS);
                },
                b -> new LayerDeltaV2(Wire.string(b), b.readBoolean(),
                        Wire.list(b, MAX_LAYER_ITEMS, LayerItem::readExt), Wire.strings(b, MAX_LAYER_ITEMS)));

        public static LayerDeltaV2 of(LayerDelta d) {
            return new LayerDeltaV2(d.dimension(), d.reset(), d.upserts(), d.removed());
        }

        /** The same changes as a {@link LayerDelta}, for the one client sink method. */
        public LayerDelta asDelta() {
            return new LayerDelta(dimension, reset, upserts, removed);
        }

        @Override
        public Type<LayerDeltaV2> type() {
            return TYPE;
        }
    }

    /** A badge on a dimension (no position): a provider's id, the dimension, an icon and a label. */
    public record DimensionBadge(String id, String dimension, String icon, String label, boolean literal) {
        static void write(FriendlyByteBuf b, DimensionBadge d) {
            Wire.string(b, d.id);
            Wire.string(b, d.dimension);
            Wire.string(b, d.icon);
            Wire.string(b, d.label);
            b.writeBoolean(d.literal);
        }

        static DimensionBadge read(FriendlyByteBuf b) {
            return new DimensionBadge(Wire.string(b), Wire.string(b), Wire.string(b), Wire.string(b), b.readBoolean());
        }
    }

    /** Every dimension badge this player may see (Nerospace's visited worlds, NeroEvents' storms), replacing the last. */
    public record DimensionBadges(List<DimensionBadge> badges) implements CustomPacketPayload {
        public static final Type<DimensionBadges> TYPE = Wire.type("dimension_badges");
        public static final StreamCodec<FriendlyByteBuf, DimensionBadges> STREAM_CODEC = StreamCodec.of(
                (b, p) -> Wire.list(b, p.badges, MAX_LAYERS, DimensionBadge::write),
                b -> new DimensionBadges(Wire.list(b, MAX_LAYERS, DimensionBadge::read)));

        @Override
        public Type<DimensionBadges> type() {
            return TYPE;
        }
    }

    /**
     * One server tile for a shared area, already masked to the viewer's fog of war. Empty {@code data} means "you have
     * the current copy" ({@code etag} matched). A tile the viewer may not see is never answered at all.
     */
    public record TileData(String dimension, int lod, int tx, int tz, long etag, byte[] data)
            implements CustomPacketPayload {
        public static final Type<TileData> TYPE = Wire.type("tile");
        public static final StreamCodec<FriendlyByteBuf, TileData> STREAM_CODEC = StreamCodec.of(
                (b, p) -> {
                    Wire.string(b, p.dimension);
                    b.writeByte(p.lod);
                    b.writeVarInt(p.tx);
                    b.writeVarInt(p.tz);
                    b.writeLong(p.etag);
                    Wire.bytes(b, p.data, MAX_TILE_BYTES);
                },
                b -> new TileData(Wire.string(b), Math.max(0, Math.min(4, b.readByte())), b.readVarInt(),
                        b.readVarInt(), b.readLong(), Wire.bytes(b, MAX_TILE_BYTES)));

        @Override
        public Type<TileData> type() {
            return TYPE;
        }
    }

    /** Server-driven perf control: toggle / reset / dump the client overlay, with server counter lines for ops. */
    public record Perf(int op, List<String> serverLines) implements CustomPacketPayload {
        public static final int TOGGLE = 0;
        public static final int RESET = 1;
        public static final int DUMP = 2;
        public static final Type<Perf> TYPE = Wire.type("perf");
        public static final StreamCodec<FriendlyByteBuf, Perf> STREAM_CODEC = StreamCodec.of(
                (b, p) -> {
                    b.writeByte(p.op);
                    Wire.strings(b, p.serverLines, 64);
                },
                b -> new Perf(Wire.ordinal(b, 3), Wire.strings(b, 64)));

        @Override
        public Type<Perf> type() {
            return TYPE;
        }
    }

    /**
     * {@code /neromaps export}: everything the server holds about the receiving player, as deflated JSON. Only ever
     * sent to that player; their client writes it to their own game folder, so no export file is left on the server.
     */
    public record Export(byte[] deflated) implements CustomPacketPayload {
        public static final int MAX_BYTES = 1 << 20;
        public static final Type<Export> TYPE = Wire.type("export");
        public static final StreamCodec<FriendlyByteBuf, Export> STREAM_CODEC = StreamCodec.of(
                (b, p) -> Wire.bytes(b, p.deflated, MAX_BYTES),
                b -> new Export(Wire.bytes(b, MAX_BYTES)));

        @Override
        public Type<Export> type() {
            return TYPE;
        }
    }

    // --- protocol 2 (NeroMaps 1.0): sent only to a client that announced protocol 2 -----------------------------

    /** A label as the client resolves it: a lang key (or literal) with arguments, or empty for none. */
    public record Label(String text, boolean literal, List<String> args) {
        public static final Label NONE = new Label("", false, List.of());

        public Label {
            text = text == null ? "" : text;
            args = args == null ? List.of() : List.copyOf(args);
        }

        static void write(FriendlyByteBuf b, Label l) {
            Wire.string(b, l.text);
            b.writeBoolean(l.literal);
            Wire.strings(b, l.args, MAX_LABEL_ARGS);
        }

        static Label read(FriendlyByteBuf b) {
            return new Label(Wire.string(b), b.readBoolean(), Wire.strings(b, MAX_LABEL_ARGS));
        }
    }

    /** One field (heat map) the server offers: Core's {@code MapFieldInfo} without its id namespace rules. */
    public record FieldInfo(String id, String titleKey, String unitKey, float min, float max, int ramp,
            boolean measuredOnly, int schema) {
        /** Highest {@code MapFieldInfo.Ramp} ordinal (HEAT, TOXIC, RADIATION, RESOURCE, GROWTH). */
        public static final int MAX_RAMP = 4;

        static void write(FriendlyByteBuf b, FieldInfo f) {
            Wire.string(b, f.id);
            Wire.string(b, f.titleKey);
            Wire.string(b, f.unitKey);
            b.writeFloat(f.min);
            b.writeFloat(f.max);
            b.writeByte(f.ramp);
            b.writeBoolean(f.measuredOnly);
            b.writeVarInt(f.schema);
        }

        static FieldInfo read(FriendlyByteBuf b) {
            String id = Wire.string(b);
            String title = Wire.string(b);
            String unit = Wire.string(b);
            float min = b.readFloat();
            float max = b.readFloat();
            int ramp = Wire.ordinal(b, MAX_RAMP + 1);
            boolean measured = b.readBoolean();
            int schema = Math.max(1, b.readVarInt());
            if (!Float.isFinite(min) || !Float.isFinite(max) || !(min < max)) {
                throw new IllegalArgumentException("bad field range");
            }
            return new FieldInfo(id, title, unit, min, max, ramp, measured, schema);
        }
    }

    /** The fields this server offers (empty while the {@code fields} policy is off). Replaces the last one. */
    public record FieldCatalogue(List<FieldInfo> fields) implements CustomPacketPayload {
        public static final Type<FieldCatalogue> TYPE = Wire.type("field_catalogue");
        public static final StreamCodec<FriendlyByteBuf, FieldCatalogue> STREAM_CODEC = StreamCodec.of(
                (b, p) -> Wire.list(b, p.fields, MAX_FIELDS, FieldInfo::write),
                b -> new FieldCatalogue(Wire.list(b, MAX_FIELDS, FieldInfo::read)));

        @Override
        public Type<FieldCatalogue> type() {
            return TYPE;
        }
    }

    /**
     * The answer to one {@link FieldRequest}: values for the chunks of the asked bounds that the viewer may see (fog of
     * war, and for a measured-only field the chunks they measured). A chunk that is absent shows nothing. {@code chunks}
     * are packed {@code (z << 32) | (x & 0xFFFFFFFF)}; {@code seq} echoes the request.
     */
    public record FieldData(int seq, String field, String dimension, long[] chunks, float[] values, boolean truncated)
            implements CustomPacketPayload {
        public static final Type<FieldData> TYPE = Wire.type("field_data");
        public static final StreamCodec<FriendlyByteBuf, FieldData> STREAM_CODEC = StreamCodec.of(
                (b, p) -> {
                    b.writeVarInt(p.seq);
                    Wire.string(b, p.field);
                    Wire.string(b, p.dimension);
                    int n = Math.min(MAX_FIELD_CHUNKS, Math.min(p.chunks.length, p.values.length));
                    b.writeVarInt(n);
                    for (int i = 0; i < n; i++) {
                        b.writeLong(p.chunks[i]);
                        b.writeFloat(p.values[i]);
                    }
                    b.writeBoolean(p.truncated);
                },
                b -> {
                    int seq = b.readVarInt();
                    String field = Wire.string(b);
                    String dim = Wire.string(b);
                    int n = b.readVarInt();
                    if (n < 0 || n > MAX_FIELD_CHUNKS || n > b.readableBytes() / 12) {
                        throw new IllegalArgumentException("too many field chunks: " + n);
                    }
                    long[] c = new long[n];
                    float[] v = new float[n];
                    for (int i = 0; i < n; i++) {
                        c[i] = b.readLong();
                        v[i] = b.readFloat();
                    }
                    return new FieldData(seq, field, dim, c, v, b.readBoolean());
                });

        public static long pack(int chunkX, int chunkZ) {
            return ((long) chunkZ << 32) | (chunkX & 0xFFFFFFFFL);
        }

        public static int chunkX(long packed) {
            return (int) packed;
        }

        public static int chunkZ(long packed) {
            return (int) (packed >> 32);
        }

        @Override
        public Type<FieldData> type() {
            return TYPE;
        }

        @Override
        public boolean equals(Object o) {
            return o instanceof FieldData d && d.seq == seq && d.truncated == truncated && d.field.equals(field)
                    && d.dimension.equals(dimension) && java.util.Arrays.equals(d.chunks, chunks)
                    && java.util.Arrays.equals(d.values, values);
        }

        @Override
        public int hashCode() {
            return (field.hashCode() * 31 + seq) * 31 + java.util.Arrays.hashCode(chunks);
        }

        @Override
        public String toString() {
            return "FieldData[" + field + ", " + chunks.length + "]";
        }
    }

    /**
     * One travel range for the receiving player, centred on them by the client (no position travels). {@code safe} are
     * x,z pairs of places to top up that the viewer is already entitled to see.
     */
    public record RangeInfo(String id, String dimension, int reach, int warn, String icon, Label label, int argb,
            int[] safe) {
        static void write(FriendlyByteBuf b, RangeInfo r) {
            Wire.string(b, r.id);
            Wire.string(b, r.dimension);
            b.writeVarInt(r.reach);
            b.writeVarInt(r.warn);
            Wire.string(b, r.icon);
            Label.write(b, r.label);
            b.writeInt(r.argb);
            int n = Math.min(MAX_SAFE_POINTS, r.safe.length / 2);
            b.writeVarInt(n);
            for (int i = 0; i < n * 2; i++) {
                b.writeVarInt(r.safe[i]);
            }
        }

        static RangeInfo read(FriendlyByteBuf b) {
            String id = Wire.string(b);
            String dim = Wire.string(b);
            int reach = Math.max(0, b.readVarInt());
            int warn = Math.max(0, Math.min(reach, b.readVarInt()));
            String icon = Wire.string(b);
            Label label = Label.read(b);
            int argb = b.readInt();
            int n = b.readVarInt();
            if (n < 0 || n > MAX_SAFE_POINTS) {
                throw new IllegalArgumentException("too many safe points: " + n);
            }
            int[] safe = new int[n * 2];
            for (int i = 0; i < safe.length; i++) {
                safe[i] = b.readVarInt();
            }
            return new RangeInfo(id, dim, reach, warn, icon, label, argb, safe);
        }

        @Override
        public boolean equals(Object o) {
            return o instanceof RangeInfo r && r.reach == reach && r.warn == warn && r.argb == argb && r.id.equals(id)
                    && r.dimension.equals(dimension) && r.icon.equals(icon) && r.label.equals(label)
                    && java.util.Arrays.equals(r.safe, safe);
        }

        @Override
        public int hashCode() {
            return ((id.hashCode() * 31 + reach) * 31 + warn) * 31 + java.util.Arrays.hashCode(safe);
        }

        @Override
        public String toString() {
            return "RangeInfo[" + id + "]";
        }
    }

    /** The receiving player's travel ranges, replacing the last (sent when they change, at most once a second). */
    public record Ranges(List<RangeInfo> ranges) implements CustomPacketPayload {
        public static final Type<Ranges> TYPE = Wire.type("ranges");
        public static final StreamCodec<FriendlyByteBuf, Ranges> STREAM_CODEC = StreamCodec.of(
                (b, p) -> Wire.list(b, p.ranges, MAX_RANGES, RangeInfo::write),
                b -> new Ranges(Wire.list(b, MAX_RANGES, RangeInfo::read)));

        @Override
        public Type<Ranges> type() {
            return TYPE;
        }
    }

    /** One body on the system chart; {@code dimension} and {@code parent} are empty for none. */
    public record Body(String id, String dimension, String parent, int orbit, int size, int kind, String icon,
            Label label, boolean visited) {
        /** Highest {@code MapBody.Kind} ordinal (STAR, PLANET, MOON, STATION, OTHER). */
        public static final int MAX_KIND = 4;

        static void write(FriendlyByteBuf b, Body o) {
            Wire.string(b, o.id);
            Wire.string(b, o.dimension);
            Wire.string(b, o.parent);
            b.writeByte(o.orbit);
            b.writeByte(o.size);
            b.writeByte(o.kind);
            Wire.string(b, o.icon);
            Label.write(b, o.label);
            b.writeBoolean(o.visited);
        }

        static Body read(FriendlyByteBuf b) {
            return new Body(Wire.string(b), Wire.string(b), Wire.string(b), Math.max(0, Math.min(63, b.readByte())),
                    Math.max(1, Math.min(16, b.readByte())), Wire.ordinal(b, MAX_KIND + 1), Wire.string(b),
                    Label.read(b), b.readBoolean());
        }
    }

    /** One link between two bodies on the system chart. */
    public record BodyLink(String id, String from, String to, int flow, boolean directed, Label label, int argb) {
        static void write(FriendlyByteBuf b, BodyLink l) {
            Wire.string(b, l.id);
            Wire.string(b, l.from);
            Wire.string(b, l.to);
            b.writeByte(l.flow);
            b.writeBoolean(l.directed);
            Label.write(b, l.label);
            b.writeInt(l.argb);
        }

        static BodyLink read(FriendlyByteBuf b) {
            return new BodyLink(Wire.string(b), Wire.string(b), Wire.string(b), Wire.ordinal(b, MAX_FLOW + 1),
                    b.readBoolean(), Label.read(b), b.readInt());
        }
    }

    /** The answer to a {@link SystemRequest}: every provider's system chart for this viewer, merged. */
    public record SystemChart(List<Body> bodies, List<BodyLink> links) implements CustomPacketPayload {
        public static final Type<SystemChart> TYPE = Wire.type("system_chart");
        public static final StreamCodec<FriendlyByteBuf, SystemChart> STREAM_CODEC = StreamCodec.of(
                (b, p) -> {
                    Wire.list(b, p.bodies, MAX_BODIES, Body::write);
                    Wire.list(b, p.links, MAX_BODY_LINKS, BodyLink::write);
                },
                b -> new SystemChart(Wire.list(b, MAX_BODIES, Body::read), Wire.list(b, MAX_BODY_LINKS, BodyLink::read)));

        @Override
        public Type<SystemChart> type() {
            return TYPE;
        }
    }

    /**
     * A located alert raised to the receiving player (owner or member of the thing), or its clear. The position is the
     * thing's. {@code severity} is the {@code LinkAlert.Severity} ordinal; {@code ttlSeconds} 5 to 600. A clear carries
     * only module and id.
     */
    public record LocatedAlert(boolean clear, String id, String module, int severity, String dimension, int x, int y,
            int z, String icon, Label label, int ttlSeconds) implements CustomPacketPayload {
        public static final int MAX_SEVERITY = 2;
        public static final int MIN_TTL = 5;
        public static final int MAX_TTL = 600;
        public static final Type<LocatedAlert> TYPE = Wire.type("located_alert");
        public static final StreamCodec<FriendlyByteBuf, LocatedAlert> STREAM_CODEC = StreamCodec.of(
                (b, p) -> {
                    b.writeBoolean(p.clear);
                    Wire.string(b, p.id);
                    Wire.string(b, p.module);
                    if (!p.clear) {
                        b.writeByte(p.severity);
                        Wire.string(b, p.dimension);
                        b.writeVarInt(p.x);
                        b.writeVarInt(p.y);
                        b.writeVarInt(p.z);
                        Wire.string(b, p.icon);
                        Label.write(b, p.label);
                        b.writeVarInt(p.ttlSeconds);
                    }
                },
                b -> {
                    boolean clear = b.readBoolean();
                    String id = Wire.string(b);
                    String module = Wire.string(b);
                    if (clear) {
                        return cleared(module, id);
                    }
                    return new LocatedAlert(false, id, module, Wire.ordinal(b, MAX_SEVERITY + 1), Wire.string(b),
                            b.readVarInt(), b.readVarInt(), b.readVarInt(), Wire.string(b), Label.read(b),
                            Math.max(MIN_TTL, Math.min(MAX_TTL, b.readVarInt())));
                });

        public static LocatedAlert cleared(String module, String id) {
            return new LocatedAlert(true, id, module, 0, "", 0, 0, 0, "", Label.NONE, 0);
        }

        /** The client's identity for an alert: module and id. */
        public String key() {
            return module + "|" + id;
        }

        @Override
        public Type<LocatedAlert> type() {
            return TYPE;
        }
    }

    /**
     * The answer to a {@link CardRequest}: the link module section's JSON for this viewer ({@code ok}), or a lang key
     * saying why not. The JSON is what that module already shows this player in the app, and nothing more.
     */
    public record CardAnswer(String layer, String marker, boolean ok, String json, String errorKey)
            implements CustomPacketPayload {
        public static final Type<CardAnswer> TYPE = Wire.type("card_answer");
        public static final StreamCodec<FriendlyByteBuf, CardAnswer> STREAM_CODEC = StreamCodec.of(
                (b, p) -> {
                    Wire.string(b, p.layer);
                    Wire.string(b, p.marker);
                    b.writeBoolean(p.ok);
                    Wire.text(b, p.json, MAX_CARD_BYTES);
                    Wire.string(b, p.errorKey);
                },
                b -> new CardAnswer(Wire.string(b), Wire.string(b), b.readBoolean(), Wire.text(b, MAX_CARD_BYTES),
                        Wire.string(b)));

        public static CardAnswer failed(String layer, String marker, String errorKey) {
            return new CardAnswer(layer, marker, false, "", errorKey);
        }

        @Override
        public Type<CardAnswer> type() {
            return TYPE;
        }
    }

    /**
     * What came of a {@link CardAction}: {@link #DONE}, {@link #REFUSED} (the module said no; {@code reasonKey} is a
     * fixed {@code neromaps.card.error.*} key) or {@link #UNAVAILABLE} (no such card or action, policy off, or the
     * module is gone). Only fixed lang keys travel; the module's own message never does.
     */
    public record CardResult(String layer, String marker, String action, int status, String reasonKey)
            implements CustomPacketPayload {
        public static final int DONE = 0;
        public static final int REFUSED = 1;
        public static final int UNAVAILABLE = 2;
        public static final Type<CardResult> TYPE = Wire.type("card_result");
        public static final StreamCodec<FriendlyByteBuf, CardResult> STREAM_CODEC = StreamCodec.of(
                (b, p) -> {
                    Wire.string(b, p.layer);
                    Wire.string(b, p.marker);
                    Wire.string(b, p.action);
                    b.writeByte(p.status);
                    Wire.string(b, p.reasonKey);
                },
                b -> new CardResult(Wire.string(b), Wire.string(b), Wire.string(b), Wire.ordinal(b, UNAVAILABLE + 1),
                        Wire.string(b)));

        public CardResult {
            layer = layer == null ? "" : layer;
            marker = marker == null ? "" : marker;
            action = action == null ? "" : action;
            reasonKey = reasonKey == null ? "" : reasonKey;
        }

        @Override
        public Type<CardResult> type() {
            return TYPE;
        }
    }

    /**
     * A ping relayed to this player: a spot another player (or this player, {@code name} empty) marked, shown for
     * {@code PingRules.TTL_SECONDS}. {@code id} is the sender's own running number, so two pings from one sender stay
     * apart. {@code name} is the sender's profile name, as the live-position marker shows it. Never stored.
     */
    public record Pinged(int id, String name, String dimension, int x, int y, int z) implements CustomPacketPayload {
        public static final Type<Pinged> TYPE = Wire.type("pinged");
        public static final StreamCodec<FriendlyByteBuf, Pinged> STREAM_CODEC = StreamCodec.of(
                (b, p) -> {
                    b.writeVarInt(p.id);
                    Wire.string(b, p.name);
                    Wire.string(b, p.dimension);
                    b.writeVarInt(p.x);
                    b.writeVarInt(p.y);
                    b.writeVarInt(p.z);
                },
                b -> new Pinged(b.readVarInt(), Wire.string(b), Wire.string(b), b.readVarInt(), b.readVarInt(),
                        b.readVarInt()));

        public Pinged {
            name = name == null ? "" : name;
            dimension = dimension == null ? "" : dimension;
        }

        /** True for the receiver's own ping. */
        public boolean own() {
            return name.isEmpty();
        }

        @Override
        public Type<Pinged> type() {
            return TYPE;
        }
    }

    // ---------------------------------------------------------------------------------------------- map ink

    /**
     * Which ink sheets the player has now: their own sheet ids and the keys of sheets shared with them. Sent before the
     * sheets themselves on every full sync and whenever a sheet or share comes or goes; the client drops every sheet
     * not listed. An empty index (map ink off by policy) clears the client's ink.
     */
    public record InkIndex(List<Integer> own, List<String> shared) implements CustomPacketPayload {
        public static final Type<InkIndex> TYPE = Wire.type("ink_index");
        public static final StreamCodec<FriendlyByteBuf, InkIndex> STREAM_CODEC = StreamCodec.of(
                (b, p) -> {
                    Wire.list(b, p.own, InkLimits.MAX_SHEETS, (bb, id) -> bb.writeVarInt(id));
                    Wire.strings(b, p.shared, MAX_SHARED_SHEETS);
                },
                b -> new InkIndex(Wire.list(b, InkLimits.MAX_SHEETS, FriendlyByteBuf::readVarInt),
                        Wire.strings(b, MAX_SHARED_SHEETS)));

        @Override
        public Type<InkIndex> type() {
            return TYPE;
        }
    }

    /**
     * One whole ink sheet, the server's copy. {@code key} is empty for the player's own sheet; for a shared one it is
     * an opaque per-view key and {@code sharerName} the label shared waypoints use (name while online, else a short
     * handle; never a UUID).
     */
    public record InkSheetData(String key, String sharerName, InkSheet sheet) implements CustomPacketPayload {
        public static final Type<InkSheetData> TYPE = Wire.type("ink_sheet");
        public static final StreamCodec<FriendlyByteBuf, InkSheetData> STREAM_CODEC = StreamCodec.of(
                (b, p) -> {
                    Wire.string(b, p.key);
                    Wire.string(b, p.sharerName);
                    writeInkSheet(b, p.sheet);
                },
                b -> new InkSheetData(Wire.string(b), Wire.string(b), readInkSheet(b)));

        public boolean own() {
            return key.isEmpty();
        }

        @Override
        public Type<InkSheetData> type() {
            return TYPE;
        }
    }

    /** The key of a sheet shared with a viewer: the sharer's label and the sheet id. */
    public static String sharedInkKey(String sharerName, int sheetId) {
        return sharerName + "/" + sheetId;
    }

    /**
     * Opens the wall-map print chooser for the wall map at {@code pos}: {@code dimension} is the dimension its print
     * shows (only sheets of that dimension can be printed), {@code hasInk} whether ink is printed on it now.
     */
    public record InkPrintOpen(long pos, String dimension, boolean hasInk) implements CustomPacketPayload {
        public static final Type<InkPrintOpen> TYPE = Wire.type("ink_print_open");
        public static final StreamCodec<FriendlyByteBuf, InkPrintOpen> STREAM_CODEC = StreamCodec.of(
                (b, p) -> {
                    b.writeLong(p.pos);
                    Wire.string(b, p.dimension);
                    b.writeBoolean(p.hasInk);
                },
                b -> new InkPrintOpen(b.readLong(), Wire.string(b), b.readBoolean()));

        @Override
        public Type<InkPrintOpen> type() {
            return TYPE;
        }
    }

    // --- time-lapse (protocol 2; nothing is sent while the timelapse policy is off) ------------------------------

    /**
     * The days (UTC epoch days, ascending, at most {@link #MAX_HISTORY_DATES}, the newest kept) on which at least one
     * terrain snapshot of {@code dimension} was kept. World terrain dates only: no player, no place.
     */
    public record HistoryDates(String dimension, int[] epochDays) implements CustomPacketPayload {
        public static final Type<HistoryDates> TYPE = Wire.type("history_dates");
        public static final StreamCodec<FriendlyByteBuf, HistoryDates> STREAM_CODEC = StreamCodec.of(
                (b, p) -> {
                    Wire.string(b, p.dimension);
                    int n = Math.min(MAX_HISTORY_DATES, p.epochDays.length);
                    int from = p.epochDays.length - n; // the newest days
                    b.writeVarInt(n);
                    for (int i = 0; i < n; i++) {
                        b.writeVarInt(p.epochDays[from + i]);
                    }
                },
                b -> {
                    String dim = Wire.string(b);
                    int n = b.readVarInt();
                    if (n < 0 || n > MAX_HISTORY_DATES || n > b.readableBytes()) {
                        throw new IllegalArgumentException("too many dates: " + n);
                    }
                    int[] days = new int[n];
                    for (int i = 0; i < n; i++) {
                        days[i] = b.readVarInt();
                    }
                    return new HistoryDates(dim, days);
                });

        @Override
        public Type<HistoryDates> type() {
            return TYPE;
        }

        @Override
        public boolean equals(Object o) {
            return o instanceof HistoryDates d && d.dimension.equals(dimension)
                    && java.util.Arrays.equals(d.epochDays, epochDays);
        }

        @Override
        public int hashCode() {
            return dimension.hashCode() * 31 + java.util.Arrays.hashCode(epochDays);
        }

        @Override
        public String toString() {
            return "HistoryDates[" + epochDays.length + "]";
        }
    }

    /**
     * One terrain tile as it looked on {@code epochDay}, masked to the viewer's fog of war today exactly like a
     * {@link TileData}. Empty {@code data} means "you have this copy" ({@code etag} matched). A tile the viewer may
     * not see today is never answered at all.
     */
    public record HistoryTile(String dimension, int lod, int tx, int tz, int epochDay, long etag, byte[] data)
            implements CustomPacketPayload {
        public static final Type<HistoryTile> TYPE = Wire.type("history_tile");
        public static final StreamCodec<FriendlyByteBuf, HistoryTile> STREAM_CODEC = StreamCodec.of(
                (b, p) -> {
                    Wire.string(b, p.dimension);
                    b.writeByte(p.lod);
                    b.writeVarInt(p.tx);
                    b.writeVarInt(p.tz);
                    b.writeVarInt(p.epochDay);
                    b.writeLong(p.etag);
                    Wire.bytes(b, p.data, MAX_TILE_BYTES);
                },
                b -> new HistoryTile(Wire.string(b), Math.max(0, Math.min(4, b.readByte())), b.readVarInt(),
                        b.readVarInt(), b.readVarInt(), b.readLong(), Wire.bytes(b, MAX_TILE_BYTES)));

        @Override
        public Type<HistoryTile> type() {
            return TYPE;
        }

        @Override
        public boolean equals(Object o) {
            return o instanceof HistoryTile t && t.dimension.equals(dimension) && t.lod == lod && t.tx == tx
                    && t.tz == tz && t.epochDay == epochDay && t.etag == etag && java.util.Arrays.equals(t.data, data);
        }

        @Override
        public int hashCode() {
            return ((dimension.hashCode() * 31 + tx) * 31 + tz) * 31 + epochDay;
        }

        @Override
        public String toString() {
            return "HistoryTile[" + lod + "," + epochDay + "," + data.length + "]";
        }
    }

    // ============================================================================================ C2S

    /** Create, update or delete one of the sender's own waypoints, or delete one of their death points. */
    public record WaypointEdit(int op, Waypoint waypoint, int deathIndex) implements CustomPacketPayload {
        public static final int CREATE = 0;
        public static final int UPDATE = 1;
        public static final int DELETE = 2;
        public static final int DELETE_DEATH = 3;
        public static final Type<WaypointEdit> TYPE = Wire.type("waypoint_edit");
        public static final StreamCodec<FriendlyByteBuf, WaypointEdit> STREAM_CODEC = StreamCodec.of(
                (b, p) -> {
                    b.writeByte(p.op);
                    writeWaypoint(b, p.waypoint);
                    b.writeVarInt(p.deathIndex);
                },
                b -> new WaypointEdit(Wire.ordinal(b, 4), readWaypoint(b), b.readVarInt()));

        @Override
        public Type<WaypointEdit> type() {
            return TYPE;
        }
    }

    /** Offer (to a named player), accept / decline (by request id), or revoke (with a named player). */
    public record ShareAction(int op, String player, long requestId, ShareScope scope, boolean allKinds)
            implements CustomPacketPayload {
        public static final int OFFER = 0;
        public static final int ACCEPT = 1;
        public static final int DECLINE = 2;
        public static final int REVOKE = 3;
        public static final Type<ShareAction> TYPE = Wire.type("share_action");
        public static final StreamCodec<FriendlyByteBuf, ShareAction> STREAM_CODEC = StreamCodec.of(
                (b, p) -> {
                    b.writeByte(p.op);
                    Wire.string(b, p.player);
                    b.writeLong(p.requestId);
                    writeScope(b, p.scope);
                    b.writeBoolean(p.allKinds);
                },
                b -> new ShareAction(Wire.ordinal(b, 4), Wire.string(b), b.readLong(), readScope(b), b.readBoolean()));

        @Override
        public Type<ShareAction> type() {
            return TYPE;
        }
    }

    public record PrivacySet(boolean deathWaypoints, boolean acceptRequests) implements CustomPacketPayload {
        public static final Type<PrivacySet> TYPE = Wire.type("privacy");
        public static final StreamCodec<FriendlyByteBuf, PrivacySet> STREAM_CODEC = StreamCodec.of(
                (b, p) -> {
                    b.writeBoolean(p.deathWaypoints);
                    b.writeBoolean(p.acceptRequests);
                },
                b -> new PrivacySet(b.readBoolean(), b.readBoolean()));

        @Override
        public Type<PrivacySet> type() {
            return TYPE;
        }
    }

    /** The area the client's world map is showing, so layer queries can cover it (clamped by the server). */
    public record LayerView(String dimension, int minX, int minZ, int maxX, int maxZ, boolean open)
            implements CustomPacketPayload {
        public static final Type<LayerView> TYPE = Wire.type("layer_view");
        public static final StreamCodec<FriendlyByteBuf, LayerView> STREAM_CODEC = StreamCodec.of(
                (b, p) -> {
                    Wire.string(b, p.dimension);
                    b.writeVarInt(p.minX);
                    b.writeVarInt(p.minZ);
                    b.writeVarInt(p.maxX);
                    b.writeVarInt(p.maxZ);
                    b.writeBoolean(p.open);
                },
                b -> new LayerView(Wire.string(b), b.readVarInt(), b.readVarInt(), b.readVarInt(), b.readVarInt(),
                        b.readBoolean()));

        @Override
        public Type<LayerView> type() {
            return TYPE;
        }
    }

    /** A request for server tiles of shared areas: tile keys with the etag the client holds (0 = none). */
    public record TileRequest(String dimension, int lod, long[] tiles, long[] etags) implements CustomPacketPayload {
        public static final Type<TileRequest> TYPE = Wire.type("tile_request");
        public static final StreamCodec<FriendlyByteBuf, TileRequest> STREAM_CODEC = StreamCodec.of(
                (b, p) -> {
                    Wire.string(b, p.dimension);
                    b.writeByte(p.lod);
                    int n = Math.min(MAX_TILE_REQUEST, Math.min(p.tiles.length, p.etags.length));
                    b.writeVarInt(n);
                    for (int i = 0; i < n; i++) {
                        b.writeLong(p.tiles[i]);
                        b.writeLong(p.etags[i]);
                    }
                },
                b -> {
                    String dim = Wire.string(b);
                    int lod = Math.max(0, Math.min(4, b.readByte()));
                    int n = b.readVarInt();
                    if (n < 0 || n > MAX_TILE_REQUEST) {
                        throw new IllegalArgumentException("too many tiles: " + n);
                    }
                    long[] t = new long[n];
                    long[] e = new long[n];
                    for (int i = 0; i < n; i++) {
                        t[i] = b.readLong();
                        e[i] = b.readLong();
                    }
                    return new TileRequest(dim, lod, t, e);
                });

        @Override
        public Type<TileRequest> type() {
            return TYPE;
        }

        @Override
        public boolean equals(Object o) {
            return o instanceof TileRequest r && r.dimension.equals(dimension) && r.lod == lod
                    && java.util.Arrays.equals(r.tiles, tiles) && java.util.Arrays.equals(r.etags, etags);
        }

        @Override
        public int hashCode() {
            return dimension.hashCode() * 31 + java.util.Arrays.hashCode(tiles);
        }

        @Override
        public String toString() {
            return "TileRequest[" + tiles.length + "]";
        }
    }

    /**
     * Protocol 2: tiles for one wall-map array that has pooled charts ({@code pos} = a panel of it). Answered with
     * {@link WallTileData}, masked to the viewer's own visibility or the wall's pool, and only to a viewer near that
     * wall. The answers never land in the world map's caches.
     */
    public record WallTileRequest(long pos, TileRequest tiles) implements CustomPacketPayload {
        public static final Type<WallTileRequest> TYPE = Wire.type("wall_tile_request");
        public static final StreamCodec<FriendlyByteBuf, WallTileRequest> STREAM_CODEC = StreamCodec.of(
                (b, p) -> {
                    b.writeLong(p.pos);
                    TileRequest t = p.tiles;
                    Wire.string(b, t.dimension());
                    b.writeByte(t.lod());
                    int n = Math.min(MAX_TILE_REQUEST, Math.min(t.tiles().length, t.etags().length));
                    b.writeVarInt(n);
                    for (int i = 0; i < n; i++) {
                        b.writeLong(t.tiles()[i]);
                        b.writeLong(t.etags()[i]);
                    }
                },
                b -> {
                    long pos = b.readLong();
                    String dim = Wire.string(b);
                    int lod = Math.max(0, Math.min(4, b.readByte()));
                    int n = b.readVarInt();
                    if (n < 0 || n > MAX_TILE_REQUEST) {
                        throw new IllegalArgumentException("too many tiles: " + n);
                    }
                    long[] keys = new long[n];
                    long[] etags = new long[n];
                    for (int i = 0; i < n; i++) {
                        keys[i] = b.readLong();
                        etags[i] = b.readLong();
                    }
                    return new WallTileRequest(pos, new TileRequest(dim, lod, keys, etags));
                });

        @Override
        public Type<WallTileRequest> type() {
            return TYPE;
        }
    }

    /** Protocol 2: one tile answered for a wall-map array with pooled charts (see {@link WallTileRequest}). */
    public record WallTileData(long pos, TileData tile) implements CustomPacketPayload {
        public static final Type<WallTileData> TYPE = Wire.type("wall_tile");
        public static final StreamCodec<FriendlyByteBuf, WallTileData> STREAM_CODEC = StreamCodec.of(
                (b, p) -> {
                    b.writeLong(p.pos);
                    TileData t = p.tile;
                    Wire.string(b, t.dimension());
                    b.writeByte(t.lod());
                    b.writeVarInt(t.tx());
                    b.writeVarInt(t.tz());
                    b.writeLong(t.etag());
                    Wire.bytes(b, t.data(), MAX_TILE_BYTES);
                },
                b -> new WallTileData(b.readLong(), new TileData(Wire.string(b), Math.max(0, Math.min(4, b.readByte())),
                        b.readVarInt(), b.readVarInt(), b.readLong(), Wire.bytes(b, MAX_TILE_BYTES))));

        @Override
        public Type<WallTileData> type() {
            return TYPE;
        }
    }


    // --- protocol 2 (NeroMaps 1.0): sent only to a server whose hello said protocol 2 ----------------------------

    /** The client's answer to a hello of protocol 2 or more: the protocol it speaks. */
    public record ClientHello(int protocol) implements CustomPacketPayload {
        public static final Type<ClientHello> TYPE = Wire.type("client_hello");
        public static final StreamCodec<FriendlyByteBuf, ClientHello> STREAM_CODEC = StreamCodec.of(
                (b, p) -> b.writeVarInt(p.protocol), b -> new ClientHello(b.readVarInt()));

        @Override
        public Type<ClientHello> type() {
            return TYPE;
        }
    }

    /** Values of one field over block bounds of one dimension (clamped and cut to what the sender may see). */
    public record FieldRequest(int seq, String field, String dimension, int minX, int minZ, int maxX, int maxZ)
            implements CustomPacketPayload {
        public static final Type<FieldRequest> TYPE = Wire.type("field_request");
        public static final StreamCodec<FriendlyByteBuf, FieldRequest> STREAM_CODEC = StreamCodec.of(
                (b, p) -> {
                    b.writeVarInt(p.seq);
                    Wire.string(b, p.field);
                    Wire.string(b, p.dimension);
                    b.writeVarInt(p.minX);
                    b.writeVarInt(p.minZ);
                    b.writeVarInt(p.maxX);
                    b.writeVarInt(p.maxZ);
                },
                b -> new FieldRequest(b.readVarInt(), Wire.string(b), Wire.string(b), b.readVarInt(), b.readVarInt(),
                        b.readVarInt(), b.readVarInt()));

        @Override
        public Type<FieldRequest> type() {
            return TYPE;
        }
    }

    /** Asks for the sender's system chart. */
    public record SystemRequest(int seq) implements CustomPacketPayload {
        public static final Type<SystemRequest> TYPE = Wire.type("system_request");
        public static final StreamCodec<FriendlyByteBuf, SystemRequest> STREAM_CODEC = StreamCodec.of(
                (b, p) -> b.writeVarInt(p.seq), b -> new SystemRequest(b.readVarInt()));

        @Override
        public Type<SystemRequest> type() {
            return TYPE;
        }
    }

    /** Asks for the card of a marker the server last sent the sender (by layer and marker id only). */
    public record CardRequest(String layer, String marker) implements CustomPacketPayload {
        public static final Type<CardRequest> TYPE = Wire.type("card_request");
        public static final StreamCodec<FriendlyByteBuf, CardRequest> STREAM_CODEC = StreamCodec.of(
                (b, p) -> {
                    Wire.string(b, p.layer);
                    Wire.string(b, p.marker);
                },
                b -> new CardRequest(Wire.string(b), Wire.string(b)));

        @Override
        public Type<CardRequest> type() {
            return TYPE;
        }
    }

    /** Runs one action listed on such a card, as the sender; the result comes back as a {@link Notice}. */
    public record CardAction(String layer, String marker, String action) implements CustomPacketPayload {
        public static final Type<CardAction> TYPE = Wire.type("card_action");
        public static final StreamCodec<FriendlyByteBuf, CardAction> STREAM_CODEC = StreamCodec.of(
                (b, p) -> {
                    Wire.string(b, p.layer);
                    Wire.string(b, p.marker);
                    Wire.string(b, p.action);
                },
                b -> new CardAction(Wire.string(b), Wire.string(b), Wire.string(b)));

        @Override
        public Type<CardAction> type() {
            return TYPE;
        }
    }

    /**
     * A ping: the sender marks a spot for the players they share live positions with both ways. The server checks it
     * when it arrives (policy, the sender's own dimension, within {@code PingRules.MAX_DISTANCE} blocks of the sender,
     * rate and active caps) and stores nothing.
     */
    public record Ping(String dimension, int x, int y, int z) implements CustomPacketPayload {
        public static final Type<Ping> TYPE = Wire.type("ping");
        public static final StreamCodec<FriendlyByteBuf, Ping> STREAM_CODEC = StreamCodec.of(
                (b, p) -> {
                    Wire.string(b, p.dimension);
                    b.writeVarInt(p.x);
                    b.writeVarInt(p.y);
                    b.writeVarInt(p.z);
                },
                b -> new Ping(Wire.string(b), b.readVarInt(), b.readVarInt(), b.readVarInt()));

        public Ping {
            dimension = dimension == null ? "" : dimension;
        }

        @Override
        public Type<Ping> type() {
            return TYPE;
        }
    }

    // --- the survival layer ------------------------------------------------------------------------------------

    /** The label typed on the Cartography Desk's Label tab (applies only to the sender's open desk menu). */
    public record DeskLabel(String label) implements CustomPacketPayload {
        public static final Type<DeskLabel> TYPE = Wire.type("desk_label");
        public static final StreamCodec<FriendlyByteBuf, DeskLabel> STREAM_CODEC = StreamCodec.of(
                (b, p) -> Wire.string(b, p.label), b -> new DeskLabel(Wire.string(b)));

        @Override
        public Type<DeskLabel> type() {
            return TYPE;
        }
    }

    /**
     * The Cartography Desk's Chart tab: which of the sender's own waypoints marks the chart ({@code waypointId}), or
     * none ({@link #NONE}). The server checks it is the sender's own waypoint inside the chart's square.
     */
    public record DeskChartMark(int waypointId) implements CustomPacketPayload {
        public static final int NONE = -1;
        public static final Type<DeskChartMark> TYPE = Wire.type("desk_chart_mark");
        public static final StreamCodec<FriendlyByteBuf, DeskChartMark> STREAM_CODEC = StreamCodec.of(
                (b, p) -> b.writeVarInt(p.waypointId), b -> new DeskChartMark(Math.max(NONE, b.readVarInt())));

        @Override
        public Type<DeskChartMark> type() {
            return TYPE;
        }
    }

    /** Opens the signpost editor on the client with the post's current public values. No owner exists to send. */
    public record SignpostOpen(long pos, String label, int glyph, int colour, boolean shown)
            implements CustomPacketPayload {
        public static final Type<SignpostOpen> TYPE = Wire.type("signpost_open");
        public static final StreamCodec<FriendlyByteBuf, SignpostOpen> STREAM_CODEC = StreamCodec.of(
                (b, p) -> {
                    b.writeLong(p.pos);
                    Wire.string(b, p.label);
                    b.writeVarInt(p.glyph);
                    b.writeVarInt(p.colour);
                    b.writeBoolean(p.shown);
                },
                b -> new SignpostOpen(b.readLong(), Wire.string(b), b.readVarInt(), b.readVarInt(), b.readBoolean()));

        @Override
        public Type<SignpostOpen> type() {
            return TYPE;
        }
    }

    /**
     * A change to one of the sender's own ink sheets (adds go through {@link InkAdd}). {@code text} is the name for
     * {@code CREATE} and {@code RENAME}; {@code dimension} and {@code colour} only for {@code CREATE}; {@code index}
     * and {@code hash} only for {@code REMOVE_ITEM} (the item's {@link InkItem#contentHash()}, so a stale index
     * removes nothing).
     */
    public record InkEdit(int op, int sheet, String text, String dimension, int colour, boolean visible, int index,
            int hash) implements CustomPacketPayload {
        public static final int CREATE = 0;
        public static final int RENAME = 1;
        public static final int DELETE = 2;
        public static final int VISIBLE = 3;
        public static final int REMOVE_ITEM = 4;
        public static final int CLEAR = 5;
        public static final int OPS = 6;
        public static final Type<InkEdit> TYPE = Wire.type("ink_edit");
        public static final StreamCodec<FriendlyByteBuf, InkEdit> STREAM_CODEC = StreamCodec.of(
                (b, p) -> {
                    b.writeByte(p.op);
                    b.writeVarInt(p.sheet);
                    Wire.string(b, p.text);
                    Wire.string(b, p.dimension);
                    b.writeInt(p.colour);
                    b.writeBoolean(p.visible);
                    b.writeVarInt(p.index);
                    b.writeInt(p.hash);
                },
                b -> new InkEdit(Wire.ordinal(b, OPS), b.readVarInt(), Wire.string(b), Wire.string(b), b.readInt(),
                        b.readBoolean(), b.readVarInt(), b.readInt()));

        public static InkEdit create(String name, String dimension, int colour) {
            return new InkEdit(CREATE, 0, name, dimension, colour, true, 0, 0);
        }

        public static InkEdit of(int op, int sheet) {
            return new InkEdit(op, sheet, "", "", 0, true, 0, 0);
        }

        @Override
        public Type<InkEdit> type() {
            return TYPE;
        }
    }

    /** Adds one item to one of the sender's own sheets. */
    public record InkAdd(int sheet, InkItem item) implements CustomPacketPayload {
        public static final Type<InkAdd> TYPE = Wire.type("ink_add");
        public static final StreamCodec<FriendlyByteBuf, InkAdd> STREAM_CODEC = StreamCodec.of(
                (b, p) -> {
                    b.writeVarInt(p.sheet);
                    writeInkItem(b, p.item);
                },
                b -> new InkAdd(b.readVarInt(), readInkItem(b)));

        @Override
        public Type<InkAdd> type() {
            return TYPE;
        }
    }

    /**
     * Prints one of the sender's own sheets onto the wall map at {@code pos} ({@code sheet} 0 clears the wall's ink).
     * Validated like a signpost edit: reach, block, build permission, policy, rate.
     */
    public record InkPrint(long pos, int sheet) implements CustomPacketPayload {
        public static final Type<InkPrint> TYPE = Wire.type("ink_print");
        public static final StreamCodec<FriendlyByteBuf, InkPrint> STREAM_CODEC = StreamCodec.of(
                (b, p) -> {
                    b.writeLong(p.pos);
                    b.writeVarInt(p.sheet);
                },
                b -> new InkPrint(b.readLong(), b.readVarInt()));

        @Override
        public Type<InkPrint> type() {
            return TYPE;
        }
    }

    /** A signpost edit: validated on the server (reach, block, filter, rate). */
    public record SignpostEdit(long pos, String label, int glyph, int colour, boolean shown)
            implements CustomPacketPayload {
        public static final Type<SignpostEdit> TYPE = Wire.type("signpost_edit");
        public static final StreamCodec<FriendlyByteBuf, SignpostEdit> STREAM_CODEC = StreamCodec.of(
                (b, p) -> {
                    b.writeLong(p.pos);
                    Wire.string(b, p.label);
                    b.writeVarInt(p.glyph);
                    b.writeVarInt(p.colour);
                    b.writeBoolean(p.shown);
                },
                b -> new SignpostEdit(b.readLong(), Wire.string(b), b.readVarInt(), b.readVarInt(), b.readBoolean()));

        @Override
        public Type<SignpostEdit> type() {
            return TYPE;
        }
    }

    // --- time-lapse (protocol 2) ---------------------------------------------------------------------------------

    /** Asks which days of {@code dimension} have terrain snapshots (answered with {@link HistoryDates}). */
    public record HistoryDatesRequest(String dimension) implements CustomPacketPayload {
        public static final Type<HistoryDatesRequest> TYPE = Wire.type("history_dates_request");
        public static final StreamCodec<FriendlyByteBuf, HistoryDatesRequest> STREAM_CODEC = StreamCodec.of(
                (b, p) -> Wire.string(b, p.dimension),
                b -> new HistoryDatesRequest(Wire.string(b)));

        @Override
        public Type<HistoryDatesRequest> type() {
            return TYPE;
        }
    }

    /**
     * Asks for tiles ({@link za.co.neroland.neromaps.tile.TileKey} keys at {@code lod}) as they looked on
     * {@code epochDay}, with the etags the client holds for that day; the same shape and limits as {@link TileRequest}.
     */
    public record HistoryTileRequest(String dimension, int lod, int epochDay, long[] tiles, long[] etags)
            implements CustomPacketPayload {
        public static final Type<HistoryTileRequest> TYPE = Wire.type("history_tile_request");
        public static final StreamCodec<FriendlyByteBuf, HistoryTileRequest> STREAM_CODEC = StreamCodec.of(
                (b, p) -> {
                    Wire.string(b, p.dimension);
                    b.writeByte(p.lod);
                    b.writeVarInt(p.epochDay);
                    int n = Math.min(MAX_TILE_REQUEST, Math.min(p.tiles.length, p.etags.length));
                    b.writeVarInt(n);
                    for (int i = 0; i < n; i++) {
                        b.writeLong(p.tiles[i]);
                        b.writeLong(p.etags[i]);
                    }
                },
                b -> {
                    String dim = Wire.string(b);
                    int lod = Math.max(0, Math.min(4, b.readByte()));
                    int day = b.readVarInt();
                    int n = b.readVarInt();
                    if (n < 0 || n > MAX_TILE_REQUEST) {
                        throw new IllegalArgumentException("too many tiles: " + n);
                    }
                    long[] t = new long[n];
                    long[] e = new long[n];
                    for (int i = 0; i < n; i++) {
                        t[i] = b.readLong();
                        e[i] = b.readLong();
                    }
                    return new HistoryTileRequest(dim, lod, day, t, e);
                });

        @Override
        public Type<HistoryTileRequest> type() {
            return TYPE;
        }

        @Override
        public boolean equals(Object o) {
            return o instanceof HistoryTileRequest r && r.dimension.equals(dimension) && r.lod == lod
                    && r.epochDay == epochDay && java.util.Arrays.equals(r.tiles, tiles)
                    && java.util.Arrays.equals(r.etags, etags);
        }

        @Override
        public int hashCode() {
            return (dimension.hashCode() * 31 + epochDay) * 31 + java.util.Arrays.hashCode(tiles);
        }

        @Override
        public String toString() {
            return "HistoryTileRequest[" + tiles.length + "]";
        }
    }
}
