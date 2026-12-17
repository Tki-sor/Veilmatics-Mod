package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.netty.handler.codec.DecoderException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

/// Live workbench recipes and the overhead tools that can supply them.
/// No stock, sampling route, custom stack components, or player data travel
/// with this message. A result can never be redeemed for goods.
@EventBusSubscriber(modid = Veilmatics.MOD_ID)
public record KitQuote(int menuId, KitDocketItem.Bill bill, List<Formula> formulas,
                       List<Cut> tools, List<Plate> plates) implements CustomPacketPayload {
    private static final String CHANNEL = "kit_estimate";
    static final int ALTERNATIVES = 64;
    private static final int AREA = 9, TOOLS = 32;
    public static final Type<KitQuote> TYPE = new Type<>(Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, CHANNEL));
    private static final StreamCodec<RegistryFriendlyByteBuf, Item> ITEM = ByteBufCodecs.registry(Registries.ITEM);
    private static final StreamCodec<RegistryFriendlyByteBuf, KitQuote> CODEC =
            StreamCodec.ofMember(KitQuote::write, KitQuote::read);

    public record Ask(int menuId, KitDocketItem.Bill bill) implements CustomPacketPayload {
        private static final Type<Ask> TYPE =
                new Type<>(Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, CHANNEL + "_request"));
        @Override public Type<Ask> type() { return TYPE; }
    }

    public record Choice(List<Item> alternatives) {
        public Choice { alternatives = List.copyOf(alternatives); }
    }

    /// One choice per occupied square. Identical choices can be grouped,
    /// overlapping ones must not be silently reduced to a single item.
    public record Formula(int yield, List<Choice> input) {
        public Formula { input = List.copyOf(input); }
        public static final Formula ABSENT = new Formula(0, List.of());

        private static Formula resolve(ServerLevel level, KitOrder line) {
            var sheet = PickSheet.find(level, line, 1);
            if (sheet == null || sheet.result() > 64) return ABSENT;
            var cells = new ArrayList<Choice>();
            for (var ingredient : sheet.plan()) {
                if (ingredient == null) continue;
                var kinds = ingredient.items().limit(ALTERNATIVES + 1L).map(h -> h.value())
                        .distinct().sorted(Comparator.comparingInt(BuiltInRegistries.ITEM::getId)).toList();
                if (kinds.isEmpty() || kinds.size() > ALTERNATIVES || kinds.contains(Items.AIR)) return ABSENT;
                cells.add(new Choice(kinds));
            }
            return cells.isEmpty() ? ABSENT : new Formula(sheet.result(), cells);
        }
    }

    /// One cut per reachable blank. In an empty shop, prefer the same
    /// drawing the overhead head tries first. Ignore variable/tagged inputs
    /// on the main sheet: replacing an entire tag by one part would turn a
    /// choice into an obligation. Counts on the docket never drive traversal.
    public record Cut(Item product, int yield, List<Choice> blanks, int tool) {
        public Cut { blanks = List.copyOf(blanks); }
    }

    private static List<Cut> tools(ServerLevel level, List<Formula> recipes) {
        if (Manufacturing.missing(level, ContentRegistry.PREASSEMBLY_HEAD_ITEM.get()) != null) return List.of();
        var pending = new ArrayDeque<Item>();
        for (var sheet : recipes) for (var cell : sheet.input())
            if (cell.alternatives().size() == 1) pending.add(cell.alternatives().getFirst());
        var seen = new HashSet<Item>();
        var table = new ArrayList<Cut>();
        while (!pending.isEmpty()) {
            var part = pending.removeFirst();
            if (PreassemblyPlan.rank(part) == 0 || !seen.add(part)) continue;
            var drawings = PreassemblyPlan.drawings(level, part);
            if (drawings.isEmpty()) continue;
            var die = drawings.getFirst();
            var blanks = new ArrayList<Choice>();
            for (int i = 0; i < AREA; i++) if (!die.empty(i)) blanks.add(new Choice(die.choices(i)));
            if (blanks.isEmpty() || die.amount() > 64) continue;
            int tool = 0;
            var marks = DieMark.forItem(part);
            if (!marks.isEmpty()) {
                for (var mark : marks) if (mark.recipe().equals(die.key())) tool = mark.code();
                if (tool == 0) continue;
            }
            table.add(new Cut(part, die.amount(), blanks, tool));
            if (table.size() > TOOLS) return List.of();
            for (var cell : blanks)
                if (cell.alternatives().size() == 1) pending.add(cell.alternatives().getFirst());
        }
        table.sort(Comparator.comparingInt((Cut cut) -> PreassemblyPlan.rank(cut.product())).reversed());
        return List.copyOf(table);
    }

    /// Only a single-line quote includes the drawing carousel. Keep the
    /// positions of empty squares: the sketch matches what the player will
    /// see on the workbench, even when no external recipe viewer is present.
    public record Plate(int code, int yield, List<Item> squares) {
        public Plate { squares = List.copyOf(squares); }
        public boolean standard() { return (code & 1) != 0; }
    }

    private static List<Plate> plates(ServerLevel level, KitDocketItem.Bill bill) {
        if (bill.rows().size() != 1) return List.of();
        var product = bill.rows().getFirst().item();
        var result = new ArrayList<Plate>();
        for (var mark : DieMark.forItem(product)) {
            var template = DieMark.resolve(level, new KitOrder(product, 1, mark.code()));
            if (template == null) continue;
            var cells = new ArrayList<Item>(AREA);
            for (int i = 0; i < AREA; i++) cells.add(template.icon(i));
            result.add(new Plate(mark.code(), template.amount(), cells));
        }
        return List.copyOf(result);
    }

    static KitQuote price(ServerLevel level, int menuId, KitDocketItem.Bill bill) {
        var formulas = bill.rows().stream().map(row -> Formula.resolve(level, row)).toList();
        return new KitQuote(menuId, bill, formulas, tools(level, formulas), plates(level, bill));
    }

    @SubscribeEvent public static void register(RegisterPayloadHandlersEvent event) {
        event.registrar("6")
                .playToServer(DocketRun.Stamp.TYPE, StreamCodec.composite(ByteBufCodecs.VAR_INT,
                        DocketRun.Stamp::menuId, DocketRun.STREAM, DocketRun.Stamp::run,
                        ITEM.apply(ByteBufCodecs.list(TOOLS)), DocketRun.Stamp::supplied, DocketRun.Stamp::new),
                        (request, context) -> {
                            if (context.player() instanceof ServerPlayer worker) PickingEntity.printRun(worker, request);
                        })
                .playToServer(Ask.TYPE, StreamCodec.composite(ByteBufCodecs.VAR_INT,
                        Ask::menuId, KitDocketItem.Bill.STREAM, Ask::bill, Ask::new), (query, context) -> {
                    if (context.player() instanceof ServerPlayer worker
                            && PickingEntity.mayQuote(worker, query.menuId())) {
                        PacketDistributor.sendToPlayer(worker, price(worker.level(), query.menuId(), query.bill()));
                    }
                })
                .playToClient(TYPE, CODEC);
    }

    @Override public Type<KitQuote> type() { return TYPE; }

    private void write(RegistryFriendlyByteBuf buffer) {
        buffer.writeVarInt(menuId);
        KitDocketItem.Bill.STREAM.encode(buffer, bill);
        for (var formula : formulas) {
            buffer.writeByte(formula.yield());
            if (formula.yield() == 0) continue;
            writeCells(buffer, formula.input());
        }
        buffer.writeByte(tools.size());
        for (var cut : tools) {
            ITEM.encode(buffer, cut.product());
            buffer.writeByte(cut.yield());
            buffer.writeByte(cut.tool());
            writeCells(buffer, cut.blanks());
        }
        buffer.writeByte(plates.size());
        for (var plate : plates) {
            buffer.writeByte(plate.code());
            buffer.writeByte(plate.yield());
            for (var item : plate.squares()) ITEM.encode(buffer, item);
        }
    }

    private static void writeCells(RegistryFriendlyByteBuf buffer, List<Choice> cells) {
        buffer.writeByte(cells.size());
        for (var cell : cells) {
            buffer.writeByte(cell.alternatives().size());
            for (var part : cell.alternatives()) ITEM.encode(buffer, part);
        }
    }

    private static List<Choice> readCells(RegistryFriendlyByteBuf buffer, int tier) {
        var cells = new ArrayList<Choice>();
        for (int n = bounded(buffer, 1, AREA); n > 0; n--) {
            var alternatives = new ArrayList<Item>();
            for (int t = bounded(buffer, 1, ALTERNATIVES); t > 0; t--) {
                var item = ITEM.decode(buffer);
                if (item == Items.AIR || PreassemblyPlan.rank(item) >= tier)
                    throw new DecoderException("Invalid workbench ingredient");
                alternatives.add(item);
            }
            cells.add(new Choice(alternatives));
        }
        return cells;
    }

    private static int bounded(RegistryFriendlyByteBuf buffer, int min, int max) {
        int n = buffer.readUnsignedByte();
        if (n < min || n > max) throw new DecoderException("Invalid workbench estimate");
        return n;
    }

    private static KitQuote read(RegistryFriendlyByteBuf buffer) {
        int id = buffer.readVarInt();
        var bill = KitDocketItem.Bill.STREAM.decode(buffer);
        var formulas = new ArrayList<Formula>();
        for (int row = 0; row < bill.rows().size(); row++) {
            int size = bounded(buffer, 0, 64);
            if (size == 0) {
                formulas.add(Formula.ABSENT);
                continue;
            }
            formulas.add(new Formula(size, readCells(buffer, Integer.MAX_VALUE)));
        }
        var tools = new ArrayList<Cut>();
        var quoted = new HashSet<Item>();
        int previous = Integer.MAX_VALUE;
        for (int t = bounded(buffer, 0, TOOLS); t > 0; --t) {
            var part = ITEM.decode(buffer);
            int tier = PreassemblyPlan.rank(part);
            // Hoppers and Barrels are independent cuts at the same depth.
            // Their inputs must still be strictly lower; see readCells.
            if (tier <= 0 || tier > previous || !quoted.add(part))
                throw new DecoderException("Invalid overhead tool order");
            previous = tier;
            int output = bounded(buffer, 1, 64);
            int tool = buffer.readUnsignedByte();
            if (tool != 0 && !DieMark.valid(part, tool)) throw new DecoderException("Invalid tool mark");
            tools.add(new Cut(part, output, readCells(buffer, tier), tool));
        }
        var product = bill.rows().getFirst().item();
        int limit = bill.rows().size() == 1 ? DieMark.forItem(product).size() : 0;
        var pages = new ArrayList<Plate>();
        var seen = new HashSet<Integer>();
        for (int n = bounded(buffer, 0, limit); n > 0; --n) {
            int code = buffer.readUnsignedByte();
            if (!DieMark.valid(product, code) || !seen.add(code))
                throw new DecoderException("Unknown or repeated Work Order drawing");
            int yield = bounded(buffer, 1, 64);
            var squares = new ArrayList<Item>(AREA);
            for (int i = 0; i < AREA; i++) squares.add(ITEM.decode(buffer));
            pages.add(new Plate(code, yield, squares));
        }
        return new KitQuote(id, bill, List.copyOf(formulas), List.copyOf(tools), List.copyOf(pages));
    }
}
