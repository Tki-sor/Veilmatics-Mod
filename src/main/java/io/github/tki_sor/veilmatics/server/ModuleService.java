package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.server.ModuleNet.Material;
import io.github.tki_sor.veilmatics.simulation.ModuleSpan;
import io.netty.buffer.ByteBuf;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/// The client cannot choose the affected positions. Only an on-site survey
/// can be serviced. Shelf drawings and prospective copies have no authority.
public final class ModuleService {
    private ModuleService() {}
    public enum Job {
        DRIVES, RECOVER, GRIPPERS;

        private static final Job[] ALL = values();
        private static Job decode(int id) {
            if (id < 0 || id >= ALL.length) throw new IllegalArgumentException("Unknown service operation");
            return ALL[id];
        }
    }

    public enum Result {
        READY, DONE, REDRAW, CHANGED, DENIED, RANGE, BUSY, ATTACHED, NO_ROOM, SHORT, FINISHED;

        public String title() {
            return "module.veilmatics.service." + name().toLowerCase(java.util.Locale.ROOT);
        }
    }

    public record Ask(int serial, long ticket, Job job, int accept) implements CustomPacketPayload {
        static final Type<Ask> TYPE = new Type<>(ModuleNet.id("module_order"));
        static final StreamCodec<ByteBuf, Ask> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, Ask::serial, ByteBufCodecs.VAR_LONG, Ask::ticket,
                ByteBufCodecs.VAR_INT.map(Job::decode, Job::ordinal), Ask::job,
                ByteBufCodecs.VAR_INT, Ask::accept, Ask::new);
        @Override public Type<Ask> type() { return TYPE; }
    }

    /// The original pin and the first rejected position are client-visible
    /// *only* after that player has surveyed those parts. No inventory data.
    public record Quote(int serial, long ticket, Job job, Result result, BlockPos problem,
                        int count, int fitted, boolean creative, List<Material> parts)
            implements CustomPacketPayload {
        public static final Type<Quote> TYPE = new Type<>(ModuleNet.id("module_invoice"));
        static final StreamCodec<ByteBuf, Quote> CODEC = StreamCodec.of(ModuleService::write, ModuleService::read);
        @Override public Type<Quote> type() { return TYPE; }

        static Quote failure(Ask ask, Result outcome, BlockPos where) {
            return new Quote(ask.serial, ask.ticket, ask.job, outcome, where, 0, 0, false, List.of());
        }
    }

    private static void write(ByteBuf out, Quote r) {
        var b = new FriendlyByteBuf(out);
        b.writeVarInt(r.serial).writeVarLong(r.ticket).writeEnum(r.job).writeEnum(r.result);
        b.writeBlockPos(r.problem).writeVarInt(r.count).writeVarInt(r.fitted).writeBoolean(r.creative);
        b.writeVarInt(r.parts.size());
        for (var row : r.parts) b.writeVarInt(row.item()).writeVarInt(row.count()).writeVarInt(row.held());
    }

    private static Quote read(ByteBuf in) {
        var b = new FriendlyByteBuf(in);
        int serial = b.readVarInt();
        long ticket = b.readVarLong();
        var job = b.readEnum(Job.class);
        var result = b.readEnum(Result.class);
        var p = b.readBlockPos();
        int count = b.readVarInt(), fitted = b.readVarInt();
        boolean creative = b.readBoolean();
        int size = b.readVarInt();
        if (size < 0 || size > ModuleSpan.CELLS * 2 || fitted < 0 || count < 0
                || count > ModuleSpan.CELLS || fitted > ModuleSpan.CELLS - count)
            throw new IllegalArgumentException("Invalid service invoice");
        var list = new ArrayList<Material>(size);
        for (int i = 0; i < size; i++)
            list.add(new Material(b.readVarInt(), b.readVarInt(), b.readVarInt()));
        return new Quote(serial, ticket, job, result, p, count, fitted, creative, List.copyOf(list));
    }
}
