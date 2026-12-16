package io.github.tki_sor.veilmatics.server;

import com.mojang.serialization.Codec;
import java.util.List;
import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.simulation.ShiftBook;
import io.github.tki_sor.veilmatics.simulation.ShiftStrip;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderGetter;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;
import org.jspecify.annotations.Nullable;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

/// A physical observer, not a second billing system. Subscribe for exactly one
/// interval, use only the endpoint of each electric transfer and the actual
/// successful outfeed. Never scan inventories or extrapolate idle time.
public final class ShiftClockEntity extends BlockEntity {
    static final Codec<List<Integer>> COLUMNS = Codec.intRange(0, ShiftBook.MAX_BUCKET)
            .listOf(ShiftBook.SIZE, ShiftBook.SIZE);
    static final Codec<List<Integer>> SAMPLES = Codec.intRange(0, ShiftStrip.MAX).listOf(0, ShiftStrip.SIZE);
    private final ShiftStrip strip = new ShiftStrip();
    ShiftStrip strip() { return strip; }

    private static final InstrumentMounts LIVE = new InstrumentMounts();
    private final InstrumentMounts.Token token = new InstrumentMounts.Token();
    private final ShiftBook book = new ShiftBook();
    private @Nullable Direction mounted;
    private @Nullable Identifier product;
    private long first, lastCheck;
    private int serial;
    private ShiftCardItem.@Nullable Card previous;
    private int published = -1;
    private int drawnAge, drawnCount, drawnTarget;
    private long seen;

    public ShiftClockEntity(BlockPos pos, BlockState state) {
        super(ContentRegistry.SHIFT_ESCAPEMENT.get(), pos, state);
    }

    public ShiftBook book() { return book; }
    public @Nullable Identifier product() { return product; }
    public int progress() { return Math.max(0, published); }

    int serial() { return serial; }
    int station(ServerLevel server) { return instrument(server, getBlockState().getValue(ShiftClockBlock.FACING)); }
    ShiftCardItem.@Nullable Card previous() { return previous; }
    ShiftCardItem.@Nullable Card seal() {
        if (book.running() || book.mark() == ShiftBook.IDLE) return null;
        var report = new ShiftCardItem.Card(product == null ? ShiftCardItem.NONE : product, book.sheet(), strip.marks());
        return report.valid() ? report : null;
    }

    public float dial(long now, float partial) {
        boolean live = getBlockState().getValue(ShiftClockBlock.MARK) == ShiftBook.RUN;
        float after = live ? Math.clamp(now - seen + partial, 0, 22) : 0;
        return Math.min(1, (drawnAge + after) / ShiftBook.PERIOD);
    }

    public float fill() {
        return drawnTarget < 1 ? 0 : Math.min(1, (float) drawnCount / drawnTarget);
    }

    public int reading() { return drawnCount; }

    @Override public void onLoad() {
        super.onLoad();
        if (level instanceof ServerLevel server && getBlockState().getValue(ShiftClockBlock.MARK) != book.mark())
            server.scheduleTick(worldPosition, getBlockState().getBlock(), 1);
    }

    private void release() {
        if (mounted != null && level instanceof ServerLevel server) {
            LIVE.remount(server, worldPosition, token, mounted, null);
            mounted = null;
        }
        if (book.running()) book.end(ShiftBook.LOST, book.age());
    }

    @Override public void onChunkUnloaded() {
        release();
        super.onChunkUnloaded();
    }

    @Override public void setRemoved() {
        release();
        super.setRemoved();
    }

    private int instrument(ServerLevel server, Direction face) {
        var target = worldPosition.relative(face);
        if (!PowerCableBlock.activePosition(server, target)) return 0;
        var source = PowerCableBlock.loaded(server, target);
        return source == null ? 0 : ShiftClockBlock.station(source);
    }

    boolean start(ServerLevel server, int goal) {
        if (isRemoved() || book.running() || goal < 1 || goal > ShiftBook.MAX_GOAL) return false;
        var face = getBlockState().getValue(ShiftClockBlock.FACING);
        int model = instrument(server, face);
        if (model == 0) return false;
        previous = seal();
        serial++;
        product = null;
        book.begin(model, goal);
        strip.clear();
        LIVE.remount(server, worldPosition, token, mounted, face);
        mounted = face;
        lastCheck = server.getGameTime();
        // Neither an earlier nor a later machine tick on the player's click
        // belongs in the first column.
        first = lastCheck + 1;
        publish(server);
        return true;
    }

    void stop(ServerLevel server) {
        if (!book.running()) return;
        update(server, true);
    }

    void checkContact(ServerLevel server) {
        if (book.running() && (mounted == null || instrument(server, mounted) != book.station())) {
            book.end(ShiftBook.LOST, book.age());
            release();
            server.blockEntityChanged(worldPosition);
            server.scheduleTick(worldPosition, getBlockState().getBlock(), 1);
        }
    }

    void tick(ServerLevel server) { update(server, false); }

