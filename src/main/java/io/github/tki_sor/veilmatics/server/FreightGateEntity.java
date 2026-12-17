package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.simulation.RopeSpan;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderGetter;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import org.jspecify.annotations.Nullable;

/// One batch owns the landing until it clears. A full destination can never
/// tie up a second trip, and changing the sample cannot rewrite goods in flight.
public final class FreightGateEntity extends BlockEntity {
    public static final int SLIDE = 3;
    private static final String LABEL = "status.veilmatics.freight_gate.";
    private ItemStack stock = ItemStack.EMPTY;
    private final SampleDispatch.Shipment samples = new SampleDispatch.Shipment();
    private @Nullable AssemblyTransit stockOrder;
    private DispatchSlip slip = DispatchSlip.NONE;

    private Item sample = Items.AIR;
    private Direction incoming = Direction.NORTH;
    private long entered = -SLIDE;
    private int refused;

    public FreightGateEntity(BlockPos pos, BlockState state) {
        super(ContentRegistry.FREIGHT_GATE_ENTITY.get(), pos, state);
    }

    public DispatchSlip slip() { return slip; }
    public Item sample() { return sample; }
    public Item article() { return stock.getItem(); }
    public int pieces() { return stock.getCount(); }
    public Direction incoming() { return incoming; }
    public long entered() { return entered; }
    public boolean blocked() { return refused >= 3; }
    public Direction face() { return getBlockState().getValue(FreightGateBlock.FACING); }

    int rank(ItemStack stack) {
        if (sample == Items.AIR) return CraneManifest.direct(stack) == null ? -1 : 0;
        return CraneManifest.article(stack) == sample ? 1 : -1;
    }

    /// Give a matched gate time to finish its current slide and let the
    /// next belt clear. A refused handoff, stopped belt or full bin isn't
    /// in transit. Never reserve the outlet or move anything in this check.
    boolean unloading(ServerLevel server) {
        long age = server.getGameTime() - entered;
        if (age < 0 || age > SLIDE + 16 || refused != 0 || server.hasNeighborSignal(worldPosition)) return false;
        if (!stock.isEmpty()) return age <= SLIDE;
        return TransportBlockEntity.present(server, worldPosition.relative(face())) instanceof TransportBlockEntity belt
                && !belt.cargo().isEmpty() && !belt.waitingForOutput(server.getGameTime());
    }

    /// A mixed crate may ask about many slots in one tick. Walk the last
    /// mile once per quote, never keep a chunk or a receiver alive. An
    /// actual discharge always checks the complete path again.
    private record Spur(@Nullable BlockPos end, int length, Item[] traffic) {
        private static final Item[] EMPTY = {};
        private static final Spur ORDINARY = new Spur(null, 0, EMPTY);
        private static final Spur SUSPENDED = new Spur(null, -1, EMPTY);

        static Spur read(SupplyLine line) {
            if (line == SupplyLine.UNKNOWN || line == SupplyLine.CLOSED) return SUSPENDED;
            if (!(line.endpoint() instanceof SampleIntake lab)) return ORDINARY;
            var occupied = line.traffic();
            Item[] goods = occupied.isEmpty() ? EMPTY : new Item[occupied.size()];
            for (int i = 0; i < goods.length; i++) {
                var item = occupied.get(i).plainCargo();
                goods[i] = item == null ? Items.AIR : item;
            }
            return new Spur(lab.getBlockPos(), line.length(), goods);
        }

        @Nullable SampleIntake target(ServerLevel level) {
            return end != null && TransportBlockEntity.present(level, end) instanceof SampleIntake lab ? lab : null;
        }

        int free(ServerLevel level, SampleIntake lab, Item wanted) {
            if (length > 0 && (lab.room(level) <= traffic.length || level.hasNeighborSignal(lab.getBlockPos()))) return 0;
            int local = lab.deficit(level, wanted);
            for (Item carried : traffic) if (carried == wanted) local--;
            return Math.max(0, local);
        }
    }

