package io.github.tki_sor.veilmatics.server;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.netty.buffer.ByteBuf;
import io.netty.handler.codec.DecoderException;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.tooltip.TooltipComponent;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

/// An ordinary piece of paper carries a count of each requested device.
/// No names, coordinates, container references, player ids or capabilities.
@EventBusSubscriber(modid = Veilmatics.MOD_ID)
public final class KitDocketItem extends Item {
    public record Bill(List<KitOrder> rows) {
        public Bill {
            rows = List.copyOf(rows);
            if (rows.isEmpty() || rows.size() > KitOrder.LINES) throw new IllegalArgumentException("Docket length");
            int last = -1;
            for (var row : rows) {
                int token = row.button();
                int id = row.catalogIndex();
                if (token < 0 || id <= last) throw new IllegalArgumentException("Invalid or repeated machine");
                last = id;
            }
        }

        public int total() {
            int count = 0;
            for (var row : rows) count += row.target();
            return count;
        }

        public int pages() { return Math.ceilDiv(total(), SiteCaseItem.LIMIT); }

        /// Resolve a single page in O(rows), even for a six-figure site plan.
        /// The manual issue, motorized roller and JEI all use this cut list.
        public SiteCaseItem.Contents page(int index) {
            if (index < 0 || index >= pages()) throw new IllegalArgumentException("No such case");
            int skip = index * SiteCaseItem.LIMIT, remaining = SiteCaseItem.LIMIT;
            var list = new ArrayList<KitOrder>();
            for (var row : rows) {
                if (skip >= row.target()) {
                    skip -= row.target();
                    continue;
                }
                int amount = Math.min(remaining, row.target() - skip);
                list.add(new KitOrder(row.item(), amount));
                skip = 0;
                remaining -= amount;
                if (remaining == 0) break;
            }
            return new SiteCaseItem.Contents(new Bill(list));
        }

        private List<Integer> pack() {
            return rows.stream().map(KitOrder::button).toList();
        }

        private static Bill unpack(List<Integer> words) {
            var rows = new ArrayList<KitOrder>(words.size());
            for (int word : words) {
                var order = KitOrder.parse(word);
                if (order == null) throw new IllegalArgumentException("Invalid machine code");
                rows.add(order);
            }
            return new Bill(rows);
        }

        private static DataResult<Bill> persistent(List<Integer> words) {
            try {
                return DataResult.success(unpack(words));
            } catch (IllegalArgumentException ex) {
                return DataResult.error(ex::getMessage);
            }
        }

        private static Bill network(List<Integer> words) {
            try {
                return unpack(words);
            } catch (IllegalArgumentException ex) {
                throw new DecoderException("Invalid docket", ex);
            }
        }

        public static final Codec<Bill> CODEC = Codec.INT.listOf(1, KitOrder.LINES)
                .comapFlatMap(Bill::persistent, Bill::pack);
        public static final StreamCodec<ByteBuf, Bill> STREAM = ByteBufCodecs.VAR_INT
                .apply(ByteBufCodecs.list(KitOrder.LINES)).map(Bill::network, Bill::pack);
    }

