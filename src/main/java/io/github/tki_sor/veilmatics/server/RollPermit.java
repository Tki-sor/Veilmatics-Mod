package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.ROLL_STAND;
import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.ROLL_STAND_ITEM;
import static io.github.tki_sor.veilmatics.server.ModuleIssue.*;

import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.server.ModuleDrawing.Refused;
import io.github.tki_sor.veilmatics.simulation.Electrical;
import io.github.tki_sor.veilmatics.simulation.ModuleSpan;
import io.github.tki_sor.veilmatics.simulation.press.RollPass;
import io.netty.buffer.ByteBuf;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import org.jspecify.annotations.Nullable;

/// Fit a two-pass mill over an existing conveyor. Neither the old belt,
/// its contents nor a compatible installed stand belongs to the order.
@EventBusSubscriber(modid = Veilmatics.MOD_ID)
public final class RollPermit {
    private static final Map<ServerPlayer, RollPermit> BOOKS = new WeakHashMap<>();
    private static long sequence;

    public enum Fit { FREE, KEEP, NO_BED, TURN, HOIST, OCCUPIED, LIFTED }

    public record Seat(BlockPos at, boolean fast, Fit fit) {
        public boolean legal() { return fit == Fit.FREE || fit == Fit.KEEP; }
        int seal() { return fit.ordinal() << 1 | (fast ? 1 : 0); }
    }

    public record Pair(BlockPos inlet, Direction forward, boolean reserve, boolean dock,
                       boolean fast, boolean clear, Seat rough, Seat finish) {
        public int seal() {
            return forward.get2DDataValue() | (reserve ? 4 : 0) | (dock ? 8 : 0) | (fast ? 16 : 0)
                    | (clear ? 32 : 0) | rough.seal() << 6 | finish.seal() << 10;
        }
        public Seat seat(int stage) { return stage == 0 ? rough : finish; }
        public boolean fits() { return (!reserve || clear) && rough.legal() && finish.legal(); }
        public int cost() { return (rough.fit == Fit.FREE ? 1 : 0) + (finish.fit == Fit.FREE ? 1 : 0); }
        public BlockState stand(int stage) {
            return ROLL_STAND.get().defaultBlockState().setValue(RollStandBlock.FACING, forward)
                    .setValue(RollStandBlock.FINISH, stage == 1).setValue(RollStandBlock.FITTED,true);
        }
        public int watts() { return RollPass.ratedW(rough.fast) + RollPass.ratedW(finish.fast); }

        /// Nominal ceiling for this footprint only. A consecutive output
        /// can overlap both passes, but pickup from a store is a separate
        /// stroke even if the worker puts the first stand on that same tile.
        public int plates() {
            int period = Math.max(RollPass.ticks(rough.fast), RollPass.ticks(finish.fast));
            if (dock) period = Math.max(period, reserve ? RollPass.ticks(fast) : RollPass.cribTicks(fast));
            return 60 * Electrical.TICKS_PER_SECOND / period;
        }
    }

    public static boolean holds(ItemStack stack) {
        return stack.is(ROLL_STAND_ITEM.get())
                && ItemStack.isSameItemSameComponents(stack, ROLL_STAND_ITEM.get().getDefaultInstance());
    }

    public static boolean bed(@Nullable BlockState state) { return BeltCrown.goodBed(state); }

    /// Unloaded neighbours are not air. Look at public block states only.
    public static @Nullable Pair survey(Level level, BlockPos inlet, boolean reserve) {
        var start = PowerCableBlock.loaded(level, inlet);
        if (!bed(start) || !level.isInWorldBounds(inlet.above())) return null;
        var forward = TransportBlock.output(start);
        var before = PowerCableBlock.loaded(level, inlet.relative(forward.getOpposite()));
        var a = reserve ? inlet.relative(forward) : inlet;
        var b = a.relative(forward);
        if (before == null || !level.hasChunkAt(a) || !level.hasChunkAt(b)) return null;
        return new Pair(inlet.immutable(), forward, reserve, TransportBlockEntity.storeMouth(before),
                start.getValue(TransportBlock.UPGRADED), level.getBlockState(inlet.above()).isAir(),
                inspect(level, a, forward, false), inspect(level, b, forward, true));
    }

