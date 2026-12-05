package za.co.neroland.neromaps.fog;

import org.jetbrains.annotations.Nullable;

import za.co.neroland.neromaps.atlas.PooledCoverage;

/**
 * What a Wall Map with pooled charts may draw for one viewer: the viewer's own visibility (own explored map, live
 * shares, the public-map policy) <b>or</b> the wall's pooled coverage. Nothing else. The pool counts only while the
 * {@code charts} policy is on and only for the dimension the wall shows; it never changes the viewer's explored map,
 * and it reaches only answers to that wall's own tile requests, so the minimap and the world map never see it.
 * Pure; unit-tested.
 */
public final class WallMask {

    private WallMask() {
    }

    /** The view a wall's tile answers are masked with. */
    public static Visibility forWall(Visibility own, @Nullable PooledCoverage pool, boolean chartsAllowed) {
        if (!chartsAllowed || pool == null || own.everything() || !pool.appliesTo(own.dimension())) {
            return own;
        }
        return own.plus(pool.view());
    }
}