    private void update(ServerLevel server, boolean halt) {
        if (isRemoved()) return;
        if (book.running()) {
            long now = server.getGameTime();
            int elapsed = Math.clamp(now - first, 0, ShiftBook.PERIOD);
            if (mounted == null || getBlockState().getValue(ShiftClockBlock.FACING) != mounted
                    || now < lastCheck || now - lastCheck > 40 || instrument(server, mounted) != book.station())
                book.end(ShiftBook.LOST, book.age());
            else if (elapsed == ShiftBook.PERIOD) book.end(ShiftBook.MET, elapsed);
            else if (halt) book.end(ShiftBook.HALTED, elapsed);
            else {
                book.advance(elapsed);
                int sample = ShiftStrip.index(elapsed);
                if (sample >= 0)
                    strip.stamp(sample, ShiftWatch.read(server, worldPosition.relative(mounted), book.station()));
            }
            lastCheck = now;
        }
        publish(server);
    }

    private void publish(ServerLevel server) {
        if (!book.running()) release();
        var state = getBlockState();
        var block = (ShiftClockBlock) state.getBlock();
        var next = state.setValue(ShiftClockBlock.MARK, book.mark());
        server.blockEntityChanged(worldPosition);
        if (state != next) {
            server.setBlock(worldPosition, next, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
            if (block.signal(state) != block.signal(next)) block.ring(server, worldPosition, next.getValue(ShiftClockBlock.FACING));
        } else server.sendBlockUpdated(worldPosition, state, state, Block.UPDATE_CLIENTS);
        if (published != book.comparator()) {
            published = book.comparator();
            ComparatorOutput.updateTransport(server, worldPosition, block);
        }
        if (book.running()) {
            int elapsed = Math.clamp(lastCheck - first, -1, ShiftBook.PERIOD);
            server.scheduleTick(worldPosition, block, Math.max(1, ShiftStrip.next(elapsed) - elapsed));
        }
    }

    static void receipt(ServerLevel level, BlockPos source, Item product, int pieces) {
        register(level, source, product, pieces);
    }

    static void joules(ServerLevel level, BlockPos source, int amount) {
        register(level, source, null, amount);
    }

    private static void register(ServerLevel server, BlockPos source, @Nullable Item item, int quantity) {
        ModuleChronometer.receipt(server, source, item, quantity);
        for (int mask = LIVE.faces(server, source); mask != 0; mask &= mask - 1) {
            var face = FluidPipeBlock.SIDES[Integer.numberOfTrailingZeros(mask)];
            var site = source.relative(face);
            if (!(TransportBlockEntity.present(server, site) instanceof ShiftClockEntity clock)
                    || clock.isRemoved() || clock.mounted != face.getOpposite()) continue;
            long raw = server.getGameTime() - clock.first;
            if (raw < 0 || raw >= ShiftBook.PERIOD || !clock.book.running()) continue;
            if (clock.instrument(server, clock.mounted) != clock.book.station()
                    || !PowerCableBlock.activePosition(server, site))
                clock.book.end(ShiftBook.LOST, clock.book.age());
            else if (item == null) clock.book.powered((int) raw, quantity);
            else {
                var id = BuiltInRegistries.ITEM.getKey(item);
                if (clock.product == null) clock.product = id;
                clock.book.finished((int) raw, id.equals(clock.product), quantity);
            }
            // No neighbor updates while the machine is handing off stock.
            server.blockEntityChanged(site);
        }
    }

    @Override protected void saveAdditional(ValueOutput out) {
        super.saveAdditional(out);
        if (book.mark() != ShiftBook.IDLE) out.store("columns", COLUMNS, book.sheet());
        if (product != null) out.store("product", Identifier.CODEC, product);
        if (previous != null) out.store("previous", ShiftCardItem.CODEC, previous);
        if (strip.length() > 0) out.store("punches", SAMPLES, strip.marks());
    }

    @Override protected void loadAdditional(ValueInput in) {
        super.loadAdditional(in);
        if (in.getBooleanOr("visible", false)) {
            drawnAge = Math.clamp(in.getIntOr("age", 0), 0, ShiftBook.PERIOD);
            drawnTarget = Math.clamp(in.getIntOr("goal", 0), 0, ShiftBook.MAX_GOAL);
            drawnCount = Math.clamp(in.getIntOr("pieces", 0), 0, ShiftBook.MAX_BUCKET * ShiftBook.BINS);
            seen = level != null ? level.getGameTime() : 0;
            return;
        }
        in.read("columns", COLUMNS).ifPresent(book::restore);
        product = in.read("product", Identifier.CODEC).orElse(null);
        previous = in.read("previous", ShiftCardItem.CODEC).orElse(null);
        strip.restore(in.read("punches", SAMPLES).orElse(List.of()), book.age());
        published = book.comparator();
    }

    @Override public ClientboundBlockEntityDataPacket getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    /// An onlooker can see both hands but cannot read the operator's ledger.
    @Override public CompoundTag getUpdateTag(HolderGetter.Provider registries) {
        var tag = new CompoundTag();
        tag.putBoolean("visible", true);
        tag.putInt("age", book.age());
        tag.putInt("goal", book.goal());
        tag.putInt("pieces", book.count());
        return tag;
    }
}
