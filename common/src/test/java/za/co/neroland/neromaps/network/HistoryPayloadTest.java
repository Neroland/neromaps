package za.co.neroland.neromaps.network;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.netty.buffer.Unpooled;

import net.minecraft.network.FriendlyByteBuf;

import org.junit.jupiter.api.Test;

import za.co.neroland.neromaps.policy.PolicySnapshot;
import za.co.neroland.neromaps.tile.TileKey;

/** The time-lapse payloads: round trips, caps on hostile input, and policy bit 18. */
class HistoryPayloadTest {

    @Test
    void everyHistoryPayloadRoundTrips() {
        Payloads.HistoryDatesRequest dr = new Payloads.HistoryDatesRequest("minecraft:overworld");
        assertEquals(dr, PayloadCodecTest.trip(Payloads.HistoryDatesRequest.STREAM_CODEC, dr));
        Payloads.HistoryDates d = new Payloads.HistoryDates("minecraft:overworld", new int[] {20_400, 20_407, 20_414});
        assertEquals(d, PayloadCodecTest.trip(Payloads.HistoryDates.STREAM_CODEC, d));
        Payloads.HistoryTileRequest tr = new Payloads.HistoryTileRequest("minecraft:the_nether", 2, 20_407,
                new long[] {TileKey.tile(2, -3, 4), TileKey.tile(2, 0, 0)}, new long[] {0L, -77L});
        assertEquals(tr, PayloadCodecTest.trip(Payloads.HistoryTileRequest.STREAM_CODEC, tr));
        Payloads.HistoryTile t = new Payloads.HistoryTile("minecraft:overworld", 1, -9, 12, 20_400, 0xABCDEF01L,
                new byte[] {1, 2, 3, 4});
        assertEquals(t, PayloadCodecTest.trip(Payloads.HistoryTile.STREAM_CODEC, t));
        Payloads.HistoryTile unchanged = new Payloads.HistoryTile("minecraft:overworld", 0, 0, 0, 20_400, 5L,
                new byte[0]);
        assertEquals(0, PayloadCodecTest.trip(Payloads.HistoryTile.STREAM_CODEC, unchanged).data().length);
    }

    @Test
    void hostileInputIsRefusedOrClamped() {
        // more dates than the cap: the writer keeps the newest, the reader refuses a longer list
        int[] many = new int[Payloads.MAX_HISTORY_DATES + 10];
        for (int i = 0; i < many.length; i++) {
            many[i] = 1000 + i;
        }
        int[] back = PayloadCodecTest.trip(Payloads.HistoryDates.STREAM_CODEC,
                new Payloads.HistoryDates("minecraft:overworld", many)).epochDays();
        assertEquals(Payloads.MAX_HISTORY_DATES, back.length);
        assertEquals(many[many.length - 1], back[back.length - 1], "the newest kept");
        assertEquals(many[10], back[0]);
        FriendlyByteBuf b = new FriendlyByteBuf(Unpooled.buffer());
        Wire.string(b, "minecraft:overworld");
        b.writeVarInt(Payloads.MAX_HISTORY_DATES + 1);
        assertThrows(RuntimeException.class, () -> Payloads.HistoryDates.STREAM_CODEC.decode(b));
        FriendlyByteBuf lies = new FriendlyByteBuf(Unpooled.buffer());
        Wire.string(lies, "minecraft:overworld");
        lies.writeVarInt(400); // claims 400 dates, carries none
        assertThrows(RuntimeException.class, () -> Payloads.HistoryDates.STREAM_CODEC.decode(lies));
        // a tile request: no more than the live tile request's cap, a level of detail clamped to the pyramid
        FriendlyByteBuf r = new FriendlyByteBuf(Unpooled.buffer());
        Wire.string(r, "minecraft:overworld");
        r.writeByte(0);
        r.writeVarInt(1);
        r.writeVarInt(Payloads.MAX_TILE_REQUEST + 1);
        assertThrows(RuntimeException.class, () -> Payloads.HistoryTileRequest.STREAM_CODEC.decode(r));
        long[] keys = new long[Payloads.MAX_TILE_REQUEST + 5];
        Payloads.HistoryTileRequest cut = PayloadCodecTest.trip(Payloads.HistoryTileRequest.STREAM_CODEC,
                new Payloads.HistoryTileRequest("minecraft:overworld", 0, 1, keys, new long[keys.length]));
        assertEquals(Payloads.MAX_TILE_REQUEST, cut.tiles().length);
        FriendlyByteBuf l = new FriendlyByteBuf(Unpooled.buffer());
        Wire.string(l, "minecraft:overworld");
        l.writeByte(99);
        l.writeVarInt(1);
        l.writeVarInt(0);
        assertEquals(4, Payloads.HistoryTileRequest.STREAM_CODEC.decode(l).lod());
    }

    @Test
    void timeLapseIsPolicyBitEighteen() {
        PolicySnapshot on = PolicySnapshot.of(1, 1 << 18, 10, 8);
        assertTrue(on.timelapse());
        assertEquals(1 << 18, on.flags());
        assertTrue(on.allows(PolicySnapshot.Feature.TIMELAPSE));
        assertFalse(on.mapInk(), "bit 18 is not bit 17");
        assertFalse(PolicySnapshot.CLIENT_ONLY.timelapse(), "no server, no history");
        PolicySnapshot older = new PolicySnapshot(2, true, true, true, true, true, true, true, true, true, 10, false,
                8, true, true, true, true, true, true, true, true);
        assertTrue(older.mapInk());
        assertFalse(older.timelapse(), "a server without the bit never offers time-lapse");
        assertEquals("gui.neromaps.locked.timelapse", PolicySnapshot.Feature.TIMELAPSE.lockKey());
        Payloads.Hello h = PayloadCodecTest.trip(Payloads.Hello.STREAM_CODEC, new Payloads.Hello("w", on,
                Payloads.Hello.PROTOCOL));
        assertTrue(h.policy().timelapse());
    }

}