    private long seen = Long.MIN_VALUE;
    private Direction lastFace = Direction.UP;
    private Spur spur = Spur.ORDINARY;

    private Spur quote(ServerLevel server) {
        if (seen != server.getGameTime() || lastFace != face()) {
            seen = server.getGameTime();
            lastFace = face();
            spur = Spur.read(SupplyLine.follow(server, worldPosition, lastFace));
        }
        return spur;
    }

    @Nullable SampleIntake laboratory(ServerLevel server) {
        return quote(server).target(server);
    }

    int room(ServerLevel server, ItemStack stack) {
        if (!stock.isEmpty() || isRemoved() || rank(stack) < 0 || !FreightBay.online(server, worldPosition)
                || server.hasNeighborSignal(worldPosition)) return 0;
        var out = worldPosition.relative(face());
        var store = FreightBay.find(server, out);
        int capacity = Math.min(stack.getMaxStackSize(), RopeSpan.BATCH);
        if (store != null) return Math.min(capacity, FreightBay.capacity(store, stack));
        var branch = quote(server);
        if (branch == Spur.SUSPENDED) return 0;
        if (branch.end != null) {
            var lab = branch.target(server);
            if (lab == null) return 0;
            var ledger = ResearchLedger.get(server);
            if (ledger.dispatch.boundFor(server, lab, stack)) return Math.min(capacity, stack.getCount());
            var item = stack.getItem();
            int open = ledger.dispatch.uncovered(item, ledger.requested(item));
            if (open == 0 || !lab.receive(server, stack, false)) return 0;
            if (branch.length > 0 && !sendOne(server, out, stack.copyWithCount(1), false)) return 0;
            // Local traffic and the factory ledger overlap; never deduct both.
            return Math.min(capacity, Math.min(open, branch.free(server, lab, item)));
        }
        return sendOne(server, out, stack.copyWithCount(1), false) ? capacity : 0;
    }

    private boolean sendOne(ServerLevel level, BlockPos pos, ItemStack one, boolean commit) {
        var target = TransportBlockEntity.present(level, pos);
        if (target instanceof TransportBlockEntity belt)
            return belt.receivePick(level, worldPosition, face(), one, commit);
        if (target instanceof CellDockEntity dock) return dock.receive(level, one, face().getOpposite(), commit);
        if (target instanceof SampleIntake lab) return lab.receive(level, one, commit);
        if (target instanceof AssemblyBed jig)
            return jig.receive(level, face().getOpposite(), -1, one, commit) >= 0;
        return target instanceof ProcessBuffer tank
                && WorkshopHatch.accepts(level, tank, face().getOpposite(), one, commit);
    }

    SupplyLine lastMile(ServerLevel level) {
        return SupplyLine.follow(level, worldPosition, face());
    }

    boolean serves(ServerLevel level, BlockPos recipient) {
        seen = Long.MIN_VALUE;
        var target = laboratory(level);
        return target != null && target.getBlockPos().equals(recipient);
    }

    /// Match the actual receiving bin, not just a second filter for the
    /// same metal. This also runs immediately before a paid parcel lands.
    boolean leadsTo(ServerLevel level, BlockPos target) {
        var end = SupplyLine.follow(level, worldPosition, face(), target).endpoint();
        return end != null && target.equals(end.getBlockPos()) && WorksCrateBlock.accepts(end.getBlockState());
    }

    void land(ServerLevel level, ItemStack stack, Direction source, @Nullable AssemblyTransit order) {
        stock = stack.copy();
        stockOrder = order == null ? null : order.retie(level, stock);
        if (stockOrder == null) samples.book(level, laboratory(level), stock);
        incoming = source;
        entered = level.getGameTime();
        publish(level);
        wake(level, SLIDE);
    }

