package za.co.neroland.neromaps.block;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

import org.jetbrains.annotations.Nullable;

import za.co.neroland.neromaps.registry.ModBlockEntities;

/**
 * A Planet Globe. Stores one thing: the dimension id it shows, empty for the dimension it stands in. Never an owner,
 * never who turned it. What the globe draws is each viewer's own tile feed, inside that viewer's fog of war.
 */
public class PlanetGlobeBlockEntity extends BlockEntity {

    /** The longest dimension id kept (a resource location; longer is not one this server has). */
    public static final int MAX_DIMENSION = 256;

    private String dimension = "";

    public PlanetGlobeBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.PLANET_GLOBE.get(), pos, state);
    }

    /** The stored choice: empty for the dimension the globe stands in. */
    public String storedDimension() {
        return dimension;
    }

    /** The dimension the globe shows. */
    public String shownDimension() {
        if (!dimension.isEmpty() || level == null) {
            return dimension;
        }
        return level.dimension().identifier().toString();
    }

    /** Server side: shows {@code shown}, stored as empty when it is the dimension the globe stands in. */
    public void show(String shown, String standsIn) {
        String next = za.co.neroland.neromaps.survival.GlobeRules.stored(shown, standsIn);
        if (next.equals(dimension)) {
            return;
        }
        dimension = next;
        setChanged();
        if (level != null) {
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
        }
    }

    private static String clean(String raw) {
        return raw.length() > MAX_DIMENSION ? "" : raw;
    }

    //? if >=1.21.6 {
    @Override
    protected void saveAdditional(ValueOutput output) {
        super.saveAdditional(output);
    //?} else {
    /*@Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        ValueOutput output = ValueOutput.of(tag, registries);
    *///?}
        if (!dimension.isEmpty()) {
            output.putString("dim", dimension);
        }
    }

    //? if >=1.21.6 {
    @Override
    protected void loadAdditional(ValueInput input) {
        super.loadAdditional(input);
    //?} else {
    /*@Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        ValueInput input = ValueInput.of(tag, registries);
    *///?}
        dimension = clean(input.getStringOr("dim", ""));
    }

    @Override
    //? if >=26.4 {
    public CompoundTag getUpdateTag(net.minecraft.core.HolderGetter.Provider registries) {
    //?} else {
    /*public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
    *///?}
        CompoundTag tag = new CompoundTag();
        tag.putString("dim", dimension);
        return tag;
    }

    @Override
    public @Nullable Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }
}
