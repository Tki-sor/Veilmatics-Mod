package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.server.MachinePorts.Role;
import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import io.github.tki_sor.veilmatics.simulation.HeadDrop;
import io.github.tki_sor.veilmatics.simulation.StrokeRotor;
import net.minecraft.core.HolderGetter;
import org.jspecify.annotations.Nullable;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import java.util.Locale;
import java.util.Map;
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
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/// In-line recovery of pressure already present in a raised water column.
/// The reservoir bolts directly to the inlet. A receiving reservoir is
/// never legal, even on another branch of the delivery line.
public final class HeadRunnerBlock extends Block implements EnergyBuffer.Host, PowerPlant, PowerProbeItem.LocalReadout {
    public static final EnumProperty<Direction> FACING = BlockStateProperties.HORIZONTAL_FACING;
    private static final Map<Direction,VoxelShape> SHAPE = Shapes.rotateHorizontal(Shapes.or(
            box(1,0,1,15,2,15), box(1,2,2,15,14,14), box(5,14,5,11,16,11),
            box(5,3,0,11,11,2), box(14,5,5,16,11,11)));

    public HeadRunnerBlock(Properties properties) {
        super(properties.noOcclusion());
        registerDefaultState(defaultBlockState().setValue(FACING, Direction.NORTH));
    }

