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
                          long lunarJ, int lunarW) implements CustomPacketPayload {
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
        out.writeByte((partial ? 1 : 0) | (lunarJ >= 0 ? 2 : 0));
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
                (flags & 2) != 0 ? in.readVarLong() : -1L, (flags & 2) != 0 ? in.readVarInt() : 0);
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
        boolean partial = sources.full || result == PowerCableBlock.Finding.LENGTH_LIMIT
                || result == PowerCableBlock.Finding.NODE_LIMIT;
        /// Above a governor the source sees just the admitted quota. Below it
        /// the selected wire can still be short, even if the plant has headroom.
        var branch = PowerCircuit.meter(level);
        branch.include(tap.asLong());
        return new SupplyAudit(tap.immutable(), sources.capacity, sources.readings.actualJ() * 2 - sources.support,
                sources.support, sources.readings.requestedJ() * 2, sources.reserve,
                branch.actualJ() * 2, (branch.requestedJ() - branch.actualJ()) * 2, partial,
                sources.lunarJ, sources.lunarW);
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
        private boolean full;

        Sources(ServerLevel level) {
            this.level = level;
            readings = PowerCircuit.meter(level);
        }

        @Override
        public boolean visit(PowerCableBlock.Link link, BlockPos pos, BlockState state, Direction output) {
            if (!outlets.add(pos.asLong())) return false;
            if (outlets.size() > 32) {
                full = true;
                return true;
            }
            int before = readings.actualJ();
            readings.include(pos.asLong());
            var block = state.getBlock();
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
