package io.github.tki_sor.veilmatics.server;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/** 滑道只向下输出，传送带只沿箭头输出。 */
public class TransportBlock extends BaseEntityBlock {
    public static final BooleanProperty OCCUPIED = BooleanProperty.create("occupied");
    public static final EnumProperty<Direction> FACING = BlockStateProperties.HORIZONTAL_FACING;
    private static final VoxelShape PIPE = Block.box(2, 0, 2, 14, 16, 14);
    private static final VoxelShape TRACK = Block.box(0, 0, 0, 16, 8, 16);
    public static final int INTERVAL = 8;

    public TransportBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(OCCUPIED, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(OCCUPIED);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return state.hasProperty(FACING) ? TRACK : PIPE;
    }

    @Override
    public TransportBlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new TransportBlockEntity(pos, state);
    }

    @Override
    protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState old, boolean moved) {
        if (level instanceof ServerLevel server && old.getBlock() != this) {
            server.scheduleTick(pos, this, INTERVAL);
        }
    }

    @Override
    protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        level.scheduleTick(pos, this, INTERVAL);
        if (level.getBlockEntity(pos) instanceof TransportBlockEntity node) {
            node.advance(level, state.getOptionalValue(FACING).orElse(Direction.DOWN));
        }
    }

    public static final class Belt extends TransportBlock {
        public Belt(Properties properties) {
            super(properties);
            registerDefaultState(defaultBlockState().setValue(FACING, Direction.NORTH));
        }

        @Override
        protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
            super.createBlockStateDefinition(builder);
            builder.add(FACING);
        }

        @Override
        public BlockState getStateForPlacement(BlockPlaceContext context) {
            Direction output = context.getHorizontalDirection();
            if (context.getClickedFace() == Direction.UP) {
                Vec3 hit = context.getClickLocation().subtract(Vec3.atCenterOf(context.getClickedPos()));
                if (Math.max(Math.abs(hit.x), Math.abs(hit.z)) >= 0.25) {
                    output = Math.abs(hit.x) > Math.abs(hit.z)
                            ? (hit.x > 0 ? Direction.EAST : Direction.WEST)
                            : (hit.z > 0 ? Direction.SOUTH : Direction.NORTH);
                }
            }
            return defaultBlockState().setValue(FACING, output);
        }

        @Override
        protected BlockState rotate(BlockState state, Rotation rotation) {
            return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
        }

        @Override
        protected BlockState mirror(BlockState state, Mirror mirror) {
            return rotate(state, mirror.getRotation(state.getValue(FACING)));
        }
    }
}
