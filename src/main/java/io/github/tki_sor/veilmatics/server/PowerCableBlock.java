package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.server.MachinePorts.Role;
import io.github.tki_sor.veilmatics.server.MechanicalPressBlock.SlotChange;
import io.github.tki_sor.veilmatics.simulation.PowerWindow;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.function.UnaryOperator;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.PipeBlock;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import org.jspecify.annotations.Nullable;

/// 负载按需找最近的可用电源。只有实际送电的线路进入冷却，空闲电缆不计刻。
public final class PowerCableBlock extends PipeBlock {
    static final int MAX_LENGTH = 16;
    static final int MAX_CABLES = 64;
    private static final int INTERVAL = 10;
    private static final Direction[] SIDES = Direction.values();

    public PowerCableBlock(BlockBehaviour.Properties properties) {
        super(4.0F, properties);
        var isolated = defaultBlockState();
        for (var side : SIDES) isolated = isolated.setValue(PROPERTY_BY_DIRECTION.get(side), false);
        registerDefaultState(isolated.setValue(RailSleeper.PLATED, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(DOWN, UP, NORTH, SOUTH, WEST, EAST, RailSleeper.PLATED);
    }

    @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return RailSleeper.shape(state, super.getShape(state, level, pos, context));
    }

    @Override protected boolean propagatesSkylightDown(BlockState state) {
        return !state.getValue(RailSleeper.PLATED) && super.propagatesSkylightDown(state);
    }

    static boolean isConsumer(BlockState state) {
        if (state.getBlock() instanceof SpanMastBlock) return !state.getValue(SpanMastBlock.RECEIVE);
        return state.getBlock() instanceof PowerInlet
                || state.getBlock() instanceof ElectricWorkshopBlock || state.getBlock() instanceof MoonResonatorBlock
                || state.getBlock() instanceof PoweredMineBlock || state.getBlock() instanceof AlloyFurnaceBlock
                || state.getBlock() instanceof ElectricMotorBlock || state.getBlock() instanceof AmethystCollectorBlock
                || state.getBlock() instanceof RiverPumpBlock
                || state.getBlock() instanceof RockCondenserBlock;
    }

    /// face 从设备指向外部。合金炉的前、后、顶留给物料。
    private static boolean inputSide(BlockState state, Direction face) {
        if (state.getBlock() instanceof PowerInlet inlet) return inlet.acceptsPower(state, face);
        if (state.getBlock() instanceof RockCondenserBlock)
            return face == state.getValue(RockCondenserBlock.FACING).getOpposite();
        if (state.getBlock() instanceof PoweredMineBlock) {
            return face != Direction.DOWN && face != state.getValue(PoweredMineBlock.FACING);
        }
        if (state.getBlock() instanceof RiverPumpBlock) {
            return face.getAxis().isHorizontal() && face.getAxis() != state.getValue(RiverPumpBlock.FACING).getAxis();
        }
        if (state.getBlock() instanceof AmethystCollectorBlock)
            return face.getAxis().isHorizontal() && face != state.getValue(AmethystCollectorBlock.INTAKE);
        if (state.getBlock() instanceof ElectricMotorBlock) {
            return face == state.getValue(ElectricMotorBlock.FACING).getOpposite();
        }
        if (state.getBlock() instanceof AlloyFurnaceBlock) {
            var front = state.getValue(AlloyFurnaceBlock.FACING);
            return face == Direction.DOWN || face.getAxis() == front.getClockWise().getAxis();
        }
        if (state.is(ContentRegistry.ELECTROLYSIS_CELL.get())) {
            return face == state.getValue(ElectricWorkshopBlock.FACING).getCounterClockWise();
        }
        return true;
    }

    /// 相邻电源直接贴机；凝岩器的后口只能插铜缆。
    static boolean consumerPort(BlockState state, Direction face) {
        return !(state.getBlock() instanceof RockCondenserBlock) && isConsumer(state) && inputSide(state, face);
    }

    public static boolean isConductor(BlockState state) {
        return state.getBlock() instanceof PowerCableBlock || PowerDisconnectBlock.gate(state)
                || state.getBlock() instanceof WireBridgeBlock
                || state.getBlock() instanceof FeederGovernorBlock || state.getBlock() instanceof SupplyYokeBlock;
    }

    public static boolean isProbeTarget(BlockState state) {
        return isConductor(state) || isConsumer(state) || state.getBlock() instanceof PowerAccumulatorBlock;
    }

    /// The store takes turbine power, never another store's reserve. Use the
    /// same classification for a dry probe, an incremental load and a stroke.
    static boolean steamDriven(BlockState state) {
        return state.getBlock() instanceof SteamGeneratorBlock
                || state.getBlock() instanceof PowerPlant plant && plant.steamDriven();
    }

    /// A receiver is only a candidate. Its sending end must reach a real
    /// thermal source; PowerDispatch verifies that end before quoting or paying.
    static boolean chargingSource(BlockState state) {
        return steamDriven(state) || SpanMastBlock.supplies(state);
    }

    static boolean steamPort(BlockState rear, Direction inlet) {
        if (rear.getBlock() instanceof WireBridgeBlock) return WireBridgeBlock.allows(rear, inlet);
        if (rear.getBlock() instanceof SupplyYokeBlock) return rear.getValue(SupplyYokeBlock.FACING) == inlet.getOpposite();
        if (rear.getBlock() instanceof SteamGeneratorBlock) {
            return rear.getValue(SteamGeneratorBlock.FACING) == inlet.getOpposite();
        }
        if (PowerDisconnectBlock.gate(rear) || rear.getBlock() instanceof FeederGovernorBlock)
            return PowerDisconnectBlock.port(rear, inlet);
        return rear.getBlock() instanceof PowerCableBlock;
    }

    /// 从负载看相邻的供电口，只认朝向，不试取电。
    static boolean supplyPort(BlockState neighbor, Direction side) {
        if (neighbor.getBlock() instanceof SpanMastBlock)
            return SpanMastBlock.supplies(neighbor) && SpanMastBlock.tap(neighbor) == side.getOpposite();
        if (neighbor.getBlock() instanceof PowerAccumulatorBlock) {
            return neighbor.getValue(PowerAccumulatorBlock.FACING) == side.getOpposite();
        }
        if (neighbor.getBlock() instanceof MoonCellGeneratorBlock) {
            return neighbor.getValue(MoonCellGeneratorBlock.FACING) == side.getOpposite();
        }
        if(neighbor.getBlock() instanceof SteamTrainBlock.FieldEnd)
            return SteamTrainBlock.FieldEnd.contact(neighbor,side.getOpposite());
        if (neighbor.getBlock() instanceof PowerPlant plant)
            return plant.defaultOutlet(neighbor) == side.getOpposite();
        if (neighbor.getBlock() instanceof GravityWinchBlock)
            return neighbor.getValue(GravityWinchBlock.FACING) == side.getOpposite();
        if (neighbor.getBlock() instanceof RidgeTurbineBlock || neighbor.getBlock() instanceof WindFootBlock) {
            return neighbor.getValue(RidgeTurbineBlock.FACING) == side.getOpposite();
        }
        return steamPort(neighbor, side);
    }

    /// 铜缆还可以接负载和蓄电箱的充电口。
    public static boolean connects(Direction side, BlockState neighbor) {
        if (neighbor.getBlock() instanceof SupplyYokeBlock) return SupplyYokeBlock.port(neighbor, side.getOpposite());
        if (neighbor.getBlock() instanceof PowerAccumulatorBlock) {
            return neighbor.getValue(PowerAccumulatorBlock.FACING).getAxis() == side.getAxis();
        }
        return isConsumer(neighbor) && inputSide(neighbor, side.getOpposite()) || supplyPort(neighbor, side);
    }

    private static boolean inputSide(Level level, BlockPos pos, BlockState state, Direction face) {
        if (!isConsumer(state)) return inputSide(state, face);
        Direction socket = MachinePorts.resolved(level, pos, Role.POWER, null);
        return socket == null ? inputSide(state, face) : socket == face;
    }

    static BlockState sleeve(BlockState cable, Direction side, boolean connected) {
        return cable.setValue(PROPERTY_BY_DIRECTION.get(side), connected);
    }

    static boolean joined(BlockState state, Direction side) {
        return state.getValue(PROPERTY_BY_DIRECTION.get(side));
    }

    public static boolean isSource(BlockState state) {
        return state.getBlock() instanceof SteamGeneratorBlock || state.getBlock() instanceof MoonCellGeneratorBlock
                || state.getBlock() instanceof PowerAccumulatorBlock || state.getBlock() instanceof RidgeTurbineBlock || state.getBlock() instanceof WindFootBlock
                || state.getBlock() instanceof GravityWinchBlock || state.getBlock() instanceof PowerPlant
                || SpanMastBlock.supplies(state);
    }

    public static boolean storageHead(BlockState state) {
        return state.getBlock() instanceof PowerAccumulatorBlock || state.getBlock() instanceof GravityWinchBlock;
    }

    /// Two terminals may share the same face of a storage head, but must
    /// never make that block a passive bypass between its input and its load.
    public static boolean paired(Level level, BlockPos pos, BlockState state, Direction side) {
        if (!storageHead(state)) return false;
        var ports = MachinePorts.resolve(level, pos, state);
        return ports.side(Role.POWER) == side && ports.side(Role.POWER_OUT) == side;
    }

    static boolean supplyPort(Level level, BlockPos pos, BlockState state, Direction side) {
        if (Conduits.is(state)) {
            var port = side.getOpposite();
            var parts = Conduits.at(level, pos);
            var target = pos.relative(port);
            var machine = loaded(level, target);
            boolean pair = machine != null && paired(level, target, machine, side);
            int id = LoomLinks.terminal(parts, port, pair, true);
            if (id < 1) return false;
            var cable = Conduits.find(parts, id);
            return cable != null && LoomLinks.sends(cable, port);
        }
        if (isConductor(state) || state.getBlock() instanceof SpanMastBlock) return supplyPort(state, side);
        if(state.getBlock() instanceof SteamTrainBlock.FieldEnd){
            var physical=side.getOpposite();var configured=MachinePorts.resolved(level,pos,Role.POWER_OUT,null);
            return SteamTrainBlock.FieldEnd.tip(state)!=null&&(configured==null?SteamTrainBlock.FieldEnd.contact(state,physical):configured==physical);
        }
        if (isSource(state)) {
            var outlet = state.getBlock() instanceof PowerPlant plant ? plant.defaultOutlet(state)
                    : state.getValue(SteamGeneratorBlock.FACING);
            return MachinePorts.resolved(level, pos, Role.POWER_OUT, outlet) == side.getOpposite();
        }
        return false;
    }

    public static boolean connects(Level level, BlockPos pos, Direction side, BlockState neighbor) {
        if (Conduits.is(neighbor))
            return LoomLinks.entry(Conduits.at(level, pos), LoomPart.Kind.CABLE, side.getOpposite()) > 0;
        if (neighbor.getBlock() instanceof SupplyYokeBlock) return SupplyYokeBlock.port(neighbor, side.getOpposite());
        if (neighbor.getBlock() instanceof PowerAccumulatorBlock
                && MachinePorts.resolved(level, pos, Role.POWER, neighbor.getValue(PowerAccumulatorBlock.FACING)
                        .getOpposite()) == side.getOpposite()) return true;
        return isConsumer(neighbor) && inputSide(level, pos, neighbor, side.getOpposite())
                || supplyPort(level, pos, neighbor, side);
    }

    /// Change only the socket touching this machine; do not probe unloaded neighbours.
    public static void refreshMachinePorts(ServerLevel level, BlockPos pos, BlockState machine) {
        if (machine.getBlock() instanceof GravityWinchBlock) GravityWinchBlock.wake(level, pos);
        if (!level.hasChunkAt(pos) || level.getBlockState(pos) != machine) return;
        for (var side : SIDES) {
            var cablePos = pos.relative(side);
            var cable = loaded(level, cablePos);
            if (cable == null || !(cable.getBlock() instanceof PowerCableBlock)) continue;
            var socket = side.getOpposite();
            var next = cable.setValue(PROPERTY_BY_DIRECTION.get(socket), connects(level, pos, socket, machine));
            if (next != cable) level.setBlock(cablePos, next, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
        }
    }

    public static @Nullable BlockState loaded(Level level, BlockPos pos) {
        var chunk = level.getChunkSource().getChunkNow(SectionPos.blockToSectionCoord(pos.getX()),
                SectionPos.blockToSectionCoord(pos.getZ()));
        return chunk == null ? null : chunk.getBlockState(pos);
    }

    /// 实线和规划虚影共用六面接头；未载入的邻格保留已保存的接头。
    public static BlockState connections(Level level, BlockPos pos, BlockState state, Set<BlockPos> planned) {
        for (var side : SIDES) {
            var other = pos.relative(side);
            var neighbor = planned.contains(other) ? state : loaded(level, other);
            if (neighbor != null) state = state.setValue(PROPERTY_BY_DIRECTION.get(side), connects(level, other, side, neighbor));
        }
        return state;
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return connections(context.getLevel(), context.getClickedPos(), defaultBlockState(), Set.of());
    }

    @Override
    protected BlockState updateShape(BlockState state, LevelReader level, ScheduledTickAccess ticks, BlockPos pos,
                                     Direction side, BlockPos other, BlockState neighbor, RandomSource random) {
        return state.setValue(PROPERTY_BY_DIRECTION.get(side), level instanceof Level world
                ? connects(world, other, side, neighbor) : connects(side, neighbor));
    }

    @Override
    protected BlockState rotate(BlockState state, Rotation rotation) {
        return transform(state, rotation::rotate);
    }

    @Override
    protected BlockState mirror(BlockState state, Mirror mirror) {
        return transform(state, mirror::mirror);
    }

    private static BlockState transform(BlockState state, UnaryOperator<Direction> transform) {
        var result = state;
        for (var side : Direction.Plane.HORIZONTAL) {
            var target = PROPERTY_BY_DIRECTION.get(transform.apply(side));
            result = result.setValue(target, state.getValue(PROPERTY_BY_DIRECTION.get(side)));
        }
        return result;
    }

    private enum Request { CHECK, DRAW, PROBE }

    public enum Finding {
        READY, UNAVAILABLE, COOLING, SOURCE_COOLING, LENGTH_LIMIT, NODE_LIMIT,
        NO_FURNACE_CHIP, FURNACE_UNAVAILABLE, NO_RESONATOR_CHIP, OPEN_SWITCH, NO_CONTACT, SHARED_CELL_BOX,
        STEAM_ONLY, REVERSED_INLET, BURST_LIMIT, SPAN_LOSS, WINDING, STARTER_LOCKED, STARTER_WAIT
    }

    /// hops 只数导体。未供电时只报告这次测量实际遇到的情况。
    public record Reading(@Nullable BlockState source, @Nullable BlockPos sourcePos, int hops, Finding finding) {
        public boolean cooling() { return finding == Finding.COOLING; }
    }

    private static final Reading BURST_LIMIT = new Reading(null, null, 0, Finding.BURST_LIMIT);
    private static final Reading SPAN_LOSS = new Reading(null, null, 0, Finding.SPAN_LOSS);
    private static final Reading NO_SOURCE = new Reading(null, null, 0, Finding.UNAVAILABLE);
    private static final Reading COOLING = new Reading(null, null, 0, Finding.COOLING);
    private static final Reading SOURCE_COOLING = new Reading(null, null, 0, Finding.SOURCE_COOLING);
    private static final Reading LENGTH_LIMIT = new Reading(null, null, 0, Finding.LENGTH_LIMIT);
    private static final Reading NODE_LIMIT = new Reading(null, null, 0, Finding.NODE_LIMIT);
    private static final Reading NO_FURNACE_CHIP = new Reading(null, null, 0, Finding.NO_FURNACE_CHIP);
    private static final Reading FURNACE_UNAVAILABLE = new Reading(null, null, 0, Finding.FURNACE_UNAVAILABLE);
    private static final Reading NO_RESONATOR_CHIP = new Reading(null, null, 0, Finding.NO_RESONATOR_CHIP);
    private static final Reading OPEN_SWITCH = new Reading(null, null, 0, Finding.OPEN_SWITCH);
    private static final Reading NO_CONTACT = new Reading(null, null, 0, Finding.NO_CONTACT);
    private static final Reading SHARED_CELL_BOX = new Reading(null, null, 0, Finding.SHARED_CELL_BOX);
    private static final Reading STEAM_ONLY = new Reading(null, null, 0, Finding.STEAM_ONLY);
    private static final Reading REVERSED_INLET = new Reading(null, null, 0, Finding.REVERSED_INLET);

    private static boolean inBounds(ServerLevel level, BlockPos pos) {
        return level.isInWorldBounds(pos) && level.getWorldBorder().isWithinBounds(pos);
    }

    static boolean activePosition(ServerLevel level, BlockPos pos) {
        return inBounds(level, pos) && MechanicalPressBlock.active(level, pos);
    }

    public static @Nullable Reading inspect(ServerLevel level, BlockPos pos) {
        if (!activePosition(level, pos)) return null;
        var target = loaded(level, pos);
        if (target == null || !isProbeTarget(target)) return null;
        if (isConductor(target)) return route(level, new Link(pos, null, 1, target), Request.PROBE, null, pos);
        Direction inlet = target.getBlock() instanceof PowerAccumulatorBlock
                ? MachinePorts.resolved(level, pos, Role.POWER, target.getValue(PowerAccumulatorBlock.FACING).getOpposite()) : null;
        var reading = route(level, Link.load(pos, target), Request.PROBE, inlet, pos);
        return reading.source() == null && target.getBlock() instanceof BlastFoundryBlock
                ? BlastStoveBlock.inspect(level, pos, target, reading) : reading;
    }

    /// The player pointed at one actual conductor, not at a whole cell.
    public static @Nullable Reading inspect(ServerLevel level, BlockPos pos, int id) {
        if (id == 0) return inspect(level, pos);
        if (id < 0 || !activePosition(level, pos)) return null;
        var target = loaded(level, pos);
        if (target == null || !Conduits.is(target)) return null;
        var part = Conduits.find(level, pos, id);
        if (part == null || part.kind() != LoomPart.Kind.CABLE) return null;
        return route(level, new Link(pos, null, 1, target, false, part), Request.PROBE, null, pos);
    }

    public static boolean canDraw(ServerLevel level, BlockPos consumer) {
        return supply(level, consumer, Request.CHECK, null);
    }

    public static boolean draw(ServerLevel level, BlockPos consumer) {
        return supply(level, consumer, Request.DRAW, null);
    }

    public static boolean canDrawSteam(ServerLevel level, BlockPos consumer, Direction inlet) {
        return supply(level, consumer, Request.CHECK, inlet);
    }

    /// 充电只从蓄电箱背口出发；其余线路可转弯，但源头必须是蒸汽机。
    public static boolean drawSteam(ServerLevel level, BlockPos consumer, Direction inlet) {
        return supply(level, consumer, Request.DRAW, inlet);
    }

    /// 电从电机背面取。普通冲压只保留板位，直接进料和提升仍保护整组料口。
    static Finding supplyForMotor(ServerLevel level, BlockPos motorPos, BlockPos inventoryOwner,
                                  @Nullable SlotChange plate, boolean run) {
        if (!inBounds(level, inventoryOwner) || !activePosition(level, motorPos)) return Finding.UNAVAILABLE;
        var motor = level.getBlockState(motorPos);
        if (!(motor.getBlock() instanceof ElectricMotorBlock)) return Finding.UNAVAILABLE;
        return route(level, Link.load(motorPos, motor), run ? Request.DRAW : Request.CHECK,
                null, inventoryOwner, plate).finding();
    }

    /// Keep the press's reserved slot protected even on the starter's separate intake.
    static int windUp(ServerLevel level, BlockPos pos, BlockState state, int demand, int nominal,
                      BlockPos owner, @Nullable SlotChange reserved) {
        var flow = new PowerDispatch(level, pos, demand, nominal, true, owner, reserved);
        route(level, Link.load(pos, state), Request.DRAW, null, owner, reserved, flow);
        return flow.finish();
    }

    static int crossing(ServerLevel level, BlockPos send, int bid, boolean commit,
                        BlockPos owner, @Nullable SlotChange reserved) {
        var state = level.getBlockState(send);
        if (!(state.getBlock() instanceof SpanMastBlock) || SpanMastBlock.supplies(state)) return 0;
        var grid = PowerCircuit.of(level, false);
        if (grid != null) bid = Math.min(bid, grid.available(send, level.getGameTime(), send.asLong(),
                PowerWindow.LINE_J, PowerWindow.LINE_J, 0));
        if (bid <= 0) return 0;
        var flow = new PowerDispatch(level, send, bid, PowerWindow.LINE_J, commit, owner, reserved);
        route(level, Link.load(send, state), commit ? Request.DRAW : Request.CHECK, null, owner, reserved, flow);
        return flow.finish();
    }

    private static boolean supply(ServerLevel level, BlockPos consumer, Request request, @Nullable Direction inlet) {
        if (!activePosition(level, consumer)) return false;
        var start = Link.load(consumer, level.getBlockState(consumer));
        return route(level, start, request, inlet, consumer).source() != null;
    }

    /// Each active machine asks only for the work it can advance in this time slice.
    public static int transfer(ServerLevel level, BlockPos consumer, @Nullable Direction inlet,
                               int requestJ, int nominalJ, boolean commit) {
        if (requestJ <= 0 || nominalJ <= 0 || !activePosition(level, consumer)) return 0;
        return dispatch(level, consumer, inlet, requestJ, nominalJ, commit).finish();
    }

    static void drawAt(ServerLevel level, BlockPos terminal, BlockState state, Direction face, BlockPos owner, PowerDispatch flow) {
        if (!flow.full() && activePosition(level, terminal))
            route(level, Link.load(terminal, state), Request.DRAW, face, owner, null, flow);
    }

    /// Storage needs the very same mount mask used when choosing its sources.
    /// Do not scan six neighbours again, or light a coil fitted during a draw.
    static PowerDispatch dispatch(ServerLevel level, BlockPos consumer, @Nullable Direction inlet,
                                  int requestJ, int nominalJ, boolean commit) {
        var start = Link.load(consumer, level.getBlockState(consumer));
        var flow = new PowerDispatch(level, consumer, requestJ, nominalJ, commit);
        route(level, start, commit ? Request.DRAW : Request.CHECK, inlet, consumer, null, flow);
        return flow;
    }

    record Link(BlockPos pos, @Nullable Link previous, int length, BlockState state, boolean lower,
                @Nullable LoomPart part) {
        Link(BlockPos pos, @Nullable Link previous, int length, BlockState state) {
            this(pos, previous, length, state, false, null);
        }

        int lane() {
            return part == null ? lower ? -1 : 0 : part.id();
        }

        /// Called only on a paid path. A dry probe never lights a duct.
        void live(ServerLevel level, BlockPos upstream) {
            if (part == null || previous == null) return;
            Conduits.flow(level, pos, part.id(), PowerCircuit.laneW(level, pos, part.id()),
                    toward(upstream), toward(previous.pos));
        }

        private Direction toward(BlockPos adjacent) {
            return Direction.getNearest(adjacent.getX() - pos.getX(), adjacent.getY() - pos.getY(),
                    adjacent.getZ() - pos.getZ(), Direction.UP);
        }

        static Link load(BlockPos pos, BlockState state) {
            return new Link(pos, null, 0, state);
        }

        boolean allowsExit(ServerLevel level, Direction side, @Nullable Direction inlet) {
            if (length == 0) return (inlet == null || inlet == side) && inputSide(level, pos, state, side);
            if (part != null) return LoomLinks.receives(part, side);
            if (state.getBlock() instanceof WireBridgeBlock) {
                if (!WireBridgeBlock.allows(state, side)) return false;
                return previous == null || previous.pos.getX() + side.getStepX() == pos.getX()
                        && previous.pos.getY() + side.getStepY() == pos.getY()
                        && previous.pos.getZ() + side.getStepZ() == pos.getZ();
            }
            if (state.getBlock() instanceof FeederGovernorBlock) return PowerDisconnectBlock.port(state, side);
            return !PowerDisconnectBlock.gate(state) || PowerDisconnectBlock.allowsSearch(state, side);
        }

        Reading supplied(ServerLevel level, BlockPos source, BlockState block, boolean commit) {
            if (commit) {
                Link base = this;
                while (base.previous != null) base = base.previous;
                var grid = PowerCircuit.of(level, true);
                long now = level.getGameTime(), owner = base.pos.asLong();
                int unit = PowerWindow.LINE_J;
                grid.record(source, now, owner, unit, unit, unit, 0);
                GridObservers.paid(level, source, this, unit);
                BlockPos upstream = source;
                for (Link step = this; step != null; step = step.previous) {
                    grid.record(step.pos, now, owner, unit, unit, unit, 0, step.lane());
                    // A discrete motor draw is settled here, not via PowerDispatch.
                    if (step.length == 0) ModuleChronometer.receipt(level, step.pos, null, unit);
                    if (step.part != null) step.live(level, upstream);
                    else if (step.state.getBlock() instanceof FeederGovernorBlock)
                        FeederGovernorBlock.paid(level, step.pos, step.state);
                    else if (step.state.getBlock() instanceof ThermalBreakerBlock)
                        ThermalBreakerBlock.paid(level, step.pos, unit);
                    else if (step.state.getBlock() instanceof WireBridgeBlock)
                        WireBridgeBlock.paid(level, step.pos, step.state);
                    else if (step.state.getBlock() instanceof SupplyYokeBlock)
                        SupplyYokeBlock.paid(level, step.pos, step.state, upstream, unit);
                    else if (step.length > 0) level.scheduleTick(step.pos, step.state.getBlock(), INTERVAL);
                    upstream = step.pos;
                }
            }
            return new Reading(block, source.immutable(), length, Finding.READY);
        }
    }

    /// 蓄电箱的计划刻用于充电，不代表放电口冷却。
    private static boolean sourceCooling(ServerLevel level, BlockPos pos, BlockState state, Direction side) {
        if (state.getBlock() instanceof WindFootBlock) {
            if (!supplyPort(level,pos,state,side)) return false;
            for(var head:WindFarm.heads(level,pos))if(level.getBlockTicks().hasScheduledTick(head,level.getBlockState(head).getBlock()))return true;
            return false;
        }
        if (!(state.getBlock() instanceof SteamGeneratorBlock || state.getBlock() instanceof MoonCellGeneratorBlock
                || state.getBlock() instanceof RidgeTurbineBlock)) {
            return false;
        }
        return supplyPort(level, pos, state, side) && level.getBlockTicks().hasScheduledTick(pos, state.getBlock());
    }

    /// Bounded scratch space for one breadth-first traversal. No route, world or block
    /// state survives the call. A nested dispatch (e.g. a neighbour update) gets its own
    /// queue, so it cannot steal the path of the machine currently drawing power.
    private static final class Walk implements AutoCloseable {
        private static final ThreadLocal<Walk> LOCAL = ThreadLocal.withInitial(Walk::new);
        private final LongOpenHashSet seen = new LongOpenHashSet(MAX_CABLES);
        private @Nullable LongOpenHashSet upperSeen, lowerSeen;
        /// One short chain of queue indexes for each visited composite cell.
        /// This works for arbitrary stable ids, including ids greater than 64.
        private @Nullable Long2IntOpenHashMap channels;
        private int @Nullable [] previousAt;
        private final Link[] queue = new Link[MAX_CABLES];
        private final BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        private Link @Nullable [] standby;
        private int head, size, waiting;
        private boolean busy, fallback;
        private @Nullable Walk remote;

        private static Walk borrow() {
            Walk walk = LOCAL.get();
            if (walk.busy) {
                if (walk.remote == null) walk.remote = new Walk();
                walk = walk.remote;
                if (walk.busy) return new Walk();
            }
            walk.busy = true;
            return walk;
        }

        private boolean visited(long key, boolean lower) {
            var lane = lower ? lowerSeen : upperSeen;
            return lane != null && lane.contains(key);
        }

        private boolean visitedPart(long key, int id) {
            if (channels == null) return false;
            for (int index = channels.get(key); index != 0; index = previousAt[index - 1])
                if (queue[index - 1].lane() == id) return true;
            return false;
        }

        private void enqueue(Link step) {
            if (step.part != null) {
                if (channels == null) {
                    channels = new Long2IntOpenHashMap();
                    previousAt = new int[MAX_CABLES];
                }
                previousAt[size] = channels.put(step.pos.asLong(), size + 1);
            } else if (!(step.state.getBlock() instanceof WireBridgeBlock)) {
                seen.add(step.pos.asLong());
            } else if (step.lower) {
                if (lowerSeen == null) lowerSeen = new LongOpenHashSet();
                lowerSeen.add(step.pos.asLong());
            } else {
                if (upperSeen == null) upperSeen = new LongOpenHashSet();
                upperSeen.add(step.pos.asLong());
            }
            queue[size++] = step;
        }

        /// A remote preferred source wins over a backup touching the same yoke.
        /// Defer only the second socket, not its neighbours. Unused standby
        /// lines do not spend a node, acquire a quota or light a boiler.
        private void defer(Link yoke) {
            if (standby == null) standby = new Link[MAX_CABLES];
            standby[waiting++] = yoke;
        }

        private @Nullable Link poll() {
            fallback = head == size;
            if (!fallback) return queue[head++];
            if (waiting == 0 || standby == null) return null;
            var next = standby[--waiting];
            standby[waiting] = null;
            return next;
        }

        @Override
        public void close() {
            Arrays.fill(queue, 0, size, null);
            seen.clear();
            if (channels != null) channels.clear();
            if (lowerSeen != null) lowerSeen.clear();
            if (upperSeen != null) upperSeen.clear();
            if (waiting != 0) Arrays.fill(standby, 0, waiting, null);
            head = size = waiting = 0;
            fallback = busy = false;
        }
    }

    /// A read-only meter can share the dispatch walk, including all switch
    /// positions and tap directions. Returning true ends the walk.
    interface SourceVisitor {
        default void metGovernor() {}
        boolean visit(Link link, BlockPos pos, BlockState state, Direction output);
    }

    /// An already funded appliance must still have a physical electrical
    /// circuit. Empty storage is not a disconnected cable, and this probe
    /// never buys a stroke or counts as present generation.
    static boolean connectedSupply(ServerLevel level, BlockPos appliance, @Nullable Direction inlet) {
        if (!activePosition(level, appliance)) return false;
        var start=Link.load(appliance,level.getBlockState(appliance));
        return route(level,start,Request.PROBE,inlet,appliance,null,(link,pos,state,output)->
            state.getBlock() instanceof SpanMastBlock
                ? SpanMastBlock.connectedFeed(level,pos,state,output) : PowerDispatch.terminalOpen(level,pos)).source()!=null;
    }

    static Finding inspectSources(ServerLevel level, BlockPos tap, BlockState state, SourceVisitor visitor) {
        if (!activePosition(level, tap)) return Finding.UNAVAILABLE;
        Link start;
        if (state.getBlock() instanceof PowerCableBlock) start = new Link(tap, null, 1, state);
        else if (state.getBlock() instanceof SpanMastBlock && !SpanMastBlock.supplies(state)) start = Link.load(tap, state);
        else return Finding.UNAVAILABLE;
        return route(level, start, Request.PROBE, null, tap, null, visitor).finding();
    }

    /// 同一段铜缆上先用风。未试过的其它接头仍按原顺序处理，不提前加入搜索队列。
    private static Reading localWind(ServerLevel level, Link cable, List<LoomPart> here, int from, BlockPos start, LongOpenHashSet seen,
                                     Request request, BlockState[] remaining, @Nullable SourceVisitor flow) {
        Reading fallback = NO_SOURCE;
        for (int i = from; i < SIDES.length; i++) {
            Direction side = SIDES[i];
            if (!side.getAxis().isHorizontal() || cable.part != null && !LoomLinks.receives(cable.part, side)) continue;
            BlockPos pos = cable.pos.relative(side);
            if (pos.equals(start) || seen.contains(pos.asLong()) || !activePosition(level, pos)) continue;
            BlockState state = level.getBlockState(pos);
            if (!(state.getBlock() instanceof RidgeTurbineBlock || state.getBlock() instanceof WindFootBlock)) {
                remaining[i] = state;
                continue;
            }
            if (cable.part != null && LoomLinks.entry(here, LoomPart.Kind.CABLE, side) != cable.part.id()) continue;
            if (!supplyPort(level, pos, state, side)) continue;
            if (flow != null) {
                if (flow.visit(cable, pos, state, side.getOpposite())) return cable.supplied(level, pos, state, false);
                continue;
            }
            if (!PowerCircuit.idle(level, pos)) continue;
            boolean commit = request == Request.DRAW;
            boolean supplied = state.getBlock() instanceof WindFootBlock ? WindFootBlock.burst(level,pos,state,side.getOpposite(),commit)
                    : commit ? RidgeTurbineBlock.draw(level, pos, side.getOpposite())
                    : RidgeTurbineBlock.canDraw(level, pos, side.getOpposite());
            if (supplied) return cable.supplied(level, pos, state, commit);
            if (request == Request.PROBE && sourceCooling(level, pos, state, side)) fallback = SOURCE_COOLING;
        }
        return fallback;
    }

    private static Reading route(ServerLevel level, Link start, Request request, @Nullable Direction steamInlet,
                                 BlockPos inventoryOwner) {
        return route(level, start, request, steamInlet, inventoryOwner, null);
    }

    /// 先查起点的邻格，遇到可走的导体才建队。探针点中的导体也占一个节点。
    private static Reading route(ServerLevel level, Link start, Request request, @Nullable Direction steamInlet,
                                 BlockPos inventoryOwner, @Nullable SlotChange plate) {
        return route(level, start, request, steamInlet, inventoryOwner, plate, null);
    }

    private static Reading route(ServerLevel level, Link start, Request request, @Nullable Direction steamInlet,
                                 BlockPos inventoryOwner, @Nullable SlotChange plate, @Nullable SourceVisitor flow) {
        try (Walk walk = Walk.borrow()) {
            return traverse(level, start, request, steamInlet, inventoryOwner, plate, flow, walk);
        }
    }

    private static Reading traverse(ServerLevel level, Link start, Request request, @Nullable Direction steamInlet,
                                    BlockPos inventoryOwner, @Nullable SlotChange plate, @Nullable SourceVisitor flow,
                                    Walk walk) {
        if (start.state.getBlock() instanceof AlloyFurnaceBlock) {
            var heater = AlloyFurnaceBlock.heater(level, start.pos);
            if (heater == AlloyFurnaceBlock.Heater.UNAVAILABLE) return FURNACE_UNAVAILABLE;
            if (heater == AlloyFurnaceBlock.Heater.NO_CHIP) return NO_FURNACE_CHIP;
        }
        if (request == Request.PROBE && start.state.getBlock() instanceof MoonResonatorBlock
                && !MoonResonatorBlock.tuned(level, start.pos)) {
            return NO_RESONATOR_CHIP;
        }
        var cable = ContentRegistry.POWER_CABLE.get();
        /// A spent motor stroke temporarily blocks another draw, but it
        /// must not hide its own wiring on a read-only meter snapshot.
        boolean metering = request == Request.PROBE && flow != null;
        if (start.length > 0) {
            if (PowerDisconnectBlock.gate(start.state)
                    && !PowerDisconnectBlock.closed(level, start.pos, start.state)) {
                return PowerDisconnectBlock.automatic(start.state) ? NO_SOURCE : OPEN_SWITCH;
            }
            if (!metering && start.part == null && !(start.state.getBlock() instanceof FeederGovernorBlock)
                    && !(start.state.getBlock() instanceof ThermalBreakerBlock)
                    && !(start.state.getBlock() instanceof WireBridgeBlock)
                    && !(start.state.getBlock() instanceof SupplyYokeBlock)
                    && level.getBlockTicks().hasScheduledTick(start.pos, start.state.getBlock())) return COOLING;
        }
        boolean commit = request == Request.DRAW;
        boolean sawOpenSwitch = false;
        boolean sawSharedCellBox = false;
        boolean sawNonSteamPort = false;
        boolean directAccumulatorCooling = false;
        boolean directCableCooling = false;
        boolean probingLoad = request == Request.PROBE && isConsumer(start.state);
        boolean surplus = flow == null && SurplusCoilBlock.host(start.state)
                && SurplusCoilBlock.mounts(level, start.pos) != 0;
        boolean partial = request == Request.PROBE && !(start.state.getBlock() instanceof ElectricMotorBlock);
        boolean noContact = probingLoad;
        Reading fallback = NO_SOURCE;
        Link tail = start;
        while (tail != null) {
            // The container list is immutable for this visit. Resolve it once
            // instead of loading the same entity for each of six neighbours.
            List<LoomPart> here = tail.part == null ? List.of() : Conduits.atLoaded(level, tail.pos, tail.state);
            BlockState[] remaining = null;
            Direction selected = null;
            if (tail.state.getBlock() instanceof SupplyYokeBlock) {
                if (!walk.fallback && !tail.state.getValue(SupplyYokeBlock.LOCK)) walk.defer(tail);
                selected = SupplyYokeBlock.inlet(tail.state, walk.fallback);
            }
            for (int i = 0; i < SIDES.length; i++) {
                Direction side = SIDES[i];
                if (selected != null ? selected != side : !tail.allowsExit(level, side, steamInlet)) continue;
                var probe = walk.cursor.setWithOffset(tail.pos, side);
                if (start.part == null && probe.equals(start.pos) || walk.seen.contains(probe.asLong())) continue;
                BlockState state;
                if (remaining != null && side.getAxis().isHorizontal()) {
                    state = remaining[i];
                    if (state == null) continue;
                } else if (!activePosition(level, probe)) {
                    noContact = false;
                    continue;
                } else state = level.getBlockState(probe);
                if (tail == start && flow == null && start.length == 0
                        && start.state.getBlock() instanceof ElectricMotorBlock
                        && state.getBlock() instanceof FlywheelStarterBlock) {
                    if (state.getValue(FlywheelStarterBlock.FACING) != side.getOpposite()) return NO_CONTACT;
                    return FlywheelStarterBlock.engage(level, probe.immutable(), state, start, commit,
                            inventoryOwner, plate);
                }
                boolean compound = Conduits.is(state);
                if (!compound && !isConductor(state) && !isSource(state)) continue;
                LoomPart wire = null;
                if (tail.part != null || compound) {
                    if (compound) {
                        var peers = Conduits.atLoaded(level, probe, state);
                        int id = tail.part == null
                                ? LoomLinks.terminal(peers, side.getOpposite(), paired(level, tail.pos, tail.state, side), true)
                                : LoomLinks.mate(here, peers, tail.part, side);
                        if (id <= 0 || walk.visitedPart(probe.asLong(), id)
                                || start.part != null && start.part.id() == id && probe.equals(start.pos)) continue;
                        wire = Conduits.find(peers, id);
                        if (wire == null || !LoomLinks.sends(wire, side.getOpposite())) continue;
                    } else if (LoomLinks.terminal(here, side, paired(level, probe, state, side.getOpposite()), false)
                            != tail.part.id()) continue;
                }
                if (state.getBlock() instanceof SpanMastBlock
                        && start.state.getBlock() instanceof SpanMastBlock) continue;
                // Freeze only possible electrical contacts. Air and ordinary blocks never escape.
                var pos = probe.immutable();
                if (tail == start && start.state.getBlock() instanceof RockCondenserBlock && !state.is(cable) && wire == null) continue;
                if (noContact && (wire != null || supplyPort(level, pos, state, side))) noContact = false;
                boolean disconnect = PowerDisconnectBlock.gate(state);
                boolean governor = state.getBlock() instanceof FeederGovernorBlock;
                boolean yoke = state.getBlock() instanceof SupplyYokeBlock;
                boolean bridge = state.getBlock() instanceof WireBridgeBlock;
                if (wire != null || state.is(cable) || disconnect || governor || yoke || bridge) {
                    boolean lower = bridge && WireBridgeBlock.lower(state, side);
                    if (bridge && (!WireBridgeBlock.allows(state, side) || walk.visited(pos.asLong(), lower))) continue;
                    if (yoke && state.getValue(SupplyYokeBlock.FACING) != side.getOpposite()) continue;
                    if (governor && !PowerDisconnectBlock.port(state, side)) continue;
                    if (disconnect && !PowerDisconnectBlock.allowsSearch(state, side)) {
                        /// 只有背口直贴同轴闸时，单向限制才挡住了蓄能器唯一的入口。
                        if (request != Request.PROBE || tail != start || steamInlet != side
                                || !(start.state.getBlock() instanceof PowerAccumulatorBlock)
                                || !PowerDisconnectBlock.port(state, side)) continue;
                        if (PowerDisconnectBlock.closed(level, pos, state)) return REVERSED_INLET;
                        return PowerDisconnectBlock.automatic(state) ? NO_SOURCE : OPEN_SWITCH;
                    }
                    /// 只有手动闸刀的开合可直接读，自动闸刀到达搜索上限后不再查红石。
                    boolean probingManual = request == Request.PROBE && disconnect
                            && !PowerDisconnectBlock.automatic(state);
                    if (probingManual && state.getValue(PowerDisconnectBlock.OPEN)) {
                        sawOpenSwitch = true;
                        continue;
                    }
                    if (tail.length >= MAX_LENGTH || start.length + walk.size >= MAX_CABLES) {
                        if (request == Request.PROBE && fallback == NO_SOURCE && (!disconnect || probingManual)) {
                            fallback = tail.length >= MAX_LENGTH ? LENGTH_LIMIT : NODE_LIMIT;
                        }
                        continue;
                    }
                    if (governor) {
                        if (flow != null) flow.metGovernor();
                        else if (!partial && FeederGovernorBlock.limit(state) < PowerWindow.LINE_J) {
                            if (request == Request.PROBE && fallback == NO_SOURCE) fallback = BURST_LIMIT;
                            continue;
                        }
                    }
                    if (wire == null && !metering && !governor && !yoke && !bridge
                            && !(state.getBlock() instanceof ThermalBreakerBlock)
                            && level.getBlockTicks().hasScheduledTick(pos, state.getBlock())
                            || flow == null && request != Request.PROBE
                            && !PowerCircuit.idle(level, pos, wire == null ? lower ? -1 : 0 : wire.id())) {
                        if (probingLoad && tail == start && !disconnect) directCableCooling = true;
                        continue;
                    }
                    if (disconnect && !probingManual && !PowerDisconnectBlock.closed(level, pos, state)) continue;
                    walk.enqueue(new Link(pos, tail, tail.length + 1, state, lower, wire));
                    continue;
                }

                /// 蓄能器背口只充电，不必为一次误向取电访问放电时钟。
                if ((commit || flow != null) && !supplyPort(level, pos, state, side)) continue;
                if (remaining == null && steamInlet == null && (tail.part != null || tail.state.is(cable)) && i + 1 < SIDES.length
                        && !(state.getBlock() instanceof RidgeTurbineBlock || state.getBlock() instanceof WindFootBlock) && supplyPort(level, pos, state, side)
                        && level.dimension() == Level.OVERWORLD && RidgeTurbineBlock.highEnough(level, tail.pos)) {
                    remaining = new BlockState[SIDES.length];
                    var wind = localWind(level, tail, here, i + 1, start.pos, walk.seen, request, remaining, flow);
                    if (wind.source() != null) return wind;
                    if (wind == SOURCE_COOLING) fallback = wind;
                }
                Direction output = side.getOpposite();
                if (flow != null) {
                    /// PowerDispatch applies the owner's actual inlet policy at both ends of a span.
                    if (flow.visit(tail, pos, state, output)) return tail.supplied(level, pos, state, false);
                    continue;
                }
                if (surplus && !SurplusCoilBlock.accepts(state)) continue;
                if (request != Request.PROBE && !PowerCircuit.idle(level, pos)) continue;
                /// The motor needs a whole stroke. A meter on a cable or incremental
                /// load must still find the last joules when the comparator reads zero.
                if (partial && (state.getBlock() instanceof SteamGeneratorBlock
                        || steamInlet == null && state.getBlock() instanceof MoonCellGeneratorBlock)
                        && supplyPort(level, pos, state, side)
                        && PowerDispatch.terminalJ(level, pos, state) > 0 && PowerDispatch.terminalOpen(level, pos)) {
                    return tail.supplied(level, pos, state, false);
                }
                boolean supplied;
                if (SpanMastBlock.supplies(state)
                        && (steamInlet == null || start.state.getBlock() instanceof PowerAccumulatorBlock)) {
                    if (!partial) {
                        if (!commit && fallback == NO_SOURCE && SpanMastBlock.tap(state) == output)
                            fallback = SPAN_LOSS;
                        continue;
                    }
                    supplied = SpanMastBlock.deliver(level, pos, state, output, 2, false, inventoryOwner, plate) > 0;
                } else if (state.getBlock() instanceof SteamGeneratorBlock) {
                    supplied = commit ? SteamGeneratorBlock.draw(level, pos, output)
                            : SteamGeneratorBlock.canDraw(level, pos, output);
                } else if (!surplus && steamInlet != null && (!steamDriven(state) || state.getBlock() instanceof AlternatorBlock && AlternatorBlock.secondary(level,pos,state))) {
                    /// 测蓄能器背口时只辨认朝向，不向其他电源试取电。
                    if (request == Request.PROBE && !sawNonSteamPort && supplyPort(level, pos, state, side))
                        sawNonSteamPort = true;
                    continue;
                } else if (state.getBlock() instanceof PowerPlant plant) {
                    int ask = partial ? 1 : PowerWindow.LINE_J;
                    supplied = plant.serve(level, pos, state, output, ask, !partial, commit) == ask;
                } else if (state.getBlock() instanceof GravityWinchBlock) {
                    int ask = partial ? 1 : PowerWindow.LINE_J;
                    supplied = GravityWinchBlock.release(level, pos, state, output, ask, !partial, commit) == ask;
                } else if (state.getBlock() instanceof PowerAccumulatorBlock) {
                    if (partial || probingLoad && tail == start) {
                        var finding = PowerAccumulatorBlock.inspectOutput(level, pos, state, output, partial);
                        if (finding == Finding.SOURCE_COOLING) directAccumulatorCooling = true;
                        supplied = finding == Finding.READY;
                    } else {
                        supplied = commit ? PowerAccumulatorBlock.draw(level, pos, output)
                                : PowerAccumulatorBlock.canDraw(level, pos, output);
                    }
                } else if (state.getBlock() instanceof MoonCellGeneratorBlock) {
                    if (probingLoad) {
                        var finding = MoonCellGeneratorBlock.inspectLoad(level, pos, state, output, inventoryOwner);
                        if (finding == Finding.SHARED_CELL_BOX) {
                            sawSharedCellBox = true;
                            continue;
                        }
                        supplied = finding == Finding.READY;
                    } else {
                        supplied = MoonCellGeneratorBlock.supply(level, pos, output,
                                commit || start.length == 0 ? inventoryOwner : null, commit, plate);
                    }
                } else if (state.getBlock() instanceof WindFootBlock) {
                    supplied = WindFootBlock.burst(level,pos,state,output,commit);
                } else if (state.getBlock() instanceof RidgeTurbineBlock) {
                    supplied = commit ? RidgeTurbineBlock.draw(level, pos, output)
                            : RidgeTurbineBlock.canDraw(level, pos, output);
                } else continue;
                if (!supplied) {
                    if (request == Request.PROBE && sourceCooling(level, pos, state, side)) fallback = SOURCE_COOLING;
                    continue;
                }
                return tail.supplied(level, pos, state, commit);
            }
            tail = walk.poll();
        }
        if (fallback != NO_SOURCE) return fallback;
        if (sawSharedCellBox) return SHARED_CELL_BOX;
        if (sawOpenSwitch) return OPEN_SWITCH;
        if (sawNonSteamPort) return STEAM_ONLY;
        if (noContact) return NO_CONTACT;
        if (directAccumulatorCooling) return SOURCE_COOLING;
        return directCableCooling ? COOLING : NO_SOURCE;
    }
}
