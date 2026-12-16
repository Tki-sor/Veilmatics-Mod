package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.server.BeltTurn.Fault.*;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.server.BeltTurn.Fault;
import io.github.tki_sor.veilmatics.server.BeltTurn.Route;
import io.netty.buffer.ByteBuf;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.EventHooks;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.common.util.BlockSnapshot;
import org.jspecify.annotations.Nullable;

/// Changing a live route is a different action from laying one. The bytes
/// describe the old run, never a proposed list of edits. The server must
/// independently find that entire run, its old stores and a safe inverse.
@EventBusSubscriber(modid = Veilmatics.MOD_ID)
public final class BeltTurnPermit {
    private static final Map<ServerPlayer, BeltTurnPermit> WORKERS = new WeakHashMap<>();
    /// One inspection per edit. Never refresh an old quote by silently
    /// accepting new block entities at the same coordinates.
    public static final int LIFETIME = 600;
    private static long serial;
    private @Nullable Quote offered;
    private int checked = -100;

    public record Ask(int id, BlockPos start, byte[] before, int docks, long token) implements CustomPacketPayload {
        static final Type<Ask> TYPE = new Type<>(ModuleNet.id("rewind_belt"));
        static final StreamCodec<ByteBuf, Ask> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, Ask::id, BlockPos.STREAM_CODEC, Ask::start,
                ByteBufCodecs.byteArray(BeltTurn.LIMIT), Ask::before, ByteBufCodecs.VAR_INT, Ask::docks,
                ByteBufCodecs.VAR_LONG, Ask::token, Ask::new);
        @Override public Type<Ask> type() { return TYPE; }
    }

    public record Reply(int id, Fault fault, BlockPos spot, long token) implements CustomPacketPayload {
        public static final Type<Reply> TYPE = new Type<>(ModuleNet.id("rewind_ticket"));
        static final StreamCodec<ByteBuf, Reply> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, Reply::id, ByteBufCodecs.VAR_INT.map(i -> Fault.values()[i], Enum::ordinal),
                Reply::fault, BlockPos.STREAM_CODEC, Reply::spot, ByteBufCodecs.VAR_LONG, Reply::token, Reply::new);
        @Override public Type<Reply> type() { return TYPE; }
    }

    @SubscribeEvent public static void register(RegisterPayloadHandlersEvent event) {
        event.registrar("1").playToServer(Ask.TYPE, Ask.CODEC, (ask, ctx) -> {
            if (ctx.player() instanceof ServerPlayer worker) ctx.reply(process(worker, ask));
        }).playToClient(Reply.TYPE, Reply.CODEC);
    }

    private record Resident(BlockPos pos, WeakReference<BlockEntity> handle) {
        Resident(ServerLevel level, BlockPos pos) { this(pos, new WeakReference<>(level.getBlockEntity(pos))); }
        boolean present(ServerLevel level) {
            var entity = handle.get();
            return entity != null && !entity.isRemoved() && level.getBlockEntity(pos) == entity;
        }
    }

    private record Quote(long token, int slot, int tick, Route route, List<Resident> residents) {
        boolean current(ServerPlayer actor) {
            if (!allowed(actor) || actor.getInventory().getSelectedSlot() != slot
                    || actor.tickCount < tick || actor.tickCount - tick > LIFETIME) return false;
            var datum = new ModuleDatum(actor);
            for (var occupant : residents) {
                if (!datum.permitted(occupant.pos) || !occupant.present(actor.level())) return false;
                if (occupant.handle.get() instanceof TransportBlockEntity belt
                        && (!belt.cargo().isEmpty() || belt.filterKey() != null)) return false;
            }
            return true;
        }
    }

    private static boolean allowed(ServerPlayer player) {
        var held = player.getMainHandItem();
        var level = player.level();
        return held.is(ContentRegistry.BELT_ITEM.get()) && held.getComponentsPatch().isEmpty()
                && ModuleSession.available(player) && level.getServer().isSameThread()
                && !level.captureBlockSnapshots && !level.restoringBlockSnapshots;
    }

    static Reply process(ServerPlayer worker, Ask ask) {
        return WORKERS.computeIfAbsent(worker, ignored -> new BeltTurnPermit()).act(worker, ask);
    }

    private Reply act(ServerPlayer worker, Ask ask) {
        var quote = offered;
        offered = null;
        var stale = new Reply(ask.id, STALE, ask.start, 0);
        var denied = new Reply(ask.id, PROTECTED, ask.start, 0);
        if (!allowed(worker) || ask.before.length == 0 || ask.before.length > BeltTurn.LIMIT
                || ask.docks < 0 || ask.docks > 3 || !ModuleDrawing.nearby(worker, ask.start)) return denied;
        if (ask.token == 0) {
            if (worker.tickCount - checked < 3) return new Reply(ask.id, WAIT, ask.start, 0);
            checked = worker.tickCount;
        } else if (quote == null || quote.token != ask.token || !quote.current(worker)) return stale;

        var access = new ModuleDatum(worker);
        if (!access.permitted(ask.start)) return denied;
        var level = worker.level();
        var route = BeltTurn.survey(level, ask.start);
        if (!route.reversible() || !ask.start.equals(route.before().getFirst().pos())
                || ask.docks != route.docks() || !Arrays.equals(ask.before, BeltLayout.encode(route.before())))
            return stale;
        if (ask.token != 0) {
            if (!quote.route.equals(route)) return stale;
            var result = turn(worker, quote);
            return new Reply(ask.id, result, ask.start, 0);
        }
        var residents = new ArrayList<Resident>(route.before().size() + 2);
        for (var step : route.before()) {
            var p = step.pos();
            if (!access.permitted(p)) return new Reply(ask.id, RANGE, p, 0);
            if (!(level.getBlockEntity(p) instanceof TransportBlockEntity belt) || belt.isRemoved()
                    || !belt.cargo().isEmpty()) return stale;
            if (belt.filterKey() != null) return new Reply(ask.id, MARK, p, 0);
            residents.add(new Resident(level, p));
        }
        for (int i = 0; i < 2; ++i) if ((route.docks() & (1 << i)) != 0) {
            var p = i == 0 ? route.before().getFirst().inlet() : route.before().getLast().outlet();
            if (!access.permitted(p) || level.getBlockEntity(p) == null) return denied;
            residents.add(new Resident(level, p));
        }
        offered = new Quote(++serial, worker.getInventory().getSelectedSlot(), worker.tickCount, route, residents);
        return new Reply(ask.id, READY, ask.start, serial);
    }

    /// Update only facing and grade, in place. Nothing starts taking from
    /// its new source until every permission hook and both end checks pass.
    private static Fault turn(ServerPlayer worker, Quote quote) {
        var level = worker.level();
        var route = quote.route;
        var previous = new ArrayList<BlockSnapshot>(route.before().size());
        boolean committed = false;
        try {
            for (var step : route.after()) {
                var state = level.getBlockState(step.pos());
                if (!(state.getBlock() instanceof TransportBlock.Belt)) return STALE;
                var changed = state.setValue(TransportBlock.FACING, step.exit()).setValue(TransportBlock.SLOPE, step.grade());
                if (!ModuleStage.write(level, previous, step.pos(), changed)) return PROTECTED;
            }
            boolean cancelled = previous.size() == 1 ? EventHooks.onBlockPlace(worker, previous.getFirst(), Direction.UP)
                    : EventHooks.onMultiBlockPlace(worker, List.copyOf(previous), Direction.UP);
            if (cancelled || !quote.current(worker)) return PROTECTED;
            var check = BeltTurn.survey(level, route.after().getFirst().pos());
            if (!check.reversible() || !check.before().equals(route.after()) || !check.after().equals(route.before())
                    || check.docks() != ((route.docks() & 1) << 1 | route.docks() >> 1)) return STALE;
            committed = true;
        } finally {
            if (!committed) {
                level.restoringBlockSnapshots = true;
                try {
                    for (var prior : previous.reversed()) ModuleStage.restore(level, prior);
                } finally {
                    level.restoringBlockSnapshots = false;
                }
            }
        }
        for (var old : previous) {
            var p = old.getPos();
            level.markAndNotifyBlock(p, level.getChunkAt(p), old.getState(), level.getBlockState(p),
                    Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE, Block.UPDATE_LIMIT);
            if (level.getBlockEntity(p) instanceof TransportBlockEntity belt) belt.wakeInput();
        }
        return READY;
    }
}
