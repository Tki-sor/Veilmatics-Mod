package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.server.ModuleBench.Stop;
import io.github.tki_sor.veilmatics.simulation.ModuleSpan;
import io.netty.buffer.ByteBuf;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.world.level.block.Rotation;

/// A read ticket identifies an actor's own field book, never an arbitrary
/// block to inspect. No inventory, machine tag or caller-supplied coordinates.
public final class ModuleTrial {
    private ModuleTrial() {}

    public static final int COPIES = 8;

    public record Ask(int sequence, long ticket, int previous) implements CustomPacketPayload {
        static final Type<Ask> TYPE = new Type<>(ModuleNet.id("module_compare"));
        static final StreamCodec<ByteBuf, Ask> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, Ask::sequence, ByteBufCodecs.VAR_LONG, Ask::ticket,
                ByteBufCodecs.VAR_INT, Ask::previous, Ask::new);

        @Override public Type<Ask> type() { return TYPE; }
    }

    public record Station(BlockPos offset, int machine, boolean supply,
                          ModuleBench initial, ModuleBench origin, ModuleBench copy) {}

    public record Log(int sequence, long ticket, int count, int previous, BlockPos origin,
                      BlockPos copy, Rotation turn, List<Station> stations) implements CustomPacketPayload {
        public static final Type<Log> TYPE = new Type<>(ModuleNet.id("module_run"));
        static final StreamCodec<ByteBuf, Log> CODEC = StreamCodec.of(ModuleTrial::write, ModuleTrial::read);

        @Override public Type<Log> type() { return TYPE; }

        public int number() { return count - previous; }

        public boolean invalid() { return ticket <= 0; }
    }

    private static void write(ByteBuf bytes, Log log) {
        var b = new FriendlyByteBuf(bytes);
        b.writeVarInt(log.sequence).writeVarLong(log.ticket);
        b.writeVarInt(log.count).writeByte(log.previous);
        b.writeBlockPos(log.origin).writeBlockPos(log.copy).writeEnum(log.turn);
        b.writeVarInt(log.stations.size());
        for (var row : log.stations) {
            b.writeByte(row.offset.getX()).writeByte(row.offset.getY()).writeByte(row.offset.getZ());
            b.writeVarInt(row.machine).writeBoolean(row.supply);
            gauge(b, row.initial);
            gauge(b, row.origin);
            if (log.count > 0) gauge(b, row.copy);
        }
    }

    private static void gauge(FriendlyByteBuf b, ModuleBench sample) {
        b.writeVarInt(sample.itemId()).writeVarInt(sample.watts() + 1).writeByte(sample.sampleTicks());
        b.writeVarInt(sample.items()).writeVarInt(sample.batches()).writeVarInt(sample.milliItemsPerMinute());
        b.writeEnum(sample.stop()).writeVarInt(sample.supply());
    }

    private static ModuleBench gauge(FriendlyByteBuf b) {
        int id = b.readVarInt(), watts = b.readVarInt() - 1, ticks = b.readUnsignedByte();
        int items = b.readVarInt(), batches = b.readVarInt(), rate = b.readVarInt();
        var stop = b.readEnum(Stop.class);
        int supply = b.readVarInt();
        if (id < 0 || watts < -1 || ticks > 80 || items < 0 || batches < 0 || rate < 0 || supply < 0)
            throw new IllegalArgumentException("Invalid station reading");
        return new ModuleBench(id, watts, ticks, items, batches, rate, stop, supply);
    }

    private static Log read(ByteBuf bytes) {
        var b = new FriendlyByteBuf(bytes);
        int sequence = b.readVarInt();
        long ticket = b.readVarLong();
        int count = b.readVarInt(), previous = b.readUnsignedByte();
        var origin = b.readBlockPos();
        var copy = b.readBlockPos();
        var turn = b.readEnum(Rotation.class);
        int size = b.readVarInt();
        if (count < 0 || previous >= COPIES || previous >= Math.max(count, 1)
                || size < 0 || size > ModuleSpan.CELLS) throw new IllegalArgumentException("Invalid trial length");
        var stations = new ArrayList<Station>(size);
        for (int i = 0; i < size; i++) {
            var offset = new BlockPos(b.readByte(), b.readByte(), b.readByte());
            if (!ModuleSpan.allowed(offset.getX(), offset.getY(), offset.getZ()))
                throw new IllegalArgumentException("Invalid trial station");
            stations.add(new Station(offset, b.readVarInt(), b.readBoolean(), gauge(b), gauge(b),
                    count > 0 ? gauge(b) : ModuleBench.NONE));
        }
        return new Log(sequence, ticket, count, previous, origin, copy, turn, List.copyOf(stations));
    }
}
