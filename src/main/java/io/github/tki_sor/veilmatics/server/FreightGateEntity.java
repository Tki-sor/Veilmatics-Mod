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
    private Item sample = Items.AIR;
    private Direction incoming = Direction.NORTH;
    private long entered = -SLIDE;
    private int refused;

    public FreightGateEntity(BlockPos pos, BlockState state) {
        super(ContentRegistry.FREIGHT_GATE_ENTITY.get(), pos, state);
    }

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

    @Nullable SampleIntake laboratory(ServerLevel server) {
        return TransportBlockEntity.present(server, worldPosition.relative(face())) instanceof SampleIntake lab ? lab : null;
    }

    int room(ServerLevel server, ItemStack stack) {
        if (!stock.isEmpty() || isRemoved() || rank(stack) < 0 || !FreightBay.online(server, worldPosition)
                || server.hasNeighborSignal(worldPosition)) return 0;
        var out = worldPosition.relative(face());
        var store = FreightBay.find(server, out);
        int capacity = Math.min(stack.getMaxStackSize(), RopeSpan.BATCH);
        if (store != null) return Math.min(capacity, FreightBay.capacity(store, stack));
        if (TransportBlockEntity.present(server, out) instanceof SampleIntake lab) {
            var ledger = ResearchLedger.get(server);
            if (ledger.dispatch.boundFor(server, lab, stack)) return Math.min(capacity, stack.getCount());
            var item = stack.getItem();
            int open = ledger.dispatch.uncovered(item, ledger.requested(item));
            if (open == 0 || !lab.receive(server, stack, false)) return 0;
            return Math.min(capacity, Math.min(open, lab.deficit(server, item)));
        }
        return sendOne(server, out, stack.copyWithCount(1), false) ? capacity : 0;
    }

    private boolean sendOne(ServerLevel level, BlockPos pos, ItemStack one, boolean commit) {
        var target = TransportBlockEntity.present(level, pos);
        if (target instanceof TransportBlockEntity belt)
            return belt.receivePick(level, worldPosition, face(), one, commit);
        if (target instanceof SampleIntake lab) return lab.receive(level, one, commit);
        if (target instanceof AssemblyBed jig)
            return jig.receive(level, face().getOpposite(), -1, one, commit) >= 0;
        return target instanceof ProcessBuffer tank
                && WorkshopHatch.accepts(level, tank, face().getOpposite(), one, commit);
    }

    void land(ServerLevel level, ItemStack stack, Direction source) {
        stock = stack.copy();
        samples.book(level, laboratory(level), stock);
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

    private boolean dispatch(ServerLevel level, BlockPos out) {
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
        var lab = laboratory(level);
        boolean reserved = lab != null && samples.boundFor(level, lab, stock);
        if (!reserved && !sendOne(level, out, one, false)) return false;
        var saved = stock;
        stock = saved.copyWithCount(pieces() - 1);
        if (reserved) {
            if (samples.deliver(level, lab, one, stock, face().getOpposite())) return true;
        } else if (sendOne(level, out, one, true)) {
            samples.clear(level);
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
            wake(server, 1);
        }
    }

    @Override public void setRemoved() {
        if (level instanceof ServerLevel server) samples.suspend(server);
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
        if (view < 0) {
            stock = input.read("stock", ItemStack.OPTIONAL_CODEC).orElse(ItemStack.EMPTY);
            samples.load(input, stock);
        } else {
            refused = input.getBooleanOr("stop", false) ? 3 : 0;
            var silhouette = input.read("article", Identifier.CODEC).flatMap(BuiltInRegistries.ITEM::getOptional).orElse(Items.AIR);
            stock = view == 0 || silhouette == Items.AIR ? ItemStack.EMPTY : new ItemStack(silhouette, view);
        }
    }
}
