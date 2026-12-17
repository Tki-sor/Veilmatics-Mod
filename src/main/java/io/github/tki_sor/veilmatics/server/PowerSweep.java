package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.simulation.CircuitTrace;
import io.netty.handler.codec.DecoderException;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

public record PowerSweep(BlockPos origin, int[] samples, long[] endpoints) implements CustomPacketPayload {
    public static final Type<PowerSweep> TYPE = new Type<>(
            Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "meter_traces"));
    static final StreamCodec<RegistryFriendlyByteBuf, PowerSweep> CODEC = StreamCodec.ofMember(
            PowerSweep::write, PowerSweep::read);

    private void write(RegistryFriendlyByteBuf out) {
        out.writeBlockPos(origin);
        out.writeVarInt(samples.length);
        for (int sample : samples) out.writeInt(sample);
        out.writeBoolean(endpoints.length != 0);
        for (long pair : endpoints) {
            out.writeVarInt((int) (pair >>> 32));
            out.writeVarInt((int) pair);
        }
    }

    private static PowerSweep read(RegistryFriendlyByteBuf in) {
        BlockPos origin = in.readBlockPos();
        int count = in.readVarInt();
        if (count < 0 || count > CircuitTrace.LIMIT) throw new DecoderException("Invalid meter trace count");
        int[] samples = new int[count];
        for (int i = 0; i < count; i++) {
            int step = in.readInt();
            if (!CircuitTrace.valid(step)) throw new DecoderException("Invalid meter trace entry");
            samples[i] = step;
        }
        long[] endpoints = new long[in.readBoolean() ? count : 0];
        for (int i = 0; i < endpoints.length; ++i) {
            int from = in.readVarInt(), to = in.readVarInt();
            if (from < 0 || to < 0 || CircuitTrace.deficient(samples[i]) && (from != 0 || to != 0))
                throw new DecoderException("Invalid meter port");
            endpoints[i] = (long) from << 32 | to;
        }
        return new PowerSweep(origin, samples, endpoints);
    }

    @Override public Type<PowerSweep> type() { return TYPE; }
}
