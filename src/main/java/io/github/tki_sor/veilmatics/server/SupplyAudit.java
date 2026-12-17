package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.simulation.Electrical;
import io.github.tki_sor.veilmatics.simulation.PowerWindow;
import io.github.tki_sor.veilmatics.simulation.SolarArc;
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
import org.jspecify.annotations.Nullable;

/// One reading, requested at a cable. The station includes other loads on its
/// sources; it isn't the throughput of the tapped segment or of the whole world.
public record SupplyAudit(BlockPos tap, int capacityW, int generatedW, int supportW, int loadW,
                          int reserveJ, int throughW, int missingW, boolean partial,
                          long lunarJ, int lunarW, Signal signal, boolean remote) implements CustomPacketPayload {
    /// One confirmed condition from the inspected paths, never a simulated
    /// load or a claim about generators outside the visible station.
    public enum Signal {
        NONE, LIMITER, TRUNK, SWITCH, LOCKED, STEAM_WATER, STEAM_FUEL, STEAM_RETURN,
        COOLING, DRAIN, CELL_IN, CELL_OUT, CELL_SWAP, EMPTY_RESERVE,
        SPAN_MISSING, SPAN_BLOCKED, SPAN_ALIGNMENT, SPAN_WINDING, SPAN_INPUT,
        WIND_SITE, WIND_SUPPORT, WIND_ROTOR, TURBINE_SHAFT, TURBINE_COOLING,
        TURBINE_SHARED, TURBINE_LONG, TURBINE_STEAM,
        SOLAR_FOCUS, SOLAR_DARK, SOLAR_WATER, HEAD_INTAKE, HEAD_DRAIN;

        private static final Signal[] CODES = values();
        static {
            if (CODES.length > 32) throw new IllegalStateException("Supply audit condition exceeds five bits");
        }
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
        /// Five-bit condition plus one far-side marker in existing flags.
        /// Older servers leave both fields zero.
        out.writeByte((partial ? 1 : 0) | (lunarJ >= 0 ? 2 : 0) | (signal.ordinal() << 2) | (remote ? 128 : 0));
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
                (flags & 2) != 0 ? in.readVarLong() : -1L, (flags & 2) != 0 ? in.readVarInt() : 0, Signal.from((flags >>> 2) & 31), (flags & 128) != 0);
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
        /// Above a governor the source sees just the admitted quota. Below it
        /// the selected wire can still be short, even if the plant has headroom.
        var branch = PowerCircuit.meter(level);
        branch.include(tap.asLong());
        int delivered = sources.readings.actualJ() * 2, requested = sources.readings.requestedJ() * 2;
        int missing = (branch.requestedJ() - branch.actualJ()) * 2;
        boolean shortfall = missing > 0 || requested > delivered;
        var signal = sources.localSignal(result, shortfall);
        if (signal == Signal.NONE) signal = sources.crossing(shortfall);
        boolean partial = sources.partial || result == PowerCableBlock.Finding.LENGTH_LIMIT
                || result == PowerCableBlock.Finding.NODE_LIMIT;
        return new SupplyAudit(tap.immutable(), sources.capacity, delivered - sources.support,
                sources.support, requested, sources.reserve, branch.actualJ() * 2, missing, partial,
                sources.lunarJ, sources.lunarW, signal, sources.remote);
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
        private boolean partial, remote;
        private @Nullable BlockPos mast;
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
                    if (PowerCircuit.laneW(level, step.pos(), step.lane()) >= 2 * FeederGovernorBlock.limit(state)) {
                        wire = Signal.LIMITER;
                        return;
                    }
                } else if (wire == Signal.NONE
                        && PowerCircuit.laneW(level, step.pos(), step.lane()) >= Electrical.CABLE_W)
                    wire = Signal.TRUNK;
            }
        }

        private Signal localSignal(PowerCableBlock.Finding result, boolean shortfall) {
            if (outlets.isEmpty() && result == PowerCableBlock.Finding.OPEN_SWITCH) return Signal.SWITCH;
            if (shortfall && wire != Signal.NONE) return wire;
            if (stop != Signal.NONE) return stop;
            if (capacity == 0 && reserve == 0 && support == 0) return Signal.EMPTY_RESERVE;
            return Signal.NONE;
        }

        /// The consumer side counts imports, not the distant generators
        /// a second time. Inspect just one incoming span and its paired
        /// winding, and only to explain an unmet or completely idle feed.
        private Signal crossing(boolean shortfall) {
            if (mast == null || !shortfall && readings.actualJ() > 0) return Signal.NONE;
            if (!level.isAreaLoaded(mast, PowerDisconnectBlock.SIGNAL_RADIUS)) return unavailable();
            if (level.hasNeighborSignal(mast)) return Signal.LOCKED;
            var state = level.getBlockState(mast);
            var run = SpanMastBlock.survey(level, mast, state, true);
            if (!run.linked()) return switch (run.cause()) {
                case EMPTY -> Signal.SPAN_MISSING;
                case BLOCKED, OBSTRUCTED -> Signal.SPAN_BLOCKED;
                case FACING, SAME, CLOSE -> Signal.SPAN_ALIGNMENT;
                case NO_MATE, BASE -> Signal.SPAN_WINDING;
                case UNLOADED -> unavailable();
                case CLEAR -> Signal.NONE;
            };
            var feed = mast.relative(state.getValue(SpanMastBlock.FACING).getOpposite(), run.length());
            var cause = feeder(feed, shortfall);
            if (run.bus() == SpanMastBlock.Bus.PARALLEL) {
                var other = feeder(state.getBlock() instanceof WindingBlock ? feed.below() : feed.above(), shortfall);
                /// Either feeder can carry a parallel line. Do not raise an
                /// alarm for a deliberately idle backup with a working peer.
                if (other == Signal.NONE || cause == Signal.NONE) return Signal.NONE;
            }
            remote = cause != Signal.NONE;
            return cause;
        }

        private Signal feeder(BlockPos pos, boolean shortfall) {
            if (!PowerCableBlock.activePosition(level, pos)
                    || !level.isAreaLoaded(pos, PowerDisconnectBlock.SIGNAL_RADIUS)) return unavailable();
            if (level.hasNeighborSignal(pos)) return Signal.LOCKED;
            /// Starting at a sending head, traverse excludes other masts,
            /// just like a real crossing. No simulation or slot reservation.
            var other = new Sources(level);
            var result = PowerCableBlock.inspectSources(level, pos, level.getBlockState(pos), other);
            partial |= other.partial || result == PowerCableBlock.Finding.LENGTH_LIMIT
                    || result == PowerCableBlock.Finding.NODE_LIMIT;
            if (other.outlets.isEmpty() && result == PowerCableBlock.Finding.NO_CONTACT) return Signal.SPAN_INPUT;
            return other.localSignal(result, shortfall);
        }

        private Signal unavailable() {
            partial = true;
            return Signal.NONE;
        }

        /// Read the most recent optical sweep or runner stroke. A meter must
        /// not repeat a hydraulic route, focus all mirrors or spend hot sand.
        private Signal intermittent(BlockPos pos) {
            if (!level.isAreaLoaded(pos, 2)) return unavailable();
            if (level.hasNeighborSignal(pos)) return Signal.LOCKED;
            var machine = TransportBlockEntity.present(level, pos);
            if (machine instanceof HeadRunnerBlock.Spindle runner) {
                if (runner.joules() > 0) return Signal.NONE;
                return switch (runner.stage()) {
                    case IDLE, FLOW, SPILL -> Signal.NONE;
                    case HOLD -> Signal.LOCKED;
                    case EMPTY, LOCKED, SEAT, CREST -> Signal.HEAD_INTAKE;
                    case OUTLET, RANGE, LOOP, FULL -> Signal.HEAD_DRAIN;
                };
            }
            if (!(machine instanceof ProcessBuffer tank)) return unavailable();
            if (tank.joules() > 0) return Signal.NONE;
            var field = tank.sun;
            if (field.height() == 0) {
                // A newly assembled receiver can be waiting for its first sweep.
                return SolarField.roof(level, pos) == 0 ? Signal.SOLAR_FOCUS : Signal.NONE;
            }
            if (field.plates() == 0) {
                return (field.issues() & SolarArc.OFFLINE) != 0 ? unavailable() : Signal.SOLAR_FOCUS;
            }
            if (tank.waterMb() == 0) return Signal.SOLAR_WATER;
            // The sand bed can keep supplying power in the dark. A paid stroke
            // is not a shortage just because it used the last joule in the drum.
            return field.light() == 0 && PowerCircuit.actualW(level, pos) == 0 ? Signal.SOLAR_DARK : Signal.NONE;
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
            if (state.getBlock() instanceof WindFootBlock) {
                if(level.hasNeighborSignal(pos)) { if(stop==Signal.NONE)stop=Signal.LOCKED; return false; }
                var heads=WindFarm.heads(level,pos);
                if(heads.isEmpty() && stop==Signal.NONE)stop=Signal.WIND_SUPPORT;
                for(var head:heads)if(visit(link,head,level.getBlockState(head),output))return true;
                return false;
            }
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
            if (PowerCableBlock.storageHead(state) || block instanceof SwitchyardBlock.Feeder || block instanceof CapacitorTapBlock || SpanMastBlock.supplies(state)) {
                support += (readings.actualJ() - before) * 2;
                if (mast == null && SpanMastBlock.supplies(state)) mast = pos.immutable();
                if(block instanceof SwitchyardBlock.Feeder){
                    var r=Switchyard.rack(level,pos);if(r!=null)reserve=Math.max(reserve,0)+r.uniqueJ(level,counted);
                } else if (block instanceof PowerAccumulatorBlock || block instanceof CapacitorTapBlock) {
                    reserve = Math.max(reserve, 0) + EnergyBuffer.storedJ(level, pos, state);
                    var bank = block instanceof CapacitorTapBlock ? CapacitorTapBlock.rack(level, pos, state)
                            : CapacitorBus.attached(level, pos);
                    if (bank != null) {
                        reserve += bank.uniqueJ(level, counted);
                        partial |= bank.partial();
                    }
                } else if (block instanceof GravityWinchBlock) {
                    var mass = GravityWinchBlock.at(level, pos);
                    reserve = Math.max(reserve, 0) + (mass == null ? 0 : mass.joules());
                }
            } else if (block instanceof ExhaustTurbineBlock) {
                var bank = ExhaustBank.inspect(level, pos);
                capacity += bank.ratedW();
                if (stop == Signal.NONE) stop = switch (bank.stage) {
                    case COLD -> unavailable();
                    case HELD -> level.isAreaLoaded(pos, 2) ? Signal.LOCKED : unavailable();
                    case LEFT, RIGHT, ALIGN, CORE -> Signal.TURBINE_SHAFT;
                    case CAP, BLOCKED -> Signal.TURBINE_COOLING;
                    case SHARED -> Signal.TURBINE_SHARED;
                    case LONG -> Signal.TURBINE_LONG;
                    case READY, HALF -> EnergyBuffer.storedJ(level, pos, state) == 0
                            ? Signal.TURBINE_STEAM : Signal.NONE;
                };
            } else if (block instanceof PowerPlant plant) {
                capacity += plant.installedW(level,pos,state);
                if (stop == Signal.NONE && (block instanceof SunwellBlock || block instanceof HeadRunnerBlock))
                    stop = intermittent(pos);
            } else if (block instanceof SteamGeneratorBlock) capacity += Electrical.STEAM_W;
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
            } else if (block instanceof RidgeTurbineBlock) {
                capacity += RidgeTurbineBlock.installedWatts(level,pos,state);
                if (stop == Signal.NONE) stop = switch (RidgeTurbineBlock.phase(level, pos, state)) {
                    case READY, COOLING -> Signal.NONE;
                    case WORLD, HEIGHT, RIDGE -> Signal.WIND_SITE;
                    case TOWER -> Signal.WIND_SUPPORT;
                    case CLEARANCE, SKY, BLOCKED_SWEEP, SHARED_SWEEP, NO_SAILS, UNBALANCED, SPAN_LIMIT -> Signal.WIND_ROTOR;
                    case PAUSED -> Signal.LOCKED;
                    case UNLOADED -> unavailable();
                };
            }
            return false;
        }
    }
}
