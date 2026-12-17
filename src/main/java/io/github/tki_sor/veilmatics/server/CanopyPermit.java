package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static io.github.tki_sor.veilmatics.server.ModuleIssue.*;
import static io.github.tki_sor.veilmatics.simulation.RainDeck.*;

import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.server.ModuleDrawing.Refused;
import io.github.tki_sor.veilmatics.simulation.ModuleSpan;
import io.github.tki_sor.veilmatics.simulation.RainLayout;
import io.github.tki_sor.veilmatics.simulation.RainLayout.Cut;
import io.github.tki_sor.veilmatics.simulation.RainLayout.Plan;
import io.github.tki_sor.veilmatics.simulation.RainLayout.Surface;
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

/// One fixed-size roof. The client sketch is only a stale-view guard; every
/// lip, occupied cell and debit comes from the server's own survey. No active
/// catch, inventory, block id, resource id or free-form tag crosses the wire.
@EventBusSubscriber(modid = Veilmatics.MOD_ID)
public final class CanopyPermit {
    private static final Map<ServerPlayer, CanopyPermit> BOOKS = new WeakHashMap<>();
    private static final int LIFETIME = 100;
    private static long sequence;
    private @Nullable Quote quote;
    private int checked = -100;

    private static final StreamCodec<ByteBuf, Surface> SITE = StreamCodec.composite(
            ByteBufCodecs.INT, Surface::fitted, ByteBufCodecs.INT, Surface::low,
            ByteBufCodecs.INT, Surface::high, ByteBufCodecs.INT, Surface::occupied, Surface::new);

