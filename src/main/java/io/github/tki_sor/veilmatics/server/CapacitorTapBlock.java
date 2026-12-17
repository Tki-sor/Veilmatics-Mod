package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.simulation.Electrical;
import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import io.github.tki_sor.veilmatics.simulation.PowerWindow;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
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
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

/// A socket bolted to a single bank face, not a new generator. Each socket
/// can pull one physical 4 kJ card per half second. No forwarding through
/// the head and no borrowing the charge in the box behind the head.
public final class CapacitorTapBlock extends Block implements EnergyBuffer.Host, PowerPlant, PowerProbeItem.LocalReadout {
    public static final EnumProperty<Direction> FACING = BlockStateProperties.FACING;
    public static final BooleanProperty LIT = BlockStateProperties.LIT;
    private static final int STEP = Electrical.STORAGE_STEP_J;
    private static final String KEY = "status.veilmatics.capacitor_tap.";
    private static final Direction[] SIDES = Direction.values();
    private static final VoxelShape[] SHAPES = {
            box(2,0,2,14,16,14), box(2,0,2,14,16,14),
            box(2,2,0,14,14,16), box(2,2,0,14,14,16),
            box(0,2,2,16,14,14), box(0,2,2,16,14,14)
    };

    public CapacitorTapBlock(BlockBehaviour.Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(FACING, Direction.NORTH).setValue(LIT, false));
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, LIT);
    }

    @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPES[state.getValue(FACING).get3DDataValue()];
    }

    @Override public BlockState getStateForPlacement(BlockPlaceContext context) {
        return layout(context.getLevel(), context.getClickedPos(), context.getClickedFace());
    }

    public BlockState layout(Level level, BlockPos pos, Direction face) {
        if (mounted(level, pos, face)) return defaultBlockState().setValue(FACING, face);
        for (var side : SIDES) {
            if (side != face && mounted(level, pos, side)) return defaultBlockState().setValue(FACING, side);
        }
        return defaultBlockState().setValue(FACING, face);
    }

    private static boolean mounted(Level level, BlockPos pos, Direction outlet) {
        var base = PowerCableBlock.loaded(level, pos.relative(outlet.getOpposite()));
        return base != null && base.getBlock() instanceof CapacitorBankBlock;
    }

    @Override protected BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
    }

    @Override protected BlockState mirror(BlockState state, Mirror mirror) {
        return state.setValue(FACING, mirror.mirror(state.getValue(FACING)));
    }

    @Override public int ratedW() { return Electrical.CABLE_W; }
    @Override public Direction defaultOutlet(BlockState state) { return state.getValue(FACING); }

    @Override public Lug newBlockEntity(BlockPos pos, BlockState state) { return new Lug(pos, state); }

    /// No ticker or client inventory. Fractions stay on the lug, including
    /// a disconnect or a save between paying for two small motor strokes.
    static final class Lug extends EnergyBuffer {
        private long pulled = -1, paid = -1;
        Lug(BlockPos pos, BlockState state) { super(pos, state); }
        boolean ready(long now) { return pulled < 0 || now < pulled || now - pulled >= PowerWindow.TICKS; }
        @Override protected void loadAdditional(ValueInput input) {
            super.loadAdditional(input);
            pulled = input.getLongOr("tap_draw", -1);
            paid = input.getLongOr("tap_paid", -1);
        }
        @Override protected void saveAdditional(ValueOutput output) {
            super.saveAdditional(output);
            if (pulled >= 0) output.putLong("tap_draw", pulled);
            if (paid >= 0) output.putLong("tap_paid", paid);
        }
    }

    static @Nullable CapacitorBus rack(ServerLevel level, BlockPos pos, BlockState state) {
        var back = pos.relative(state.getValue(FACING).getOpposite());
        var block = PowerCableBlock.loaded(level, back);
        if (block == null || !(block.getBlock() instanceof CapacitorBankBlock)
                || !PowerCableBlock.activePosition(level, back)) return null;
        return CapacitorBus.inspect(level, back);
    }

    @Override public int generate(ServerLevel level, BlockPos pos, BlockState state, Direction output,
                                  int joules, boolean exact, boolean commit) {
        return debit(level, pos, state, joules, exact, commit, null);
    }

    /// A branched preview may encounter a second socket on the same bank.
    /// Reserve by the physical card location, not the visible outlet's id.
    int quote(ServerLevel level, BlockPos pos, BlockState state, Direction output, int request,
              Long2IntOpenHashMap reserved) {
        if (!canServe(level, pos, state, output)) return 0;
        return debit(level, pos, state, request, false, false, reserved);
    }

    private int debit(ServerLevel level, BlockPos pos, BlockState state, int request, boolean exact,
                      boolean commit, @Nullable Long2IntOpenHashMap reserved) {
        if (request <= 0 || request > STEP || !mounted(level, pos, state.getValue(FACING))
                || !(TransportBlockEntity.present(level, pos) instanceof Lug lug) || lug.isRemoved()) return 0;
        long now = level.getGameTime();
        int held = Math.clamp(lug.joules(), 0, STEP - 1);
        int paid = Math.min(request, held);
        if (held < request && lug.ready(now)) {
            var bus = rack(level, pos, state);
            if (bus != null && bus.pickCard(level, reserved)) {
                if (!commit) return request;
                if (!bus.move(level, held - request, false, balance -> {
                    if (lug.isRemoved() || level.getBlockState(pos) != state) return false;
                    lug.pulled = now;
                    lug.store(balance);
                    return true;
                })) return 0;
                paid = request;
            }
        }
        if (exact && paid < request) return 0;
        if (paid > 0 && commit) {
            if (paid <= held) lug.store(held - paid);
            lug.paid = now;
            lug.setChanged();
            if (!state.getValue(LIT) && level.getBlockState(pos) == state)
                level.setBlock(pos, state.setValue(LIT, true), UPDATE_CLIENTS | UPDATE_KNOWN_SHAPE);
            if (!level.getBlockTicks().hasScheduledTick(pos, this)) level.scheduleTick(pos, this, PowerWindow.TICKS);
        }
        return paid;
    }

    @Override protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        if (!state.getValue(LIT)) return;
        if (TransportBlockEntity.present(level, pos) instanceof Lug lug) {
            long age = level.getGameTime() - lug.paid;
            if (age >= 0 && age < PowerWindow.TICKS) {
                level.scheduleTick(pos, this, PowerWindow.TICKS - (int) age);
                return;
            }
        }
        level.setBlock(pos, state.setValue(LIT, false), UPDATE_CLIENTS | UPDATE_KNOWN_SHAPE);
    }

    @Override public Component readStatus(ServerLevel level, BlockPos pos, BlockState state) {
        var bus = rack(level, pos, state);
        if (bus == null) return Component.translatable(KEY + "mount");
        if (level.hasNeighborSignal(pos)) return Component.translatable(KEY + "paused");
        int held = EnergyBuffer.storedJ(level, pos, state);
        if (held == 0 && bus.chargeJ() == 0)
            return Component.translatable(KEY + (bus.partial() ? "unloaded" : bus.hosted() ? "empty" : "inlet"));
        return Component.translatable(KEY + "reserve", EngineeringUnits.power(PowerCircuit.actualW(level, pos)),
                EngineeringUnits.energy(held), EngineeringUnits.energy(bus.chargeJ()));
    }

    @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player,
                                                         BlockHitResult hit) {
        if (!MachineHints.handsEmpty(player)) return InteractionResult.PASS;
        if (level instanceof ServerLevel server) player.sendOverlayMessage(readStatus(server, pos, state));
        return InteractionResult.SUCCESS;
    }
}