    void step(ServerLevel level) {
        if (stock.isEmpty() || isRemoved()) return;
        long age = level.getGameTime() - entered;
        if (age >= 0 && age < SLIDE) { wake(level, SLIDE - (int) age); return; }
        var out = worldPosition.relative(face());
        boolean ready = FreightBay.online(level, worldPosition) && FreightBay.online(level, out)
                && !level.hasNeighborSignal(worldPosition);
        if (ready && dispatch(level, out)) {
            // The discharged part now appears in the gripper's belt survey
            // or bin. Keep only the undischarged balance on order.
            if (stockOrder != null) stockOrder = stockOrder.retie(level, stock);
            if (TransportBlockEntity.present(level, worldPosition) == this) {
                publish(level);
                wake(level, 4);
            }
            return;
        }
        boolean before = blocked();
        refused = ready ? Math.min(3, refused + 1) : 0;
        if (before != blocked()) level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
        wake(level, ready && !blocked() ? 4 : 12);
    }

    private void releaseOrder(ServerLevel level) {
        if (stockOrder != null) {
            stockOrder.release(level);
            stockOrder = null;
        }
    }

    private boolean dispatch(ServerLevel level, BlockPos out) {
        var target = stockOrder == null ? null : stockOrder.destination(stock);
        if (target != null && !leadsTo(level, target)) return false;
        var store = FreightBay.find(level, out);
        if (store != null) {
            var count = Math.min(pieces(), FreightBay.capacity(store, stock));
            if (count == 0) return false;
            var batch = stock.copyWithCount(count);
            int slot = FreightBay.landing(store, batch);
            if (slot < 0) return false;
            batch.grow(store.getItem(slot).getCount());
            samples.clear(level);
            stock = stock.copyWithCount(pieces() - count);
            store.setItem(slot, batch);
            store.setChanged();
            return true;
        }
        var one = stock.copyWithCount(1);
        seen = Long.MIN_VALUE;
        var branch = quote(level);
        if (branch == Spur.SUSPENDED) return false;
        var lab = branch.target(level);
        boolean reserved = lab != null && samples.boundFor(level, lab, stock);
        boolean forward = lab != null && branch.length > 0;
        // The previous order may have expired during a prolonged jam,
        // or the player may have pointed this outlet at a different lab.
        // Treat each unbooked piece as a new offer, not as a paid sample.
        if (forward && !reserved) {
            var book = ResearchLedger.get(level);
            var item = one.getItem();
            if (!one.isComponentsPatchEmpty() || book.dispatch.covered(item, book.requested(item))
                    || branch.free(level, lab, item) <= 0) return false;
        }
        if ((!reserved || forward) && !sendOne(level, out, one, false)) return false;
        var saved = stock;
        stock = saved.copyWithCount(pieces() - 1);
        if (reserved && !forward) {
            if (samples.deliver(level, lab, one, stock, face().getOpposite())) return true;
        } else if (sendOne(level, out, one, true)) {
            if (reserved) samples.split(level, stock);
            else samples.clear(level);
            if (TransportBlockEntity.present(level, out) instanceof TransportBlockEntity belt) {
                if (forward) belt.sampleSent(level, lab);
                else if (target != null) belt.assemblySent(level, target, true);
            }
            return true;
        }
        stock = saved;
        return false;
    }

    private void wake(ServerLevel level, int delay) {
        if (!stock.isEmpty() && !isRemoved()) level.scheduleTick(worldPosition, getBlockState().getBlock(), delay);
    }

    @Override public void onLoad() {
        super.onLoad();
        if (level instanceof ServerLevel server) {
            samples.resume(server, worldPosition);
            if (stockOrder != null) stockOrder.resume(server);
            wake(server, 1);
        }
    }

    @Override public void setRemoved() {
        if (level instanceof ServerLevel server) {
            samples.suspend(server);
            if (stockOrder != null) stockOrder.release(server);
        }
        super.setRemoved();
    }

    int signal() {
        return stock.isEmpty() ? 0 : Math.min(15, 1 + 14 * pieces() / Math.min(stock.getMaxStackSize(), RopeSpan.BATCH));
    }

    boolean calibrate(Item article) {
        if (!stock.isEmpty() || sample != Items.AIR || article == Items.AIR
                || CraneManifest.article(article.getDefaultInstance()) != article) return false;
        sample = article;
        return true;
    }

