package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.simulation.ModulePlot;
import io.github.tki_sor.veilmatics.simulation.ModuleSpan;
import io.netty.buffer.ByteBuf;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.Direction;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import org.jspecify.annotations.Nullable;

/// Small card index. Nothing from a client specifies a player, machinery, a
/// block state, an item ID or a note. A request to fetch returns a new,
/// unpaid survey; only a subsequent normal site check can mint a quote.
public final class ModuleShelf {
    private ModuleShelf() {}
    public static final int SLOTS = 6, NAME = 24;
    public enum Command { BROWSE, KEEP, TAKE, ERASE }
    public enum Result { BROWSED, KEPT, TAKEN, ERASED, CHANGED, EXPIRED, DAMAGED, FORBIDDEN }

    /// The anchor is a local address in the rotated thumbnail. In older
    /// saves its absence means the first corner, even if that is air.
    public record Binding(int turns, int gap, Direction repeat, int anchor) {
        public static final Binding DEFAULT = new Binding(0, 1, Direction.SOUTH);
        public Binding(int turns, int gap, Direction repeat) {
            this(turns,gap,repeat,-1);
        }
        public Binding {
            if (turns < 0 || turns > 3 || gap < 0 || gap > 32 || repeat.getAxis().isVertical()
                    || anchor < -1 || anchor >= ModulePlot.ADDRESSES)
                throw new IllegalArgumentException("Invalid module layout");
        }
    }

    public record Card(int slot, String name, Binding layout, int icon, int cells,
                       int width, int height, int depth, int demand, List<Integer> rows) {
        public boolean damaged() { return cells == 0; }
    }

    public record Ask(int serial, Command command, int slot, long revision, long ticket,
                      Binding layout, String name) implements CustomPacketPayload {
        static final Type<Ask> TYPE = new Type<>(ModuleNet.id("module_shelf"));
        static final StreamCodec<ByteBuf, Ask> CODEC = StreamCodec.of(ModuleShelf::writeAsk, ModuleShelf::readAsk);
        @Override public Type<Ask> type() { return TYPE; }
    }

    public record Index(int serial, Result result, long revision, int slot, List<Card> cards,
                        ModuleNet.@Nullable Report plan) implements CustomPacketPayload {
        public static final Type<Index> TYPE = new Type<>(ModuleNet.id("module_cards"));
        static final StreamCodec<ByteBuf, Index> CODEC = StreamCodec.of(ModuleShelf::write, ModuleShelf::read);
        @Override public Type<Index> type() { return TYPE; }

        public @Nullable Card at(int index) {
            for (var card : cards) if (card.slot() == index) return card;
            return null;
        }
    }

    public static boolean label(String name) {
        return name.length() <= NAME && name.codePoints().noneMatch(c -> c == '§'
                || Character.isISOControl(c) || Character.getType(c) == Character.FORMAT
                || Character.getType(c) == Character.LINE_SEPARATOR || Character.getType(c) == Character.PARAGRAPH_SEPARATOR
                || Character.getType(c) == Character.SURROGATE);
    }

    private static void binding(FriendlyByteBuf b, Binding value) {
        b.writeByte(value.turns);
        b.writeByte(value.gap);
        b.writeEnum(value.repeat);
        b.writeShort(value.anchor);
    }

    private static Binding binding(FriendlyByteBuf b) {
        return new Binding(b.readUnsignedByte(), b.readUnsignedByte(), b.readEnum(Direction.class), b.readShort());
    }

    private static void writeAsk(ByteBuf bytes, Ask ask) {
        var b = new FriendlyByteBuf(bytes);
        b.writeVarInt(ask.serial).writeEnum(ask.command).writeByte(ask.slot);
        b.writeVarLong(ask.revision).writeVarLong(ask.ticket);
        binding(b, ask.layout);
        b.writeUtf(ask.name, NAME);
    }

    private static Ask readAsk(ByteBuf bytes) {
        var b = new FriendlyByteBuf(bytes);
        return new Ask(b.readVarInt(), b.readEnum(Command.class), b.readUnsignedByte(),
                b.readVarLong(), b.readVarLong(), binding(b), b.readUtf(NAME));
    }

    private static void write(ByteBuf bytes, Index reply) {
        var b = new FriendlyByteBuf(bytes);
        b.writeVarInt(reply.serial).writeEnum(reply.result).writeVarLong(reply.revision);
        b.writeByte(reply.slot).writeByte(reply.cards.size());
        for (var card : reply.cards) {
            b.writeByte(card.slot);
            b.writeUtf(card.name, NAME);
            binding(b, card.layout);
            b.writeVarInt(card.icon).writeVarInt(card.cells);
            b.writeByte(card.width).writeByte(card.height).writeByte(card.depth);
            b.writeVarInt(card.demand);
            for (int bits : card.rows) b.writeInt(bits);
        }
        if (reply.plan != null) ModuleNet.Report.CODEC.encode(bytes, reply.plan);
    }

    private static Index read(ByteBuf bytes) {
        var b = new FriendlyByteBuf(bytes);
        int serial = b.readVarInt();
        var result = b.readEnum(Result.class);
        long revision = b.readVarLong();
        int slot = b.readUnsignedByte(), count = b.readUnsignedByte(), seen = 0;
        if (slot >= SLOTS || count > SLOTS || revision < 0)
            throw new IllegalArgumentException("Invalid shelf index");
        var cards = new ArrayList<Card>(count);
        for (int i=0; i<count; i++) {
            int id = b.readUnsignedByte();
            String name = b.readUtf(NAME);
            var layout = binding(b);
            int icon = b.readVarInt(), cells = b.readVarInt();
            int width = b.readUnsignedByte(), height = b.readUnsignedByte(), depth = b.readUnsignedByte();
            int demand = b.readVarInt();
            if (id >= SLOTS || (seen & 1 << id) != 0 || !label(name) || icon < 0 || demand < 0
                    || cells < 0 || cells > ModuleSpan.CELLS || width > ModuleSpan.SIDE
                    || height > ModuleSpan.HEIGHT || depth > ModuleSpan.SIDE
                    || width * height * depth < cells || width * height * depth > ModuleSpan.VOLUME)
                throw new IllegalArgumentException("Invalid blueprint thumbnail");
            seen |= 1 << id;
            var rows = new ArrayList<Integer>(depth);
            for (int row=0; row<depth; row++) rows.add(b.readInt());
            int anchor = layout.anchor();
            if (anchor >= 0 && (ModulePlot.eastOf(anchor) >= width || ModulePlot.floorOf(anchor) >= height
                    || ModulePlot.southOf(anchor) >= depth
                    || (rows.get(ModulePlot.southOf(anchor)) & (1 << ModulePlot.eastOf(anchor))) == 0))
                throw new IllegalArgumentException("Blueprint anchor off card");
            cards.add(new Card(id, name, layout, icon, cells, width, height, depth, demand, List.copyOf(rows)));
        }
        var plan = result == Result.TAKEN ? ModuleNet.Report.CODEC.decode(bytes) : null;
        return new Index(serial, result, revision, slot, List.copyOf(cards), plan);
    }
}
