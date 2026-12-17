package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.server.MachinePortsMenu.OutletWait;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.redstone.Orientation;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

import static io.github.tki_sor.veilmatics.server.CastingTroughBlock.FACING;

/// A tilting spout on the furnace's first channel. The metal goes either
/// straight into the caster, or into an ingot mould at the side. The furnace
/// owns any remaining ingots until a belt or stockpile takes them.
public final class CastingDiverterBlock extends Block implements PowerProbeItem.LocalReadout {
    public static final BooleanProperty LEFT = BooleanProperty.create("left");
    public static final BooleanProperty POWERED = BlockStateProperties.POWERED;
    private static final VoxelShape SHELL = box(0, 0, 0, 16, 12, 16);
    private static final String KEY = "status.veilmatics.casting_diverter.";

    public CastingDiverterBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(FACING, Direction.NORTH)
                .setValue(LEFT, false).setValue(POWERED, false));
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, LEFT, POWERED);
    }

    @Override protected VoxelShape getShape(BlockState state, BlockGetter world, BlockPos pos, CollisionContext context) {
        return SHELL;
    }

    public static Direction branch(BlockState state) {
        var out = state.getValue(FACING);
        return state.getValue(LEFT) ? out.getCounterClockWise() : out.getClockWise();
    }

    @Override public BlockState getStateForPlacement(BlockPlaceContext context) {
        var side = context.getClickedFace();
        var pos = context.getClickedPos();
        var out = context.getHorizontalDirection();
        var level = context.getLevel();
        if (side.getAxis().isHorizontal()) {
            var base = PowerCableBlock.loaded(level, pos.relative(side.getOpposite()));
            if (base != null && (base.getBlock() instanceof BlastFoundryBlock || base.is(io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.CASTING_TAP.get()))) out = side;
            if (base != null && (base.getBlock() instanceof CastingTroughBlock
                    || base.getBlock() instanceof ContinuousCasterBlock)) out = side.getOpposite();
        }
        return defaultBlockState().setValue(FACING, out).setValue(LEFT, context.isSecondaryUseActive());
    }

    @Override protected BlockState rotate(BlockState state, Rotation turn) {
        return state.setValue(FACING, turn.rotate(state.getValue(FACING)));
    }

    @Override protected BlockState mirror(BlockState state, Mirror mirror) {
        return mirror == Mirror.NONE ? state
                : state.setValue(FACING, mirror.mirror(state.getValue(FACING))).cycle(LEFT);
    }

    @Override protected boolean shouldRedstoneWireConnectTo(BlockState state, BlockGetter level, BlockPos pos,
                                                            @Nullable Direction side) {
        return side != null && side == branch(state).getOpposite();
    }

    /// POWERED is the visible selector position. A transaction samples the
    /// actual signal again, including when the side of a chunk comes back.
    private void align(ServerLevel level, BlockPos pos, BlockState state) {
        if (!level.isAreaLoaded(pos, 2)) {
            level.scheduleTick(pos, this, 20);
            return;
        }
        boolean powered = level.hasNeighborSignal(pos);
        if (state.getValue(POWERED) != powered && level.getBlockState(pos) == state)
            level.setBlock(pos, state.setValue(POWERED, powered), UPDATE_CLIENTS);
    }

    @Override protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState old, boolean moved) {
        if (level instanceof ServerLevel server && !old.is(this)) server.scheduleTick(pos, this, 1);
    }

    @Override protected void neighborChanged(BlockState state, Level level, BlockPos pos, Block block,
                                              @Nullable Orientation orientation, boolean moved) {
        super.neighborChanged(state, level, pos, block, orientation, moved);
        if (level instanceof ServerLevel server) align(server, pos, state);
    }

    @Override protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        align(level, pos, state);
    }

    @Override protected boolean triggerEvent(BlockState state, Level level, BlockPos pos, int type, int data) {
        return CastingTroughBlock.trigger(level, pos, type, data);
    }

    @Override public Component readStatus(ServerLevel level, BlockPos pos, BlockState state) {
        var out = state.getValue(FACING);
        var source = pos.relative(out.getOpposite());
        var furnace = PowerCableBlock.loaded(level, source);
        if (furnace == null || !level.isAreaLoaded(pos, 2))
            return Component.translatable(OutletWait.UNLOADED.label());
        boolean ready=furnace.getBlock() instanceof BlastFoundryBlock?
                MachinePorts.resolve(level,source,furnace).side(MachinePorts.Role.PRODUCT)==out:
                InductionHearth.Mouth.exposed(level,source,out,false)!=null;
        if (!ready)
            return Component.translatable(KEY + "inlet");
        boolean powered = level.hasNeighborSignal(pos);
        if (!powered) {
            var route = CastingTroughBlock.trace(level, pos, out.getOpposite(), null);
            if (route.failure() != null) return Component.translatable(route.failure().label());
            var end = route.end();
            if (MachinePorts.resolve(level, end, level.getBlockState(end)).side(MachinePorts.Role.FEED) != route.inlet())
                return Component.translatable(OutletWait.FACE.label());
        }
        var facing = Component.translatable(KEY + (state.getValue(LEFT) ? "left" : "right"));
        return Component.translatable(KEY + (powered ? "cast" : "auto"), facing);
    }

    @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos,
            Player player, BlockHitResult hit) {
        if (player instanceof ServerPlayer actor && level instanceof ServerLevel server) {
            if (actor.isSecondaryUseActive() && MachineHints.handsEmpty(actor) && actor.mayBuild()
                    && !actor.isSpectator() && actor.isWithinBlockInteractionRange(pos, 0)
                    && server.getBlockState(pos) == state && server.mayInteract(actor, pos)) {
                state = state.cycle(LEFT);
                server.setBlock(pos, state, UPDATE_ALL);
            }
            actor.sendOverlayMessage(readStatus(server, pos, state));
        }
        return InteractionResult.SUCCESS;
    }
}