    void adjust(ServerLevel level, Player player, ItemStack stack) {
        if (stack.isEmpty() && !stock.isEmpty()) {
            var saved = stock;
            stock = ItemStack.EMPTY;
            samples.clear(level);
            releaseOrder(level);
            player.setItemInHand(InteractionHand.MAIN_HAND, saved);
        } else {
            var match = CraneManifest.article(stack);
            sample = match == null || match == sample ? Items.AIR : match;
        }
        publish(level);
    }

    Component readout(ServerLevel server) {
        if (!stock.isEmpty()) return Component.translatable(LABEL + (blocked() ? "blocked" : "cargo"),
                stock.getHoverName(), pieces());
        if (server.hasNeighborSignal(worldPosition)) return Component.translatable(LABEL + "held");
        return sample == Items.AIR ? Component.translatable(LABEL + "any")
                : Component.translatable(LABEL + "filter", sample.getDefaultInstance().getHoverName());
    }

    void publish(ServerLevel level) {
        refused = 0;
        level.blockEntityChanged(worldPosition);
        var state = getBlockState();
        level.sendBlockUpdated(worldPosition, state, state, Block.UPDATE_CLIENTS);
        ComparatorOutput.updateTransport(level, worldPosition, state.getBlock());
    }

    @Override public void preRemoveSideEffects(BlockPos pos, BlockState state) {
        if (level instanceof ServerLevel server && !stock.isEmpty()) {
            var saved = stock;
            stock = ItemStack.EMPTY;
            samples.clear(server);
            releaseOrder(server);
            Block.popResource(server, pos, saved);
        }
        super.preRemoveSideEffects(pos, state);
    }

    @Override public ClientboundBlockEntityDataPacket getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    @Override public CompoundTag getUpdateTag(HolderGetter.Provider registries) {
        var tag = new CompoundTag();
        if (sample != Items.AIR) tag.putString("sample", BuiltInRegistries.ITEM.getKey(sample).toString());
        tag.putInt("on_deck", pieces());
        DispatchSlip.stamp(tag, samples.stamped(stock), stockOrder != null && stockOrder.carries(stock));
        if (!stock.isEmpty()) {
            tag.putString("article", BuiltInRegistries.ITEM.getKey(article()).toString());
            tag.putInt("source", incoming.get2DDataValue());
            tag.putLong("entered", entered);
            if (blocked()) tag.putBoolean("stop", true);
        }
        return tag;
    }

    @Override protected void saveAdditional(ValueOutput output) {
        super.saveAdditional(output);
        if (sample != Items.AIR) output.putString("sample", BuiltInRegistries.ITEM.getKey(sample).toString());
        output.store("stock", ItemStack.OPTIONAL_CODEC, stock);
        samples.save(output);
        if (stockOrder != null) stockOrder.save(output, stock);
        if (!stock.isEmpty()) {
            output.putInt("source", incoming.get2DDataValue());
            output.putLong("entered", entered);
        }
    }

    @Override protected void loadAdditional(ValueInput input) {
        super.loadAdditional(input);
        sample = input.read("sample", Identifier.CODEC).flatMap(BuiltInRegistries.ITEM::getOptional).orElse(Items.AIR);
        incoming = Direction.from2DDataValue(input.getIntOr("source", 0) & 3);
        entered = input.getLongOr("entered", -SLIDE);
        int view = input.getIntOr("on_deck", -1);
        slip = DispatchSlip.read(input);
        if (view < 0) {
            stock = input.read("stock", ItemStack.OPTIONAL_CODEC).orElse(ItemStack.EMPTY);
            stockOrder = AssemblyTransit.read(input, worldPosition, stock);
            if (stockOrder == null) samples.load(input, stock);
        } else {
            refused = input.getBooleanOr("stop", false) ? 3 : 0;
            var silhouette = input.read("article", Identifier.CODEC).flatMap(BuiltInRegistries.ITEM::getOptional).orElse(Items.AIR);
            stock = view == 0 || silhouette == Items.AIR ? ItemStack.EMPTY : new ItemStack(silhouette, view);
        }
    }
}
