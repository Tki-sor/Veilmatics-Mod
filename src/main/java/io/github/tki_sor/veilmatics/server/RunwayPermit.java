package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.CRANE_RAIL;
import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.CRANE_RAIL_ITEM;
import static io.github.tki_sor.veilmatics.server.ModuleIssue.*;
import static io.github.tki_sor.veilmatics.simulation.OverheadTravel.MAX_SPAN;

import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.server.ModuleDrawing.Refused;
import io.github.tki_sor.veilmatics.simulation.ModuleSpan;
import io.github.tki_sor.veilmatics.simulation.OverheadTravel;
import io.netty.buffer.ByteBuf;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import org.jspecify.annotations.Nullable;

/// A drawing of a single straight runway, derived afresh from the motor, not
/// from block ids or face masks supplied by a client. Only an unbroken prefix
/// belonging to this motor can be reused. An isolated tail is a different job.
@EventBusSubscriber(modid = Veilmatics.MOD_ID)
public final class RunwayPermit {
    private RunwayPermit() {}
    private static final Map<ServerPlayer, RunwayPermit> BOOKS = new WeakHashMap<>();
    private static final int LIFETIME = 100;
    private static long sequence;
    private @Nullable Offer quoted;
    private int last = -100;

    public record Ask(int id, BlockPos motor, BlockPos end, int built, long ticket)
            implements CustomPacketPayload {
        static final Type<Ask> TYPE = new Type<>(ModuleNet.id("runway_fit"));
        static final StreamCodec<ByteBuf, Ask> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, Ask::id, BlockPos.STREAM_CODEC, Ask::motor,
                BlockPos.STREAM_CODEC, Ask::end, ByteBufCodecs.VAR_INT, Ask::built,
                ByteBufCodecs.VAR_LONG, Ask::ticket, Ask::new);
        @Override public Type<Ask> type() { return TYPE; }
    }

    public record Reply(int id, ModuleIssue issue, BlockPos pin, long ticket, int missing)
            implements CustomPacketPayload {
        public static final Type<Reply> TYPE = new Type<>(ModuleNet.id("runway_offer"));
        static final StreamCodec<ByteBuf, Reply> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, Reply::id, ByteBufCodecs.VAR_INT.map(i -> ModuleIssue.values()[i], Enum::ordinal),
                Reply::issue, BlockPos.STREAM_CODEC, Reply::pin, ByteBufCodecs.VAR_LONG,
                Reply::ticket, ByteBufCodecs.VAR_INT, Reply::missing, Reply::new);
        @Override public Type<Reply> type() { return TYPE; }
    }

    @SubscribeEvent public static void register(RegisterPayloadHandlersEvent event) {
        event.registrar("1").playToServer(Ask.TYPE, Ask.CODEC, (ask, ctx) -> {
            if (ctx.player() instanceof ServerPlayer worker) ctx.reply(process(worker, ask));
        }).playToClient(Reply.TYPE, Reply.CODEC);
    }

    public record Line(BlockPos motor, Direction front, int built) {
        public BlockPos at(int step) { return motor.relative(front, step); }

        public int span(BlockPos cursor) {
            return front.getAxisDirection().getStep() * (front.getAxis() == Direction.Axis.X
                    ? cursor.getX() - motor.getX() : cursor.getZ() - motor.getZ());
        }

        public BlockState shape(Level level, int column, int end) {
            var state = CRANE_RAIL.get().defaultBlockState().setValue(CraneRailBlock.AXIS, front.getAxis());
            for (var side : Direction.Plane.HORIZONTAL) {
                var base = side == front && column < end || side == front.getOpposite() && column > built + 1
                        ? state : local(level, at(column).relative(side));
                state = CraneRailBlock.joint(state, side, base);
            }
            return state;
        }
    }

    private static @Nullable BlockState local(Level level, BlockPos pos) {
        return level.isInWorldBounds(pos) && level.getWorldBorder().isWithinBounds(pos)
                && level.hasChunkAt(pos) ? level.getBlockState(pos) : null;
    }

    /// The cursor may catch the crown of a rail instead of the drive.
    /// Never infer which one owns a head-on or over-length line.
    public static @Nullable Line locate(Level level, BlockPos target) {
        var base = local(level, target);
        if (base == null) return null;
        if (base.getBlock() instanceof BridgeCraneBlock)
            return trace(level, target, base.getValue(BridgeCraneBlock.FACING));
        if (!(base.getBlock() instanceof CraneRailBlock)) return null;
        for (var side : Direction.Plane.HORIZONTAL) {
            if (!CraneRailBlock.continuous(base, side)) continue;
            for (int step = 1; step <= MAX_SPAN; step++) {
                var p = target.relative(side, step);
                var next = local(level, p);
                if (next == null) break;
                if (CraneRailBlock.continuous(next, side)) continue;
                if (!CraneRailBlock.buffer(next, side)) return trace(level, p, side.getOpposite());
                break;
            }
        }
        return null;
    }

    private static @Nullable Line trace(Level level, BlockPos motor, Direction front) {
        for (int n = 1; n <= MAX_SPAN + 1; n++) {
            var next = local(level, motor.relative(front, n));
            if (next == null) return null;
            if (!CraneRailBlock.continuous(next, front))
                return CraneRailBlock.buffer(next, front) ? new Line(motor.immutable(), front, n - 1) : null;
        }
        return null;
    }

    private record Offer(long key, int issued, int slot, WeakReference<BridgeCraneEntity> owner,
                         Line line, int length, List<ModulePlacement.Mark> marks) {}

    public static Reply process(ServerPlayer worker, Ask ask) {
        var book = BOOKS.computeIfAbsent(worker, unused -> new RunwayPermit());
        try {
            return book.inspect(worker, ask);
        } catch (Refused denied) {
            return new Reply(ask.id, denied.issue, denied.where, 0, 0);
        }
    }

    private Reply inspect(ServerPlayer worker, Ask ask) {
        var old = quoted;
        quoted = null;
        var head = ask.motor;
        var level = worker.level();
        if (!ModuleSession.available(worker) || !level.getServer().isSameThread()
                || !rail(worker.getMainHandItem())) throw new Refused(PROTECTED, head);
        if (ask.ticket == 0) {
            if (worker.tickCount - last < 2) throw new Refused(REFUSED, head);
            last = worker.tickCount;
        } else if (old == null || old.key != ask.ticket || worker.tickCount - old.issued > LIFETIME
                || old.slot != worker.getInventory().getSelectedSlot()) throw new Refused(EXPIRED, head);
        if (!ModuleDrawing.nearby(worker, head) || !ModuleDrawing.nearby(worker, ask.end))
            throw new Refused(RANGE, head);
        var floor = new ModuleDatum(worker);
        if (!floor.permitted(head)) throw new Refused(PROTECTED, head);
        if (!(level.getBlockEntity(head) instanceof BridgeCraneEntity owner) || owner.isRemoved()
                || owner.travel().phase() != OverheadTravel.Phase.HOME) throw new Refused(CHANGED, head);
        var line = trace(level, head, owner.direction());
        if (line == null || ask.built != line.built) throw new Refused(CHANGED, head);
        int count = line.span(ask.end);
        if (count <= line.built || count > MAX_SPAN || !line.at(count).equals(ask.end))
            throw new Refused(SIZE, ask.end);
        if (ask.ticket != 0 && (old.owner.get() != owner || !line.equals(old.line) || old.length != count))
            throw new Refused(CHANGED, head);

        var rule = new Extension(worker, owner, line, count);
        rule.check(false, floor);
        var parts = new ArrayList<ModuleDrawing.Part>();
        var first = line.at(line.built + 1);
        var delta = ask.end.subtract(first);
        var span = new ModuleSpan(delta.getX(), 0, delta.getZ());
        for (int col = line.built + 1; col <= count; col++)
            parts.add(new ModuleDrawing.Part(line.at(col).subtract(first), rule, line.shape(level, col, count),
                    ModuleRule.Note.EMPTY, null, 0, 0));
        var site = new ModulePlacement(worker, new ModuleDrawing(span, parts), first, Rotation.NONE);
        if (site.issue != CLEAR)
            return new Reply(ask.id, site.issue, site.problem, 0, site.stock.missing);
        if (ask.ticket != 0) {
            if (!old.marks.equals(site.marks)) throw new Refused(CHANGED, head);
            site.build();
            return new Reply(ask.id, CLEAR, ask.end, 0, 0);
        }
        long key = ++sequence;
        quoted = new Offer(key, worker.tickCount, worker.getInventory().getSelectedSlot(),
                new WeakReference<>(owner), line, count, site.marks);
        return new Reply(ask.id, CLEAR, ask.end, key, 0);
    }

    public static boolean rail(ItemStack stack) {
        return stack.is(CRANE_RAIL_ITEM.get()) && ItemStack.isSameItemSameComponents(stack,
                CRANE_RAIL_ITEM.get().getDefaultInstance());
    }

    private record Extension(ServerPlayer worker, BridgeCraneEntity drive, Line line, int end) implements ModuleRule {
        @Override public boolean matches(BlockState state) { return state.getBlock() instanceof CraneRailBlock; }
        @Override public BlockState shell(BlockState state) { return state; }

        private void check(boolean placed, ModuleDatum floor) {
            var level = worker.level();
            if (drive.getLevel() != level || drive.isRemoved() || !floor.permitted(line.motor)
                    || level.getBlockEntity(line.motor) != drive || drive.direction() != line.front
                    || drive.travel().phase() != OverheadTravel.Phase.HOME
                    || !rail(worker.getMainHandItem()) || !ModuleSession.available(worker))
                throw new Refused(CHANGED, line.motor);
            for (int column = 0; column <= end; column++) {
                var p = line.at(column);
                if (column <= line.built && !floor.permitted(p)) throw new Refused(PROTECTED, p);
                if (column > 0 && (column <= line.built || placed)
                        && !CraneRailBlock.continuous(local(level, p), line.front)) throw new Refused(CHANGED, p);
                var below = local(level, p.below());
                if (below == null) throw new Refused(UNLOADED, p);
                if (!below.isAir()) throw new Refused(SUPPORT, p.below());
            }
            var next = line.at(end + 1);
            var neighbor = local(level, next);
            if (neighbor == null || !CraneRailBlock.buffer(neighbor, line.front)) throw new Refused(CROSSED, next);
        }

        /// Protection listeners may have replaced the drive, attached a
        /// second runway, or filled the loading gauge during the event.
        @Override public boolean install(Site site) {
            if (site.pos().equals(line.at(line.built + 1))) check(true, new ModuleDatum(worker));
            return true;
        }
    }
}
