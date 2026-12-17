package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.simulation.RopeSpan;
import io.github.tki_sor.veilmatics.simulation.CableFeed;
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
import net.minecraft.world.level.Level;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import org.jspecify.annotations.Nullable;

/// Elastic batcher. The station above takes precedence over the one
/// behind us, so removing a receiver can never silently reverse a load.
/// The batch remembers which way it entered even after a save or rebuild.
public final class RopeLoaderEntity extends RopePortEntity {
    public static final int STROKE = CableFeed.FEED_TICKS;
    private static final int IDLE = CableFeed.QUIET_TICKS;
    private static final String LABEL = "status.veilmatics.rope_loader.";
    private ItemStack stock = ItemStack.EMPTY;
    private long landed;
    private boolean unloading;
    private static final int STOP = 1 + TransportBlock.INTERVAL / STROKE;
    private int refusals;
    private int displayed;
    private long returned;
    private int previous;
    private int lane;
    private Item silhouette = Items.AIR;

    public RopeLoaderEntity(BlockPos pos, BlockState state) {
        super(ContentRegistry.ROPE_LOADER_ENTITY.get(), pos, state);
    }

    public boolean empty() { return stock.isEmpty(); }
    public int pieces() { return stock.getCount(); }
    public Direction face() { return getBlockState().getValue(RopeLoaderBlock.FACING); }
    public Item article() { return silhouette; }
    public int displayed() { return displayed; }
    public boolean blocked() { return refusals == STOP; }

    static @Nullable RopeLoaderEntity at(ServerLevel level, BlockPos pos) {
        return TransportBlockEntity.present(level, pos) instanceof RopeLoaderEntity tray && !tray.isRemoved()
                && tray.getBlockState().getBlock() instanceof RopeLoaderBlock ? tray : null;
    }

    public boolean belowStation(Level level) {
        var state = PowerCableBlock.loaded(level, worldPosition.above());
        return state != null && state.getBlock() instanceof RopewayStationBlock;
    }

    /// The belt always sits at the open mouth. At the other side the
    /// cable must leave directly away from the curved backstop.
    boolean hasRearStation(ServerLevel level) {
        var end = face().getOpposite();
        var station = worldPosition.relative(end);
        return !belowStation(level) && FreightBay.online(level, station)
                && TransportBlockEntity.present(level, station) instanceof RopewayStationEntity rear
                && !rear.isRemoved() && rear.face() == end;
    }

    int limit() {
        int setting = RopeLoaderBlock.batch(getBlockState());
        return empty() ? setting : Math.min(stock.getMaxStackSize(), setting);
    }

    boolean accepts(ServerLevel level, BlockPos belt, ItemStack one) {
        return one.getCount() == 1 && !unloading && !isRemoved()
                && worldPosition.relative(face()).equals(belt)
                && (empty() ? CraneManifest.direct(one) != null
                    : stock.getCount() < limit() && !quiet(level.getGameTime())
                            && ItemStack.isSameItemSameComponents(stock, one))
                && hasRearStation(level) && !level.hasNeighborSignal(worldPosition)
                && ComparatorOutput.canNotify(level, worldPosition);
    }

    void collect(ServerLevel level, ItemStack one) {
        if (empty()) stock = one;
        else stock.grow(1);
        landed = level.getGameTime();
        adjusted(level);
    }

    @Override boolean connected(ServerLevel level) { return belowStation(level); }

    @Override int room(ServerLevel level, ItemStack stack) {
        return empty() && connected(level) && CraneManifest.direct(stack) != null
                && !level.hasNeighborSignal(worldPosition) && ComparatorOutput.canNotify(level, worldPosition)
                ? Math.min(RopeSpan.BATCH, stack.getMaxStackSize()) : 0;
    }

    private boolean quiet(long now) { return now - landed >= IDLE; }

    private long dueAt() {
        return landed + CableFeed.delay(unloading, pieces(), limit());
    }

    @Override ItemStack ready(ServerLevel level) {
        return !empty() && !unloading && level.getGameTime() >= dueAt() && hasRearStation(level)
                && !level.hasNeighborSignal(worldPosition) && ComparatorOutput.canNotify(level, worldPosition)
                ? stock : ItemStack.EMPTY;
    }

    @Override void land(ServerLevel level, ItemStack cargo) {
        stock = cargo;
        landed = level.getGameTime();
        unloading = true;
        lane = arrivalLane(level, face());
        adjusted(level);
    }

    @Override void release(ServerLevel level, int count) {
        stock = stock.copyWithCount(stock.getCount() - count);
        // When the destination had space for only part of the load, send
        // the rest on the next trip. Don't reopen the inlet in between.
        if (!empty()) landed = level.getGameTime() - IDLE;
        else unloading = false;
        publish(level);
    }

    void takeBack(ServerLevel level, Player player) {
        if (stock.isEmpty() || !player.getMainHandItem().isEmpty()) return;
        var saved = stock;
        stock = ItemStack.EMPTY;
        unloading = false;
        player.setItemInHand(InteractionHand.MAIN_HAND, saved);
        publish(level);
    }

    int signal(long now) {
        if (empty()) return 0;
        if (!unloading && now >= dueAt()) return 15;
        int full = unloading ? Math.min(stock.getMaxStackSize(), RopeSpan.BATCH) : limit();
        return Math.min(unloading ? 15 : 14, 1 + 14 * pieces() / full);
    }

    void adjusted(ServerLevel level) {
        wake(level);
        publish(level);
    }

    private void wake(ServerLevel level) {
        if (empty() || isRemoved()) return;
        long wait = dueAt() - level.getGameTime();
        if (wait > 0 || unloading)
            level.scheduleTick(worldPosition, getBlockState().getBlock(), Math.clamp(wait <= 0 ? STROKE : wait, 1, IDLE));
    }

