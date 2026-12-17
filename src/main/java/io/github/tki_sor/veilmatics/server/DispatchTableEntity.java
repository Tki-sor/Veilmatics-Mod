package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import java.util.List;
import java.util.Locale;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderGetter;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import org.jspecify.annotations.Nullable;

/// A picking arm for construction supplies. One signed slip, one destination
/// and up to five adjacent source bins. No links survive a step or load chunks.
public final class DispatchTableEntity extends BlockEntity {
    public static final int LOT = 8;
    public static final int INTERVAL = 10;
    public static final int STEP_J = 500;
    public enum Phase { EMPTY, SEEK, WORK, SHORT, FULL, OFFLINE, POWER, PAUSED, READY }
    private static final String KEY = "status.veilmatics.dispatch.";
    private static final Direction[] FACES = Direction.values();

    private ItemStack docket = ItemStack.EMPTY;
    private List<KitOrder> rows = List.of();
    private final int[] need = new int[KitOrder.LINES];
    private int cursor, credit, page;
    private long retry;
    private boolean busy;
    // The public dial and the last successful throw, not item stacks.
    private Phase phase = Phase.EMPTY;
    private int goal, filled, missing;
    private Item sample = Items.AIR;
    private Item thrown = Items.AIR;
    private Direction source = Direction.SOUTH;
    private int units;
    private long at = Long.MIN_VALUE;
    private @Nullable Direction waterSide;

    public DispatchTableEntity(BlockPos pos, BlockState state) {
        super(ContentRegistry.DISPATCH_ARM.get(), pos, state);
    }

    boolean stowed(long now) {
        return !busy && credit == 0 && docket.isEmpty() && AssemblyRecovery.still(now, at, INTERVAL);
    }

    public Phase phase() { return phase; }
    public Item sample() { return sample; }
    public Item thrown() { return thrown; }
    public Direction source() { return source; }
    public long movedAt() { return at; }
    public @Nullable Direction waterSide() { return waterSide; }
    public int units() { return units; }
    public int dialGoal() { return goal; }
    public int dialFilled() { return filled; }
    public int output() {
        if (goal <= 0 || filled <= 0) return 0;
        return filled >= goal ? 15 : Math.clamp(15L * filled / goal, 1, 14);
    }

    private boolean connected(ServerLevel server) {
        return level == server && !isRemoved() && TransportBlockEntity.present(server, worldPosition) == this;
    }

    private void update(ServerLevel server, int before) {
        if (!connected(server)) return;
        server.blockEntityChanged(worldPosition);
        var state = getBlockState();
        server.sendBlockUpdated(worldPosition, state, state, Block.UPDATE_CLIENTS);
        if (before != output()) ComparatorOutput.updateTransport(server, worldPosition, state.getBlock());
    }

    private void bind(ItemStack item) {
        docket = item;
        var bill = item.is(ContentRegistry.SITE_DOCKET.get()) ? item.get(ContentRegistry.EQUIPMENT_BILL.get()) : null;
        rows = bill == null ? List.of() : bill.rows();
        goal = 0;
        for (var row : rows) goal += row.target();
        sample = rows.isEmpty() ? Items.AIR : rows.getFirst().item();
        missing = rows.isEmpty() ? 0 : rows.getFirst().target();
        page = cursor = filled = units = 0;
        thrown = Items.AIR;
        at = Long.MIN_VALUE;
        phase = rows.isEmpty() ? Phase.EMPTY : Phase.SEEK;
    }

    /// Split one order into deterministic loads, not one sixty-four per row.
    /// Only a whole page can be issued. New stock arriving in the first rows
    /// cannot displace the second load while another builder is collecting it.
    sealed interface Offer permits Pending, Page {}
    record Pending(Component reason) implements Offer {}
    record Page(int current, int pages, Container bay, int[] cuts, SiteCaseItem.Contents load) implements Offer {}

    // Never retain an offer across ticks. An automatic roller and a player
    // consult exactly the same next page, before moving any material.
    Offer offer(ServerLevel server, @Nullable ServerPlayer worker) {
        String key = SiteCaseItem.KEY;
        if (busy || !connected(server) || worker == null && server.hasNeighborSignal(worldPosition))
            return new Pending(Component.translatable("status.veilmatics.roller.locked"));
        if (rows.isEmpty()) return new Pending(Component.translatable(key + "insert"));
        var target = worldPosition.relative(getBlockState().getValue(DispatchTableBlock.FACING));
        var bay = FreightBay.find(server, target);
        if (bay == null || worker != null && (!server.mayInteract(worker, target) || !bay.stillValid(worker)))
            return new Pending(Component.translatable(key + "closed"));

        var bill = docket.get(ContentRegistry.EQUIPMENT_BILL.get());
        if (bill == null) return new Pending(Component.translatable(key + "insert"));
        int pages = bill.pages();
        int current = Math.clamp(page, 0, pages - 1);
        var load = bill.page(current);
        int[] deductions = new int[bay.getContainerSize()];
        for (var row : load.stock().rows()) {
            int due = row.target();
            for (int i = 0; i < deductions.length && due > 0; i++) {
                var stock = bay.getItem(i);
                if (!stock.is(row.item()) || !stock.getComponentsPatch().isEmpty()) continue;
                deductions[i] = Math.min(due, stock.getCount());
                due -= deductions[i];
            }
            if (due > 0) return new Pending(Component.translatable(key + "waiting", current + 1, pages, due,
                    row.item().getDefaultInstance().getHoverName()));
        }
        return new Page(current, pages, bay, deductions, load);
    }

