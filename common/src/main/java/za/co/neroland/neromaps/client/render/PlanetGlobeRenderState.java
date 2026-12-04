package za.co.neroland.neromaps.client.render;

import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.resources.Identifier;

import org.jetbrains.annotations.Nullable;

/** What a Planet Globe draws this frame: its skin texture, its spin and whether the halo shows. */
public class PlanetGlobeRenderState extends BlockEntityRenderState {

    public @Nullable Identifier skin;
    public float spin;
    public boolean halo;
    public float haloPulse;
}