    @Override public void onLoad() {
        super.onLoad();
        if (level instanceof ServerLevel server) wake(server);
    }

    /// A regular belt can occupy the mouth for two four-tick strokes.
    /// Only publish the edges of a longer refusal; no extra retries.
    private void waitForBelt(ServerLevel level, boolean refused) {
        boolean before = blocked();
        refusals = refused ? Math.min(STOP, refusals + 1) : 0;
        if (before != blocked())
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
        wake(level);
    }

    private boolean pass(ServerLevel level, BlockEntity receiver, ItemStack one, boolean commit) {
        if (receiver instanceof CellDockEntity dock)
            return dock.receive(level, one, face().getOpposite(), commit);
        return receiver instanceof TransportBlockEntity belt
                && belt.receivePick(level, worldPosition, face(), one, commit);
    }

    void step(ServerLevel level) {
        if (empty() || isRemoved()) return;
        long now = level.getGameTime();
        if (now < dueAt()) { wake(level); return; }
        if (!unloading) {
            ComparatorOutput.updateTransport(level, worldPosition, getBlockState().getBlock());
            return;
        }
        var out = worldPosition.relative(face());
        var receiver = TransportBlockEntity.present(level, out);
        if (level.hasNeighborSignal(worldPosition) || !ComparatorOutput.canNotify(level, worldPosition)
                || !(receiver instanceof TransportBlockEntity || receiver instanceof CellDockEntity)) {
            waitForBelt(level, false);
            return;
        }
        ItemStack one = stock.copyWithCount(1);
        if (!pass(level, receiver, one, false)) {
            waitForBelt(level, true);
            return;
        }
        // Both sides must be queryable with their new counts if the belt
        // alerts a comparator or even loses its support during delivery.
        var before = stock;
        long was = landed;
        stock = before.copyWithCount(pieces() - 1);
        unloading = !empty();
        landed = now;
        if (!pass(level, receiver, one, true)) {
            stock = before;
            unloading = true;
            landed = was;
        }
        if (at(level, worldPosition) == this) adjusted(level);
    }

    public float scale(long now, float partial) {
        return previous + (displayed - previous) * CableFeed.slide(now - returned, partial);
    }

    public long receivedAt() { return returned; }
    public int lane() { return lane; }

    public float placing(long now, float partial) {
        return displayed <= previous ? 1 : CableFeed.slide(now - returned, partial);
    }

    public boolean unloading() { return unloading; }

    public Component readout(ServerLevel level) {
        boolean receiver = unloading || empty() && belowStation(level);
        String key = !receiver && !hasRearStation(level) ? "align" : level.hasNeighborSignal(worldPosition) ? "held"
                : receiver ? empty() ? "out" : "release"
                : !empty() && level.getGameTime() >= dueAt() ? "ready" : "fill";
        var action = key.equals("fill") ? Component.translatable(LABEL + key, limit())
                : Component.translatable(LABEL + key);
        return empty() ? action : Component.translatable(LABEL + "cargo", action, stock.getHoverName(), stock.getCount());
    }

    private void publish(ServerLevel level) {
        refusals = 0;
        level.blockEntityChanged(worldPosition);
        var state = getBlockState();
        level.sendBlockUpdated(worldPosition, state, state, Block.UPDATE_CLIENTS);
        ComparatorOutput.updateTransport(level, worldPosition, state.getBlock());
    }

    @Override public void preRemoveSideEffects(BlockPos pos, BlockState state) {
        if (level instanceof ServerLevel server && !stock.isEmpty()) {
            var saved = stock;
            stock = ItemStack.EMPTY;
            Block.popResource(server, pos, saved);
        }
        super.preRemoveSideEffects(pos, state);
    }

    @Override public ClientboundBlockEntityDataPacket getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    @Override public CompoundTag getUpdateTag(HolderGetter.Provider registries) {
        var tag = new CompoundTag();
        tag.putInt("on_deck", stock.getCount());
        if (!stock.isEmpty()) {
            tag.putBoolean("unload", unloading);
            if (blocked()) tag.putBoolean("stop", true);
            long age = level == null ? STROKE : level.getGameTime() - landed;
            if (age >= 0 && age < STROKE) {
                tag.putLong("placed", landed);
                if (unloading) tag.putInt("lane", lane);
            }
            tag.putString("article", BuiltInRegistries.ITEM.getKey(stock.getItem()).toString());
        }
        return tag;
    }

    @Override protected void saveAdditional(ValueOutput output) {
        super.saveAdditional(output);
        output.store("stock", ItemStack.OPTIONAL_CODEC, stock);
        if (!stock.isEmpty()) {
            output.putLong("landed", landed);
            output.putBoolean("unload", unloading);
        }
    }

    @Override protected void loadAdditional(ValueInput input) {
        unloading = input.getBooleanOr("unload", false);
        int view = input.getIntOr("on_deck", -1);
        refusals = view > 0 && unloading && input.getBooleanOr("stop", false) ? STOP : 0;
        if (view >= 0) {
            previous = displayed;
            boolean decrease = view < displayed;
            returned = decrease && level != null ? level.getGameTime() : input.getLongOr("placed", -STROKE);
            lane = input.getIntOr("lane", 0);
            displayed = Math.min(view, RopeSpan.BATCH);
            silhouette = view == 0 ? Items.AIR : input.read("article", Identifier.CODEC)
                    .flatMap(BuiltInRegistries.ITEM::getOptional).orElse(Items.AIR);
            return;
        }
        super.loadAdditional(input);
        landed = input.getLongOr("landed", 0);
        stock = input.read("stock", ItemStack.OPTIONAL_CODEC).orElse(ItemStack.EMPTY);
        if (empty()) unloading = false;
    }
}
