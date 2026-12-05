package za.co.neroland.neromaps.fog;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.UUID;

import org.junit.jupiter.api.Test;

import za.co.neroland.neromaps.atlas.PooledCoverage;
import za.co.neroland.neromaps.item.ChartData;
import za.co.neroland.neromaps.store.MapPlayerState;

/** The wall mask rule: a viewer sees on a wall their own visibility OR the wall's pool, and nothing else. */
class WallMaskTest {

    static final UUID A = UUID.fromString("00000000-0000-0000-0000-00000000000a");
    static final UUID B = UUID.fromString("00000000-0000-0000-0000-00000000000b");
    static final String OW = "minecraft:overworld";
    static final String NE = "minecraft:the_nether";

    static PooledCoverage pool(String dim, int chunkX, int chunkZ) {
        long[] c = new long[ChartData.WORDS];
        c[0] = 1L;
        return PooledCoverage.EMPTY.merge(ChartData.of(dim, chunkX, chunkZ, c, null), dim, -1000, -1000, 1000, 1000)
                .pool();
    }

    @Test
    void ownVisibilityOrThePool() {
        MapPlayerState s = new MapPlayerState();
        s.markExplored(A, OW, 0, 0, 4096);
        s.markExplored(B, OW, 50, 50, 4096);
        Visibility own = Visibility.of(s, A, OW, false);
        Visibility wall = WallMask.forWall(own, pool(OW, 20, 20), true);
        assertTrue(wall.chunk(0, 0), "own ground still shows");
        assertTrue(wall.chunk(20, 20), "pooled ground shows to anyone");
        assertFalse(wall.chunk(50, 50), "another player's unpooled ground stays hidden");
        assertFalse(wall.chunk(21, 20));
        assertFalse(own.chunk(20, 20), "the viewer's own visibility is unchanged");
    }

    @Test
    void aViewerWithNothingExploredSeesOnlyThePool() {
        Visibility own = Visibility.of(new MapPlayerState(), B, OW, false);
        Visibility wall = WallMask.forWall(own, pool(OW, 3, 4), true);
        assertTrue(wall.chunk(3, 4));
        assertFalse(wall.chunk(0, 0));
    }

    @Test
    void thePoolCountsOnlyWithChartsOnAndInItsOwnDimension() {
        Visibility own = Visibility.of(new MapPlayerState(), A, OW, false);
        assertSame(own, WallMask.forWall(own, pool(OW, 1, 1), false), "charts policy off");
        assertSame(own, WallMask.forWall(own, pool(NE, 1, 1), true), "a pool of another dimension");
        assertSame(own, WallMask.forWall(own, null, true));
        assertSame(own, WallMask.forWall(own, PooledCoverage.EMPTY, true));
    }

    @Test
    void thePublicMapAlreadyShowsEverything() {
        Visibility own = Visibility.of(new MapPlayerState(), A, OW, true);
        assertSame(own, WallMask.forWall(own, pool(OW, 1, 1), true));
        assertTrue(own.chunk(9999, 9999));
    }
}
