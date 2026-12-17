package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.simulation.Electrical;
import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

import static net.minecraft.world.level.block.PipeBlock.PROPERTY_BY_DIRECTION;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.*;

/// Each glazed card holds one whole release. Fractions stay in the existing
/// accumulator clock. No ticking entity, stand-alone outlet or shared save ID.
public final class CapacitorBankBlock extends Block implements PowerProbeItem.LocalReadout {
    public static final int LIMIT = CapacitorBus.LIMIT;
    public static final IntegerProperty CHARGE = PowerAccumulatorBlock.CHARGE;
    private static final VoxelShape BODY = box(.5, 0, .5, 15.5, 15.5, 15.5);
    private static final String STATUS = "status.veilmatics.capacitor_bank.";

    public CapacitorBankBlock(BlockBehaviour.Properties properties) {
        super(properties);
        var state = defaultBlockState().setValue(CHARGE, 0);
        for (var side : PROPERTY_BY_DIRECTION.values()) state = state.setValue(side, false);
        registerDefaultState(state);
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(CHARGE, UP, DOWN, NORTH, SOUTH, EAST, WEST);
    }

    @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return BODY;
    }

    static boolean joins(@Nullable BlockState neighbor) {
        return neighbor != null && (neighbor.getBlock() instanceof CapacitorBankBlock
                || neighbor.getBlock() instanceof PowerAccumulatorBlock);
    }

    public static BlockState fit(Level level, BlockPos pos, BlockState state) {
        for (var face : PROPERTY_BY_DIRECTION.entrySet()) {
            var adjacent = PowerCableBlock.loaded(level, pos.relative(face.getKey()));
            if (adjacent != null) state = state.setValue(face.getValue(), joins(adjacent));
        }
        return state;
    }

    @Override public BlockState getStateForPlacement(BlockPlaceContext context) {
        return fit(context.getLevel(), context.getClickedPos(), defaultBlockState());
    }

    @Override protected BlockState updateShape(BlockState state, LevelReader level, ScheduledTickAccess ticks, BlockPos pos,
                                                Direction side, BlockPos other, BlockState neighbor, RandomSource random) {
        return state.setValue(PROPERTY_BY_DIRECTION.get(side), joins(neighbor));
    }

    @Override protected BlockState rotate(BlockState state, Rotation rotation) {
        var turned = state;
        for (var side : Direction.Plane.HORIZONTAL)
            turned = turned.setValue(PROPERTY_BY_DIRECTION.get(rotation.rotate(side)),
                    state.getValue(PROPERTY_BY_DIRECTION.get(side)));
        return turned;
    }

    @Override protected BlockState mirror(BlockState state, Mirror mirror) {
        var reflected = state;
        for (var side : Direction.Plane.HORIZONTAL)
            reflected = reflected.setValue(PROPERTY_BY_DIRECTION.get(mirror.mirror(side)),
                    state.getValue(PROPERTY_BY_DIRECTION.get(side)));
        return reflected;
    }

    /// Structure and blueprint installs can skip the neighbour shape pass.
    /// Even a plain placement can replace its initial state while fitting the
    /// new straps. Touch only the six reciprocal faces, never their charge.
    static void seat(Level level, BlockPos pos, boolean present) {
        for (var side : PROPERTY_BY_DIRECTION.keySet()) {
            var other = pos.relative(side);
            var old = PowerCableBlock.loaded(level, other);
            if (old == null || !(old.getBlock() instanceof CapacitorBankBlock)) continue;
            var linked = old.setValue(PROPERTY_BY_DIRECTION.get(side.getOpposite()), present);
            if (old != linked) level.setBlock(other, linked, UPDATE_CLIENTS | UPDATE_KNOWN_SHAPE);
        }
    }

    @Override protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState old, boolean moved) {
        if (!(level instanceof ServerLevel server) || old.is(this)) return;
        var aligned = fit(level, pos, state);
        if (state != aligned) level.setBlock(pos, aligned, UPDATE_CLIENTS | UPDATE_KNOWN_SHAPE);
        seat(server, pos, true);
        CapacitorBus.wake(server, pos);
    }

    @Override protected void affectNeighborsAfterRemoval(BlockState state, ServerLevel level, BlockPos pos, boolean moved) {
        seat(level, pos, joins(level.getBlockState(pos)));
        CapacitorBus.wake(level, pos);
        if (state.getValue(CHARGE) != 0) ComparatorOutput.update(level, pos, this);
    }

    @Override protected boolean hasAnalogOutputSignal(BlockState state) { return true; }

    @Override protected int getAnalogOutputSignal(BlockState state, Level level, BlockPos pos, Direction side) {
        return state.getValue(CHARGE);
    }

    /// Visible whole cards only; a fractional charge stays private to the
    /// server. The client reuses the exact same bounded branch traversal.
    public record Reading(int groups, int joules, boolean connected, boolean partial) {}

    public static Reading readCards(Level level, BlockPos pos) {
        var bank = CapacitorBus.inspect(level, pos);
        return new Reading(bank.size(), bank.chargeJ(), bank.hosted(), bank.partial());
    }

    @Override public Component readStatus(ServerLevel level, BlockPos pos, BlockState state) {
        var bank = CapacitorBus.inspect(level, pos);
        return Component.translatable(STATUS + (bank.hosted() ? "attached" : "detached"),
                EngineeringUnits.energy(state.getValue(CHARGE) * Electrical.STORAGE_STEP_J),
                bank.size(), EngineeringUnits.energy(bank.chargeJ()), EngineeringUnits.energy(bank.capacityJ()));
    }

    @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player,
                                                          BlockHitResult hit) {
        if (!MachineHints.handsEmpty(player)) return InteractionResult.PASS;
        if (level instanceof ServerLevel server) player.sendOverlayMessage(readStatus(server, pos, state));
        return InteractionResult.SUCCESS;
    }
}
