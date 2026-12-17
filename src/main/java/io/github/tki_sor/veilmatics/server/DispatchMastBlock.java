package io.github.tki_sor.veilmatics.server;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

import net.minecraft.world.entity.vehicle.minecart.AbstractMinecart;
import net.minecraft.world.level.block.BaseRailBlock;
import net.minecraft.world.level.block.state.properties.RailShape;
import net.minecraft.world.phys.AABB;

/// A station's departure arm. This is a sight check, not a path reservation:
/// a cart entering the section after release still needs proper dispatching.
/// No ticker, chunk tickets or persistent index of carts.
public final class DispatchMastBlock extends Block implements PowerProbeItem.LocalReadout {
    public static final EnumProperty<Direction> FACING = BlockStateProperties.HORIZONTAL_FACING;
    public static final IntegerProperty SPAN = IntegerProperty.create("span", 0, 3);
    public static final IntegerProperty ASPECT = IntegerProperty.create("aspect", 0, 3);
    public static final int IDLE = 0, OCCUPIED = 1, BROKEN = 2, CLEAR = 3;
    private static final String KEY = "status.veilmatics.dispatch_mast.";
    private static final VoxelShape FRAME = box(2, 0, 2, 14, 16, 14);

    public DispatchMastBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(FACING, Direction.NORTH)
                .setValue(SPAN, 2).setValue(ASPECT, IDLE));
    }

    public static int span(BlockState state) {
        return 4 << state.getValue(SPAN);
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, SPAN, ASPECT);
    }

    @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return FRAME;
    }

    @Override public BlockState getStateForPlacement(BlockPlaceContext context) {
        var lower = context.getLevel().getBlockState(context.getClickedPos().below());
        var direction = lower.getBlock() instanceof ShuttleDockBlock ? lower.getValue(ShuttleDockBlock.FACING)
                : context.getHorizontalDirection().getOpposite();
        return defaultBlockState().setValue(FACING, direction);
    }

    @Override protected BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
    }

    @Override protected BlockState mirror(BlockState state, Mirror mirror) {
        return state.setValue(FACING, mirror.mirror(state.getValue(FACING)));
    }

    /// An ascending rail has its raised end in this direction.
    private static boolean up(RailShape shape, Direction d) {
        return switch (shape) {
            case ASCENDING_SOUTH -> d == Direction.SOUTH;
            case ASCENDING_NORTH -> d == Direction.NORTH;
            case ASCENDING_EAST -> d == Direction.EAST;
            case ASCENDING_WEST -> d == Direction.WEST;
            default -> false;
        };
    }

    private static Direction turn(RailShape shape, Direction d) {
        return switch (shape) {
            case NORTH_EAST -> d == Direction.SOUTH ? Direction.EAST : Direction.NORTH;
            case NORTH_WEST -> d == Direction.SOUTH ? Direction.WEST : Direction.NORTH;
            case SOUTH_EAST -> d == Direction.NORTH ? Direction.EAST : Direction.SOUTH;
            case SOUTH_WEST -> d == Direction.NORTH ? Direction.WEST : Direction.SOUTH;
            default -> d;
        };
    }

    private static int inspect(ServerLevel level, BlockPos rail, Direction along, AbstractMinecart own, int length) {
        var here = rail;
        for (int i = 0; i < length; i++) {
            var next = here.relative(along);
            if (!TransportBlockEntity.available(level, next)) return BROKEN;
            var state = level.getBlockState(next);
            // A buffer directly beyond the last checked rail is a legal
            // end of section. A wayside platform is not a buffer.
            if (i > 0 && state.getBlock() instanceof ShuttleDockBlock
                    && state.getValue(ShuttleDockBlock.FACING) == along.getOpposite()) {
                var head = PowerCableBlock.loaded(level, next.above());
                return head == null || head.getBlock() instanceof WaysideLoaderBlock ? BROKEN : CLEAR;
            }
            boolean descend = !BaseRailBlock.isRail(state);
            if (descend) {
                next = next.below();
                if (!TransportBlockEntity.available(level, next)) return BROKEN;
                state = level.getBlockState(next);
            }
            if (!(state.getBlock() instanceof BaseRailBlock track) || !BaseRailBlock.isRail(state)
                    || next.equals(rail)) return BROKEN;
            var shape = state.getValue(track.getShapeProperty());
            if (descend ? !up(shape, along.getOpposite()) : !ShuttleDockEntity.appearsAtGrade(shape, along))
                return BROKEN;
            var roof = next.above();
            var above = PowerCableBlock.loaded(level, roof);
            if (above == null || !above.getCollisionShape(level, roof).isEmpty()) return BROKEN;
            if (!level.getEntitiesOfClass(AbstractMinecart.class, new AABB(next).deflate(.01).expandTowards(0, .9, 0),
                    other -> other != own && other.isAlive()).isEmpty()) return OCCUPIED;
            along = turn(shape, along);
            here = up(shape, along) ? next.above() : next;
        }
        return CLEAR;
    }

    static boolean permits(ServerLevel level, BlockPos head, BlockPos rail, Direction facing, AbstractMinecart own, boolean paid) {
        var state = PowerCableBlock.loaded(level, head);
        if (state == null) return false;
        if (!(state.getBlock() instanceof DispatchMastBlock)) return true;
        int lamp = state.getValue(FACING) != facing ? BROKEN : inspect(level, rail, facing, own, span(state));
        if ((lamp != CLEAR || paid) && lamp != state.getValue(ASPECT))
            level.setBlock(head, state.setValue(ASPECT, lamp), Block.UPDATE_CLIENTS);
        return lamp == CLEAR;
    }

    static void reset(ServerLevel level, BlockPos pos, BlockState state) {
        if (state.getValue(ASPECT) != IDLE)
            level.setBlock(pos, state.setValue(ASPECT, IDLE), Block.UPDATE_CLIENTS);
    }

    @Override public Component readStatus(ServerLevel level, BlockPos pos, BlockState state) {
        if (!(TransportBlockEntity.present(level, pos.below()) instanceof ShuttleDockEntity base))
            return Component.translatable(KEY + "mount");
        if (base.face() != state.getValue(FACING)) return Component.translatable(KEY + "align");
        String aspect = switch (state.getValue(ASPECT)) {
            case OCCUPIED -> "occupied";
            case BROKEN -> "broken";
            case CLEAR -> "clear";
            default -> "idle";
        };
        return Component.translatable(KEY + aspect, span(state));
    }

    @Override
    protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                          Player player, InteractionHand hand, BlockHitResult hit) {
        if (hand != InteractionHand.MAIN_HAND || !stack.isEmpty()) return InteractionResult.PASS;
        if (!TransportBlock.canUseTransport(level, pos, player, true) || !hit.getBlockPos().equals(pos))
            return InteractionResult.FAIL;
        if (level instanceof ServerLevel server) {
            if (!(TransportBlockEntity.present(server, pos.below()) instanceof ShuttleDockEntity base))
                player.sendOverlayMessage(Component.translatable(KEY + "mount"));
            else {
                int next = Math.floorMod(state.getValue(SPAN) + (player.isSecondaryUseActive() ? -1 : 1), 4);
                var changed = state.getValue(FACING) == base.face() ? state.setValue(SPAN, next)
                        : state.setValue(FACING, base.face());
                changed = changed.setValue(ASPECT, IDLE);
                if (level.setBlockAndUpdate(pos, changed)) {
                    player.sendOverlayMessage(readStatus(server, pos, changed));
                }
            }
        }
        return InteractionResult.SUCCESS;
    }
}
