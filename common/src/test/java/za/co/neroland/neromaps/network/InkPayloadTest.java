package za.co.neroland.neromaps.network;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;

import io.netty.buffer.Unpooled;

import net.minecraft.network.FriendlyByteBuf;

import org.junit.jupiter.api.Test;

import za.co.neroland.neromaps.policy.PolicySnapshot;
import za.co.neroland.neromaps.store.InkItem;
import za.co.neroland.neromaps.store.InkLimits;
import za.co.neroland.neromaps.store.InkSheet;

/** The map ink payloads: round trips, the delta point encoding, caps on hostile input, and policy bit 17. */
class InkPayloadTest {

    static InkSheet sheet() {
        return new InkSheet(3, "Roads", "minecraft:the_nether", 0x56B4E9, false, List.of(
                InkItem.stroke(0xE69F00, 3, -30_000, 120, -29_990, 140, 1_000_000, -1_000_000),
                InkItem.zone(0x009E73, 0, 0, 16, 0, 16, 16),
                InkItem.note(0xF0E442, -7, 9, "Gate")));
    }

    @Test
    void everyInkPayloadRoundTrips() {
        Payloads.InkIndex idx = new Payloads.InkIndex(List.of(1, 3, 7), List.of("abc/1", "def/2"));
        assertEquals(idx, PayloadCodecTest.trip(Payloads.InkIndex.STREAM_CODEC, idx));
        Payloads.InkSheetData own = new Payloads.InkSheetData("", "", sheet());
        Payloads.InkSheetData ownBack = PayloadCodecTest.trip(Payloads.InkSheetData.STREAM_CODEC, own);
        assertEquals(own, ownBack);
        assertTrue(ownBack.own());
        Payloads.InkSheetData shared = new Payloads.InkSheetData("k3/3", "Alex", sheet());
        Payloads.InkSheetData sharedBack = PayloadCodecTest.trip(Payloads.InkSheetData.STREAM_CODEC, shared);
        assertEquals(shared, sharedBack);
        assertFalse(sharedBack.own());
        Payloads.InkPrintOpen open = new Payloads.InkPrintOpen(123456789L, "minecraft:overworld", true);
        assertEquals(open, PayloadCodecTest.trip(Payloads.InkPrintOpen.STREAM_CODEC, open));
        Payloads.InkEdit create = Payloads.InkEdit.create("Mine", "minecraft:overworld", 0xCC79A7);
        assertEquals(create, PayloadCodecTest.trip(Payloads.InkEdit.STREAM_CODEC, create));
        Payloads.InkEdit remove = new Payloads.InkEdit(Payloads.InkEdit.REMOVE_ITEM, 4, "", "", 0, true, 12, -99);
        assertEquals(remove, PayloadCodecTest.trip(Payloads.InkEdit.STREAM_CODEC, remove));
        Payloads.InkEdit hide = new Payloads.InkEdit(Payloads.InkEdit.VISIBLE, 4, "", "", 0, false, 0, 0);
        assertFalse(PayloadCodecTest.trip(Payloads.InkEdit.STREAM_CODEC, hide).visible());
        for (InkItem it : sheet().items()) {
            Payloads.InkAdd add = new Payloads.InkAdd(9, it);
            assertEquals(add, PayloadCodecTest.trip(Payloads.InkAdd.STREAM_CODEC, add));
        }
        Payloads.InkPrint print = new Payloads.InkPrint(-5L, 0);
        assertEquals(print, PayloadCodecTest.trip(Payloads.InkPrint.STREAM_CODEC, print));
    }

    @Test
    void aFullStrokeIsSmallOnTheWire() {
        int[] pts = new int[InkLimits.MAX_POINTS * 2];
        for (int i = 0; i < InkLimits.MAX_POINTS; i++) {
            pts[i * 2] = 10_000 + i * 3;
            pts[i * 2 + 1] = -10_000 - i;
        }
        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
        Payloads.InkAdd.STREAM_CODEC.encode(buf, new Payloads.InkAdd(1, InkItem.stroke(0, 1, pts)));
        assertTrue(buf.readableBytes() < 200, "deltas, not full coordinates: " + buf.readableBytes() + " bytes");
    }