    void seal(ServerLevel server, Page batch, Runnable deliver) {
        int before = output();
        var bay = batch.bay();
        busy = true;
        try {
            for (int i = 0; i < batch.cuts().length; i++)
                if (batch.cuts()[i] > 0) bay.getItem(i).shrink(batch.cuts()[i]);
            page = (batch.current() + 1) % batch.pages();
            deliver.run();
            audit(bay);
            phase = filled == goal ? Phase.READY : server.hasNeighborSignal(worldPosition) ? Phase.PAUSED : Phase.SEEK;
            bay.setChanged();
            update(server, before);
        } finally {
            busy = false;
        }
        wake(server, INTERVAL);
    }

    private Component issue(ServerLevel server, ServerPlayer worker, ItemStack box) {
        if (SiteCaseItem.filled(box) != 0) return Component.translatable(SiteCaseItem.KEY + "occupied");
        var offer = offer(server, worker);
        if (offer instanceof Pending waiting) return waiting.reason();
        var batch = (Page) offer;
        seal(server, batch, () -> {
            box.set(ContentRegistry.CASE_PARTS.get(), batch.load());
            worker.getInventory().setChanged();
            worker.inventoryMenu.broadcastChanges();
        });
        return Component.translatable(SiteCaseItem.KEY + "packed", batch.current() + 1, batch.pages(), batch.load().size());
    }

    Component use(ServerLevel server, ServerPlayer worker, Direction face) {
        if (busy || !connected(server)) return read();
        var held = worker.getMainHandItem();
        int before = output();
        if (SiteCaseItem.units(held) > 0) return issue(server, worker, held);
        if (!held.isEmpty()) {
            if (!docket.isEmpty()) return Component.translatable(KEY + "occupied");
            if (!held.is(ContentRegistry.SITE_DOCKET.get()) || !held.has(ContentRegistry.EQUIPMENT_BILL.get()))
                return Component.translatable("screen.veilmatics.kit.unmarked");
            bind(worker.hasInfiniteMaterials() ? held.copyWithCount(1) : held.split(1));
            update(server, before);
            wake(server, 2);
        } else if (worker.isSecondaryUseActive()) {
            if (!docket.isEmpty()) {
                ItemStack old = docket;
                bind(ItemStack.EMPTY);
                worker.setItemInHand(InteractionHand.MAIN_HAND, old);
                update(server, before);
                return Component.translatable(KEY + "taken");
            }
            server.setBlock(worldPosition, getBlockState().setValue(DispatchTableBlock.FACING, face), Block.UPDATE_ALL);
            return Component.translatable(KEY + "turned", Component.translatable(
                    "machine_ports.veilmatics.world." + face.getName()));
        }
        return read();
    }

    @Override public void onLoad() {
        super.onLoad();
        if (level instanceof ServerLevel server) wake(server, 2);
    }

    void wake(ServerLevel server, int delay) {
        if (!busy && !rows.isEmpty() && !isRemoved()) server.scheduleTick(worldPosition, getBlockState().getBlock(), delay);
    }

    /// Ignore unrelated items, renamed or configured parts and unrequested
    /// surplus. No withdrawal is ever made from the receiving bay.
    private void audit(Container delivery) {
        for (int i = 0; i < rows.size(); i++) need[i] = rows.get(i).target();
        for (int slot = 0; slot < delivery.getContainerSize(); slot++) {
            var item = delivery.getItem(slot);
            if (item.isEmpty() || !item.getComponentsPatch().isEmpty()) continue;
            for (int i = 0; i < rows.size(); i++) if (need[i] > 0 && item.is(rows.get(i).item())) {
                need[i] = Math.max(0, need[i] - item.getCount());
                break;
            }
        }
        filled = goal;
        sample = Items.AIR;
        missing = 0;
        for (int i = 0; i < rows.size(); i++) {
            int row = (cursor + i) % rows.size();
            if (need[row] == 0) continue;
            filled -= need[row];
            if (sample == Items.AIR) {
                sample = rows.get(row).item();
                missing = need[row];
            }
        }
    }