    private static Seat inspect(Level level, BlockPos bed, Direction forward, boolean finish) {
        var pos = bed.above();
        var state = level.getBlockState(bed);
        if (!bed(state)) return new Seat(pos, false, Fit.NO_BED);
        var head = level.getBlockState(pos);
        var casting=ROLL_STAND.get().defaultBlockState().setValue(RollStandBlock.FACING,forward);
        Fit fit = TransportBlock.output(state) != forward ? Fit.TURN
                : BeltLayout.inHoistWay(level, pos) ? Fit.HOIST
                : RollCastingBlock.obstruction(level,pos,casting)!=null ? Fit.OCCUPIED
                : head.is(ROLL_STAND.get()) && head.getValue(RollStandBlock.LIFTED) ? Fit.LIFTED
                : head.isAir() ? Fit.FREE
                : head.is(ROLL_STAND.get()) && head.getValue(RollStandBlock.FACING) == forward
                && head.getValue(RollStandBlock.FINISH) == finish && head.getValue(RollStandBlock.FITTED) ? Fit.KEEP : Fit.OCCUPIED;
        return new Seat(pos, state.getValue(TransportBlock.UPGRADED), fit);
    }

    public record Ask(int id, BlockPos inlet, int seal, long ticket) implements CustomPacketPayload {
        static final Type<Ask> TYPE = new Type<>(ModuleNet.id("mill_pair"));
        static final StreamCodec<ByteBuf, Ask> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, Ask::id, BlockPos.STREAM_CODEC, Ask::inlet,
                ByteBufCodecs.VAR_INT, Ask::seal, ByteBufCodecs.VAR_LONG, Ask::ticket, Ask::new);
        @Override public Type<Ask> type() { return TYPE; }
    }

    public record Reply(int id, ModuleIssue issue, int bad, long ticket, int missing) implements CustomPacketPayload {
        public static final Type<Reply> TYPE = new Type<>(ModuleNet.id("mill_ticket"));
        static final StreamCodec<ByteBuf, Reply> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, Reply::id,
                ByteBufCodecs.VAR_INT.map(i -> ModuleIssue.values()[i], Enum::ordinal), Reply::issue,
                ByteBufCodecs.VAR_INT, Reply::bad, ByteBufCodecs.VAR_LONG, Reply::ticket,
                ByteBufCodecs.VAR_INT, Reply::missing, Reply::new);
        @Override public Type<Reply> type() { return TYPE; }
    }

    @SubscribeEvent public static void register(RegisterPayloadHandlersEvent event) {
        event.registrar("1").playToServer(Ask.TYPE, Ask.CODEC, (ask, context) -> {
            if (context.player() instanceof ServerPlayer player) context.reply(process(player, ask));
        }).playToClient(Reply.TYPE, Reply.CODEC);
    }

    private record Quote(long ticket, int tick, int slot, boolean creative, Pair pair,
                         WeakReference<BlockEntity> inlet, WeakReference<BlockEntity> rough,
                         WeakReference<BlockEntity> finish) {
        boolean current(Level level, Pair current) {
            return pair.equals(current) && same(level, pair.inlet, inlet)
                    && same(level, pair.rough.at.below(), rough) && same(level, pair.finish.at.below(), finish);
        }

        private static boolean same(Level level, BlockPos bed, WeakReference<BlockEntity> original) {
            var entity = original.get();
            return entity instanceof TransportBlockEntity && !entity.isRemoved() && level.getBlockEntity(bed) == entity;
        }
    }

    private int checked = -100;
    private @Nullable Quote quote;

    static Reply process(ServerPlayer worker, Ask ask) {
        try {
            return BOOKS.computeIfAbsent(worker, ignored -> new RollPermit()).request(worker, ask);
        } catch (Refused denied) {
            return new Reply(ask.id, denied.issue, 3, 0, 0);
        }
    }

    private Reply request(ServerPlayer worker, Ask ask) {
        var old = quote;
        quote = null;
        var level = worker.level();
        var inlet = ask.inlet;
        int slot = worker.getInventory().getSelectedSlot();
        if (!ModuleSession.available(worker) || !level.getServer().isSameThread()
                || !holds(worker.getMainHandItem())) throw new Refused(PROTECTED, inlet);
        if (ask.ticket == 0) {
            if (worker.tickCount - checked < 2) throw new Refused(REFUSED, inlet);
            checked = worker.tickCount;
        } else if (old == null || old.ticket != ask.ticket || old.slot != slot
                || old.creative != worker.hasInfiniteMaterials() || worker.tickCount < old.tick
                || worker.tickCount - old.tick > 100) throw new Refused(EXPIRED, inlet);
        if (!ModuleDrawing.nearby(worker, inlet)) throw new Refused(RANGE, inlet);
        var floor = new ModuleDatum(worker);
        if (!floor.permitted(inlet)) throw new Refused(PROTECTED, inlet);
        var pair = survey(level, inlet, (ask.seal & 4) != 0);
        if (pair == null || pair.seal() != ask.seal || !pair.fits()) throw new Refused(CHANGED, inlet);
        for (int i = 0; i < 2; i++) {
            var pos = pair.seat(i).at;
            if (!floor.permitted(pos.below()) || !floor.permitted(pos)) throw new Refused(PROTECTED, pos);
            if(pair.seat(i).fit==Fit.FREE)checkCastingAccess(worker,pos,pair.forward);
        }
        if (pair.cost() == 0) return new Reply(ask.id, EMPTY, 0, 0, 0);
        var price = ask.ticket != 0 ? old : new Quote(++sequence, worker.tickCount, slot,
                worker.hasInfiniteMaterials(), pair, weak(level, inlet), weak(level, pair.rough.at.below()),
                weak(level, pair.finish.at.below()));
        if (!price.current(level, pair)) throw new Refused(CHANGED, inlet);
        var rule = new Tooling(worker, price);
        var parts = new ArrayList<ModuleDrawing.Part>(2);
        var pin = pair.rough.at;
        for (int i = 0; i < 2; i++) if (pair.seat(i).fit == Fit.FREE) {
            parts.add(new ModuleDrawing.Part(pair.seat(i).at.subtract(pin), rule, pair.stand(i),
                    ModuleRule.Note.EMPTY, null, 0, 0));
        }
        var delta = pair.finish.at.subtract(pin);
        var drawing = new ModuleDrawing(new ModuleSpan(delta.getX(), 0, delta.getZ()), parts);
        var order = new ModulePlacement(worker, drawing, pin, Rotation.NONE);
        if (order.issue != CLEAR) {
            int mask = order.problem.equals(pin) ? 1 : 2;
            return new Reply(ask.id, order.issue, mask, 0, order.stock.missing);
        }
        if (ask.ticket != 0) {
            order.build();
            return new Reply(ask.id, CLEAR, 0, 0, 0);
        }
        quote = price;
        return new Reply(ask.id, CLEAR, 0, price.ticket, 0);
    }

    private static void checkCastingAccess(ServerPlayer worker,BlockPos pos,Direction forward){
        for(int slot=1;slot<=RollCastingBlock.COUNT;slot++){
            var at=pos.offset(RollCastingBlock.offset(forward,slot));
            if(!worker.level().isInWorldBounds(at))continue;
            var block=PowerCableBlock.loaded(worker.level(),at);
            if(block!=null&&(block.isAir()||block.getBlock() instanceof RollCastingBlock)
                    && !ModuleDrawing.accessible(worker,at)) throw new Refused(PROTECTED,at);
        }
    }

    private static WeakReference<BlockEntity> weak(ServerLevel level, BlockPos p) {
        return new WeakReference<>(level.getBlockEntity(p));
    }

    /// Last check after permission listeners, before payment. A reused
    /// head can be working; it never has its charge or progress rewritten.
    private record Tooling(ServerPlayer worker, Quote quote) implements ModuleRule {
        @Override public boolean matches(BlockState state) { return state.is(ROLL_STAND.get()); }
        @Override public BlockState shell(BlockState state) { return state; }
        @Override public boolean install(Site site) {
            var pair = quote.pair;
            var level = site.level();
            if (!ModuleSession.available(worker) || worker.level() != level
                    || worker.hasInfiniteMaterials() != quote.creative
                    || worker.getInventory().getSelectedSlot() != quote.slot || !holds(worker.getMainHandItem())
                    || !quote.current(level, pair)) return false;
            checkCastingAccess(worker,site.pos(),pair.forward);
            var actual = survey(level, pair.inlet, pair.reserve);
            return actual != null && actual.fits() && actual.cost() == 0 && actual.forward == pair.forward
                    && actual.dock == pair.dock && actual.fast == pair.fast
                    && actual.rough.fast == pair.rough.fast && actual.finish.fast == pair.finish.fast;
        }
    }
}
