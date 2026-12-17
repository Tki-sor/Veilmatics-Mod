package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.simulation.Electrical;
import io.github.tki_sor.veilmatics.simulation.PowerWindow;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.network.PacketDistributor;

/// One reading, requested at a cable. The station includes other loads on its
/// sources; it isn't the throughput of the tapped segment or of the whole world.
public record SupplyAudit(BlockPos tap, int capacityW, int generatedW, int supportW, int loadW,
                          int reserveJ, int throughW, int missingW, boolean partial,
                          long lunarJ, int lunarW, Signal signal) implements CustomPacketPayload {
    /// One confirmed condition from the inspected paths, never a simulated
    /// load or a claim about generators outside the visible station.
    public enum Signal {
        NONE, LIMITER, TRUNK, SWITCH, LOCKED, STEAM_WATER, STEAM_FUEL, STEAM_RETURN,
        COOLING, DRAIN, CELL_IN, CELL_OUT, CELL_SWAP, EMPTY_RESERVE;

        private static final Signal[] CODES = values();
        private static Signal from(int wire) {
            return wire < CODES.length ? CODES[wire] : NONE;
        }
    }

    public static final Type<SupplyAudit> TYPE = new Type<>(
            Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "supply_audit"));
    static final StreamCodec<RegistryFriendlyByteBuf, SupplyAudit> CODEC =
            StreamCodec.ofMember(SupplyAudit::write, SupplyAudit::read);
    private static final WeakHashMap<ServerPlayer, Integer> LAST = new WeakHashMap<>();

    private void write(RegistryFriendlyByteBuf out) {
        out.writeBlockPos(tap);
        out.writeVarInt(capacityW);
        out.writeVarInt(generatedW);
        out.writeVarInt(supportW);
        out.writeVarInt(loadW);
        out.writeVarInt(reserveJ);
        out.writeVarInt(throughW);
        out.writeVarInt(missingW);
        /// Reuse the unused six bits. Old meters still read the same
        /// fields and an older server sends a zero signal.
        out.writeByte((partial ? 1 : 0) | (lunarJ >= 0 ? 2 : 0) | (signal.ordinal() << 2));
        if (lunarJ >= 0) {
            out.writeVarLong(lunarJ);
            out.writeVarInt(lunarW);
        }
    }

    private static SupplyAudit read(RegistryFriendlyByteBuf in) {
        var tap = in.readBlockPos();
        int capacity = in.readVarInt(), generated = in.readVarInt(), support = in.readVarInt();
        int load = in.readVarInt(), reserve = in.readVarInt(), through = in.readVarInt(), missing = in.readVarInt();
        int flags = in.readUnsignedByte();
        return new SupplyAudit(tap, capacity, generated, support, load, reserve, through, missing, (flags & 1) != 0,
                (flags & 2) != 0 ? in.readVarLong() : -1L, (flags & 2) != 0 ? in.readVarInt() : 0, Signal.from(flags >>> 2));
    }

    @Override public Type<SupplyAudit> type() { return TYPE; }

    static void report(ServerPlayer player, ServerLevel level, BlockPos tap, BlockState cable) {
        var last = LAST.get(player);
        if (last != null && player.tickCount - last < PowerWindow.TICKS) return;
        LAST.put(player, player.tickCount);
        PacketDistributor.sendToPlayer(player, measure(level, tap, cable));
    }

    static SupplyAudit measure(ServerLevel level, BlockPos tap, BlockState cable) {
        var sources = new Sources(level);
        var result = PowerCableBlock.inspectSources(level, tap, cable, sources);
        boolean partial = sources.partial || result == PowerCableBlock.Finding.LENGTH_LIMIT
                || result == PowerCableBlock.Finding.NODE_LIMIT;
        /// Above a governor the source sees just the admitted quota. Below it
        /// the selected wire can still be short, even if the plant has headroom.
        var branch = PowerCircuit.meter(level);
        branch.include(tap.asLong());
        int delivered = sources.readings.actualJ() * 2, requested = sources.readings.requestedJ() * 2;
        int missing = (branch.requestedJ() - branch.actualJ()) * 2;
        return new SupplyAudit(tap.immutable(), sources.capacity, delivered - sources.support,
                sources.support, requested, sources.reserve, branch.actualJ() * 2, missing, partial,
                sources.lunarJ, sources.lunarW, sources.signal(result, missing > 0 || requested > delivered));
    }

    /// Count each upstream outlet once, no matter how many branch paths converge.
    /// A feeder behind a step-down mast is an import, not another generator.
    private static final class Sources implements PowerCableBlock.SourceVisitor {
        private final ServerLevel level;
        private final PowerWindow.Station readings;
        private final LongOpenHashSet outlets = new LongOpenHashSet();
        private int capacity;
        private int support;
        private int reserve = -1;
        private long lunarJ = -1;
        private int lunarW;
        private final LongOpenHashSet counted = new LongOpenHashSet(0);
        private boolean partial;
        private Signal wire = Signal.NONE, stop = Signal.NONE;

        Sources(ServerLevel level) {
            this.level = level;
            readings = PowerCircuit.meter(level);
        }

        /// Walk only the parent links that led to an actual outlet. Skip
        /// a closed side spur or the other axis of a crossing.
        private void tally(PowerCableBlock.Link path) {
            if (wire == Signal.LIMITER) return;
            for (var step = path; step != null && step.length() > 0; step = step.previous()) {
                var state = step.state();
                if (FeederGovernorBlock.regulates(state)) {
                    if (PowerCircuit.laneW(level, step.pos(), step.lower()) >= 2 * FeederGovernorBlock.limit(state)) {
                        wire = Signal.LIMITER;
                        return;
                    }
                } else if (wire == Signal.NONE
                        && PowerCircuit.laneW(level, step.pos(), step.lower()) >= Electrical.CABLE_W)
                    wire = Signal.TRUNK;
            }
        }

        private Signal signal(PowerCableBlock.Finding result, boolean shortfall) {
            if (outlets.isEmpty() && result == PowerCableBlock.Finding.OPEN_SWITCH) return Signal.SWITCH;
            if (shortfall && wire != Signal.NONE) return wire;
            if (stop != Signal.NONE) return stop;
            if (capacity == 0 && reserve == 0 && support == 0) return Signal.EMPTY_RESERVE;
            return Signal.NONE;
        }

        private void inspectGenerator(BlockPos pos, BlockState state) {
            if (stop != Signal.NONE) return;
            if (!level.isAreaLoaded(pos, 2)) {
                partial = true;
                return;
            }
            if (level.hasNeighborSignal(pos)) {
                stop = Signal.LOCKED;
                return;
            }
            /// A previous release may still pay this load even if the
            /// machine cannot start another cycle yet.
            if (PowerDispatch.terminalJ(level, pos, state) > 0) return;
            String phase = state.getBlock() instanceof SteamGeneratorBlock
                    ? SteamGeneratorBlock.inspectionPhase(level, pos, state)
                    : MoonCellGeneratorBlock.inspectionPhase(level, pos, state);
            stop = switch (phase) {
                case "no_water", "cauldron_wait" -> Signal.STEAM_WATER;
                case "no_fuel", "furnace_wait", "cauldron_top" -> Signal.STEAM_FUEL;
                case "return_bucket", "water_space" -> Signal.STEAM_RETURN;
                case "no_cooling" -> Signal.COOLING;
                case "drained" -> Signal.DRAIN;
                case "cell_barrel_wait", "input" -> Signal.CELL_IN;
                case "cell_barrel_full", "return" -> Signal.CELL_OUT;
                case "wheel_wait", "hopper_wait" -> Signal.CELL_SWAP;
                case "unloaded" -> {
                    partial = true;
                    yield Signal.NONE;
                }
                default -> Signal.NONE;
            };
        }

        @Override
        public boolean visit(PowerCableBlock.Link link, BlockPos pos, BlockState state, Direction output) {
            if (!outlets.add(pos.asLong())) return false;
            if (outlets.size() > 32) {
                partial = true;
                return true;
            }
            tally(link);
            int before = readings.actualJ();
            readings.include(pos.asLong());
            var block = state.getBlock();
            if (block instanceof SteamGeneratorBlock || block instanceof MoonCellGeneratorBlock)
                inspectGenerator(pos, state);
            if (block instanceof PowerAccumulatorBlock || block instanceof GravityWinchBlock || SpanMastBlock.supplies(state)) {
                support += (readings.actualJ() - before) * 2;
                if (block instanceof PowerAccumulatorBlock)
                    reserve = Math.max(reserve, 0) + EnergyBuffer.storedJ(level, pos, state);
                else if (block instanceof GravityWinchBlock) {
                    var mass = GravityWinchBlock.at(level, pos);
                    reserve = Math.max(reserve, 0) + (mass == null ? 0 : mass.joules());
                }
            } else if (block instanceof ExhaustTurbineBlock) capacity += ExhaustBank.inspect(level, pos).ratedW();
            else if (block instanceof PowerPlant plant) capacity += plant.ratedW();
            else if (block instanceof SteamGeneratorBlock) capacity += Electrical.STEAM_W;
            else if (block instanceof MoonCellGeneratorBlock) {
                capacity += Electrical.CELL_W;
                lunarW += (readings.actualJ() - before) * 2;
                if (lunarJ < 0) lunarJ = 0;
                if (PowerDispatch.terminalOpen(level, pos)) {
                    lunarJ += EnergyBuffer.storedJ(level, pos, state);
                    var front = state.getValue(MoonCellGeneratorBlock.FACING);
                    var inlet = MachinePorts.resolved(level, pos, MachinePorts.Role.CELL, front.getOpposite());
                    var wheel = pos.relative(inlet);
                    if (MoonCarouselBlock.fitted(level, wheel) && PowerCableBlock.activePosition(level,
                            pos.relative(MachinePorts.resolved(level, pos, MachinePorts.Role.FUEL, Direction.UP))))
                        lunarJ += (long) Electrical.CELL_BATCH_J * MoonCarouselBlock.availableCells(level, wheel, counted);
                }
            } else if (block instanceof RidgeTurbineBlock)
                capacity += Electrical.windWatts(level.isRaining(), RidgeTurbineBlock.wide(state));
            return false;
        }
    }
}
