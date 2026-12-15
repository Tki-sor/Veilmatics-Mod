package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.simulation.CircuitTrace;
import io.netty.handler.codec.DecoderException;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

public record PowerSweep(BlockPos origin, int[] samples) implements CustomPacketPayload {
    public static final Type<PowerSweep> TYPE = new Type<>(
            Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "meter_traces"));
    static final StreamCodec<RegistryFriendlyByteBuf, PowerSweep> CODEC = StreamCodec.ofMember(
            PowerSweep::write, PowerSweep::read);

    private void write(RegistryFriendlyByteBuf out) {
        out.writeBlockPos(origin);
        out.writeVarInt(samples.length);
        for (int sample : samples) out.writeInt(sample);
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
        return new PowerSweep(origin, samples);
    }

    @Override public Type<PowerSweep> type() { return TYPE; }
}
