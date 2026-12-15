package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import java.util.Map;
import net.minecraft.util.TriState;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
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
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

/// 传送带沿箭头输出，滑道向下，机械提升机向上。
public class TransportBlock extends BaseEntityBlock {
    public static final BooleanProperty OCCUPIED = BooleanProperty.create("occupied");
    public static final BooleanProperty UPGRADED = BooleanProperty.create("upgraded");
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

    static int interval(BlockState state) {
        if (state.getBlock() instanceof Lift) return Lift.TRAVEL_TICKS;
        return state.getValueOrElse(UPGRADED, false) ? INTERVAL / 2 : INTERVAL;
    }

    public static Direction output(BlockState state) {
        return state.getBlock() instanceof Lift ? Direction.UP : state.getValueOrElse(FACING, Direction.DOWN);
    }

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
            server.scheduleTick(pos, this, interval(state));
        }
    }

    @Override
    protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        level.scheduleTick(pos, this, interval(state));
        if (level.getBlockEntity(pos) instanceof TransportBlockEntity node) {
            node.advance(level, output(state));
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
            registerDefaultState(defaultBlockState().setValue(SLOPE, Slope.FLAT).setValue(UPGRADED, false));
        }

        @Override
        protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
            super.createBlockStateDefinition(builder);
            builder.add(SLOPE, UPGRADED);
        }

        @Override
        protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                               Player player, InteractionHand hand, BlockHitResult hit) {
            if (!stack.is(ContentRegistry.MOON_DRIVE.get())) {
                return super.useItemOn(stack, state, level, pos, player, hand, hit);
            }
            if (!player.mayBuild() || !level.mayInteract(player, pos)) return InteractionResult.FAIL;
            if (level instanceof ServerLevel server) {
                if (state.getValue(UPGRADED)) {
                    player.sendOverlayMessage(Component.translatable("status.veilmatics.belt.fast"));
                } else if (server.setBlock(pos, state.setValue(UPGRADED, true), UPDATE_CLIENTS | UPDATE_KNOWN_SHAPE)) {
                    stack.consume(1, player);
                    FrontierOrders.installDrive(server);
                    player.sendOverlayMessage(Component.translatable("status.veilmatics.belt.upgraded"));
                }
            }
            return InteractionResult.SUCCESS;
        }
    }

    public static final class Lift extends TransportBlock {
        private static final int MAX_HEIGHT = 4;
        static final int TRAVEL_TICKS = 12;

        private enum Drive { READY, UNPOWERED, OVERSIZE }

        public Lift(Properties properties) {
            super(properties);
        }

        private static Drive drive(ServerLevel server, BlockPos pos) {
            for (int height = 1; height <= MAX_HEIGHT; height++) {
                BlockPos below = pos.below();
                if (!(server.getBlockState(below).getBlock() instanceof Lift)) {
                    for (Direction side : Direction.Plane.HORIZONTAL) {
                        if (MechanicalPressBlock.connected(server, pos, side) == MechanicalPressBlock.Drive.RUNNING) {
                            return Drive.READY;
                        }
                    }
                    return Drive.UNPOWERED;
                }
                pos = below;
            }
            return Drive.OVERSIZE;
        }

        static boolean powered(ServerLevel server, BlockPos pos) {
            return drive(server, pos) == Drive.READY;
        }

        @Override
        protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                               Player player, InteractionHand hand, BlockHitResult hit) {
            if (!stack.isEmpty()) return super.useItemOn(stack, state, level, pos, player, hand, hit);
            if (level instanceof ServerLevel server) {
                String status = switch (drive(server, pos)) {
                    case OVERSIZE -> "oversize";
                    case UNPOWERED -> "unpowered";
                    case READY -> server.getBlockEntity(pos) instanceof TransportBlockEntity node
                            && node.waitingForOutput(server.getGameTime()) ? "blocked" : "ready";
                };
                player.sendOverlayMessage(Component.translatable("status.veilmatics.lift." + status));
            }
            return InteractionResult.SUCCESS;
        }
    }

    @EventBusSubscriber(modid = Veilmatics.MOD_ID)
    public static final class Splitter extends Horizontal {
        private static final String STATUS = "status.veilmatics.splitter.";

        public Splitter(Properties properties) {
            super(properties);
        }

        /// 潜行时副手持物会跳过方块交互。只为主手空着的取样手势打开入口。
        @SubscribeEvent(priority = EventPriority.LOWEST)
        public static void allowSampling(PlayerInteractEvent.RightClickBlock event) {
            if (event.getHand() != InteractionHand.MAIN_HAND || !event.getItemStack().isEmpty()
                    || !event.getUseBlock().isDefault() || event.getUseItem().isFalse()) return;
            var player = event.getEntity();
            if (player.isSecondaryUseActive() && !player.getOffhandItem().isEmpty() && player.mayBuild()
                    && event.getLevel().getBlockState(event.getPos()).getBlock() instanceof Splitter) {
                event.setUseBlock(TriState.TRUE);
            }
        }

        @Override
        protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                               Player player, InteractionHand hand, BlockHitResult hit) {
            if (hand != InteractionHand.MAIN_HAND || !stack.isEmpty()) {
                return super.useItemOn(stack, state, level, pos, player, hand, hit);
            }
            if (level instanceof ServerLevel server && server.getBlockEntity(pos) instanceof TransportBlockEntity node) {
                boolean setting = player.isSecondaryUseActive();
                if (setting) {
                    if (!player.mayBuild() || !server.mayInteract(player, pos)) return InteractionResult.FAIL;
                    node.setFilter(player.getOffhandItem());
                }
                player.sendOverlayMessage(status(node, server.getGameTime(), setting));
            }
            return InteractionResult.SUCCESS;
        }

        private static Component status(TransportBlockEntity node, long now, boolean setting) {
            var sample = node.filterItem();
            if (sample == null) return Component.translatable(STATUS + "round_robin");
            if (sample == Items.AIR) return Component.translatable(STATUS + "invalid");
            String key = "filtered";
            if (!setting && node.waitingForOutput(now)) {
                key = node.cargo().is(sample) ? "wait_front" : "wait_side";
            }
            return Component.translatable(STATUS + key, sample.getDefaultInstance().getHoverName());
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
