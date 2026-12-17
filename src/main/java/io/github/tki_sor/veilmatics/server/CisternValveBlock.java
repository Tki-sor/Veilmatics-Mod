package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.simulation.EngineeringUnits.volume;

import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.transfer.fluid.FluidUtil;
import net.neoforged.neoforge.transfer.transaction.Transaction;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.redstone.Orientation;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

/// A second service mouth on any free wall of an irregular water bank.
/// The flange is a direction and a seal, not a new tank. Re-resolve the
/// controller for each stroke so splitting or joining the bank fails shut.
public final class CisternValveBlock extends Block implements PowerProbeItem.LocalReadout {
    public static final EnumProperty<Direction> FACING = BlockStateProperties.FACING;
    public static final BooleanProperty OUTLET = BooleanProperty.create("outlet");
    public static final BooleanProperty POWERED = BlockStateProperties.POWERED;
    private static final Map<Direction, VoxelShape> SHAPES = Shapes.rotateAll(Shapes.or(
            box(2, 2, 13, 14, 14, 16), box(3, 3, 5, 13, 13, 13), box(5, 5, 0, 11, 11, 5)));

    public CisternValveBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(FACING, Direction.NORTH)
                .setValue(OUTLET, false).setValue(POWERED, false));
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, OUTLET, POWERED);
    }
    @Override protected VoxelShape getShape(BlockState state, BlockGetter world, BlockPos pos, CollisionContext ctx) {
        return SHAPES.get(state.getValue(FACING));
    }
    @Override protected BlockState rotate(BlockState state, Rotation turn) {
        return state.setValue(FACING, turn.rotate(state.getValue(FACING)));
    }
    @Override protected BlockState mirror(BlockState state, Mirror mirror) {
        return state.setValue(FACING, mirror.mirror(state.getValue(FACING)));
    }

    public static boolean wall(@Nullable BlockState state) {
        return state != null && (state.getBlock() instanceof CisternBlock || state.getBlock() instanceof SurgeTankBlock);
    }

    @Override public @Nullable BlockState getStateForPlacement(BlockPlaceContext ctx) {
        var level = ctx.getLevel();
        var pos = ctx.getClickedPos();
        var out = ctx.getClickedFace();
        if (!wall(PowerCableBlock.loaded(level, pos.relative(out.getOpposite())))) {
            out = out.getOpposite();
            if (!wall(PowerCableBlock.loaded(level, pos.relative(out.getOpposite())))) return null;
        }
        return defaultBlockState().setValue(FACING, out).setValue(POWERED,
                level.isAreaLoaded(pos, 1) && level.hasNeighborSignal(pos));
    }

    @Override protected BlockState updateShape(BlockState state, LevelReader world, ScheduledTickAccess ticks,
            BlockPos pos, Direction side, BlockPos other, BlockState neighbor, RandomSource random) {
        return side == state.getValue(FACING).getOpposite() && !wall(neighbor)
                && (!(world instanceof Level level) || PowerCableBlock.loaded(level, other) != null)
                ? Blocks.AIR.defaultBlockState() : state;
    }

    @Override protected void neighborChanged(BlockState state, Level level, BlockPos pos, Block changed,
                                             @Nullable Orientation orientation, boolean moved) {
        if (level instanceof ServerLevel server && server.isAreaLoaded(pos, 1)) {
            boolean closed = server.hasNeighborSignal(pos);
            if (closed != state.getValue(POWERED)) server.setBlock(pos, state.setValue(POWERED, closed), UPDATE_CLIENTS);
        }
    }

    @Override protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        neighborChanged(state, level, pos, this, null, false);
    }

    private static @Nullable BlockPos owner(ServerLevel level, BlockPos pos, Direction face) {
        var wall = pos.relative(face.getOpposite());
        if (!PowerCableBlock.activePosition(level, wall)) return null;
        var backing = PowerCableBlock.loaded(level, wall);
        if (!wall(backing)) return null;
        var bank = CisternBlock.BANK.read(level, wall);
        return (bank.active() || bank.status() == PlantShape.Status.EMPTY)
                && bank.owner() != null && PowerCableBlock.activePosition(level, bank.owner())
                ? bank.owner() : null;
    }

    static @Nullable BlockPos service(ServerLevel level, BlockPos pos, Direction face, boolean draw) {
        if (!PowerCableBlock.activePosition(level, pos)) return null;
        var state = PowerCableBlock.loaded(level, pos);
        if (state == null || !(state.getBlock() instanceof CisternValveBlock)
                || state.getValue(FACING) != face || state.getValue(OUTLET) != draw
                || state.getValue(POWERED) || !level.isAreaLoaded(pos, 1)) return null;
        return owner(level, pos, face);
    }

    @Override protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                                    Player player, InteractionHand hand, BlockHitResult hit) {
        if (!ProcessBuffer.bucket(stack)) return stack.isEmpty() ? InteractionResult.TRY_WITH_EMPTY_HAND : InteractionResult.PASS;
        if (!(level instanceof ServerLevel server)) return InteractionResult.SUCCESS;
        var face = state.getValue(FACING);
        var root = owner(server, pos, face);
        if (!(player instanceof ServerPlayer actor) || !MachinePorts.permitted(actor, server, pos)
                || root == null || !server.mayInteract(actor, root)
                || !stack.isComponentsPatchEmpty() || Transaction.getLifecycle() != Transaction.Lifecycle.NONE)
            return InteractionResult.FAIL;
        if (!FluidUtil.interactWithFluidHandler(actor, hand, pos, new PipeTap(server, pos, face), null))
            actor.sendOverlayMessage(readStatus(server, pos, state));
        return InteractionResult.SUCCESS;
    }

    @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos,
                                                         Player player, BlockHitResult hit) {
        if (!MachineHints.handsEmpty(player)) return InteractionResult.PASS;
        if (player instanceof ServerPlayer actor && level instanceof ServerLevel server) {
            if (!MachinePorts.permitted(actor, server, pos) || server.getBlockState(pos) != state)
                return InteractionResult.FAIL;
            var changed = state.cycle(OUTLET);
            if (!server.setBlock(pos, changed, UPDATE_ALL)) return InteractionResult.FAIL;
            actor.sendOverlayMessage(readStatus(server, pos, changed));
        }
        return InteractionResult.SUCCESS;
    }

    @Override public Component readStatus(ServerLevel level, BlockPos pos, BlockState state) {
        String key = "status.veilmatics.cistern_valve.";
        var root = owner(level, pos, state.getValue(FACING));
        if (root == null) return Component.translatable(key + "mount");
        if (state.getValue(POWERED)) return Component.translatable(key + "closed");
        var buffer = ProcessBuffer.get(level, root, false);
        int stored = buffer == null ? 0 : buffer.stock(level);
        if (!state.getValue(OUTLET)) return Component.translatable(key + "fill", volume(stored));
        int available = SurgeTankBlock.paused(level, root) ? 0 : ProcessBuffer.valve(level, root).available(stored);
        return Component.translatable(key + "draw", volume(available), volume(stored));
    }
}
