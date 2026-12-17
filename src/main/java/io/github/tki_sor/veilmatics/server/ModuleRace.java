package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.simulation.ModuleSpan;
import io.github.tki_sor.veilmatics.simulation.TrialDial;
import io.github.tki_sor.veilmatics.simulation.TrialDial.Delay;
import io.github.tki_sor.veilmatics.simulation.TrialDial.Mark;
import io.github.tki_sor.veilmatics.simulation.TrialDial.Strip;
import io.netty.buffer.ByteBuf;
import io.netty.handler.codec.DecoderException;
import java.util.ArrayList;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;

/// Deliberately no coordinates or client-provided counts, apart from the
/// identity of the displayed copy. Sample only a paid or surveyed station.
public final class ModuleRace {
    private ModuleRace() {}

    public enum Op { RESUME, START, POLL, STOP }
    public enum Status { EMPTY, LIVE, COMPLETE, STALE, RANGE, CHANGED, BUSY, LOST, TIMEOUT }

    public static boolean supports(int machine) {
        return machine > 0 && Item.byId(machine) instanceof BlockItem tool && supports(tool.getBlock());
    }

    static boolean supports(Block machine) {
        return machine instanceof MechanicalPressBlock || machine instanceof JigTableBlock
                || machine instanceof CrystalRetortBlock
                || machine instanceof ElectricWorkshopBlock || machine instanceof AlloyFurnaceBlock
                || machine instanceof BlastFoundryBlock || machine instanceof CharcoalKilnBlock
                || machine instanceof WireMillBlock || machine instanceof MineralMillBlock || machine instanceof SwageBlock;
    }

    public record Ask(int run, long ticket, int copies, int previous,
                      int station, int duration, int op) implements CustomPacketPayload {
        static final Type<Ask> TYPE = new Type<>(ModuleNet.id("module_watch"));
        static final StreamCodec<ByteBuf, Ask> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, Ask::run, ByteBufCodecs.VAR_LONG, Ask::ticket,
                ByteBufCodecs.VAR_INT, Ask::copies, ByteBufCodecs.VAR_INT, Ask::previous,
                ByteBufCodecs.VAR_INT, Ask::station, ByteBufCodecs.VAR_INT, Ask::duration,
                ByteBufCodecs.VAR_INT, Ask::op, Ask::new);
        @Override public Type<Ask> type() { return TYPE; }

        boolean valid() {
            return run > 0 && ticket > 0 && copies >= 0 && previous >= 0
                    && previous < Math.min(ModuleTrial.COPIES, Math.max(copies, 1))
                    && station >= 0 && station < ModuleSpan.CELLS && TrialDial.duration(duration)
                    && op >= 0 && op < Op.values().length;
        }
    }

    /// A is the original line and B the selected copy. A saved drawing has
    /// no position until the first real stamp; omitted does not mean zero.
    public record Sheet(int run, Status status, int duration, int ticks,
                        Strip source, Strip copy, Strip prior) implements CustomPacketPayload {
        public static final Type<Sheet> TYPE = new Type<>(ModuleNet.id("module_strip"));
        static final StreamCodec<ByteBuf, Sheet> CODEC = StreamCodec.of(ModuleRace::write, ModuleRace::read);
        @Override public Type<Sheet> type() { return TYPE; }
        static Sheet empty(Ask ask, Status status) {
            return new Sheet(ask.run, status, ask.duration, 0, Strip.ABSENT, Strip.ABSENT, Strip.ABSENT);
        }
        boolean finished() { return status == Status.COMPLETE; }
    }

    private static void write(ByteBuf bytes, Sheet value) {
        var b = new FriendlyByteBuf(bytes);
        b.writeVarInt(value.run);
        b.writeByte(value.status.ordinal());
        b.writeVarInt(value.duration);
        b.writeVarInt(value.ticks);
        write(b, value.source);
        write(b, value.copy);
        write(b, value.prior);
    }

    private static void write(FriendlyByteBuf b, Strip strip) {
        b.writeBoolean(strip.present());
        if (!strip.present()) return;
        b.writeVarInt(strip.product());
        b.writeBoolean(strip.wired());
        for (var mark : strip.marks()) {
            b.writeVarInt(mark.pieces());
            b.writeVarInt(mark.joules());
        }
        b.writeByte(strip.why().ordinal());
        b.writeByte(strip.samples());
        b.writeByte(strip.held());
        b.writeVarInt(strip.missing());
        b.writeByte(strip.materialHits());
    }

    private static Sheet read(ByteBuf bytes) {
        var b = new FriendlyByteBuf(bytes);
        int run = b.readVarInt(), status = b.readUnsignedByte();
        int duration = b.readVarInt(), ticks = b.readVarInt();
        if (run <= 0 || status >= Status.values().length || !TrialDial.duration(duration)
                || ticks < 0 || ticks > duration) throw new DecoderException("Invalid module trial");
        return new Sheet(run, Status.values()[status], duration, ticks, strip(b), strip(b), strip(b));
    }

    private static Strip strip(FriendlyByteBuf b) {
        if (!b.readBoolean()) return Strip.ABSENT;
        int product = b.readVarInt();
        boolean wired = b.readBoolean();
        var list = new ArrayList<Mark>(TrialDial.COLUMNS);
        for (int i = 0; i < TrialDial.COLUMNS; i++) list.add(new Mark(b.readVarInt(), b.readVarInt()));
        int delay = b.readUnsignedByte();
        if (delay >= Delay.values().length) throw new DecoderException("Invalid trial reason");
        return new Strip(product, wired, list, Delay.values()[delay], b.readUnsignedByte(),
                b.readUnsignedByte(), b.readVarInt(), b.readUnsignedByte());
    }
}