    @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPE.get(state.getValue(FACING));
    }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> builder) {
        builder.add(FACING);
    }
    @Override public BlockState getStateForPlacement(BlockPlaceContext context) {
        return defaultBlockState().setValue(FACING, context.getHorizontalDirection().getOpposite());
    }
    @Override protected BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
    }
    @Override protected BlockState mirror(BlockState state, Mirror mirror) {
        return rotate(state, mirror.getRotation(state.getValue(FACING)));
    }

    @Override public Spindle newBlockEntity(BlockPos pos, BlockState state) { return new Spindle(pos, state); }
    @Override public int ratedW() { return HeadDrop.RATED_W; }

    @Override public int generate(ServerLevel level, BlockPos pos, BlockState state, Direction output,
                                  int joules, boolean exact, boolean commit) {
        if (!(TransportBlockEntity.present(level, pos) instanceof Spindle spindle)) return 0;
        int amount = Math.min(joules, spindle.joules());
        if (amount <= 0 || exact && amount != joules) return 0;
        if (commit) spindle.store(spindle.joules() - amount);
        return amount;
    }

    static void reseat(ServerLevel level, BlockPos pos, BlockState state) {
        // Publish the three pins even when no water or energy is moving.
        // This is a visual re-seat, not a paid stroke or a simulation tick.
        level.sendBlockUpdated(pos, state, state, Block.UPDATE_CLIENTS);
    }

    @Override protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState old, boolean moved) {
        if (level instanceof ServerLevel server && !old.is(this))
            server.scheduleTick(pos, this, HeadDrop.TICKS);
    }

    @Override protected void affectNeighborsAfterRemoval(BlockState state, ServerLevel level, BlockPos pos, boolean moved) {
        MachinePorts.removed(level, pos);
    }

    public enum Stage {
        IDLE, HOLD, SEAT, LOCKED, EMPTY, CREST, OUTLET, LOOP, RANGE, FULL, FLOW, SPILL;
        private final String key = "status.veilmatics.head_runner." + name().toLowerCase(Locale.ROOT);
        public Component label() { return Component.translatable(key); }
        private static final Stage[] LIST = values();
        public static Stage decode(int id) { return id >= 0 && id < LIST.length ? LIST[id] : IDLE; }
    }

    @Override protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        boolean active = false;
        if (TransportBlockEntity.present(level, pos) instanceof Spindle spindle) {
            var stage = transfer(level, pos, state, spindle);
            active = stage == Stage.FLOW || stage == Stage.SPILL;
            if (!active) spindle.idle(stage);
        }
        if (level.getBlockState(pos).is(this))
            level.scheduleTick(pos, this, active ? HeadDrop.TICKS : 2 * HeadDrop.TICKS);
    }

    private Stage transfer(ServerLevel level, BlockPos pos, BlockState state, Spindle spindle) {
        spindle.sourceMb = -1;
        spindle.reserveMb = 0;
        spindle.delta16 = 8;
        spindle.steps = 0;
        if (!PowerDispatch.terminalOpen(level, pos)) return Stage.HOLD;
        var ports = MachinePorts.resolve(level, pos, state);
        Direction feed = ports.side(Role.WATER), spout = ports.side(Role.PRODUCT);
        if (feed == spout) return Stage.LOOP;
        var lift = FluidLine.gravity(level,pos.relative(feed),feed.getOpposite());
        if (lift == null) return Stage.SEAT;
        if (lift.closed()) return Stage.HOLD;
        var seat = lift.seat();
        var supply = lift.line();
        var tank = ProcessBuffer.get(level, seat, false);
        if (tank == null) return Stage.EMPTY;
        spindle.sourceMb = tank.stock(level);
        spindle.reserveMb = ProcessBuffer.valve(level, seat).floorMb();
        if (supply.available() == 0) return supply.hasReserveWater() ? Stage.LOCKED : Stage.EMPTY;
        var delivery = FluidLine.fromPump(level, pos.relative(spout), spout.getOpposite());
        if (delivery.exhausted()) return Stage.RANGE;
        if (delivery.hasReserve()) return Stage.LOOP;
        if (delivery.machines() == 0) return Stage.OUTLET;
        int delta16 = 16 * seat.getY() - delivery.crest16(pos);
        int stock = spindle.sourceMb;
        spindle.delta16 = delta16;
        spindle.steps = HeadDrop.steps(stock, delta16);
        if (delivery.room() == 0) return Stage.FULL;
        var budget = HeadDrop.pass(stock, supply.available(), delivery.room(), delta16);
        if (budget.movedMb() == 0) return Stage.CREST;
        int delivered = supply.passTo(delivery, budget.movedMb());
        if (delivered == 0) return Stage.IDLE;
        // Charge only the final root commit. Neither sampling nor a rolled
        // back split creates work. The nozzle stays open even at full charge.
        if (delivered < budget.movedMb()) budget = HeadDrop.pass(stock, delivered, delivered, delta16);
        spindle.sourceMb -= delivered;
        return spindle.record(budget, level.getGameTime());
    }

    @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos,
                                                         Player player, BlockHitResult hit) {
        if (!MachineHints.handsEmpty(player)) return InteractionResult.PASS;
        if (player instanceof ServerPlayer worker) MachinePortsMenu.open(worker, pos);
        return InteractionResult.SUCCESS;
    }

    @Override public Component readStatus(ServerLevel level, BlockPos pos, BlockState state) {
        return TransportBlockEntity.present(level, pos) instanceof Spindle spindle
                ? spindle.reading(level.getGameTime()) : Stage.IDLE.label();
    }

    /// Mechanical meter, not a fluid tank. Only the work and the fractional
    /// sixteenths of a joule persist. Animation is leased by a paid stroke.
    public static final class Spindle extends EnergyBuffer {
        private Stage stage = Stage.IDLE;
        // Sample only the already authorised inlet and completed outlet sweep.
        // The open menu reuses this receipt instead of rebuilding the graph.
        int sourceMb = -1, reserveMb, delta16 = 8;
        private int rest, rim, last, steps, earned;
        private int clientPins = -1;

        public int pins() {
            if (level instanceof ServerLevel server) {
                var ports = MachinePorts.resolve(server, worldPosition, getBlockState());
                return ports.side(Role.WATER).get3DDataValue()
                        | ports.side(Role.PRODUCT).get3DDataValue() << 3
                        | ports.side(Role.POWER_OUT).get3DDataValue() << 6;
            }
            if (clientPins >= 0) return clientPins;
            var facing = getBlockState().getValue(FACING);
            return Direction.UP.get3DDataValue() | facing.getClockWise().get3DDataValue() << 3
                    | facing.get3DDataValue() << 6;
        }
        private long start;

        private Spindle(BlockPos pos, BlockState state) { super(pos, state); }

        private void sync() {
            if (level instanceof ServerLevel server && !isRemoved()) {
                var state = getBlockState();
                server.sendBlockUpdated(worldPosition, state, state, Block.UPDATE_CLIENTS);
            }
        }

        private Stage record(HeadDrop.Stroke bill, long now) {
            int stored = bill.store(joules(), rest);
            int captured = stored - joules() * HeadDrop.MAX_STEPS - rest;
            stage = captured < bill.sixteenths() ? Stage.SPILL : Stage.FLOW;
            rest = stored % HeadDrop.MAX_STEPS;
            earned = captured;
            super.store(stored / HeadDrop.MAX_STEPS);
            start = now;
            steps = bill.steps();
            last = bill.movedMb();
            rim = (rim + last) % 1000;
            setChanged();
            sync();
            return stage;
        }

        private void idle(Stage reason) {
            if (stage == reason && last == 0) return;
            stage = reason;
            last = earned = 0;
            sync();
        }

        @Override protected void store(int amountJ) {
            int previous = notches();
            super.store(Math.min(HeadDrop.CAPACITY_J, amountJ));
            if (previous != notches()) sync();
        }

        public int notches() { return Math.ceilDiv(joules() * 8, HeadDrop.CAPACITY_J); }
        public Stage stage() { return stage; }
        public int lastMb(long now) { return now < start + HeadDrop.TICKS && now >= start ? last : 0; }
        private @Nullable StrokeRotor rotor;
        public float turns(long now, float partial) {
            if (rotor == null) {
                if (last == 0) return rim / 1000f;
                rotor = new StrokeRotor();
            }
            return rotor.turns(rim, last, 1000, HeadDrop.TICKS, start, now, partial);
        }
        public int stepCount() { return steps; }
        public int earnedUnits() { return earned; }

        private Component reading(long now) {
            return Component.translatable("status.veilmatics.head_runner.read",
                    stage.label(), EngineeringUnits.number(steps * .25), EngineeringUnits.flow(2 * lastMb(now)),
                    EngineeringUnits.power(lastMb(now) == 0 ? 0 : earned / 8.0), EngineeringUnits.energy(joules()));
        }

        @Override protected void saveAdditional(ValueOutput output) {
            super.saveAdditional(output);
            if (rest > 0) output.putInt("head_remainder", rest);
        }

        @Override protected void loadAdditional(ValueInput input) {
            super.loadAdditional(input);
            if (joules() > HeadDrop.CAPACITY_J) super.store(HeadDrop.CAPACITY_J);
            rest = joules() == HeadDrop.CAPACITY_J ? 0
                    : Math.clamp(input.getIntOr("head_remainder", 0), 0, HeadDrop.MAX_STEPS - 1);
            clientPins = input.getIntOr("runner_pins", -1);
            rim = Math.clamp(input.getIntOr("rim", 0), 0, 999);
            last = Math.clamp(input.getIntOr("stroke", 0), 0, HeadDrop.STROKE_MB);
            start = input.getLongOr("time", 0);
            steps = Math.clamp(input.getIntOr("steps", 0), 0, HeadDrop.MAX_STEPS);
            int id = input.getIntOr("mode", 0);
            stage = Stage.decode(id);
        }

        @Override public ClientboundBlockEntityDataPacket getUpdatePacket() {
            return ClientboundBlockEntityDataPacket.create(this);
        }
        @Override public CompoundTag getUpdateTag(HolderGetter.Provider registries) {
            var tag = new CompoundTag();
            tag.putInt("joules", joules());
            tag.putShort("runner_pins", (short) pins());
            tag.putInt("rim", rim);
            tag.putInt("mode", stage.ordinal());
            if (last > 0) {
                tag.putLong("time", start);
                tag.putInt("stroke", last);
                tag.putInt("steps", steps);
            }
            return tag;
        }
    }
}