    public record Print(int menuId, Bill bill) implements CustomPacketPayload {
        private static final Type<Print> TYPE =
                new Type<>(Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "stamp_plan"));
        @Override public Type<Print> type() { return TYPE; }
    }

    public record Read(Bill bill) implements CustomPacketPayload, TooltipComponent {
        public static final Type<Read> TYPE =
                new Type<>(Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "read_plan"));
        @Override public Type<Read> type() { return TYPE; }
    }

    public KitDocketItem(Properties properties) { super(properties); }

    @SubscribeEvent public static void register(RegisterPayloadHandlersEvent event) {
        event.registrar("1")
                .playToServer(Print.TYPE, StreamCodec.composite(ByteBufCodecs.VAR_INT,
                        Print::menuId, Bill.STREAM, Print::bill, Print::new), (job, context) -> {
                    if (context.player() instanceof ServerPlayer worker)
                        PickingEntity.print(worker, job.menuId(), job.bill());
                })
                .playToClient(Read.TYPE, Bill.STREAM.map(Read::new, Read::bill));
    }

    public static boolean hasSheet(Player player) {
        return PaperCopy.sheet(player.getInventory()) >= 0;
    }

    public static boolean fits(Player player) {
        var inventory = player.getInventory();
        if (inventory.getFreeSlot() >= 0) return true;
        int slot = PaperCopy.sheet(inventory);
        return slot >= 0 && !player.hasInfiniteMaterials() && inventory.getItem(slot).getCount() == 1;
    }

    public static ItemStack issue(Bill bill) {
        var note = new ItemStack(ContentRegistry.SITE_DOCKET.get());
        note.set(ContentRegistry.EQUIPMENT_BILL.get(), bill);
        return note;
    }

    @Override public Component getName(ItemStack stack) {
        var strip = stack.get(ContentRegistry.PRINT_RUN.get());
        if (strip != null) return DocketRun.name(0, strip.pages().size(), strip.order());
        var bill = stack.get(ContentRegistry.EQUIPMENT_BILL.get());
        int mark = stack.getOrDefault(ContentRegistry.RUN_PAGE.get(), 0);
        if (bill != null && mark >= 4 && mark <= 15 && mark % 4 <= mark / 4)
            return DocketRun.name(mark % 4 + 1, mark / 4 + 1, bill);
        return super.getName(stack);
    }

    @Override public Optional<TooltipComponent> getTooltipImage(ItemStack stack) {
        var strip = stack.get(ContentRegistry.PRINT_RUN.get());
        if (strip != null) return Optional.of(strip);
        return Optional.ofNullable(stack.get(ContentRegistry.EQUIPMENT_BILL.get())).map(Read::new);
    }

    /// Sneaking bypasses the block's ordinary right-click in survival.
    /// The server reads the actual paper and the active study, not a menu ID.
    @Override public InteractionResult useOn(UseOnContext context) {
        if (!context.isSecondaryUseActive() || context.getHand() != InteractionHand.MAIN_HAND)
            return InteractionResult.PASS;
        var level = context.getLevel();
        var pos = context.getClickedPos();
        var state = PowerCableBlock.loaded(level, pos);
        if(state!=null && state.getBlock() instanceof MachiningControl){
            if(level instanceof ServerLevel server && context.getPlayer() instanceof ServerPlayer actor)
                return MachiningControl.file(server,pos,actor,true);
            return InteractionResult.SUCCESS;
        }
        if (state == null || !state.is(ContentRegistry.DIE_DRUM.get())) return InteractionResult.PASS;
        if (level instanceof ServerLevel server) {
            if (!(context.getPlayer() instanceof ServerPlayer worker)
                    || !(server.getBlockEntity(pos) instanceof DieDrumEntity drum)
                    || !drum.allowed(server, worker)) return InteractionResult.FAIL;
            var paper = worker.getMainHandItem();
            var order = paper.get(ContentRegistry.EQUIPMENT_BILL.get());
            if (!paper.is(this) || order == null) return InteractionResult.FAIL;
            worker.sendOverlayMessage(drum.study(server, order));
        }
        return InteractionResult.SUCCESS;
    }

    @Override public InteractionResult use(Level level, Player player, InteractionHand hand) {
        if (player instanceof ServerPlayer worker) {
            var stack = worker.getItemInHand(hand);
            if (stack.has(ContentRegistry.PRINT_RUN.get())) {
                worker.sendOverlayMessage(Component.translatable("screen.veilmatics.kit.run.load"));
                return InteractionResult.SUCCESS;
            }
            var bill = stack.get(ContentRegistry.EQUIPMENT_BILL.get());
            if (bill == null || !stack.is(this)) {
                worker.sendOverlayMessage(Component.translatable("screen.veilmatics.kit.unmarked"));
                return InteractionResult.FAIL;
            }
            PacketDistributor.sendToPlayer(worker, new Read(bill));
            worker.sendOverlayMessage(Component.translatable("screen.veilmatics.kit.adopt", bill.rows().size()));
        }
        return InteractionResult.SUCCESS;
    }
}
