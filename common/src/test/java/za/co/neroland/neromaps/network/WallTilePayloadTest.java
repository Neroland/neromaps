package za.co.neroland.neromaps.network;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import io.netty.buffer.Unpooled;

import net.minecraft.network.FriendlyByteBuf;

import org.junit.jupiter.api.Test;

/** The pooled-wall tile payloads round-trip and refuse an oversized request. */
class WallTilePayloadTest {

    @Test
    void aWallTileRequestRoundTrips() {
        Payloads.WallTileRequest r = new Payloads.WallTileRequest(-123_456_789L, new Payloads.TileRequest(
                "minecraft:overworld", 1, new long[] {5L, -9L}, new long[] {0L, 77L}));
        Payloads.WallTileRequest back = PayloadCodecTest.trip(Payloads.WallTileRequest.STREAM_CODEC, r);
        assertEquals(r.pos(), back.pos());
        assertEquals("minecraft:overworld", back.tiles().dimension());
        assertEquals(1, back.tiles().lod());
        assertArrayEquals(new long[] {5L, -9L}, back.tiles().tiles());
        assertArrayEquals(new long[] {0L, 77L}, back.tiles().etags());
    }

    @Test
    void aWallTileAnswerRoundTrips() {
        Payloads.WallTileData d = new Payloads.WallTileData(42L, new Payloads.TileData("minecraft:the_nether", 2, -3, 4,
                99L, new byte[] {1, 2, 3}));
        Payloads.WallTileData back = PayloadCodecTest.trip(Payloads.WallTileData.STREAM_CODEC, d);
        assertEquals(42L, back.pos());
        assertEquals("minecraft:the_nether", back.tile().dimension());
        assertEquals(2, back.tile().lod());
        assertEquals(-3, back.tile().tx());
        assertEquals(4, back.tile().tz());
        assertEquals(99L, back.tile().etag());
        assertArrayEquals(new byte[] {1, 2, 3}, back.tile().data());
    }

    @Test
    void anOversizedRequestIsRefused() {
        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
        buf.writeLong(0L);
        Wire.string(buf, "minecraft:overworld");
        buf.writeByte(0);
        buf.writeVarInt(Payloads.MAX_TILE_REQUEST + 1);
        assertThrows(IllegalArgumentException.class, () -> Payloads.WallTileRequest.STREAM_CODEC.decode(buf));
    }
}
