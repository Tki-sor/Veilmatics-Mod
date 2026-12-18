package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.simulation.ModuleRow;
import io.github.tki_sor.veilmatics.simulation.ModuleSpan;
import io.netty.buffer.ByteBuf;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

/// Client -> server includes only two locations, a quarter-turn, row size, case opt-in and the
/// survey/quote numbers issued to that player. No material, NBT or state ID
/// can enter the world through this protocol.
@EventBusSubscriber(modid = Veilmatics.MOD_ID)
public final class ModuleNet {
    private ModuleNet() {}
    public enum Action {
        CAPTURE, REVIEW, BUILD, RELEASE, REFLECT, CAPTURE_PLANT;
        public boolean survey() { return capture() || this == REFLECT; }
        public boolean capture() { return this == CAPTURE || this == CAPTURE_PLANT; }
    }

    public record Request(int sequence, int action, long ticket, int quote, int turns,
                          BlockPos pin, BlockPos corner, boolean cases, ModuleRow row) implements CustomPacketPayload {
        public Request(int sequence, int action, long ticket, int quote, int turns, BlockPos pin, BlockPos corner,
                       boolean cases) {
            this(sequence, action, ticket, quote, turns, pin, corner, cases, ModuleRow.SINGLE);
        }
        public Request(int sequence, int action, long ticket, int quote, int turns, BlockPos pin, BlockPos corner) {
            this(sequence, action, ticket, quote, turns, pin, corner, false);
        }
        static final Type<Request> TYPE = new Type<>(id("module_cut"));
        private static final StreamCodec<ByteBuf, ModuleRow> ROW = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, ModuleRow::count, ByteBufCodecs.VAR_INT, ModuleRow::gap,
                ByteBufCodecs.BOOL, ModuleRow::alongX, ModuleRow::new);
        static final StreamCodec<ByteBuf, Request> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, Request::sequence, ByteBufCodecs.VAR_INT, Request::action,
                ByteBufCodecs.VAR_LONG, Request::ticket, ByteBufCodecs.VAR_INT, Request::quote,
                ByteBufCodecs.VAR_INT, Request::turns, BlockPos.STREAM_CODEC, Request::pin,
                BlockPos.STREAM_CODEC, Request::corner, ByteBufCodecs.BOOL, Request::cases, ROW, Request::row, Request::new);

        @Override public Type<Request> type() { return TYPE; }
    }

    /// Packed relative cell (14 bits), three 6-bit face sets, visual shell.
    /// Even the largest survey never includes a live block entity or tag.
    public record Ink(int key, BlockState shape, ModuleIssue issue, int pending, int joined, int conflict,
                      int layout, List<LoomPart> runs, boolean kept) {
        public Ink { runs = List.copyOf(runs); }

        public Ink(int key, BlockState shape, ModuleIssue issue, int pending, int joined, int conflict,
                   int layout,List<LoomPart> runs) {
            this(key,shape,issue,pending,joined,conflict,layout,runs,false);
        }

        public Ink(int key, BlockState shape, ModuleIssue issue, int pending, int joined, int conflict, int layout) {
            this(key,shape,issue,pending,joined,conflict,layout,List.of());
        }
        private static final Direction[] FACES = Direction.values();

        public Ink(int key, BlockState shape, ModuleIssue issue, int pending, int joined, int conflict) {
            this(key,shape,issue,pending,joined,conflict,0);
        }

        /// Three bits per configured role, in the stencil's stable order.
        /// The high stop bit distinguishes a row of DOWN ports from no data.
        /// Sent once on capture/recall, never with periodic site quotes.
        static int layout(@org.jspecify.annotations.Nullable MachinePorts ports) {
            if (ports == null || ports.type() == null) return 0;
            var roles = ports.type().roles();
            if (roles.size() > 10) throw new IllegalArgumentException("Stencil too large");
            int code = 1;
            for (int i = roles.size()-1; i >= 0; i--)
                code = code << 3 | ports.side(roles.get(i)).ordinal();
            return code;
        }

        static int readLayout(FriendlyByteBuf b, PortStencil type) {
            int value = b.readVarInt();
            if (value == 0) return 0;
            int bits = value;
            for (var ignored : type.roles()) {
                if ((bits & 7) >= FACES.length) throw new IllegalArgumentException("Invalid port direction");
                bits >>>= 3;
            }
            if (bits != 1) throw new IllegalArgumentException("Invalid port count");
            return value;
        }

        /// Never resolve against live world state: a saved machine may have
        /// moved since capture. All roles sharing the face remain visible.
        public int rolesOn(Direction side, Rotation turn) {
            if (layout == 0) return 0;
            var type = PortStencil.of(shape);
            if (type == null) return 0;
            int roles = 0, bits = layout;
            for (var role : type.roles()) {
                if (turn.rotate(FACES[bits & 7]) == side) roles |= 1 << role.ordinal();
                bits >>>= 3;
            }
            return roles;
        }

        /// The small flow mark describes a filed machine's output, not its
        /// casing front. Power takes precedence over tailwater on generators;
        /// only true splitters have two heads. A valve can flow either way.
        public int outlets(Rotation turn) {
            if (layout == 0) return 0;
            var type = PortStencil.of(shape);
            if (type == null || type == PortStencil.VALVE) return 0;
            var roles = type.roles();
            var main = roles.contains(MachinePorts.Role.POWER_OUT) ? MachinePorts.Role.POWER_OUT
                    : type == PortStencil.CRANK ? MachinePorts.Role.SHAFT : MachinePorts.Role.PRODUCT;
            int mark = faceBit(roles.indexOf(main), turn);
            if (type == PortStencil.WEIR || type == PortStencil.TWIN)
                mark |= faceBit(roles.indexOf(MachinePorts.Role.BYPRODUCT), turn);
            return mark;
        }

        /// Resolve a saved terminal without looking up another nearby
        /// machine or re-reading a six-direction mask once per direction.
        public int faceMask(MachinePorts.Role role, Rotation turn) {
            if (layout == 0) return 0;
            var type = PortStencil.of(shape);
            return type == null ? 0 : faceBit(type.roles().indexOf(role), turn);
        }

        private int faceBit(int index, Rotation turn) {
            if (index < 0) return 0;
            return 1 << turn.rotate(FACES[(layout >>> (index * 3)) & 7]).ordinal();
        }

        public BlockPos offset(ModuleSpan span, Rotation turn) {
            return new BlockPos(span.dx(key), span.dy(key), span.dz(key)).rotate(turn);
        }
        int sigil() { return key | pending << 14 | joined << 20 | conflict << 26; }
    }

    /// held includes the case debit, never unrelated kit contents.
    public record Material(int item, int count, int held, int boxed) {
        public Material(int item, int count, int held) { this(item, count, held, 0); }
        public Material {
            if (boxed < 0 || boxed > Math.min(count, held)) throw new IllegalArgumentException("Invalid case allocation");
        }
        public int loose() { return held - boxed; }
    }
    public record Capacity(int item, int milliPerMinute) {}
    public record Report(int sequence, Action action, long ticket, int turns, BlockPos pin, BlockPos problem,
                         ModuleIssue issue, ModuleSpan span, List<Ink> cells, List<Material> parts,
                         List<Capacity> products, List<ModuleForecast.Line> limits,
                         int watts, int supply, boolean creative)
            implements CustomPacketPayload {
        public static final Type<Report> TYPE = new Type<>(id("module_draft"));
        static final StreamCodec<ByteBuf, Report> CODEC = StreamCodec.of(ModuleNet::write, ModuleNet::read);
        @Override public Type<Report> type() { return TYPE; }

        /// A local geometry index. No extra survey or wire payload.
        public byte[] deckContacts() { return ModuleLinks.deckContacts(this); }

        public int kept() {
            int count=0;
            for(var cell:cells)if(cell.kept)++count;
            return count;
        }

        public int boxed() {
            int quantity = 0;
            for (var part : parts) quantity += part.boxed;
            return quantity;
        }

        public int missing() {
            if (creative) return 0;
            int count = 0;
            for (var row : parts) count += Math.max(0, row.count - row.held);
            return count;
        }
    }

    static Identifier id(String name) {
        return Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, name);
    }

    @SubscribeEvent public static void register(RegisterPayloadHandlersEvent event) {
        event.registrar("1").playToServer(ModuleRace.Ask.TYPE, ModuleRace.Ask.CODEC, ModuleSession::watch)
                .playToClient(ModuleRace.Sheet.TYPE, ModuleRace.Sheet.CODEC);
        event.registrar("11").playToServer(Request.TYPE, Request.CODEC, ModuleSession::receive)
                .playToClient(Report.TYPE, Report.CODEC)
                .playToServer(ModuleTrial.Ask.TYPE, ModuleTrial.Ask.CODEC, ModuleSession::compare)
                .playToClient(ModuleTrial.Log.TYPE, ModuleTrial.Log.CODEC)
                .playToServer(ModuleShelf.Ask.TYPE, ModuleShelf.Ask.CODEC, ModuleSession::browse)
                .playToClient(ModuleShelf.Index.TYPE, ModuleShelf.Index.CODEC)
                .playToServer(ModuleService.Ask.TYPE, ModuleService.Ask.CODEC, ModuleSession::service)
                .playToClient(ModuleService.Quote.TYPE, ModuleService.Quote.CODEC);
    }

    private static void write(ByteBuf out, Report r) {
        var b = new FriendlyByteBuf(out);
        b.writeVarInt(r.sequence).writeEnum(r.action).writeVarLong(r.ticket);
        b.writeByte(r.turns);
        b.writeBlockPos(r.pin).writeBlockPos(r.problem).writeEnum(r.issue);
        b.writeByte(r.span.x()); b.writeByte(r.span.y()); b.writeByte(r.span.z());
        b.writeVarInt(r.cells.size());
        for (var cell : r.cells) {
            b.writeInt(cell.sigil());
            // Use the low bit beside the state ID so the quote remains compact.
            b.writeVarInt(Block.getId(cell.shape) << 1 | (!r.action.survey() && cell.kept ? 1 : 0)).writeEnum(cell.issue);
            if (r.action.survey() && PortStencil.of(cell.shape) != null) b.writeVarInt(cell.layout);
            if (r.action.survey() && Conduits.is(cell.shape)) {
                b.writeVarInt(cell.runs.size());
                for (var part : cell.runs) {
                    b.writeVarInt(part.id());
                    b.writeShort(part.kind().ordinal() | part.x() << 2 | part.y() << 6 | part.z() << 10
                            | (part.fixed() ? 16384 : 0));
                    b.writeMedium(part.sides() | part.blocked() << 6 | part.input() << 12 | part.output() << 18);
                }
            }
        }
        b.writeVarInt(r.parts.size());
        for (var row : r.parts) b.writeVarInt(row.item).writeVarInt(row.count).writeVarInt(row.held).writeVarInt(row.boxed);
        b.writeVarInt(r.products.size());
        for (var product : r.products) b.writeVarInt(product.item).writeVarInt(product.milliPerMinute);
        if (r.action.survey()) {
            b.writeVarInt(r.limits.size());
            for (var cap : r.limits) {
                b.writeVarInt(cap.terminal()).writeVarInt(cap.limiting());
                b.writeVarInt(cap.materialId()).writeVarInt(cap.itemId());
                b.writeVarInt(cap.ratedMilli()).writeVarInt(cap.ceilingMilli());
            }
        }
        b.writeVarInt(r.watts).writeVarInt(r.supply).writeBoolean(r.creative);
    }

    private static int size(FriendlyByteBuf b, int cap) {
        int n = b.readVarInt();
        if (n < 0 || n > cap) throw new IllegalArgumentException("Invalid drawing length");
        return n;
    }

    /// Compact, display-only geometry on the initial survey. Repeated site
    /// checks and player requests never carry geometry or local identities.
    private static List<LoomPart> readRuns(FriendlyByteBuf b) {
        int count = size(b, LoomContents.LIMIT);
        var runs = new ArrayList<LoomPart>(count);
        var kinds = LoomPart.Kind.values();
        for (int i = 0; i < count; i++) {
            int id = b.readVarInt(), g = b.readUnsignedShort(), f = b.readUnsignedMedium();
            if ((g & 3) >= kinds.length || g >= 32768 || id <= 0)
                throw new IllegalArgumentException("Invalid conduit diagram");
            var p = new LoomPart(id, kinds[g & 3], g >> 2 & 15, g >> 6 & 15, g >> 10 & 15,
                    f & 63, f >> 6 & 63, f >> 12 & 63, f >>> 18, (g & 16384) != 0);
            if (!p.valid()) throw new IllegalArgumentException("Invalid conduit pin");
            runs.add(p);
        }
        return runs;
    }

    private static Report read(ByteBuf source) {
        var b = new FriendlyByteBuf(source);
        int sequence = b.readVarInt();
        var action = b.readEnum(Action.class);
        long ticket = b.readVarLong();
        int turns = b.readUnsignedByte();
        if (turns > 3) throw new IllegalArgumentException("Invalid drawing direction");
        var pin = b.readBlockPos();
        var problem = b.readBlockPos();
        var fault = b.readEnum(ModuleIssue.class);
        var span = new ModuleSpan(b.readByte(), b.readByte(), b.readByte());
        int count = size(b, ModuleSpan.CELLS);
        var cells = new ArrayList<Ink>(count);
        for (int i = 0; i < count; i++) {
            int value = b.readInt();
            int key = value & 16383;
            if (!span.valid(key)) throw new IllegalArgumentException("Invalid survey offset");
            int shell = b.readVarInt();
            var state = Block.stateById(shell >>> 1);
            boolean kept = !action.survey() && (shell & 1) != 0;
            var issue = b.readEnum(ModuleIssue.class);
            var type = action.survey() ? PortStencil.of(state) : null;
            cells.add(new Ink(key, state, issue, value >>> 14 & 63, value >>> 20 & 63, value >>> 26,
                    type == null ? 0 : Ink.readLayout(b,type),
                    action.survey() && Conduits.is(state) ? readRuns(b) : List.of(),kept));
        }
        count = size(b, 2 * ModuleSpan.CELLS);
        var parts = new ArrayList<Material>(count);
        for (int i = 0; i < count; i++)
            parts.add(new Material(b.readVarInt(), b.readVarInt(), b.readVarInt(), b.readVarInt()));
        count = size(b, ModuleSpan.CELLS);
        var products = new ArrayList<Capacity>(count);
        for (int i = 0; i < count; i++) products.add(new Capacity(b.readVarInt(), b.readVarInt()));
        count = action.survey() ? size(b, cells.size()) : 0;
        var limits = new ArrayList<ModuleForecast.Line>(count);
        for (int i = 0; i < count; i++) {
            int terminal = b.readVarInt(), limiting = b.readVarInt(), material = b.readVarInt();
            int item = b.readVarInt(), rated = b.readVarInt(), ceiling = b.readVarInt();
            if (terminal < 0 || terminal >= cells.size() || limiting < 0 || limiting >= cells.size()
                    || material < 0 || item <= 0 || ceiling <= 0 || ceiling >= rated)
                throw new IllegalArgumentException("Invalid feed constraint");
            limits.add(new ModuleForecast.Line(terminal,limiting,material,item,rated,ceiling));
        }
        return new Report(sequence, action, ticket, turns, pin, problem, fault, span,
                List.copyOf(cells), List.copyOf(parts), List.copyOf(products), List.copyOf(limits),
                b.readVarInt(), b.readVarInt(), b.readBoolean());
    }
}