    private boolean drawPower(ServerLevel server) {
        if (credit == STEP_J) return true;
        int paid = PowerCableBlock.transfer(server, worldPosition, null, STEP_J - credit, STEP_J, true);
        if (paid > 0) {
            credit += paid;
            server.blockEntityChanged(worldPosition);
        }
        return credit == STEP_J;
    }

    private record Match(int row, Direction from, Container depot, int slot, ItemStack reference) {}

    /// A local picker and a distant feeder may supply the same order.
    /// Leave the dial and the packing test strictly physical; only trim the
    /// next pick by what has already left the other side of the works.
    private boolean share(ServerLevel server, BlockPos target, Container delivery) {
        var lane = new AssemblyArrivals(target);
        if (!lane.inspectBin(server)) {
            phase = Phase.OFFLINE;
            return false;
        }
        boolean waiting = false;
        for (int i = 0; i < rows.size(); i++) {
            if (need[i] == 0) continue;
            var part = rows.get(i).item();
            int gap = Math.max(0, need[i] - lane.waiting(part));
            need[i] = gap == 0 ? 0 : Math.min(gap, lane.room(delivery, part));
            if (gap > 0 && need[i] == 0) phase = Phase.FULL;
            waiting |= need[i] > 0;
        }
        if (!waiting && phase != Phase.FULL) phase = Phase.SEEK;
        return waiting;
    }

    private @Nullable Match select(ServerLevel server, Direction exit, Container delivery, boolean shared) {
        Match best = null;
        int priority = rows.size();
        int full = 0;
        for (Direction face : FACES) {
            if (face == exit) continue;
            var bin = FreightBay.find(server, worldPosition.relative(face));
            if (bin == null || bin == delivery) continue;
            for (int i = 0; i < bin.getContainerSize(); i++) {
                var stack = bin.getItem(i);
                if (stack.isEmpty() || !stack.getComponentsPatch().isEmpty()) continue;
                for (int j = 0; j < priority; j++) {
                    int row = (cursor + j) % rows.size();
                    if (need[row] == 0 || (full & 1 << row) != 0 || !stack.is(rows.get(row).item())) continue;
                    if (shared && RestockCall.surplus(server, bin, stack.getItem()) == 0) break;
                    if (FreightBay.capacity(delivery, stack) <= 0) {
                        full |= 1 << row;
                        phase = Phase.FULL;
                        break;
                    }
                    best = new Match(row, face, bin, i, stack);
                    priority = j;
                    if (j == 0) return best;
                    break;
                }
            }
        }
        return best;
    }

    private void cycle(ServerLevel server) {
        Direction exit = getBlockState().getValue(DispatchTableBlock.FACING);
        BlockPos target = worldPosition.relative(exit);
        var delivery = FreightBay.find(server, target);
        if (delivery == null) {
            phase = Phase.OFFLINE;
            sample = Items.AIR;
            filled = missing = 0;
            return;
        }
        audit(delivery);
        if (filled == goal) { phase = Phase.READY; return; }
        if (server.hasNeighborSignal(worldPosition)) { phase = Phase.PAUSED; return; }
        phase = Phase.SHORT;
        boolean shared = RestockCall.installed(server, target);
        if (shared && !share(server, target, delivery)) return;
        var match = select(server, exit, delivery, shared);
        if (match == null) return;
        sample = rows.get(match.row).item();
        missing = need[match.row];
        var shaft = credit == STEP_J ? null : WaterShaft.find(server, worldPosition);
        if (shaft == null && !drawPower(server)) { phase = Phase.POWER; return; }

        // The power source may notify neighbours. Re-read both ends before
        // taking a single part. Any unused electrical step stays in the hub.
        if (!connected(server) || FreightBay.find(server, target) != delivery
                || FreightBay.find(server, worldPosition.relative(match.from)) != match.depot
                || getBlockState().getValue(DispatchTableBlock.FACING) != exit
                || server.hasNeighborSignal(worldPosition) || match.depot.getItem(match.slot) != match.reference
                || match.reference.isEmpty() || !match.reference.is(sample) || !match.reference.getComponentsPatch().isEmpty())
            return;
        audit(delivery);
        shared = RestockCall.installed(server, target);
        if (shared && !share(server, target, delivery)) return;
        int room = FreightBay.capacity(delivery, match.reference);
        if (shared) room = Math.min(room, RestockCall.surplus(server, match.depot, match.reference.getItem()));
        int number = Math.min(Math.min(LOT, need[match.row]), Math.min(room, match.reference.getCount()));
        if (number <= 0) return;
        ItemStack load = match.reference.copyWithCount(number);
        int destination = FreightBay.landing(delivery, load);
        if (destination < 0) return;
        ItemStack other = delivery.getItem(destination);
        // Both slot mutations happen before any comparator callback.
        var actual = match.reference.split(number);
        thrown = actual.getItem();
        if (credit == STEP_J) credit = 0;
        if (other.isEmpty()) delivery.setItem(destination, actual);
        else other.grow(number);
        match.depot.setChanged();
        delivery.setChanged();
        waterSide = shaft;
        at = server.getGameTime();
        source = match.from;
        units = number;
        cursor = (match.row + 1) % rows.size();
        audit(delivery);
        phase = filled >= goal ? Phase.READY : Phase.WORK;
    }

