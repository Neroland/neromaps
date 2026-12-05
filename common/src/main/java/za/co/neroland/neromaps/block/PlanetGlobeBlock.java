package za.co.neroland.neromaps.block;

import com.mojang.serialization.MapCodec;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

import org.jetbrains.annotations.Nullable;

import za.co.neroland.nerolandcore.registry.BlockCodecs;

import za.co.neroland.neromaps.network.ClientSink;
import za.co.neroland.neromaps.survival.GlobeService;

/**
 * The Planet Globe: a desk globe of a dimension, drawn by {@code PlanetGlobeRenderer} from each viewer's own tile
 * feed under the same fog rules as a Wall Map. Use turns it to the next dimension the user has explored (checked on
 * the server); sneak-use opens the world map on the dimension it shows, when the viewer may see that map. The block
 * entity stores only the dimension id.
 */
public class PlanetGlobeBlock extends Block implements EntityBlock {

    public static final MapCodec<PlanetGlobeBlock> CODEC = BlockCodecs.simple(PlanetGlobeBlock::new);

    private static final VoxelShape SHAPE = Shapes.or(Block.box(4, 0, 4, 12, 2, 12), Block.box(7, 2, 7, 9, 5, 9),
            Block.box(3, 5, 3, 13, 15, 13));

    public PlanetGlobeBlock(Properties properties) {
        super(properties);
    }

    // No @Override: codec() is abstract up to 26.2 and no longer declared on the supertype in 26.3.
    protected MapCodec<PlanetGlobeBlock> codec() {
        return CODEC;
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPE;
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player,
            BlockHitResult hit) {
        if (!(level.getBlockEntity(pos) instanceof PlanetGlobeBlockEntity be)) {
            return InteractionResult.PASS;
        }
        if (player.isShiftKeyDown()) {
            if (level.isClientSide()) {
                ClientSink.Holder.get().openWorldMap(be.shownDimension());
            }
            return InteractionResult.SUCCESS;
        }
        if (!level.isClientSide() && player instanceof ServerPlayer sp) {
            GlobeService.cycle(sp, pos, be);
        }
        return InteractionResult.SUCCESS;
    }

    @Override
    public @Nullable BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new PlanetGlobeBlockEntity(pos, state);
    }
}
