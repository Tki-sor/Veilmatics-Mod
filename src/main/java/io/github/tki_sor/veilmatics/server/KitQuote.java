package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.netty.handler.codec.DecoderException;
import java.util.ArrayList;
import java.util.Comparator;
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
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

/// Only the ingredient choices and yield of each real workbench recipe.
/// No stock, sampling route, custom stack components, or player data travel
/// with this message. A result can never be redeemed for goods.
@EventBusSubscriber(modid = Veilmatics.MOD_ID)
public record KitQuote(int menuId, KitDocketItem.Bill bill, List<Formula> formulas) implements CustomPacketPayload {
    private static final String CHANNEL = "kit_estimate";
    private static final int ALTERNATIVES = 64, AREA = 9;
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

        private static Formula resolve(ServerLevel level, Item item) {
            var sheet = PickSheet.find(level, item, 1);
            if (sheet == null || sheet.result() > 64) return ABSENT;
            var cells = new ArrayList<Choice>();
            for (var ingredient : sheet.plan()) {
                if (ingredient == null) continue;
                var kinds = ingredient.items().limit(ALTERNATIVES + 1L).map(h -> h.value())
                        .distinct().sorted(Comparator.comparingInt(BuiltInRegistries.ITEM::getId)).toList();
                if (kinds.isEmpty() || kinds.size() > ALTERNATIVES) return ABSENT;
                cells.add(new Choice(kinds));
            }
            return new Formula(sheet.result(), cells);
        }
    }

    @SubscribeEvent public static void register(RegisterPayloadHandlersEvent event) {
        event.registrar("1")
                .playToServer(Ask.TYPE, StreamCodec.composite(ByteBufCodecs.VAR_INT,
                        Ask::menuId, KitDocketItem.Bill.STREAM, Ask::bill, Ask::new), (query, context) -> {
                    if (context.player() instanceof ServerPlayer worker
                            && PickingEntity.mayQuote(worker, query.menuId())) {
                        var recipes = query.bill().rows().stream()
                                .map(row -> Formula.resolve(worker.level(), row.item())).toList();
                        PacketDistributor.sendToPlayer(worker, new KitQuote(query.menuId(), query.bill(), recipes));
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
            buffer.writeByte(formula.input().size());
            for (var cell : formula.input()) {
                buffer.writeByte(cell.alternatives().size());
                for (var part : cell.alternatives()) ITEM.encode(buffer, part);
            }
        }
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
            var cells = new ArrayList<Choice>();
            for (int n = bounded(buffer, 1, AREA); n > 0; n--) {
                var alternatives = new ArrayList<Item>();
                for (int t = bounded(buffer, 1, ALTERNATIVES); t > 0; t--) alternatives.add(ITEM.decode(buffer));
                cells.add(new Choice(alternatives));
            }
            formulas.add(new Formula(size, cells));
        }
        return new KitQuote(id, bill, List.copyOf(formulas));
    }
}
