package io.github.tki_sor.veilmatics.server;

import java.util.Map;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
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
    public enum Slope implements StringRepresentable {
        FLAT, UP, DOWN;

        @Override
        public String getSerializedName() {
            return name().toLowerCase(java.util.Locale.ROOT);
        }
    }

    public static final EnumProperty<Slope> SLOPE = EnumProperty.create("slope", Slope.class);
    private static final Map<Direction, VoxelShape> RAMPS = ramps();

    private static Map<Direction, VoxelShape> ramps() {
        VoxelShape north = Shapes.empty();
        for (int z = 0; z < 16; z += 2) {
            north = Shapes.or(north, Block.box(0, 14 - z, z, 16, 24 - z, z + 2));
        }
        return Shapes.rotateHorizontal(north);
    }

    // 将支撑面展开到 X/Z 平面，主轴选方向，顺时针一侧上坡，逆时针一侧下坡。
    public static Vec3 placementOffset(Direction clickedFace, Direction facing, Slope slope) {
        double side = switch (slope) {
            case FLAT -> 0;
            case UP -> 0.1875;
            case DOWN -> -0.1875;
        };
        double x = facing.getStepX() * 0.375 - facing.getStepZ() * side;
        double z = facing.getStepZ() * 0.375 + facing.getStepX() * side;
        return switch (clickedFace.getAxis()) {
            case X -> new Vec3(0, x / 2, z);
            case Y -> new Vec3(x, 0, z);
            case Z -> new Vec3(x, z / 2, 0);
        };
    }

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
        Slope slope = state.getOptionalValue(SLOPE).orElse(Slope.FLAT);
        if (slope != Slope.FLAT) {
            Direction facing = state.getValue(FACING);
            return RAMPS.get(slope == Slope.UP ? facing : facing.getOpposite());
        }
        return state.hasProperty(FACING) ? TRACK : PIPE;
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        BlockPos pos = context.getClickedPos();
        Level level = context.getLevel();
        if (level.getBlockState(pos.below()).getValueOrElse(SLOPE, Slope.FLAT) != Slope.FLAT) {
            return null;
        }
        BlockState state = previewPlacement(context);
        if (state.getValueOrElse(SLOPE, Slope.FLAT) != Slope.FLAT && !level.isEmptyBlock(pos.above())) {
            return null;
        }
        return state;
    }

    public BlockState previewPlacement(BlockPlaceContext context) {
        return defaultBlockState();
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

    /** 只允许从现有坡带的高端侧面续建上层，仍由 BlockItem 完成碰撞检查与扣料。 */
    public static final class BeltItem extends BlockItem {
        public BeltItem(Block block, Properties properties) {
            super(block, properties);
        }

        @Override
        public BlockPlaceContext updatePlacementContext(BlockPlaceContext context) {
            Direction face = context.getClickedFace();
            BlockPos lower = context.getClickedPos();
            Vec3 hit = context.getClickLocation();
            if (face.getAxis() == Direction.Axis.Y || context.replacingClickedOnBlock() || hit.y <= lower.getY() + 1) {
                return context;
            }
            Level level = context.getLevel();
            BlockPos support = lower.relative(face.getOpposite());
            BlockState state = level.getBlockState(support);
            Slope slope = state.getOptionalValue(SLOPE).orElse(Slope.FLAT);
            if (slope == Slope.FLAT) {
                return context;
            }
            Direction facing = state.getValue(FACING);
            Direction high = slope == Slope.UP ? facing : facing.getOpposite();
            Vec3 delta = hit.subtract(Vec3.atCenterOf(support));
            BlockPos target = lower.above();
            var player = context.getPlayer();
            if (high != face || Math.abs(delta.x * face.getStepX() + delta.z * face.getStepZ() - 0.5) > 0.001
                    || Math.max(Math.abs(delta.x), Math.abs(delta.z)) > 0.501 || delta.y > 1
                    || !level.isEmptyBlock(lower) || !level.isEmptyBlock(support.above()) || !level.isInWorldBounds(target)
                    || !level.getWorldBorder().isWithinBounds(target) || !level.isLoaded(target)
                    || player == null || !player.isWithinBlockInteractionRange(target, 0.0)
                    || !level.mayInteract(player, target) || !player.mayUseItemAt(target, face, context.getItemInHand())
                    || (level instanceof ServerLevel server && player instanceof net.minecraft.server.level.ServerPlayer sp
                        && server.getServer().isUnderSpawnProtection(server, target, sp))) {
                return null;
            }
            // 方块射线只遍历经过的格子，高端伸出了支撑格，额外检查实际坡面。
            Vec3 eye = player.getEyePosition();
            if (eye.distanceTo(hit) > player.blockInteractionRange()) {
                return null;
            }
            Vec3 end = hit.add(hit.subtract(eye).scale(0.001));
            var ray = level.clip(new ClipContext(eye, end, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, player));
            var edge = state.getShape(level, support, CollisionContext.of(player)).clip(eye, end, support);
            if ((ray.getType() != HitResult.Type.MISS && !ray.getBlockPos().equals(support))
                    || edge == null || edge.isInside() || edge.getDirection() != face
                    || edge.getLocation().distanceTo(hit) > 0.001) {
                return null;
            }
            BlockPlaceContext raised = new BlockPlaceContext(player, context.getHand(), context.getItemInHand(),
                    new BlockHitResult(hit, face, target, false));
            return raised.replacingClickedOnBlock() ? raised : null;
        }
    }

    public static final class Belt extends Horizontal {
        public Belt(Properties properties) {
            super(properties);
            registerDefaultState(defaultBlockState().setValue(SLOPE, Slope.FLAT));
        }

        @Override
        protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
            super.createBlockStateDefinition(builder);
            builder.add(SLOPE);
        }
    }

    public static final class Splitter extends Horizontal {
        public Splitter(Properties properties) {
            super(properties);
        }
    }

    public abstract static class Horizontal extends TransportBlock {
        protected Horizontal(Properties properties) {
            super(properties);
            registerDefaultState(defaultBlockState().setValue(FACING, Direction.NORTH));
        }

        @Override
        protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
            super.createBlockStateDefinition(builder);
            builder.add(FACING);
        }

        @Override
        public BlockState previewPlacement(BlockPlaceContext context) {
            Direction output = context.getHorizontalDirection();
            Direction face = context.getClickedFace();
            Vec3 hit = context.getClickLocation().subtract(Vec3.atCenterOf(context.getClickedPos()));
            double x = face.getAxis() == Direction.Axis.X ? (hit.y + 0.25) * 2 : hit.x;
            double z = face.getAxis() == Direction.Axis.Z ? (hit.y + 0.25) * 2 : hit.z;
            double major = Math.max(Math.abs(x), Math.abs(z));
            double minor = Math.min(Math.abs(x), Math.abs(z));
            // 侧面普通手放沿玩家朝向，规划器可用精确偏移在任意支撑面上指定朝向。
            boolean planned = Math.abs(major - 0.375) < 0.001
                    && (minor < 0.001 || Math.abs(minor - 0.1875) < 0.001);
            Slope slope = Slope.FLAT;
            if (planned || (face == Direction.UP && major >= 0.25)) {
                output = Math.abs(x) > Math.abs(z)
                        ? (x > 0 ? Direction.EAST : Direction.WEST)
                        : (z > 0 ? Direction.SOUTH : Direction.NORTH);
                if (minor >= 0.15625 && (planned || context.isSecondaryUseActive())) {
                    slope = output.getStepX() * z - output.getStepZ() * x > 0 ? Slope.UP : Slope.DOWN;
                }
            }
            BlockState state = defaultBlockState().setValue(FACING, output);
            if (!state.hasProperty(SLOPE)) {
                return state;
            }
            return state.setValue(SLOPE, slope);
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