    void step(ServerLevel server) {
        if (busy || rows.isEmpty() || !connected(server)) return;
        long now = server.getGameTime();
        if (now < retry) {
            wake(server, Math.clamp(retry - now, 1, INTERVAL));
            return;
        }
        int old = output(), done = filled, wanting = missing;
        Item before = sample;
        Phase prior = phase;
        retry = now + INTERVAL;
        busy = true;
        try {
            cycle(server);
            if (prior != phase || done != filled || before != sample || wanting != missing || at == now)
                update(server, old);
        } finally {
            busy = false;
        }
        // One transfer per half second at most. A sealed docket never
        // spins the motor, but a partial pickup reopens it automatically.
        wake(server, phase == Phase.WORK || phase == Phase.POWER ? INTERVAL : 30);
    }

    Component read() {
        String key = KEY + phase.name().toLowerCase(Locale.ROOT);
        return Component.translatable(key, sample.getDefaultInstance().getHoverName(), missing,
                filled, goal, units, thrown.getDefaultInstance().getHoverName());
    }

    @Override public void preRemoveSideEffects(BlockPos pos, BlockState state) {
        if (level instanceof ServerLevel server && !docket.isEmpty()) {
            ItemStack slip = docket;
            docket = ItemStack.EMPTY;
            Block.popResource(server, pos, slip);
        }
        super.preRemoveSideEffects(pos, state);
    }

    @Override protected void saveAdditional(ValueOutput output) {
        super.saveAdditional(output);
        if (!docket.isEmpty()) output.store("slip", ItemStack.OPTIONAL_CODEC, docket);
        output.putInt("cursor", cursor);
        output.putInt("page", page);
        output.putInt("credit", credit);
    }

    private static Item item(ValueInput input, String key) {
        return input.read(key, Identifier.CODEC).flatMap(BuiltInRegistries.ITEM::getOptional).orElse(Items.AIR);
    }

    @Override protected void loadAdditional(ValueInput input) {
        super.loadAdditional(input);
        if (input.getBooleanOr("display", false)) {
            waterSide = WaterShaft.read(input);
            phase = Phase.values()[Math.clamp(input.getIntOr("phase", 0), 0, Phase.values().length - 1)];
            filled = Math.max(0, input.getIntOr("fill", 0));
            goal = Math.max(0, input.getIntOr("goal", 0));
            sample = item(input, "sample");
            thrown = item(input, "thrown");
            at = input.getLongOr("at", Long.MIN_VALUE);
            units = Math.clamp(input.getIntOr("units", 0), 0, LOT);
            source = FACES[Math.clamp(input.getIntOr("from", 0), 0, FACES.length - 1)];
            return;
        }
        bind(input.read("slip", ItemStack.OPTIONAL_CODEC).orElse(ItemStack.EMPTY));
        cursor = Math.clamp(input.getIntOr("cursor", 0), 0, Math.max(0, rows.size() - 1));
        credit = Math.clamp(input.getIntOr("credit", 0), 0, STEP_J);
        page = Math.clamp(input.getIntOr("page", 0), 0, Math.max(0, Math.ceilDiv(goal, SiteCaseItem.LIMIT) - 1));
    }

    @Override public ClientboundBlockEntityDataPacket getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    @Override public CompoundTag getUpdateTag(HolderGetter.Provider registries) {
        var tag = new CompoundTag();
        tag.putBoolean("display", true);
        tag.putInt("phase", phase.ordinal());
        tag.putInt("fill", filled);
        tag.putInt("goal", goal);
        if (sample != Items.AIR) tag.putString("sample", BuiltInRegistries.ITEM.getKey(sample).toString());
        if (thrown != Items.AIR) {
            tag.putString("thrown", BuiltInRegistries.ITEM.getKey(thrown).toString());
            tag.putInt("units", units);
            tag.putLong("at", at);
            WaterShaft.write(tag, waterSide);
            tag.putInt("from", source.ordinal());
        }
        return tag;
    }
}
