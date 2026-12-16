package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.server.BeltLayout.Fault;
import io.github.tki_sor.veilmatics.server.BeltLayout.Step;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import org.jspecify.annotations.Nullable;

/// Companion to one ordinary vanilla use. The manifest alone can never place a block,
/// invoke a machine, consume a stack, grant reach, upgrade or change a live conveyor.
@EventBusSubscriber(modid = Veilmatics.MOD_ID)
public final class BeltOrder {
    private BeltOrder() {}

    public record Run(BlockPos first, byte[] turns, int index, int inlet, int outlet) implements CustomPacketPayload {
        private static final Type<Run> TYPE = new Type<>(Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "belt_run"));
        @Override public Type<Run> type() { return TYPE; }

        @Nullable Step resolve(Level level, BlockPos pos) {
            var run = BeltLayout.decode(first, turns);
            if (index < 0 || index >= run.size() || !run.get(index).pos().equals(pos) || run.get(index).built()
                    || BeltLayout.geometry(run).reason() != Fault.NONE) return null;
            for (Step step : run) {
                if (BeltLayout.fit(level, step) != Fault.NONE) return null;
            }
            if (!level.isClientSide()) {
                BeltSeam.Sockets ports = (p, state, face) -> BeltSeam.socket(MachinePorts.resolve(level, p, state), face);
                if (!agrees(inlet, BeltSeam.inspect(level, run.getFirst(), true, ports, inlet == BeltSeam.ORIGINAL))
                        || !agrees(outlet, BeltSeam.inspect(level, run.getLast(), false, ports, outlet == BeltSeam.ORIGINAL))) return null;
            }
            return run.get(index);
        }

        private static boolean agrees(int expected, BeltSeam.End end) {
            return end.fault() == Fault.NONE && (expected == BeltSeam.UNKNOWN || end.stamp() == expected);
        }
    }

    /// Ask only about the single visible machine face next to a live preview.
    public record Check(BlockPos machine, Direction face, int serial) implements CustomPacketPayload {
        private static final Type<Check> TYPE = new Type<>(Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "belt_check"));
        @Override public Type<Check> type() { return TYPE; }
    }
    public record Answer(int serial, int socket) implements CustomPacketPayload {
        public static final Type<Answer> TYPE = new Type<>(Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "belt_side"));
        @Override public Type<Answer> type() { return TYPE; }
    }

    private record Pending(int tick, ResourceKey<Level> world, Run plan) {}
    // Client prediction and integrated server are different threads, even in local games.
    private static final ThreadLocal<Map<Player, Pending>> NEXT = ThreadLocal.withInitial(WeakHashMap::new);
    private static final Map<ServerPlayer, Integer> PROBES = new WeakHashMap<>();

    @SubscribeEvent
    public static void register(RegisterPayloadHandlersEvent event) {
        event.registrar("1")
                .playToServer(Run.TYPE, StreamCodec.composite(BlockPos.STREAM_CODEC, Run::first,
                        ByteBufCodecs.byteArray(BeltLayout.LIMIT), Run::turns,
                        ByteBufCodecs.VAR_INT, Run::index, ByteBufCodecs.VAR_INT, Run::inlet,
                        ByteBufCodecs.VAR_INT, Run::outlet, Run::new), (plan, ctx) -> expect(ctx.player(), plan))
                .playToServer(Check.TYPE, StreamCodec.composite(BlockPos.STREAM_CODEC, Check::machine,
                        Direction.STREAM_CODEC, Check::face, ByteBufCodecs.VAR_INT, Check::serial, Check::new),
                        BeltOrder::inspect)
                .playToClient(Answer.TYPE, StreamCodec.composite(ByteBufCodecs.VAR_INT, Answer::serial,
                        ByteBufCodecs.VAR_INT, Answer::socket, Answer::new));
    }

    private static void inspect(Check request, IPayloadContext context) {
        if (!(context.player() instanceof ServerPlayer player) || request.face().getAxis().isVertical()
                || !player.getMainHandItem().is(ContentRegistry.BELT_ITEM.get()) || !WorkshopReach.active(player)
                || player.containerMenu != player.inventoryMenu || player.isSleeping()) return;
        Integer tick = PROBES.put(player, player.tickCount);
        if (tick != null && tick == player.tickCount) return;
        var level = player.level();
        BlockPos pos = request.machine();
        if (!MachinePorts.permitted(player, level, pos) || !PortReadout.allowedSight(player, pos)) return;
        var state = level.getBlockState(pos);
        if (!BeltSeam.supported(state)) return;
        int port = BeltSeam.socket(MachinePorts.resolve(level, pos, state), request.face());
        context.reply(new Answer(request.serial(), port));
    }

    public static void expect(Player player, Run plan) {
        NEXT.get().put(player, new Pending(player.tickCount, player.level().dimension(), plan));
    }

    static @Nullable Run consume(BlockPlaceContext context) {
        var player = context.getPlayer();
        if (player == null || context.getHand() != InteractionHand.MAIN_HAND) return null;
        var next = NEXT.get().remove(player);
        if (next == null || next.world() != context.getLevel().dimension()
                || player.tickCount < next.tick() || player.tickCount - next.tick() > 3) return null;
        return next.plan();
    }

    static boolean missing(BlockPlaceContext context) {
        if (context.getHand() != InteractionHand.MAIN_HAND
                || !(context.getPlayer() instanceof ServerPlayer player) || !WorkshopReach.active(player)) return false;
        // A dropped, superseded or late manifest is not permission to reinterpret
        // the click as player yaw. Vanilla first-person placement is unchanged.
        player.sendOverlayMessage(Component.translatable("belt.veilmatics.stale"));
        return true;
    }

    static @Nullable BlockState approved(Run plan, BlockPlaceContext context) {
        var player = context.getPlayer();
        // The item must not override the approved facing or inject a saved
        // buffer after BlockItem has checked the paid state.
        var stack = context.getItemInHand();
        if (stack.has(DataComponents.BLOCK_STATE) || stack.has(DataComponents.BLOCK_ENTITY_DATA)) return null;
        var picked = plan.resolve(context.getLevel(), context.getClickedPos());
        if (picked == null || player instanceof ServerPlayer sp && (!WorkshopReach.active(sp)
                || !MachinePorts.permitted(sp, sp.level(), context.getClickedPos())
                || sp.containerMenu != sp.inventoryMenu || sp.isSleeping())) {
            if (player instanceof ServerPlayer sp) sp.sendOverlayMessage(Component.translatable("belt.veilmatics.stale"));
            return null;
        }
        return picked.state();
    }
}
