package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.simulation.CircuitTrace;
import io.github.tki_sor.veilmatics.simulation.FlowReadings;
import io.netty.handler.codec.DecoderException;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/// One route is three bytes of local geometry and a volume VarInt. No hidden inventories or recipes.
public record WaterSweep(BlockPos centre, long tick, int tracked, long[] samples) implements CustomPacketPayload {
    public static final Type<WaterSweep> TYPE = new Type<>(
            Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "pipe_traces"));
    public static final StreamCodec<RegistryFriendlyByteBuf, WaterSweep> CODEC = StreamCodec.ofMember(
            WaterSweep::write, WaterSweep::read);

    private void write(RegistryFriendlyByteBuf out) {
        out.writeBlockPos(centre);
        out.writeVarLong(tick);
        // All chunks tracked is the usual case and takes just one byte.
        out.writeVarInt(tracked ^ FlowReadings.Coverage.ALL);
        out.writeVarInt(samples.length);
        for (long sample : samples) {
            out.writeMedium(FlowReadings.route(sample));
            out.writeVarInt(FlowReadings.amount(sample));
        }
    }

    private static WaterSweep read(RegistryFriendlyByteBuf in) {
        BlockPos origin = in.readBlockPos();
        long at = in.readVarLong();
        int tracked = in.readVarInt() ^ FlowReadings.Coverage.ALL;
        int count = in.readVarInt();
        if (at < 0 || (tracked & ~FlowReadings.Coverage.ALL) != 0 || count < 0 || count > CircuitTrace.LIMIT)
            throw new DecoderException("Invalid pipe trace header");
        var entries = new long[count];
        for (int i = 0; i < count; i++) {
            int address = in.readUnsignedMedium();
            int amount = in.readVarInt();
            if (!FlowReadings.valid(address) || amount <= 0)
                throw new DecoderException("Invalid pipe trace event");
            entries[i] = FlowReadings.measured(address, amount);
        }
        return new WaterSweep(origin, at, tracked, entries);
    }
    @Override public Type<WaterSweep> type() { return TYPE; }
}