    @Test
    void hostileInputIsRefusedOrClamped() {
        // too many points: refused
        FriendlyByteBuf b = new FriendlyByteBuf(Unpooled.buffer());
        b.writeVarInt(1); // sheet
        b.writeByte(InkItem.Kind.STROKE.ordinal());
        b.writeInt(0);
        b.writeByte(1);
        b.writeVarInt(InkLimits.MAX_POINTS + 1);
        assertThrows(RuntimeException.class, () -> Payloads.InkAdd.STREAM_CODEC.decode(b));
        // an unknown kind decodes to an item that is not valid (the server drops it)
        FriendlyByteBuf k = new FriendlyByteBuf(Unpooled.buffer());
        k.writeVarInt(1);
        k.writeByte(99);
        k.writeInt(0);
        k.writeByte(1);
        k.writeVarInt(0);
        assertFalse(Payloads.InkAdd.STREAM_CODEC.decode(k).item().valid());
        // an index longer than the sheet cap is cut by the writer and refused by the reader
        List<Integer> many = new ArrayList<>();
        for (int n = 0; n < InkLimits.MAX_SHEETS + 1; n++) {
            many.add(n + 1);
        }
        assertEquals(InkLimits.MAX_SHEETS, PayloadCodecTest.trip(Payloads.InkIndex.STREAM_CODEC,
                new Payloads.InkIndex(many, List.of())).own().size());
        FriendlyByteBuf i = new FriendlyByteBuf(Unpooled.buffer());
        i.writeVarInt(InkLimits.MAX_SHEETS + 1);
        assertThrows(RuntimeException.class, () -> Payloads.InkIndex.STREAM_CODEC.decode(i));
        // an unknown edit op reads as op 0 (create), which the handler then rate-limits and validates like any other
        FriendlyByteBuf e = new FriendlyByteBuf(Unpooled.buffer());
        Payloads.InkEdit.STREAM_CODEC.encode(e, new Payloads.InkEdit(Payloads.InkEdit.OPS, 1, "", "", 0, true, 0, 0));
        assertEquals(Payloads.InkEdit.CREATE, Payloads.InkEdit.STREAM_CODEC.decode(e).op());
        // a wide width is clamped by the item itself, and coordinates by the world border limit
        InkItem wide = PayloadCodecTest.trip(Payloads.InkAdd.STREAM_CODEC,
                new Payloads.InkAdd(1, InkItem.stroke(0, 200, 0, 0, 1, 1))).item();
        assertEquals(InkLimits.MAX_WIDTH, wide.width());
        InkItem far = InkItem.stroke(0, 1, Integer.MAX_VALUE, Integer.MIN_VALUE, 0, 0);
        assertEquals(InkLimits.clampCoord(Integer.MAX_VALUE), far.points()[0]);
    }

    @Test
    void mapInkIsPolicyBitSeventeen() {
        PolicySnapshot on = PolicySnapshot.of(1, 1 << 17, 10, 8);
        assertTrue(on.mapInk());
        assertEquals(1 << 17, on.flags());
        assertTrue(on.allows(PolicySnapshot.Feature.MAP_INK));
        assertFalse(PolicySnapshot.CLIENT_ONLY.mapInk(), "no server, no ink");
        PolicySnapshot older = new PolicySnapshot(2, true, true, true, true, true, true, true, true, true, 10, false,
                8, true, true, true, true, true, true, true);
        assertFalse(older.mapInk(), "a server without the bit never offers ink");
        assertEquals("gui.neromaps.locked.map_ink", PolicySnapshot.Feature.MAP_INK.lockKey());
        Payloads.Hello h = PayloadCodecTest.trip(Payloads.Hello.STREAM_CODEC, new Payloads.Hello("w", on,
                Payloads.Hello.PROTOCOL));
        assertTrue(h.policy().mapInk());
    }
}