    public record Ask(int id, BlockPos hub, int flags, Surface seen, long ticket) implements CustomPacketPayload {
        static final Type<Ask> TYPE = new Type<>(ModuleNet.id("canopy_cut"));
        static final StreamCodec<ByteBuf, Ask> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, Ask::id, BlockPos.STREAM_CODEC, Ask::hub, ByteBufCodecs.INT, Ask::flags,
                SITE, Ask::seen, ByteBufCodecs.VAR_LONG, Ask::ticket, Ask::new);
        @Override public Type<Ask> type() { return TYPE; }
    }

    public record Reply(int id, ModuleIssue issue, BlockPos pin, long ticket, int missing, int shade)
            implements CustomPacketPayload {
        public static final Type<Reply> TYPE = new Type<>(ModuleNet.id("canopy_offer"));
        static final StreamCodec<ByteBuf, Reply> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, Reply::id,
                ByteBufCodecs.VAR_INT.map(i -> ModuleIssue.values()[i], Enum::ordinal), Reply::issue,
                BlockPos.STREAM_CODEC, Reply::pin, ByteBufCodecs.VAR_LONG, Reply::ticket,
                ByteBufCodecs.VAR_INT, Reply::missing, ByteBufCodecs.INT, Reply::shade, Reply::new);
        @Override public Type<Reply> type() { return TYPE; }
    }

    @SubscribeEvent public static void register(RegisterPayloadHandlersEvent event) {
        event.registrar("1").playToServer(Ask.TYPE, Ask.CODEC, (ask, ctx) -> {
            if (ctx.player() instanceof ServerPlayer worker) ctx.reply(process(worker, ask));
        }).playToClient(Reply.TYPE, Reply.CODEC);
    }

    public static boolean holds(ItemStack stack) {
        return stack.is(RAIN_TROUGH_ITEM.get()) && ItemStack.isSameItemSameComponents(stack,
                RAIN_TROUGH_ITEM.get().getDefaultInstance());
    }

    public static BlockState panel(int direction) {
        return RAIN_TROUGH.get().defaultBlockState().setValue(RainTroughBlock.FACING,
                Direction.from2DDataValue(direction ^ 2));
    }

    /// A downstream piece on the boundary must not capture somebody else's
    /// off-site panel. Adjacent complete 5x5 collectors can still share an edge.
    private static boolean foreign(Level level, BlockPos p, int i) {
        if (Math.abs(x(i)) < REACH && Math.abs(z(i)) < REACH) return false;
        for (var d : Direction.Plane.HORIZONTAL) {
            if (index(x(i) + d.getStepX(), z(i) + d.getStepZ()) >= 0) continue;
            var other = level.getBlockState(p.relative(d));
            if (other.is(RAIN_TROUGH.get()) && other.getValue(RainTroughBlock.FACING) == d.getOpposite())
                return true;
        }
        return false;
    }

    public static @Nullable Surface survey(Level level, BlockPos hub) {
        int edge = REACH + 1;
        if (!level.isInWorldBounds(hub) || !level.hasChunksAt(hub.offset(-edge, 0, -edge), hub.offset(edge, 0, edge))
                || !level.getBlockState(hub).is(RAIN_CROWN.get())) return null;
        int fitted = 0, low = 0, high = 0, occupied = 0;
        for (int i = 0; i < AREA; i++) {
            if (i == CENTER) continue;
            int bit = 1 << i;
            var p = RainCrownBlock.tile(hub, i);
            var state = level.getBlockState(p);
            if (state.is(RAIN_TROUGH.get())) {
                int d = state.getValue(RainTroughBlock.FACING).get2DDataValue() ^ 2;
                fitted |= bit;
                if ((d & 1) != 0) low |= bit;
                if ((d & 2) != 0) high |= bit;
            } else if (!state.isAir() || foreign(level, p, i)) occupied |= bit;
        }
        return new Surface(fitted, low, high, occupied);
    }

    private record Quote(long key, int issued, int slot, WeakReference<BlockEntity> owner,
                         BlockPos hub, Plan plan, int shade) {}

    static Reply process(ServerPlayer worker, Ask ask) {
        try {
            return BOOKS.computeIfAbsent(worker, ignored -> new CanopyPermit()).inspect(worker, ask);
        } catch (Refused denied) {
            return new Reply(ask.id, denied.issue, denied.where, 0, 0, 0);
        }
    }

    private Reply inspect(ServerPlayer worker, Ask ask) {
        var old = quote;
        quote = null;
        var level = worker.level();
        var hub = ask.hub;
        if (!ModuleSession.available(worker) || !level.getServer().isSameThread()
                || !holds(worker.getMainHandItem())) throw new Refused(PROTECTED, hub);
        var cut = new Cut(ask.flags);
        if (!cut.valid()) throw new Refused(SIZE, hub);
        int slot = worker.getInventory().getSelectedSlot();
        if (ask.ticket == 0) {
            if (worker.tickCount - checked < 2) throw new Refused(REFUSED, hub);
            checked = worker.tickCount;
        } else if (old == null || old.key != ask.ticket || old.slot != slot || worker.tickCount < old.issued
                || worker.tickCount - old.issued > LIFETIME) throw new Refused(EXPIRED, hub);
        if (!ModuleDrawing.nearby(worker, hub)) throw new Refused(RANGE, hub);
        var floor = new ModuleDatum(worker);
        if (!floor.permitted(hub)) throw new Refused(PROTECTED, hub);
        var site = survey(level, hub);
        if (site == null || !site.equals(ask.seen)) throw new Refused(CHANGED, hub);
        var owner = RainCrownBlock.roofOwner(level, hub);
        if (owner == null || owner.isRemoved()) throw new Refused(SUPPORT, hub);
        var plan = RainLayout.route(site, cut);
        int shade = check(level, hub, plan, floor);
        if (ask.ticket != 0 && (old.owner.get() != owner || !hub.equals(old.hub)
                || !plan.equals(old.plan) || old.shade != shade)) throw new Refused(CHANGED, hub);
        if (plan.cost() == 0) return new Reply(ask.id, EMPTY, hub, 0, 0, shade);

        var rule = new Roof(worker, owner, hub, plan, shade, slot);
        var parts = new ArrayList<ModuleDrawing.Part>(plan.cost());
        var corner = hub.offset(-REACH, 0, -REACH);
        for (int i = 0; i < AREA; i++) if ((plan.additions() & 1 << i) != 0) {
            var offset = RainCrownBlock.tile(hub, i).subtract(corner);
            parts.add(new ModuleDrawing.Part(offset, rule, panel(plan.result().direction(i)), ModuleRule.Note.EMPTY,
                    null, 0, 0));
        }
        var span = new ModuleSpan(SIDE - 1, 0, SIDE - 1);
        var order = new ModulePlacement(worker, new ModuleDrawing(span, parts), corner, Rotation.NONE);
        if (order.issue != CLEAR) return new Reply(ask.id, order.issue, order.problem, 0, order.stock.missing, shade);
        if (ask.ticket != 0) {
            order.build();
            return new Reply(ask.id, CLEAR, hub, 0, 0, shade);
        }
        long key = ++sequence;
        quote = new Quote(key, worker.tickCount, slot, new WeakReference<>(owner), hub.immutable(), plan, shade);
        return new Reply(ask.id, CLEAR, hub, key, 0, shade);
    }

    private static int check(ServerLevel level, BlockPos hub, Plan plan, ModuleDatum floor) {
        int shade = 0;
        for (int i = 0; i < AREA; i++) if ((plan.after() & 1 << i) != 0) {
            var p = RainCrownBlock.tile(hub, i);
            if (!floor.permitted(p)) throw new Refused(RANGE, p);
            if (!RainCrownBlock.openSky(level, p.above())) shade |= 1 << i;
        }
        return shade;
    }

    private record Roof(ServerPlayer worker, BlockEntity owner, BlockPos hub, Plan plan, int shade,
                        int slot) implements ModuleRule {
        @Override public boolean matches(BlockState state) { return state.is(RAIN_TROUGH.get()); }
        @Override public BlockState shell(BlockState state) { return state; }

        /// Recheck the already laid roof once after external placement
        /// listeners. A changed drain, lip, ceiling or payment hand aborts it.
        @Override public boolean install(Site site) {
            int first = Integer.numberOfTrailingZeros(plan.additions());
            if (!site.pos().equals(RainCrownBlock.tile(hub, first))) return true;
            var level = site.level();
            return worker.level() == level && ModuleSession.available(worker)
                    && slot == worker.getInventory().getSelectedSlot() && holds(worker.getMainHandItem())
                    && !owner.isRemoved() && RainCrownBlock.roofOwner(level, hub) == owner
                    && plan.result().equals(survey(level, hub))
                    && check(level, hub, plan, new ModuleDatum(worker)) == shade;
        }
    }
}
