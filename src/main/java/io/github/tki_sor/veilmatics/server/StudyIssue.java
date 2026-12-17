package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.research.Technology;
import io.netty.handler.codec.DecoderException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import org.jspecify.annotations.Nullable;

/// A carry-out slip. No bill, craft result, research credit, or reservation
/// is created. The only destination is the worker's own ordinary inventory.
@EventBusSubscriber(modid = Veilmatics.MOD_ID)
public record StudyIssue(int menuId, int page, String project, int ticket, Status status, List<Line> rows)
        implements CustomPacketPayload {
    public enum Status { OFFER, CHANGED, TAKEN, BUSY }
    public static final int ROWS = 4;
    public record Line(Item item, int wanted, int carried, int available, int take) {}
    public int count() { return rows.stream().mapToInt(Line::take).sum(); }

    public static final Type<StudyIssue> TYPE = new Type<>(Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "study_issue"));
    private static final StreamCodec<RegistryFriendlyByteBuf, Item> ITEM = ByteBufCodecs.registry(Registries.ITEM);

    /// Zero requests a preview. A confirmation identifies only a slip
    /// issued by this menu; it cannot name a product, quantity, or position.
    public record Ask(int menuId, int page, int ticket) implements CustomPacketPayload {
        private static final Type<Ask> TYPE = new Type<>(Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "study_pick"));
        @Override public Type<Ask> type() { return TYPE; }
    }

    @SubscribeEvent public static void register(RegisterPayloadHandlersEvent event) {
        event.registrar("1")
                .playToServer(Ask.TYPE, StreamCodec.composite(
                        ByteBufCodecs.VAR_INT, Ask::menuId, ByteBufCodecs.VAR_INT, Ask::page,
                        ByteBufCodecs.VAR_INT, Ask::ticket, Ask::new), (query, context) -> {
                    if (context.player() instanceof ServerPlayer worker) PickingEntity.pickSamples(worker, query);
                })
                .playToClient(TYPE, StreamCodec.ofMember(StudyIssue::write, StudyIssue::read));
    }

    @Override public Type<StudyIssue> type() { return TYPE; }
    private void write(RegistryFriendlyByteBuf out) {
        out.writeVarInt(menuId);
        out.writeVarInt(page);
        out.writeUtf(project, 96);
        out.writeVarInt(ticket);
        out.writeByte(status.ordinal());
        out.writeByte(rows.size());
        for (var row : rows) {
            ITEM.encode(out, row.item());
            out.writeVarInt(row.wanted());
            out.writeVarInt(row.carried());
            out.writeVarInt(row.available());
            out.writeByte(row.take());
        }
    }

    private static StudyIssue read(RegistryFriendlyByteBuf in) {
        int id = in.readVarInt(), page = in.readVarInt();
        String project = in.readUtf(96);
        int ticket = in.readVarInt(), status = in.readUnsignedByte(), count = in.readUnsignedByte();
        if (page < 0 || status >= Status.values().length || count > ROWS)
            throw new DecoderException("Invalid assay slip");
        var lines = new ArrayList<Line>(count);
        for (int i = 0; i < count; i++) {
            var line = new Line(ITEM.decode(in), in.readVarInt(), in.readVarInt(), in.readVarInt(), in.readUnsignedByte());
            if (line.wanted() < 0 || line.carried() < 0 || line.take() > 64
                    || line.available() < line.take() || line.wanted() < line.take())
                throw new DecoderException("Invalid assay sample");
            lines.add(line);
        }
        return new StudyIssue(id, page, project, ticket, Status.values()[status], List.copyOf(lines));
    }

    static StudyIssue busy(int id, int page) {
        return new StudyIssue(id, page, "", 0, Status.BUSY, List.of());
    }

    /// A ticket lives in a single menu. This is the only retained state:
    /// never keep a player, block entity, or item stack across ticks.
    static final class Counter {
        private @Nullable StudyIssue last;
        private int nextScan, expires;

        boolean accepts(Ask ask, int now) {
            if (ask.page() < 0 || ask.ticket() < 0) return false;
            if (ask.ticket() != 0)
                return last != null && last.ticket == ask.ticket() && last.page == ask.page();
            // A quick tab through pages should not look like a lost reply.
            // Let three previews burst, then throttle scans to five a second.
            if (nextScan > now + 8) return false;
            nextScan = Math.max(nextScan, now) + 4;
            return true;
        }

        private static boolean unchanged(List<Line> quoted, List<Line> fresh) {
            // A busy belt may add stock during confirmation. Requote if
            // either demand or the actual items to be handed over changed.
            if (quoted.size() != fresh.size()) return false;
            for (int i = 0; i < fresh.size(); i++) {
                Line a = quoted.get(i), b = fresh.get(i);
                if (a.item != b.item || a.wanted != b.wanted || a.take != b.take) return false;
            }
            return true;
        }

        StudyIssue fill(ServerPlayer worker, BlockPos bench, Ask ask, boolean ready) {
            StudyIssue previous = last;
            last = null;
            var level = worker.level();
            var ledger = ResearchLedger.get(level);
            var tech = ledger.tech();
            if (!ready || tech == null || ledger.paused()
                    || ask.page() >= Math.ceilDiv(tech.costs().size(), ROWS)) return busy(ask.menuId(), ask.page());

            var pack = new Parcel(worker.getInventory(), ledger);
            int start = ask.page() * ROWS;
            var products = tech.costs().subList(start, Math.min(start + ROWS, tech.costs().size()))
                    .stream().map(Technology.Cost::item).toList();
            var bill = PickSheet.assay(level, bench, worker, products, pack::fit);
            if (ask.ticket() != 0 && previous != null && worker.tickCount <= expires
                    && previous.project.equals(tech.id()) && unchanged(previous.rows, pack.rows)) {
                var stacks = new ItemStack[PickSheet.AREA];
                Arrays.fill(stacks, ItemStack.EMPTY);
                var sources = bill.take(level, stacks);
                if (sources != null) {
                    pack.collect(stacks);
                    sources.forEach(Container::setChanged);
                    return new StudyIssue(ask.menuId(), ask.page(), tech.id(), 0, Status.TAKEN, List.copyOf(pack.rows));
                }
            }
            var status = ask.ticket() == 0 ? Status.OFFER : Status.CHANGED;
            int token = pack.rows.stream().noneMatch(line -> line.take > 0)
                    ? 0 : ThreadLocalRandom.current().nextInt(1, Integer.MAX_VALUE);
            expires = worker.tickCount + 600;
            return last = new StudyIssue(ask.menuId(), ask.page(), tech.id(), token, status, List.copyOf(pack.rows));
        }
    }

    /// Plan pack space jointly, so different samples cannot claim the same
    /// free pocket. Merge into real unmodified stacks first, then use the
    /// backpack before the hotbar. Never use the player's cursor or drop items.
    private static final class Parcel {
        private record Put(int row, int slot, int count) {}
        private final Inventory pack;
        private final ResearchLedger ledger;
        private final List<Line> rows = new ArrayList<>(ROWS);
        private final List<Put> moves = new ArrayList<>(ROWS);
        private int free;

        Parcel(Inventory pack, ResearchLedger ledger) {
            this.pack = pack;
            this.ledger = ledger;
        }

        int fit(Item item, int available) {
            int held = 0;
            for (int i = 0; i < Inventory.INVENTORY_SIZE; i++) {
                var stack = pack.getItem(i);
                if (stack.is(item) && stack.isComponentsPatchEmpty()) held += stack.getCount();
            }
            int wanted = Math.max(0, ledger.carryShort(item) - held);
            int limit = Math.min(64, pack.getMaxStackSize(item.getDefaultInstance()));
            int count = Math.min(Math.min(limit, available), wanted);
            int left = count;
            for (int i = 0; i < Inventory.INVENTORY_SIZE && left > 0; i++) {
                var slot = pack.getItem(i);
                if (!slot.is(item) || !slot.isComponentsPatchEmpty() || slot.getCount() >= limit) continue;
                int n = Math.min(left, limit - slot.getCount());
                moves.add(new Put(rows.size(), i, n));
                left -= n;
            }
            while (left > 0 && free < Inventory.INVENTORY_SIZE) {
                int i = (9 + free++) % Inventory.INVENTORY_SIZE;
                if (!pack.getItem(i).isEmpty()) continue;
                moves.add(new Put(rows.size(), i, left));
                left = 0;
            }
            rows.add(new Line(item, wanted, held, available, count - left));
            return count - left;
        }

        void collect(ItemStack[] stacks) {
            for (var move : moves) {
                var dest = pack.getItem(move.slot);
                var part = stacks[move.row].split(move.count);
                if (dest.isEmpty()) pack.setItem(move.slot, part);
                else dest.grow(move.count);
            }
            pack.setChanged();
        }
    }
}
