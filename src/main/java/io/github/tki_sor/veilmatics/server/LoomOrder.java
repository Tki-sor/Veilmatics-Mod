package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.server.LoomPart.Kind;
import io.netty.buffer.ByteBuf;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import org.jspecify.annotations.Nullable;

/// A run is one transaction, including its bends. The server recomputes the
/// path against current equipment; the stamp only rejects stale previews,
/// never authorizes one. An edit names a single part, not a block inventory.
@EventBusSubscriber(modid = Veilmatics.MOD_ID)
public final class LoomOrder {
    private LoomOrder() {}

    private static final int LAY = -2, BUNDLE = -3, LIMIT = 128;
    private static final Kind[] KINDS = Kind.values();
    private static final Direction[] FACES = Direction.values();
    private static final Map<ServerPlayer, Integer> PULSES = new WeakHashMap<>();

    public record Ask(int serial, List<BlockPos> path, int id, long change, long stamp) implements CustomPacketPayload {
        static final Type<Ask> TYPE = new Type<>(ModuleNet.id("loom_order"));
        static final StreamCodec<ByteBuf, Ask> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, Ask::serial, BlockPos.STREAM_CODEC.apply(ByteBufCodecs.list(LIMIT)), Ask::path,
                ByteBufCodecs.VAR_INT, Ask::id, ByteBufCodecs.VAR_LONG, Ask::change,
                ByteBufCodecs.VAR_LONG, Ask::stamp, Ask::new);
        @Override public Type<Ask> type() { return TYPE; }
    }

    public record Reply(int serial, boolean success) implements CustomPacketPayload {
        public static final Type<Reply> TYPE = new Type<>(ModuleNet.id("loom_receipt"));
        static final StreamCodec<ByteBuf, Reply> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, Reply::serial, ByteBufCodecs.BOOL, Reply::success, Reply::new);
        @Override public Type<Reply> type() { return TYPE; }
    }

    @SubscribeEvent public static void register(RegisterPayloadHandlersEvent event) {
        event.registrar("1").playToServer(Ask.TYPE, Ask.CODEC, (ask, context) -> {
            if (context.player() instanceof ServerPlayer player) context.reply(new Reply(ask.serial, commit(player, ask)));
        }).playToClient(Reply.TYPE, Reply.CODEC);
    }

    public static Ask lay(int serial, Level level, List<BlockPos> path, Kind kind, Direction along,
                          int snap, List<LoomPart> parts) {
        return lay(serial, path, kind, along, snap, runStamp(level,path,parts));
    }

    public static Ask lay(int serial, List<BlockPos> path, Kind kind, Direction along, int snap, long survey) {
        long order = kind.ordinal() | along.ordinal() << 4 | (snap + 1) << 8;
        return new Ask(serial, List.copyOf(path), LAY, order, survey);
    }

    public static Ask bundle(int serial, List<BlockPos> path, Kind kind, long stamp) {
        return new Ask(serial,List.copyOf(path),BUNDLE,kind.ordinal(),stamp);
    }

    public static Ask edit(int serial, BlockPos pos, int id, @Nullable LoomPart next, List<LoomPart> before) {
        return new Ask(serial, List.of(pos.immutable()), id, next == null ? 0 : layout(next), cellStamp(before));
    }

    public static Ask imprint(int serial, BlockPos pos, int id, List<LoomPart> before, @Nullable Direction face) {
        return new Ask(serial,List.of(pos.immutable()),id,face == null ? -7 : -8 - face.ordinal(),cellStamp(before));
    }

    public static Ask read(int serial, BlockPos pos, int id, List<LoomPart> before) {
        return new Ask(serial, List.of(pos.immutable()), id, -1, cellStamp(before));
    }

    /// Bind the interaction to both the selected fitting and the exact
    /// operation. A late packet after a fill cannot drain the changed bucket.
    public static long bucketAction(ItemStack held) {
        if (!held.isComponentsPatchEmpty()) return 0;
        return held.is(Items.BUCKET) ? -2 : held.is(Items.WATER_BUCKET) ? -3 : held.is(Items.LAVA_BUCKET) ? -4 : 0;
    }

    public static Ask bucket(int serial, BlockPos pos, int id, ItemStack held, List<LoomPart> before) {
        long action = bucketAction(held);
        if (action == 0) throw new IllegalArgumentException("unsupported fluid container");
        return new Ask(serial, List.of(pos.immutable()), id, action, cellStamp(before));
    }

    private static long layout(LoomPart p) {
        return p.x() | p.y() << 4 | p.z() << 8 | p.sides() << 12 | p.blocked() << 18
                | (long) p.input() << 24 | (long) p.output() << 30 | (p.fixed() ? 1L << 36 : 0);
    }

    private static long stamp(LoomPart p) {
        long bits = (layout(p) << 4 | p.kind().ordinal()) ^ (p.id() * 0x9e3779b97f4a7c15L);
        return Long.rotateLeft(bits, 19) * 0xc2b2ae3d27d4eb4fL;
    }

    private static long cellStamp(List<LoomPart> before) {
        long stamp = before.size();
        for (var part : before) stamp = Long.rotateLeft(stamp, 9) ^ stamp(part);
        return stamp;
    }

    public static long runStamp(Level level, List<BlockPos> path, List<LoomPart> parts) {
        long stamp = 0;
        for (int i = 0; i < path.size(); i++) {
            var p = path.get(i);
            stamp = Long.rotateLeft(stamp, 13) ^ p.asLong() ^ cellStamp(Conduits.preview(level, p));
            stamp = Long.rotateLeft(stamp, 7) ^ stamp(parts.get(i));
        }
        return stamp;
    }

    /// One lazy floor survey shared by all the cells of a preview. A server
    /// commit always creates its own independent permission-checked survey.
    public static Predicate<BlockPos> previewReach(Player viewer) {
        return new ModuleDatum(viewer)::reaches;
    }

    public static boolean continuous(List<BlockPos> path) {
        if (path.isEmpty() || path.size() > LIMIT || new HashSet<>(path).size() != path.size()) return false;
        for (int i = 1; i < path.size(); ++i)
            if (path.get(i - 1).distManhattan(path.get(i)) != 1) return false;
        return true;
    }

    private static boolean snap(int value) { return value == 3 || value == 8 || value == 13; }

    private static boolean commit(ServerPlayer player, Ask ask) {
        if (player.isSpectator() || !player.isAlive() || !continuous(ask.path)) return false;
        var tick = player.tickCount;
        if (PULSES.getOrDefault(player, -1) == tick) return false;
        PULSES.put(player, tick);
        var level = player.level();
        for (var pos : ask.path)
            if (!level.isInWorldBounds(pos) || !level.getWorldBorder().isWithinBounds(pos)
                    || PowerCableBlock.loaded(level, pos) == null) return false;
        long value = ask.change;
        if (ask.id == BUNDLE)
            return value >= 0 && value < KINDS.length && LoomRoute.pull(player,ask.path,KINDS[(int) value],ask.stamp);
        if (ask.id == LAY) {
            if (value < 0 || value > 0x9ff) return false;
            int k = (int) value & 15, face = (int) (value >>> 4) & 15, snap = (int) (value >>> 8) - 1;
            if (k >= KINDS.length || face >= FACES.length || !player.getMainHandItem().is(KINDS[k].item())) return false;
            var datum = new ModuleDatum(player);
            for (var p : ask.path) if (!datum.permitted(p)) return false;
            var route = Conduits.route(level, ask.path, KINDS[k], FACES[face], snap);
            return route.size() == ask.path.size() && runStamp(level, ask.path, route) == ask.stamp
                    && Conduits.lay(player, ask.path, KINDS[k], FACES[face], snap);
        }
        if (ask.path.size() != 1 || ask.id < -1) return false;
        var pos = ask.path.getFirst();
        var before = Conduits.preview(level, pos);
        if (before.isEmpty() || cellStamp(before) != ask.stamp) return false;
        if (value <= -7 && value >= -13)
            return RackGauge.imprint(player,pos,before,ask.id,value==-7 ? null : FACES[-8-(int)value]);
        if (value <= -2 && value >= -4) {
            if (ask.id <= 0 || value != bucketAction(player.getMainHandItem())) return false;
            return PipeTap.use(level, pos, ask.id, player, InteractionHand.MAIN_HAND).consumesAction();
        }
        if (value == -1) {
            if (!player.isWithinBlockInteractionRange(pos, 0)
                    || !player.getMainHandItem().is(ContentRegistry.POWER_PROBE.get())
                    && !player.getOffhandItem().is(ContentRegistry.POWER_PROBE.get())) return false;
            for (var p : before) if (p.id() == ask.id) {
                player.sendOverlayMessage(p.kind() == Kind.CABLE ? PowerProbeItem.cableStatus(level, pos, p.id(), true)
                        : p.kind() == Kind.SIGNAL ? SignalLanes.reading(level,pos,p.id()) : LoomHydraulics.info(level, pos, p.id()));
                return true;
            }
            return false;
        }
        if (value == 0) return Conduits.edit(player, pos, ask.id, null);
        int x = (int) value & 15, y = (int) value >>> 4 & 15, z = (int) value >>> 8 & 15;
        int sides = (int) (value >>> 12) & 63;
        if (ask.id < 0 || value >>> 37 != 0 || !snap(x) || !snap(y) || !snap(z) || sides == 0) return false;
        for (var p : before) if (p.id() == ask.id) {
            var next = new LoomPart(p.id(), p.kind(), x, y, z, sides, (int) (value >>> 18) & 63,
                    (int) (value >>> 24) & 63, (int) (value >>> 30) & 63, (value & 1L << 36) != 0);
            return Conduits.valid(level, pos, p.id(), next) && Conduits.edit(player, pos, p.id(), next);
        }
        return false;
    }
}
